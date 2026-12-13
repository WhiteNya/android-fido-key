package dev.antigravity.fidokey.ui

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.os.Build
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.content.ContextCompat
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.antigravity.fidokey.FidoApplication
import dev.antigravity.fidokey.R
import dev.antigravity.fidokey.protocol.CredentialRecord
import dev.antigravity.fidokey.transport.nfc.FidoHceService
import dev.antigravity.fidokey.transport.usb.GadgetDiagnostics
import dev.antigravity.fidokey.transport.usb.UsbFidoService
import dev.antigravity.fidokey.transport.usb.UsbGadgetController
import dev.antigravity.fidokey.vault.BackupManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val cardEmulationOnlyActive = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as FidoApplication
        setContent {
            val appearance by app.appearanceSettings.configFlow.collectAsState()
            val cardOnly by cardEmulationOnlyActive
            val darkTheme = isSystemInDarkTheme()
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    ) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    ) { darkTheme },
                )
                onDispose {}
            }
            ProvideAppLanguage(appearance.language) {
                FidoTheme(uiStyle = appearance.uiStyle, darkTheme = darkTheme) {
                    FidoKeyApp(
                        app = app,
                        appearance = appearance,
                        cardEmulationOnlyActive = cardOnly,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val adapter = NfcAdapter.getDefaultAdapter(this) ?: return
        if (!adapter.isEnabled) return
        val component = ComponentName(this, FidoHceService::class.java)
        runCatching {
            val ce = CardEmulation.getInstance(adapter)
            ce.registerAidsForService(component, CardEmulation.CATEGORY_OTHER, listOf("A0000006472F0001"))
            ce.setPreferredService(this, component)
        }
        val enabled = runCatching {
            val readerDisable = NfcAdapter::class.java.getField("FLAG_READER_DISABLE").getInt(null)
            val listenPassiveA = runCatching {
                NfcAdapter::class.java.getField("FLAG_LISTEN_NFC_PASSIVE_A").getInt(null)
            }.getOrElse {
                NfcAdapter::class.java.getField("FLAG_LISTEN_KEEP").getInt(null)
            }
            val method = NfcAdapter::class.java.getMethod(
                "setDiscoveryTechnology",
                android.app.Activity::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            method.invoke(adapter, this, readerDisable, listenPassiveA)
            true
        }.getOrDefault(false)
        cardEmulationOnlyActive.value = enabled
    }

    override fun onPause() {
        val adapter = NfcAdapter.getDefaultAdapter(this)
        if (adapter != null) {
            runCatching {
                CardEmulation.getInstance(adapter).unsetPreferredService(this)
            }
        }
        if (adapter != null && cardEmulationOnlyActive.value) {
            runCatching {
                val method = NfcAdapter::class.java.getMethod(
                    "resetDiscoveryTechnology",
                    android.app.Activity::class.java,
                )
                method.invoke(adapter, this)
            }
            cardEmulationOnlyActive.value = false
        }
        super.onPause()
    }
}

@Composable
private fun FidoKeyApp(
    app: FidoApplication,
    appearance: AppearanceConfig,
    cardEmulationOnlyActive: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val backdrop = rememberLayerBackdrop()
    val pagerState = rememberPagerState(pageCount = { 3 })

    val usbState by UsbFidoService.stateFlow.collectAsState()
    val usbError by UsbFidoService.lastErrorFlow.collectAsState()
    val credentials by app.store.credentialsFlow.collectAsState()
    val pinState by app.store.pinStateFlow.collectAsState()
    val auditEvents by app.store.auditFlow.collectAsState()
    val nfcAutoApprove by app.approvalCoordinator.nfcAutoApproveFlow.collectAsState()
    val usbAutoApprove by app.approvalCoordinator.usbAutoApproveFlow.collectAsState()
    val notifyOnVerify by app.verificationNotifier.enabledFlow.collectAsState()
    val feedbackConfig by app.feedbackSettings.configFlow.collectAsState()

    var showAboutScreen by remember { mutableStateOf(false) }
    var diagnostics by remember { mutableStateOf<GadgetDiagnostics?>(null) }

    val aboutBackProgress = remember { Animatable(0f) }
    var aboutBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    val tabBackProgress = remember { Animatable(0f) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {}

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        diagnostics = withContext(Dispatchers.IO) {
            UsbGadgetController(context).checkRootAndHidSupport()
        }
    }

    PredictiveBackHandler(enabled = showAboutScreen) { progress ->
        try {
            progress.collect { event ->
                aboutBackEdge = event.swipeEdge
                aboutBackProgress.snapTo(event.progress)
            }
            showAboutScreen = false
            aboutBackProgress.snapTo(0f)
        } catch (_: CancellationException) {
            aboutBackProgress.animateTo(0f, tween(200, easing = FastOutSlowInEasing))
        }
    }

    PredictiveBackHandler(enabled = !showAboutScreen && pagerState.currentPage != 0) { progress ->
        try {
            progress.collect { event ->
                tabBackProgress.snapTo(event.progress)
            }
            tabBackProgress.snapTo(0f)
            pagerState.animateScrollToPage(0)
        } catch (_: CancellationException) {
            tabBackProgress.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
        }
    }

    val tabStatusLabel = stringResource(R.string.tab_status)
    val tabPasskeysLabel = stringResource(R.string.tab_passkeys, credentials.size)
    val tabSettingsLabel = stringResource(R.string.tab_settings)
    val navTabs = remember(tabStatusLabel, tabPasskeysLabel, tabSettingsLabel) {
        listOf(
            NavTabItem(tabStatusLabel, Icons.Rounded.Security),
            NavTabItem(tabPasskeysLabel, Icons.Rounded.Key),
            NavTabItem(tabSettingsLabel, Icons.Rounded.Settings),
        )
    }

    val bottomPadding = if (appearance.liquidGlassNav) 104.dp else 16.dp
    val handleToggleUsb = remember<(Boolean) -> Unit>(context) {
        { enable ->
            if (enable) UsbFidoService.start(context) else UsbFidoService.stop(context)
        }
    }
    val handleRefreshDiagnostics = remember<() -> Unit>(context, scope) {
        {
            scope.launch {
                diagnostics = withContext(Dispatchers.IO) {
                    UsbGadgetController(context).checkRootAndHidSupport()
                }
            }
        }
    }
    val handleDeleteCredential = remember<(CredentialRecord) -> Unit>(app, context, scope) {
        { record ->
            app.store.deleteCredential(record.credentialId)
            scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.msg_deleted_key, record.rpId)) }
        }
    }
    val handleSetPin = remember<(String) -> Unit>(app, context, scope) {
        { newPin ->
            runCatching {
                app.pinHandler.setLocalPin(newPin)
            }.onSuccess {
                scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.msg_pin_updated)) }
            }.onFailure {
                scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.msg_pin_invalid)) }
            }
        }
    }
    val handleClearPin = remember<() -> Unit>(app, context, scope) {
        {
            app.pinHandler.clearLocalPin()
            scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.msg_pin_cleared)) }
        }
    }
    val handleExportBackup = remember<suspend (String) -> ByteArray>(app) {
        { password ->
            BackupManager.exportBackup(app.store.exportSnapshot(), password.toCharArray())
        }
    }
    val handleImportBackup = remember<suspend (ByteArray, String) -> Int>(app) {
        { bytes, password ->
            val snapshot = BackupManager.importBackup(bytes, password.toCharArray())
            app.store.importSnapshot(snapshot)
            app.pinHandler.resetSession()
            snapshot.credentials.size
        }
    }
    val handleResetVault = remember<() -> Unit>(app, context, scope) {
        {
            app.store.resetAll()
            app.pinHandler.resetSession()
            scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.msg_vault_reset)) }
        }
    }
    val handleMessage = remember<(String) -> Unit>(scope) {
        { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
        }
    }
    val handleToggleNfcAuto = remember<(Boolean) -> Unit>(app) { { app.approvalCoordinator.setNfcAutoApprove(it) } }
    val handleToggleUsbAuto = remember<(Boolean) -> Unit>(app) { { app.approvalCoordinator.setUsbAutoApprove(it) } }
    val handleToggleNotify = remember<(Boolean) -> Unit>(app) { { app.verificationNotifier.setEnabled(it) } }
    val handleUpdateFeedback = remember<((FeedbackConfig) -> FeedbackConfig) -> Unit>(app) { { app.feedbackSettings.update(it) } }
    val handleTestFeedback = remember<(FeedbackConfig) -> Unit>(context) { { FeedbackPlayer.play(context, it) } }
    val handleUpdateAppearance = remember<((AppearanceConfig) -> AppearanceConfig) -> Unit>(app) { { app.appearanceSettings.update(it) } }
    val handleOpenAbout = remember<() -> Unit> { { showAboutScreen = true } }

    val mainContent: @Composable (Modifier) -> Unit = { pagerModifier ->
        HorizontalPager(
            state = pagerState,
            modifier = pagerModifier.graphicsLayer {
                val tp = tabBackProgress.value
                if (tp > 0f) {
                    val s = lerp(1f, 0.94f, tp)
                    scaleX = s
                    scaleY = s
                    shape = RoundedCornerShape((tp * 22f).dp)
                    clip = true
                }
            },
            beyondViewportPageCount = 1,
        ) { page ->
            when (page) {
                0 -> StatusScreen(
                    bottomSpace = bottomPadding,
                    usbState = usbState,
                    usbError = usbError,
                    cardEmulationOnlyActive = cardEmulationOnlyActive,
                    diagnostics = diagnostics,
                    auditEvents = auditEvents,
                    onToggleUsb = handleToggleUsb,
                    onRefreshDiagnostics = handleRefreshDiagnostics,
                )

                1 -> PasskeysScreen(
                    bottomSpace = bottomPadding,
                    credentials = credentials,
                    onDelete = handleDeleteCredential,
                )

                else -> SettingsScreen(
                    bottomSpace = bottomPadding,
                    pinState = pinState,
                    nfcAutoApprove = nfcAutoApprove,
                    usbAutoApprove = usbAutoApprove,
                    notifyOnVerify = notifyOnVerify,
                    feedbackConfig = feedbackConfig,
                    appearance = appearance,
                    onToggleNfcAutoApprove = handleToggleNfcAuto,
                    onToggleUsbAutoApprove = handleToggleUsbAuto,
                    onToggleNotifyOnVerify = handleToggleNotify,
                    onUpdateFeedback = handleUpdateFeedback,
                    onTestFeedback = handleTestFeedback,
                    onUpdateAppearance = handleUpdateAppearance,
                    onOpenAbout = handleOpenAbout,
                    onSetPin = handleSetPin,
                    onClearPin = handleClearPin,
                    onExportBackup = handleExportBackup,
                    onImportBackup = handleImportBackup,
                    onResetVault = handleResetVault,
                    onMessage = handleMessage,
                )
            }
        }
    }

    GlassOverlayHost {
        CompositionLocalProvider(LocalPageBackdrop provides backdrop) {
            Box(modifier = Modifier.fillMaxSize()) {
                val bgScale = if (showAboutScreen) lerp(0.95f, 1f, aboutBackProgress.value) else 1f
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = bgScale
                            scaleY = bgScale
                        },
                ) {
                    if (appearance.liquidGlassNav) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            mainContent(
                                Modifier
                                    .fillMaxSize()
                                    .layerBackdrop(backdrop),
                            )
                            FidoBottomNavigation(
                                tabs = navTabs,
                                selectedIndex = pagerState.currentPage,
                                onSelect = { target ->
                                    scope.launch {
                                        pagerState.animateScrollToPage(
                                            target,
                                            animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f),
                                        )
                                    }
                                },
                                liquidGlass = true,
                                uiStyle = appearance.uiStyle,
                                backdrop = backdrop,
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            mainContent(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .layerBackdrop(backdrop),
                            )
                            FidoBottomNavigation(
                                tabs = navTabs,
                                selectedIndex = pagerState.currentPage,
                                onSelect = { target ->
                                    scope.launch {
                                        pagerState.animateScrollToPage(
                                            target,
                                            animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f),
                                        )
                                    }
                                },
                                liquidGlass = false,
                                uiStyle = appearance.uiStyle,
                                backdrop = backdrop,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = if (appearance.liquidGlassNav) 92.dp else 80.dp),
                    )
                }

                if (showAboutScreen) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.35f * (1f - aboutBackProgress.value))),
                    )
                }

                AnimatedVisibility(
                    visible = showAboutScreen,
                    enter = slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
                    exit = slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(180)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = aboutBackProgress.value
                                if (p > 0f) {
                                    val s = lerp(1f, 0.88f, p)
                                    scaleX = s
                                    scaleY = s
                                    val dir = if (aboutBackEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                                    translationX = dir * p * 56.dp.toPx()
                                    shape = RoundedCornerShape((p * 28f).dp)
                                    clip = true
                                }
                            },
                    ) {
                        AboutScreen(onBack = { showAboutScreen = false })
                    }
                }
            }
        }
    }
}
