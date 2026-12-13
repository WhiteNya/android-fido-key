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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.content.ContextCompat
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.antigravity.fidokey.FidoApplication
import dev.antigravity.fidokey.protocol.AuditEvent
import dev.antigravity.fidokey.protocol.CredentialRecord
import dev.antigravity.fidokey.protocol.PinState
import dev.antigravity.fidokey.transport.nfc.FidoHceService
import dev.antigravity.fidokey.transport.usb.GadgetDiagnostics
import dev.antigravity.fidokey.transport.usb.UsbFidoService
import dev.antigravity.fidokey.transport.usb.UsbGadgetController
import dev.antigravity.fidokey.transport.usb.UsbServiceState
import dev.antigravity.fidokey.vault.BackupManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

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
            FidoTheme(uiStyle = appearance.uiStyle, darkTheme = darkTheme) {
                FidoKeyApp(
                    app = app,
                    appearance = appearance,
                    cardEmulationOnlyActive = cardOnly,
                )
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

@OptIn(ExperimentalMaterial3Api::class)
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

    val navTabs = listOf(
        NavTabItem("狀態", Icons.Rounded.Security),
        NavTabItem("金鑰 (${credentials.size})", Icons.Rounded.Key),
        NavTabItem("設定", Icons.Rounded.Settings),
    )

    val bottomPadding = if (appearance.liquidGlassNav) 104.dp else 16.dp
    val handleToggleUsb: (Boolean) -> Unit = { enable ->
        if (enable) UsbFidoService.start(context) else UsbFidoService.stop(context)
    }
    val handleRefreshDiagnostics: () -> Unit = {
        scope.launch {
            diagnostics = withContext(Dispatchers.IO) {
                UsbGadgetController(context).checkRootAndHidSupport()
            }
        }
    }
    val handleDeleteCredential: (CredentialRecord) -> Unit = { record ->
        app.store.deleteCredential(record.credentialId)
        scope.launch { snackbarHostState.showSnackbar("已刪除 ${record.rpId} 的金鑰") }
    }
    val handleSetPin: (String) -> Unit = { newPin ->
        runCatching {
            app.pinHandler.setLocalPin(newPin)
        }.onSuccess {
            scope.launch { snackbarHostState.showSnackbar("已更新 FIDO2 PIN 碼") }
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("PIN 必須為 4～63 個字元") }
        }
    }
    val handleClearPin: () -> Unit = {
        app.pinHandler.clearLocalPin()
        scope.launch { snackbarHostState.showSnackbar("已清除 FIDO2 PIN 碼") }
    }
    val handleExportBackup: suspend (String) -> ByteArray = { password ->
        BackupManager.exportBackup(app.store.exportSnapshot(), password.toCharArray())
    }
    val handleImportBackup: suspend (ByteArray, String) -> Int = { bytes, password ->
        val snapshot = BackupManager.importBackup(bytes, password.toCharArray())
        app.store.importSnapshot(snapshot)
        app.pinHandler.resetSession()
        snapshot.credentials.size
    }
    val handleResetVault: () -> Unit = {
        app.store.resetAll()
        app.pinHandler.resetSession()
        scope.launch { snackbarHostState.showSnackbar("已重設所有 Passkeys 與 PIN") }
    }
    val handleMessage: (String) -> Unit = { msg ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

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
            if (appearance.uiStyle == UiStyle.MIUIX) {
                when (page) {
                    0 -> MiuixStatusTab(
                        bottomSpace = bottomPadding,
                        usbState = usbState,
                        usbError = usbError,
                        cardEmulationOnlyActive = cardEmulationOnlyActive,
                        diagnostics = diagnostics,
                        auditEvents = auditEvents,
                        onToggleUsb = handleToggleUsb,
                        onRefreshDiagnostics = handleRefreshDiagnostics,
                    )

                    1 -> MiuixPasskeysTab(
                        bottomSpace = bottomPadding,
                        credentials = credentials,
                        onDelete = handleDeleteCredential,
                    )

                    else -> MiuixSettingsTab(
                        bottomSpace = bottomPadding,
                        pinState = pinState,
                        nfcAutoApprove = nfcAutoApprove,
                        usbAutoApprove = usbAutoApprove,
                        notifyOnVerify = notifyOnVerify,
                        feedbackConfig = feedbackConfig,
                        appearance = appearance,
                        onToggleNfcAutoApprove = { app.approvalCoordinator.setNfcAutoApprove(it) },
                        onToggleUsbAutoApprove = { app.approvalCoordinator.setUsbAutoApprove(it) },
                        onToggleNotifyOnVerify = { app.verificationNotifier.setEnabled(it) },
                        onUpdateFeedback = { app.feedbackSettings.update(it) },
                        onTestFeedback = { FeedbackPlayer.play(context, it) },
                        onUpdateAppearance = { app.appearanceSettings.update(it) },
                        onOpenAbout = { showAboutScreen = true },
                        onSetPin = handleSetPin,
                        onClearPin = handleClearPin,
                        onExportBackup = handleExportBackup,
                        onImportBackup = handleImportBackup,
                        onResetVault = handleResetVault,
                        onMessage = handleMessage,
                    )
                }
            } else {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    topBar = {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                            ),
                            title = { Text("FIDO2 實體安全金鑰") },
                        )
                    },
                ) { padding ->
                    when (page) {
                        0 -> StatusTab(
                            modifier = Modifier.padding(padding),
                            bottomSpace = bottomPadding,
                            usbState = usbState,
                            usbError = usbError,
                            cardEmulationOnlyActive = cardEmulationOnlyActive,
                            diagnostics = diagnostics,
                            auditEvents = auditEvents,
                            onToggleUsb = handleToggleUsb,
                            onRefreshDiagnostics = handleRefreshDiagnostics,
                        )

                        1 -> PasskeysTab(
                            modifier = Modifier.padding(padding),
                            bottomSpace = bottomPadding,
                            credentials = credentials,
                            onDelete = handleDeleteCredential,
                        )

                        else -> SettingsTab(
                            modifier = Modifier.padding(padding),
                            bottomSpace = bottomPadding,
                            pinState = pinState,
                            nfcAutoApprove = nfcAutoApprove,
                            usbAutoApprove = usbAutoApprove,
                            notifyOnVerify = notifyOnVerify,
                            feedbackConfig = feedbackConfig,
                            appearance = appearance,
                            onToggleNfcAutoApprove = { app.approvalCoordinator.setNfcAutoApprove(it) },
                            onToggleUsbAutoApprove = { app.approvalCoordinator.setUsbAutoApprove(it) },
                            onToggleNotifyOnVerify = { app.verificationNotifier.setEnabled(it) },
                            onUpdateFeedback = { app.feedbackSettings.update(it) },
                            onTestFeedback = { FeedbackPlayer.play(context, it) },
                            onUpdateAppearance = { app.appearanceSettings.update(it) },
                            onOpenAbout = { showAboutScreen = true },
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

@Composable
private fun StatusTab(
    modifier: Modifier,
    bottomSpace: androidx.compose.ui.unit.Dp,
    usbState: UsbServiceState,
    usbError: String?,
    cardEmulationOnlyActive: Boolean,
    diagnostics: GadgetDiagnostics?,
    auditEvents: List<AuditEvent>,
    onToggleUsb: (Boolean) -> Unit,
    onRefreshDiagnostics: () -> Unit,
) {
    val context = LocalContext.current
    val nfcAdapter = remember { NfcAdapter.getDefaultAdapter(context) }
    val nfcEnabled = nfcAdapter?.isEnabled == true
    val hceRegistered = remember(nfcAdapter) {
        if (nfcAdapter == null) false
        else runCatching {
            val ce = CardEmulation.getInstance(nfcAdapter)
            ce.isDefaultServiceForAid(
                ComponentName(context, FidoHceService::class.java),
                "A0000006472F0001",
            )
        }.getOrDefault(true)
    }

    val isUsbActive = usbState is UsbServiceState.Running || usbState is UsbServiceState.Starting

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomSpace),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            FidoCard(
                modifier = Modifier.fillMaxWidth(),
                highlighted = usbState is UsbServiceState.Running,
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Usb, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("USB-C FIDO2 金鑰模式", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    when (usbState) {
                                        is UsbServiceState.Stopped -> "未啟用（不影響傳檔與充電）"
                                        is UsbServiceState.Starting -> "正在掛載 hid.fido 裝置…"
                                        is UsbServiceState.Running -> if (usbState.usbConnected) {
                                            "運作中：${usbState.deviceNode}（已保留 ADB）"
                                        } else {
                                            "待命中（拔線自動釋放 /dev/hidg0，插上電腦自動重連）"
                                        }
                                        is UsbServiceState.Error -> "錯誤：${usbState.message}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        Switch(
                            checked = isUsbActive,
                            onCheckedChange = onToggleUsb,
                        )
                    }
                    if (!usbError.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = usbError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        item {
            FidoCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Nfc, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("NFC HCE 無線感應", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            when {
                                nfcAdapter == null -> "裝置無 NFC 硬體"
                                !nfcEnabled -> "手機 NFC 尚未開啟，請於系統設定啟用"
                                cardEmulationOnlyActive -> "純卡片模擬模式已啟用（已停用讀卡輪詢，避免觸發 iPhone Apple Pay）"
                                hceRegistered -> "已待命（AID: A0000006472F0001），點亮螢幕即可靠卡感應（鎖屏可用）"
                                else -> "HCE 服務已註冊（AID: A0000006472F0001）"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (nfcEnabled) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "使用 iPhone 感應時，請停留在此畫面，並等 iPhone 出現「請靠近安全金鑰」掃描視窗後再貼上。",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        item {
            FidoCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("核心與 Root 環境診斷", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        IconButton(onClick = onRefreshDiagnostics) {
                            Icon(Icons.Default.Refresh, contentDescription = "重新檢測")
                        }
                    }
                    val d = diagnostics
                    if (d == null) {
                        Text("檢測中…", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("KernelSU Root：${if (d.hasRoot) "正常" else "未取得 (${d.detail})"}", style = MaterialTheme.typography.bodySmall)
                        Text("USB ConfigFS：${if (d.hasConfigFsGadget) "支援" else "不支援"}（UDC: ${d.udcName.ifBlank { "-" }}）", style = MaterialTheme.typography.bodySmall)
                        Text("FIDO HID 驅動：${if (d.hasHidFunctionSupport) "核心已內建" else "未偵測"}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            Text("最近操作紀錄", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }

        if (auditEvents.isEmpty()) {
            item {
                Text("尚無驗證紀錄", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(auditEvents.take(20)) { ev ->
                val fmt = remember { SimpleDateFormat("MM/dd HH:mm:ss", Locale.getDefault()) }
                FidoCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${ev.action} · ${ev.rpId}", fontWeight = FontWeight.Medium)
                            if (ev.detail.isNotBlank()) {
                                Text(ev.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(ev.transport.name, style = MaterialTheme.typography.labelSmall)
                            Text(fmt.format(Date(ev.timestampEpochMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PasskeysTab(
    modifier: Modifier,
    bottomSpace: androidx.compose.ui.unit.Dp,
    credentials: List<CredentialRecord>,
    onDelete: (CredentialRecord) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<CredentialRecord?>(null) }
    val fmt = remember { SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()) }

    val filtered = remember(credentials, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) credentials
        else credentials.filter {
            it.rpId.lowercase().contains(q) ||
                (it.userName?.lowercase()?.contains(q) == true) ||
                (it.userDisplayName?.lowercase()?.contains(q) == true)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("搜尋網站網域或帳號…") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
        )
        Spacer(Modifier.height(12.dp))

        if (filtered.isEmpty()) {
            Text(
                text = if (credentials.isEmpty()) "尚未儲存任何 Passkey，請在支援網站註冊金鑰。" else "找不到符合的金鑰",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = bottomSpace),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.credentialId.contentHashCode() }) { cred ->
                    FidoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cred.rpId, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                val account = cred.userName ?: cred.userDisplayName ?: "無使用者名稱"
                                Text("帳號：$account", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${if (cred.discoverable) "Passkey (Resident)" else "Non-resident / U2F"} · 簽章 ${cred.signCount} 次",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "建立：${fmt.format(Date(cred.createdAtEpochMs))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { pendingDelete = cred }) {
                                Icon(Icons.Default.Delete, contentDescription = "刪除", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("刪除 Passkey？") },
            text = { Text("確定要刪除 ${target.rpId} (${target.userName ?: ""}) 嗎？刪除後將無法用此手機登入該帳號。") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(target)
                    pendingDelete = null
                }) {
                    Text("刪除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsTab(
    modifier: Modifier,
    bottomSpace: androidx.compose.ui.unit.Dp,
    pinState: PinState,
    nfcAutoApprove: Boolean,
    usbAutoApprove: Boolean,
    notifyOnVerify: Boolean,
    feedbackConfig: FeedbackConfig,
    appearance: AppearanceConfig,
    onToggleNfcAutoApprove: (Boolean) -> Unit,
    onToggleUsbAutoApprove: (Boolean) -> Unit,
    onToggleNotifyOnVerify: (Boolean) -> Unit,
    onUpdateFeedback: ((FeedbackConfig) -> FeedbackConfig) -> Unit,
    onTestFeedback: (FeedbackConfig) -> Unit,
    onUpdateAppearance: ((AppearanceConfig) -> AppearanceConfig) -> Unit,
    onOpenAbout: () -> Unit,
    onSetPin: (String) -> Unit,
    onClearPin: () -> Unit,
    onExportBackup: suspend (String) -> ByteArray,
    onImportBackup: suspend (ByteArray, String) -> Int,
    onResetVault: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showPinDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    var pendingExportPassword by remember { mutableStateOf("") }
    var pendingImportBytes by remember { mutableStateOf<ByteArray?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val pw = pendingExportPassword
        pendingExportPassword = ""
        if (uri == null || pw.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val data = withContext(Dispatchers.Default) { onExportBackup(pw) }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(data) }
                        ?: error("無法寫入檔案")
                }
            }.onSuccess {
                onMessage("已成功匯出加密備份")
            }.onFailure {
                onMessage("匯出失敗：${it.message}")
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            if (bytes == null) {
                onMessage("無法讀取備份檔")
            } else {
                pendingImportBytes = bytes
                showImportDialog = true
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomSpace),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Verification Mode Card (NFC + USB-C auto-approve)
        item {
            FidoCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("驗證確認方式", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("NFC 靠卡即確認（推薦）", fontWeight = FontWeight.Medium)
                            Text(
                                "點亮螢幕時靠卡直接通過並響鈴震動提示（鎖屏可用），避免 iPhone NFC 感應逾時。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = nfcAutoApprove,
                            onCheckedChange = onToggleNfcAutoApprove,
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("USB-C 免生物辨識確認", fontWeight = FontWeight.Medium)
                            Text(
                                "開啟後即使手機鎖屏或黑屏，插上電腦就能直接通過驗證（建議搭配設定 FIDO2 PIN 碼）。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = usbAutoApprove,
                            onCheckedChange = onToggleUsbAutoApprove,
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("驗證完成後發送通知", fontWeight = FontWeight.Medium)
                            Text(
                                "每次透過 USB-C 或 NFC 完成註冊／登入驗證後，推送一則 App 通知紀錄。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = notifyOnVerify,
                            onCheckedChange = onToggleNotifyOnVerify,
                        )
                    }
                }
            }
        }

        // 2. Dedicated Sound & Haptics Feedback Card
        item {
            FidoCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("音效與震動回饋", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    Text("提示音預設", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SoundPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = feedbackConfig.soundPreset == preset,
                                onClick = {
                                    onUpdateFeedback { it.copy(soundPreset = preset) }
                                },
                                label = { Text(preset.label) },
                            )
                        }
                    }
                    Text(
                        feedbackConfig.soundPreset.desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("提示音量（媒體音軌）", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "${(feedbackConfig.soundVolume * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Slider(
                        value = feedbackConfig.soundVolume,
                        onValueChange = { v -> onUpdateFeedback { it.copy(soundVolume = v) } },
                        enabled = feedbackConfig.soundPreset != SoundPreset.SILENT,
                    )

                    Text("線性馬達震動強度", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HapticStrength.entries.forEach { level ->
                            FilterChip(
                                selected = feedbackConfig.hapticStrength == level,
                                onClick = {
                                    onUpdateFeedback { it.copy(hapticStrength = level) }
                                },
                                label = { Text(level.label) },
                            )
                        }
                    }

                    Button(
                        onClick = { onTestFeedback(feedbackConfig) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("立即測試音效與震動")
                    }
                }
            }
        }

        // 3. Appearance & UI Theme Card (Miuix / Material 3 + Liquid Glass Nav)
        item {
            FidoCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("外觀與介面風格", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UiStyle.entries.forEach { styleItem ->
                            FilterChip(
                                selected = appearance.uiStyle == styleItem,
                                onClick = { onUpdateAppearance { it.copy(uiStyle = styleItem) } },
                                label = { Text(styleItem.label) },
                            )
                        }
                    }
                    Text(
                        appearance.uiStyle.desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("液態玻璃懸浮導覽列", fontWeight = FontWeight.Medium)
                            Text(
                                "使用即時 GPU 背景模糊與玻璃高光膠囊顯示底部導覽列。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = appearance.liquidGlassNav,
                            onCheckedChange = { enabled ->
                                onUpdateAppearance { it.copy(liquidGlassNav = enabled) }
                            },
                        )
                    }
                }
            }
        }

        // 4. FIDO2 PIN
        item {
            FidoCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("FIDO2 PIN 碼", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        if (pinState.isPinSet) "已設定 PIN（剩餘錯誤次數：${pinState.pinRetries}）" else "尚未設定 PIN（部分網站或鎖屏免指紋時強烈建議設定 PIN）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { showPinDialog = true }) {
                            Text(if (pinState.isPinSet) "更改 PIN" else "設定 PIN")
                        }
                        if (pinState.isPinSet) {
                            OutlinedButton(onClick = onClearPin) {
                                Text("移除 PIN")
                            }
                        }
                    }
                }
            }
        }

        // 5. Encrypted Backup & Restore
        item {
            FidoCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("加密備份與換機還原", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "使用 PBKDF2-HMAC-SHA256 + AES-256-GCM 匯出完整 Passkey 與 PIN 備份檔，可在其他手機還原。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { showExportDialog = true }) {
                            Text("匯出加密備份")
                        }
                        OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }) {
                            Text("匯入備份檔")
                        }
                    }
                }
            }
        }

        // 6. About Page Entry
        item {
            FidoCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenAbout,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Info, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("關於本應用", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "開發署名（Nya White & AI）、GitHub 與 Telegram",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 7. Danger Zone
        item {
            FidoCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("危險操作", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = { showResetDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text("清除所有金鑰並重設")
                    }
                }
            }
        }
    }

    if (showPinDialog) {
        var pinInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("設定 FIDO2 PIN") },
            text = {
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it },
                    label = { Text("4～63 字元 PIN 碼") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSetPin(pinInput)
                    showPinDialog = false
                }) { Text("確定") }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) { Text("取消") }
            },
        )
    }

    if (showExportDialog) {
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("設定備份檔加密密碼") },
            text = {
                OutlinedTextField(
                    value = pw,
                    onValueChange = { pw = it },
                    label = { Text("加密密碼（請妥善保存）") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = pw.isNotEmpty(),
                    onClick = {
                        pendingExportPassword = pw
                        showExportDialog = false
                        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                        exportLauncher.launch("fidokey-backup-$stamp.json")
                    },
                ) { Text("選擇儲存位置") }
            },
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }) { Text("取消") }
            },
        )
    }

    if (showImportDialog) {
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                showImportDialog = false
                pendingImportBytes = null
            },
            title = { Text("輸入備份檔解密密碼") },
            text = {
                Column {
                    Text("注意：匯入將會覆蓋目前的本機金鑰庫。", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pw,
                        onValueChange = { pw = it },
                        label = { Text("解密密碼") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = pw.isNotEmpty(),
                    onClick = {
                        val bytes = pendingImportBytes ?: return@TextButton
                        showImportDialog = false
                        pendingImportBytes = null
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.Default) { onImportBackup(bytes, pw) }
                            }.onSuccess { count ->
                                onMessage("已還原 $count 組 Passkey")
                            }.onFailure {
                                onMessage("匯入失敗：${it.message}")
                            }
                        }
                    },
                ) { Text("還原") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showImportDialog = false
                    pendingImportBytes = null
                }) { Text("取消") }
            },
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("確定重設金鑰庫？") },
            text = { Text("所有已儲存的 Passkey 與 PIN 都會被永久清除，若沒有備份檔將無法復原。") },
            confirmButton = {
                TextButton(onClick = {
                    onResetVault()
                    showResetDialog = false
                }) {
                    Text("確定清除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("取消") }
            },
        )
    }
}
