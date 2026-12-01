package dev.antigravity.fidokey.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import dev.antigravity.fidokey.R
import dev.antigravity.fidokey.protocol.ApprovalAction
import dev.antigravity.fidokey.protocol.ApprovalRequest
import dev.antigravity.fidokey.protocol.TransportType
import dev.antigravity.fidokey.protocol.UserPresenceVerifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

class UserPresenceCoordinator(private val context: Context) : UserPresenceVerifier {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val queueMutex = Mutex()

    private val _nfcAutoApproveFlow = MutableStateFlow(
        prefs.getBoolean(KEY_NFC_AUTO_APPROVE, true),
    )
    val nfcAutoApproveFlow: StateFlow<Boolean> = _nfcAutoApproveFlow.asStateFlow()

    data class PendingSession(
        val id: String,
        val request: ApprovalRequest,
        val deferred: CompletableDeferred<Boolean>,
    )

    @Volatile
    var currentSession: PendingSession? = null
        private set

    init {
        ensureNotificationChannel()
    }

    fun setNfcAutoApprove(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NFC_AUTO_APPROVE, enabled).apply()
        _nfcAutoApproveFlow.value = enabled
    }

    override suspend fun requestApproval(request: ApprovalRequest): Boolean = queueMutex.withLock {
        // On NFC, tapping an already-unlocked phone (requireDeviceUnlock="true") acts as physical UP;
        // waiting for a BiometricPrompt dialog causes iOS's short NFC RF window to expire.
        if (request.transport == TransportType.NFC &&
            _nfcAutoApproveFlow.value &&
            request.action != ApprovalAction.RESET
        ) {
            vibrateShort()
            return@withLock true
        }

        val id = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Boolean>()
        currentSession = PendingSession(id, request, deferred)
        launchApprovalUi(id, request)
        val result = withTimeoutOrNull(APPROVAL_TIMEOUT_MS) {
            deferred.await()
        } ?: false
        clearNotification()
        if (currentSession?.id == id) {
            currentSession = null
        }
        result
    }

    fun resolve(sessionId: String, approved: Boolean) {
        val session = currentSession ?: return
        if (session.id == sessionId) {
            session.deferred.complete(approved)
        }
    }

    fun cancelActive() {
        currentSession?.deferred?.complete(false)
        clearNotification()
    }

    private fun vibrateShort() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator?.vibrate(VibrationEffect.createOneShot(50L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    private fun launchApprovalUi(sessionId: String, request: ApprovalRequest) {
        val intent = Intent(context, ApprovalActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(ApprovalActivity.EXTRA_SESSION_ID, sessionId)
            putExtra(ApprovalActivity.EXTRA_ACTION, request.action.name)
            putExtra(ApprovalActivity.EXTRA_RP_ID, request.rpId)
            putExtra(ApprovalActivity.EXTRA_USER_NAME, request.userName)
            putExtra(ApprovalActivity.EXTRA_TRANSPORT, request.transport.name)
        }

        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val actionLabel = when (request.action) {
            ApprovalAction.MAKE_CREDENTIAL -> "註冊 Passkey"
            ApprovalAction.GET_ASSERTION -> "登入驗證"
            ApprovalAction.RESET -> "重設金鑰庫"
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_fido_key)
            .setContentTitle("$actionLabel：${request.rpId}")
            .setContentText("點擊進行指紋確認（${request.transport.name}）")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setContentIntent(fullScreenPendingIntent)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .build()
        nm.notify(NOTIFICATION_ID, notification)

        runCatching {
            context.startActivity(intent)
        }
    }

    private fun clearNotification() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID)
    }

    private fun ensureNotificationChannel() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "FIDO 安全確認提示",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "收到 USB-C 或 NFC 驗證請求時彈出指紋確認"
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val APPROVAL_TIMEOUT_MS = 25_000L
        private const val CHANNEL_ID = "fido_approval_prompt"
        private const val NOTIFICATION_ID = 2001
        private const val PREFS_NAME = "fidokey_prefs"
        private const val KEY_NFC_AUTO_APPROVE = "nfc_auto_approve"
    }
}
