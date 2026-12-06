package dev.antigravity.fidokey.ui

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.antigravity.fidokey.R
import dev.antigravity.fidokey.protocol.AuditEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger

class VerificationNotifier(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _enabledFlow = MutableStateFlow(prefs.getBoolean(KEY_NOTIFY_ON_VERIFY, true))
    val enabledFlow: StateFlow<Boolean> = _enabledFlow.asStateFlow()

    private val counter = AtomicInteger(0)
    private val dedupLock = Any()
    private var lastKey: String? = null
    private var lastNotifyMs: Long = 0L

    init {
        ensureNotificationChannel()
    }

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFY_ON_VERIFY, enabled).apply()
        _enabledFlow.value = enabled
    }

    fun notifyVerification(event: AuditEvent) {
        if (!_enabledFlow.value) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val now = System.currentTimeMillis()
        val dedupKey = "${event.action}|${event.rpId}|${event.transport.name}|${event.success}"
        synchronized(dedupLock) {
            if (dedupKey == lastKey && (now - lastNotifyMs) < DEDUP_WINDOW_MS) {
                return
            }
            lastKey = dedupKey
            lastNotifyMs = now
        }

        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val statusMark = if (event.success) "✓" else "✕"
        val title = "$statusMark ${event.action} · ${event.rpId}"
        val detailSuffix = if (event.detail.isNotBlank()) " · ${event.detail}" else ""
        val text = "透過 ${event.transport.name}$detailSuffix"

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_fido_key)
            .setContentTitle(title)
            .setContentText(text)
            .setWhen(event.timestampEpochMs)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val id = BASE_NOTIFICATION_ID + (counter.getAndIncrement() % MAX_ROTATING_IDS)
        nm.notify(id, notification)
    }

    private fun ensureNotificationChannel() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "驗證完成通知",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "每次完成 USB-C 或 NFC 驗證後顯示紀錄通知"
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "fido_verification_result"
        private const val BASE_NOTIFICATION_ID = 3000
        private const val MAX_ROTATING_IDS = 20
        private const val DEDUP_WINDOW_MS = 1500L
        private const val PREFS_NAME = "fidokey_prefs"
        private const val KEY_NOTIFY_ON_VERIFY = "notify_on_verify"
    }
}
