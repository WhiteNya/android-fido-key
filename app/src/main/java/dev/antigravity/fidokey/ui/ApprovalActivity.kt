package dev.antigravity.fidokey.ui

import android.os.Bundle
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dev.antigravity.fidokey.FidoApplication
import dev.antigravity.fidokey.protocol.ApprovalAction

class ApprovalActivity : FragmentActivity() {
    private var sessionId: String? = null
    private var resolved = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sessionId = intent.getStringExtra(EXTRA_SESSION_ID)
        val actionStr = intent.getStringExtra(EXTRA_ACTION) ?: ApprovalAction.GET_ASSERTION.name
        val rpId = intent.getStringExtra(EXTRA_RP_ID) ?: "未知網站"
        val userName = intent.getStringExtra(EXTRA_USER_NAME)
        val transport = intent.getStringExtra(EXTRA_TRANSPORT) ?: "USB"

        val title = when (runCatching { ApprovalAction.valueOf(actionStr) }.getOrNull()) {
            ApprovalAction.MAKE_CREDENTIAL -> "建立 Passkey"
            ApprovalAction.RESET -> "重設 FIDO2 金鑰庫"
            else -> "確認身分驗證"
        }
        val subtitle = buildString {
            append("$rpId ($transport)")
            if (!userName.isNullOrBlank()) {
                append("\n帳號：$userName")
            }
        }

        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    FeedbackPlayer.playSuccess(applicationContext)
                    finishWithResult(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    finishWithResult(false)
                }
            },
        )

        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)
            .build()

        prompt.authenticate(info)
    }

    override fun onDestroy() {
        if (!resolved && isFinishing) {
            resolveSession(false)
        }
        super.onDestroy()
    }

    private fun finishWithResult(approved: Boolean) {
        if (resolved) return
        resolved = true
        resolveSession(approved)
        finish()
    }

    private fun resolveSession(approved: Boolean) {
        val id = sessionId ?: return
        val app = application as? FidoApplication ?: return
        app.approvalCoordinator.resolve(id, approved)
    }

    companion object {
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_ACTION = "action"
        const val EXTRA_RP_ID = "rp_id"
        const val EXTRA_USER_NAME = "user_name"
        const val EXTRA_TRANSPORT = "transport"
    }
}
