package dev.antigravity.fidokey

import android.app.Application
import dev.antigravity.fidokey.protocol.ClientPinHandler
import dev.antigravity.fidokey.protocol.Ctap2Processor
import dev.antigravity.fidokey.protocol.CtapHidFramer
import dev.antigravity.fidokey.protocol.NfcApduHandler
import dev.antigravity.fidokey.protocol.U2fProcessor
import dev.antigravity.fidokey.ui.AppearanceSettingsStore
import dev.antigravity.fidokey.ui.FeedbackSettingsStore
import dev.antigravity.fidokey.ui.UserPresenceCoordinator
import dev.antigravity.fidokey.ui.VerificationNotifier
import dev.antigravity.fidokey.vault.EncryptedVaultStore
import kotlinx.coroutines.CoroutineScope

class FidoApplication : Application() {
    lateinit var store: EncryptedVaultStore
        private set
    lateinit var pinHandler: ClientPinHandler
        private set
    lateinit var approvalCoordinator: UserPresenceCoordinator
        private set
    lateinit var feedbackSettings: FeedbackSettingsStore
        private set
    lateinit var appearanceSettings: AppearanceSettingsStore
        private set
    lateinit var verificationNotifier: VerificationNotifier
        private set
    lateinit var ctap2Processor: Ctap2Processor
        private set
    lateinit var u2fProcessor: U2fProcessor
        private set
    lateinit var nfcApduHandler: NfcApduHandler
        private set

    override fun onCreate() {
        super.onCreate()
        verificationNotifier = VerificationNotifier(this)
        store = EncryptedVaultStore(
            context = this,
            onAuditRecorded = { event -> verificationNotifier.notifyVerification(event) },
        )
        pinHandler = ClientPinHandler(store)
        approvalCoordinator = UserPresenceCoordinator(this)
        feedbackSettings = FeedbackSettingsStore(this)
        appearanceSettings = AppearanceSettingsStore(this)
        ctap2Processor = Ctap2Processor(store, pinHandler, approvalCoordinator)
        u2fProcessor = U2fProcessor(store, approvalCoordinator)
        nfcApduHandler = NfcApduHandler(ctap2Processor, u2fProcessor)
    }

    fun createCtapHidFramer(
        commandScope: CoroutineScope? = null,
        onLog: (String) -> Unit = {},
    ): CtapHidFramer = CtapHidFramer(
        ctap2Processor = ctap2Processor,
        u2fProcessor = u2fProcessor,
        onCancel = { approvalCoordinator.cancelActive() },
        commandScope = commandScope,
        onLog = onLog,
    )
}
