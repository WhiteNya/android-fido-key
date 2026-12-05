package dev.antigravity.fidokey.transport.usb

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.antigravity.fidokey.FidoApplication
import dev.antigravity.fidokey.R
import dev.antigravity.fidokey.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface UsbServiceState {
    data object Stopped : UsbServiceState
    data object Starting : UsbServiceState
    data class Running(val deviceNode: String, val usbConnected: Boolean = true) : UsbServiceState
    data class Error(val message: String) : UsbServiceState
}

class UsbFidoService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val restartMutex = Mutex()
    private lateinit var controller: UsbGadgetController

    @Volatile
    private var bridge: HidgBridge? = null
    @Volatile
    private var shuttingDown = false
    @Volatile
    private var lastBridgeStartMs = 0L
    @Volatile
    private var lastDeviceNode: String = "/dev/hidg0"
    private var pendingRestartJob: Job? = null

    private val usbStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (shuttingDown) return
            val connected = intent?.getBooleanExtra("connected", false) ?: false
            if (!connected) {
                pendingRestartJob?.cancel()
                pendingRestartJob = null
                if (bridge != null || (_stateFlow.value as? UsbServiceState.Running)?.usbConnected == true) {
                    Log.d(TAG, "USB_STATE connected=false; stopping bridge to release $lastDeviceNode")
                    serviceScope.launch {
                        stopBridgeForDisconnectLocked()
                    }
                }
                return
            }
            val elapsed = System.currentTimeMillis() - lastBridgeStartMs
            val currentState = _stateFlow.value
            if (currentState is UsbServiceState.Running && (bridge == null || elapsed > 2500L)) {
                Log.d(TAG, "USB_STATE connected=true (elapsed=${elapsed}ms, bridgeNull=${bridge == null}); scheduling bridge start")
                scheduleBridgeRestart(delayMs = 500L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        controller = UsbGadgetController(this)
        ensureNotificationChannel()
        ContextCompat.registerReceiver(
            this,
            usbStateReceiver,
            IntentFilter("android.hardware.usb.action.USB_STATE"),
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification("正在掛載 USB-C FIDO2 安全金鑰…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (_stateFlow.value is UsbServiceState.Running || _stateFlow.value is UsbServiceState.Starting) {
            return START_STICKY
        }

        _stateFlow.value = UsbServiceState.Starting
        serviceScope.launch {
            restartBridgeLocked(isInitialStart = true)
        }
        return START_STICKY
    }

    private fun scheduleBridgeRestart(delayMs: Long) {
        if (shuttingDown) return
        pendingRestartJob?.cancel()
        pendingRestartJob = serviceScope.launch {
            delay(delayMs)
            if (!shuttingDown) {
                restartBridgeLocked(isInitialStart = false)
            }
        }
    }

    private fun isUsbConnected(): Boolean {
        val sticky = runCatching {
            ContextCompat.registerReceiver(
                this,
                null,
                IntentFilter("android.hardware.usb.action.USB_STATE"),
                ContextCompat.RECEIVER_EXPORTED,
            )
        }.getOrNull()
        return sticky?.getBooleanExtra("connected", false) == true
    }

    private suspend fun stopBridgeForDisconnectLocked() = restartMutex.withLock {
        if (shuttingDown) return@withLock
        bridge?.stop()
        bridge = null
        if (_stateFlow.value is UsbServiceState.Running) {
            _stateFlow.value = UsbServiceState.Running(lastDeviceNode, usbConnected = false)
            updateNotification("USB-C 金鑰待命中（請插入電腦）")
        }
    }

    private suspend fun restartBridgeLocked(isInitialStart: Boolean) = restartMutex.withLock {
        if (shuttingDown) return
        bridge?.stop()
        bridge = null

        val enableRes = controller.enableFidoGadget()
        enableRes.fold(
            onSuccess = { node ->
                lastDeviceNode = node
                if (!isUsbConnected()) {
                    _lastErrorFlow.value = null
                    _stateFlow.value = UsbServiceState.Running(node, usbConnected = false)
                    updateNotification("USB-C 金鑰待命中（請插入電腦）")
                    Log.d(TAG, "USB disconnected; standing by without holding $node open")
                    return@fold
                }
                val app = application as FidoApplication
                val newBridge = HidgBridge(
                    context = this@UsbFidoService,
                    devicePath = node,
                    framerFactory = { cmdScope, logFn ->
                        app.createCtapHidFramer(commandScope = cmdScope, onLog = logFn)
                    },
                    onError = { msg ->
                        if (!msg.contains("reopening", ignoreCase = true) &&
                            !msg.contains("stat failed", ignoreCase = true)
                        ) {
                            _lastErrorFlow.value = msg
                        }
                    },
                    onUnexpectedExit = { code ->
                        if (!shuttingDown) {
                            if (isUsbConnected()) {
                                Log.w(TAG, "Bridge exited unexpectedly (code=$code); scheduling auto-reopen")
                                scheduleBridgeRestart(delayMs = 500L)
                            } else {
                                Log.d(TAG, "Bridge exited on disconnect (code=$code); entering standby")
                                serviceScope.launch {
                                    stopBridgeForDisconnectLocked()
                                }
                            }
                        }
                    },
                )
                lastBridgeStartMs = System.currentTimeMillis()
                newBridge.start()
                bridge = newBridge
                _lastErrorFlow.value = null
                _stateFlow.value = UsbServiceState.Running(node, usbConnected = true)
                updateNotification("USB-C FIDO2 金鑰運作中 ($node)")
                if (!isInitialStart) {
                    Log.d(TAG, "Bridge cleanly reopened on $node")
                }
            },
            onFailure = { err ->
                val msg = err.message ?: "啟用失敗"
                _lastErrorFlow.value = msg
                _stateFlow.value = UsbServiceState.Error(msg)
                stopSelf()
            },
        )
    }

    override fun onDestroy() {
        shuttingDown = true
        pendingRestartJob?.cancel()
        runCatching { unregisterReceiver(usbStateReceiver) }
        bridge?.stop()
        bridge = null
        controller.disableFidoGadget()
        if (_stateFlow.value !is UsbServiceState.Error) {
            _stateFlow.value = UsbServiceState.Stopped
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "USB FIDO2 金鑰服務",
            NotificationManager.IMPORTANCE_LOW,
        )
        nm.createNotificationChannel(channel)
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, UsbFidoService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_fido_key)
            .setContentTitle("FIDO2 實體金鑰")
            .setContentText(text)
            .setContentIntent(openIntent)
            .addAction(0, "停用", stopIntent)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "UsbFidoService"
        const val ACTION_START = "dev.antigravity.fidokey.USB_START"
        const val ACTION_STOP = "dev.antigravity.fidokey.USB_STOP"
        private const val CHANNEL_ID = "usb_fido_service"
        private const val NOTIFICATION_ID = 1001

        private val _stateFlow = MutableStateFlow<UsbServiceState>(UsbServiceState.Stopped)
        val stateFlow: StateFlow<UsbServiceState> = _stateFlow.asStateFlow()

        private val _lastErrorFlow = MutableStateFlow<String?>(null)
        val lastErrorFlow: StateFlow<String?> = _lastErrorFlow.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, UsbFidoService::class.java).apply { action = ACTION_START }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, UsbFidoService::class.java))
        }
    }
}
