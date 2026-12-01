package dev.antigravity.fidokey.transport.usb

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.antigravity.fidokey.FidoApplication
import dev.antigravity.fidokey.R
import dev.antigravity.fidokey.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface UsbServiceState {
    data object Stopped : UsbServiceState
    data object Starting : UsbServiceState
    data class Running(val deviceNode: String) : UsbServiceState
    data class Error(val message: String) : UsbServiceState
}

class UsbFidoService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var controller: UsbGadgetController
    private var bridge: HidgBridge? = null

    override fun onCreate() {
        super.onCreate()
        controller = UsbGadgetController(this)
        ensureNotificationChannel()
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
            val enableRes = controller.enableFidoGadget()
            enableRes.fold(
                onSuccess = { node ->
                    val app = application as FidoApplication
                    val framer = app.createCtapHidFramer()
                    val newBridge = HidgBridge(
                        context = this@UsbFidoService,
                        devicePath = node,
                        framer = framer,
                        onError = { msg ->
                            _lastErrorFlow.value = msg
                        },
                        onUnexpectedExit = { code ->
                            val msg = _lastErrorFlow.value ?: "HID 橋接程序意外結束 (code=$code)"
                            _lastErrorFlow.value = msg
                            _stateFlow.value = UsbServiceState.Error(msg)
                            stopSelf()
                        },
                    )
                    newBridge.start()
                    bridge = newBridge
                    _lastErrorFlow.value = null
                    _stateFlow.value = UsbServiceState.Running(node)
                    updateNotification("USB-C FIDO2 金鑰運作中 ($node)")
                },
                onFailure = { err ->
                    val msg = err.message ?: "啟用失敗"
                    _lastErrorFlow.value = msg
                    _stateFlow.value = UsbServiceState.Error(msg)
                    stopSelf()
                },
            )
        }
        return START_STICKY
    }

    override fun onDestroy() {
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
