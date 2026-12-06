package dev.antigravity.fidokey.ui

import android.content.ComponentName
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fidokey.protocol.AuditEvent
import dev.antigravity.fidokey.protocol.CredentialRecord
import dev.antigravity.fidokey.protocol.PinState
import dev.antigravity.fidokey.transport.nfc.FidoHceService
import dev.antigravity.fidokey.transport.usb.GadgetDiagnostics
import dev.antigravity.fidokey.transport.usb.UsbServiceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MiuixStatusTab(
    bottomSpace: Dp,
    usbState: UsbServiceState,
    usbError: String?,
    cardEmulationOnlyActive: Boolean,
    diagnostics: GadgetDiagnostics?,
    auditEvents: List<AuditEvent>,
    onToggleUsb: (Boolean) -> Unit,
    onRefreshDiagnostics: () -> Unit,
) {
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
    val colors = MiuixTheme.colorScheme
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
    val isUsbRunning = usbState is UsbServiceState.Running

    Scaffold(
        topBar = {
            TopAppBar(
                title = "FIDO2 金鑰",
                scrollBehavior = scrollBehavior,
            )
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + bottomSpace,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null,
        ) {
            // Hero USB-C Status Card (KernelSU-style prominent state card)
            item {
                val heroColors = when (usbState) {
                    is UsbServiceState.Running -> CardDefaults.defaultColors(
                        color = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    )
                    is UsbServiceState.Error -> CardDefaults.defaultColors(
                        color = colors.errorContainer,
                        contentColor = colors.onErrorContainer,
                    )
                    else -> CardDefaults.defaultColors()
                }
                val iconTint = when (usbState) {
                    is UsbServiceState.Running -> colors.primary
                    is UsbServiceState.Error -> colors.error
                    else -> colors.onSurfaceVariantSummary
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(16.dp),
                    colors = heroColors,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = when (usbState) {
                                        is UsbServiceState.Error -> Icons.Rounded.ErrorOutline
                                        is UsbServiceState.Running -> Icons.Rounded.VerifiedUser
                                        else -> Icons.Rounded.Usb
                                    },
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(28.dp),
                                )
                                Spacer(Modifier.width(14.dp))
                                Column {
                                    Text(
                                        text = when (usbState) {
                                            is UsbServiceState.Running -> if (usbState.usbConnected) "USB-C 金鑰運作中" else "USB-C 金鑰待插線"
                                            is UsbServiceState.Starting -> "正在掛載 USB HID…"
                                            is UsbServiceState.Error -> "USB-C 啟動異常"
                                            is UsbServiceState.Stopped -> "USB-C 金鑰待命"
                                        },
                                        style = MiuixTheme.textStyles.headline1,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isUsbRunning) colors.onPrimaryContainer else colors.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = when (usbState) {
                                            is UsbServiceState.Running -> if (usbState.usbConnected) {
                                                "${usbState.deviceNode} · 已保留 ADB 調試"
                                            } else {
                                                "待命中（拔線自動釋放 /dev/hidg0，插上電腦自動重連）"
                                            }
                                            is UsbServiceState.Starting -> "正在配置 KernelSU ConfigFS hid.fido…"
                                            is UsbServiceState.Error -> usbState.message
                                            is UsbServiceState.Stopped -> "點擊右側開關以啟用實體金鑰（平時不影響充電與傳檔）"
                                        },
                                        style = MiuixTheme.textStyles.body2,
                                        color = if (isUsbRunning) {
                                            colors.onPrimaryContainer.copy(alpha = 0.85f)
                                        } else {
                                            colors.onSurfaceVariantSummary
                                        },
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
                                style = MiuixTheme.textStyles.body2,
                                color = colors.error,
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "傳輸介面與核心環境")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    val nfcSummary = when {
                        nfcAdapter == null -> "此裝置無 NFC 硬體"
                        !nfcEnabled -> "手機 NFC 尚未開啟，請於系統設定啟用"
                        cardEmulationOnlyActive -> "純卡片模擬模式已啟用（鎖屏可用，已避免觸發 Apple Pay）"
                        hceRegistered -> "已待命（AID: A0000006472F0001 · 鎖屏點亮可用）"
                        else -> "HCE 服務已註冊（AID: A0000006472F0001）"
                    }
                    BasicComponent(
                        title = "NFC HCE 無線感應",
                        summary = nfcSummary,
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.Nfc,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    val d = diagnostics
                    val diagSummary = if (d == null) {
                        "正在檢測 Root 與 ConfigFS HID 環境…"
                    } else {
                        "KernelSU：${if (d.hasRoot) "正常" else "未取得"} · " +
                            "ConfigFS：${if (d.hasConfigFsGadget) d.udcName.ifBlank { "支援" } else "不支援"} · " +
                            "HID：${if (d.hasHidFunctionSupport) "核心內建" else "未偵測"}"
                    }
                    BasicComponent(
                        title = "核心與 Root 環境診斷",
                        summary = diagSummary,
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.DeveloperBoard,
                                contentDescription = null,
                                tint = colors.onSurfaceVariantActions,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        rightActions = {
                            IconButton(onClick = onRefreshDiagnostics) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "重新檢測",
                                    tint = colors.onSurfaceVariantActions,
                                )
                            }
                        },
                        onClick = onRefreshDiagnostics,
                    )
                }
            }

            item {
                SmallTitle(text = "最近操作紀錄")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    if (auditEvents.isEmpty()) {
                        BasicComponent(
                            title = "尚無驗證紀錄",
                            summary = "透過 USB-C 或 NFC 註冊／登入 Passkey 後，紀錄會顯示在這裡。",
                            leftAction = {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariantActions,
                                    modifier = Modifier.padding(end = 16.dp),
                                )
                            },
                        )
                    } else {
                        val fmt = remember { SimpleDateFormat("MM/dd HH:mm:ss", Locale.getDefault()) }
                        val recent = auditEvents.take(15)
                        recent.forEachIndexed { index, ev ->
                            BasicComponent(
                                title = "${ev.action} · ${ev.rpId}",
                                summary = ev.detail.ifBlank { null },
                                rightActions = {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = ev.transport.name,
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = colors.primary,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            text = fmt.format(Date(ev.timestampEpochMs)),
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = colors.onSurfaceVariantSummary,
                                        )
                                    }
                                },
                            )
                            if (index < recent.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MiuixPasskeysTab(
    bottomSpace: Dp,
    credentials: List<CredentialRecord>,
    onDelete: (CredentialRecord) -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val colors = MiuixTheme.colorScheme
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = "Passkeys",
                scrollBehavior = scrollBehavior,
            )
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + bottomSpace,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null,
        ) {
            item {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "搜尋網站網域或帳號…",
                    useLabelAsPlaceholder = true,
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp),
                            tint = colors.onSurfaceVariantActions,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                SmallTitle(text = "已儲存金鑰 (${filtered.size})")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    if (filtered.isEmpty()) {
                        BasicComponent(
                            title = if (credentials.isEmpty()) "尚未儲存任何 Passkey" else "找不到符合的金鑰",
                            summary = if (credentials.isEmpty()) "在支援網站註冊硬體安全金鑰後會顯示於此" else "請嘗試其他網域或使用者名稱",
                            leftAction = {
                                Icon(
                                    imageVector = Icons.Rounded.Key,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariantActions,
                                    modifier = Modifier.padding(end = 16.dp),
                                )
                            },
                        )
                    } else {
                        filtered.forEachIndexed { index, cred ->
                            val account = cred.userName ?: cred.userDisplayName ?: "無使用者名稱"
                            val typeTag = if (cred.discoverable) "Passkey (Resident)" else "Non-resident / U2F"
                            BasicComponent(
                                title = cred.rpId,
                                summary = "$account\n$typeTag · 簽章 ${cred.signCount} 次 · ${fmt.format(Date(cred.createdAtEpochMs))}",
                                rightActions = {
                                    IconButton(onClick = { pendingDelete = cred }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "刪除",
                                            tint = colors.error,
                                        )
                                    }
                                },
                            )
                            if (index < filtered.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
            title = { androidx.compose.material3.Text("刪除 Passkey？") },
            text = { androidx.compose.material3.Text("確定要刪除 ${target.rpId} (${target.userName ?: ""}) 嗎？刪除後將無法用此手機登入該帳號。") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    onDelete(target)
                    pendingDelete = null
                }) {
                    androidx.compose.material3.Text("刪除", color = colors.error)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingDelete = null }) {
                    androidx.compose.material3.Text("取消")
                }
            },
        )
    }
}

@Composable
fun MiuixSettingsTab(
    bottomSpace: Dp,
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
    val scrollBehavior = MiuixScrollBehavior()
    val colors = MiuixTheme.colorScheme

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

    // NOTE: Do NOT override popupHost here — SuperDropdown relies on Scaffold's default MiuixPopupHost!
    Scaffold(
        topBar = {
            TopAppBar(
                title = "設定",
                scrollBehavior = scrollBehavior,
            )
        },
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + bottomSpace,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null,
        ) {
            // 1. Verification Mode
            item {
                SmallTitle(text = "驗證與確認方式")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    SuperSwitch(
                        checked = nfcAutoApprove,
                        onCheckedChange = onToggleNfcAutoApprove,
                        title = "NFC 靠卡即確認（推薦）",
                        summary = "點亮螢幕或鎖屏狀態靠卡直接通過並提示，避免 iPhone NFC 逾時。",
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SuperSwitch(
                        checked = usbAutoApprove,
                        onCheckedChange = onToggleUsbAutoApprove,
                        title = "USB-C 免生物辨識確認",
                        summary = "開啟後即使手機鎖屏或黑屏，插上電腦也能直接通過驗證（建議搭配 FIDO2 PIN）。",
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SuperSwitch(
                        checked = notifyOnVerify,
                        onCheckedChange = onToggleNotifyOnVerify,
                        title = "驗證完成後發送通知",
                        summary = "每次透過 USB-C 或 NFC 完成註冊／登入驗證後，推送一則 App 通知紀錄。",
                    )
                }
            }

            // 2. Sound & Haptics Card
            item {
                SmallTitle(text = "音效與震動回饋")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    val soundItems = remember { SoundPreset.entries.map { it.label } }
                    val selectedSoundIdx = SoundPreset.entries.indexOf(feedbackConfig.soundPreset).coerceAtLeast(0)
                    SuperDropdown(
                        items = soundItems,
                        selectedIndex = selectedSoundIdx,
                        title = "提示音預設",
                        summary = feedbackConfig.soundPreset.desc,
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onSelectedIndexChange = { idx ->
                            val preset = SoundPreset.entries[idx]
                            onUpdateFeedback { it.copy(soundPreset = preset) }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "提示音量（媒體音軌）",
                                style = MiuixTheme.textStyles.headline1,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "${(feedbackConfig.soundVolume * 100).roundToInt()}%",
                                style = MiuixTheme.textStyles.body2,
                                color = colors.onSurfaceVariantSummary,
                            )
                        }
                        Slider(
                            value = feedbackConfig.soundVolume,
                            onValueChange = { v -> onUpdateFeedback { it.copy(soundVolume = v) } },
                            enabled = feedbackConfig.soundPreset != SoundPreset.SILENT,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    val hapticItems = remember { HapticStrength.entries.map { it.label } }
                    val selectedHapticIdx = HapticStrength.entries.indexOf(feedbackConfig.hapticStrength).coerceAtLeast(0)
                    SuperDropdown(
                        items = hapticItems,
                        selectedIndex = selectedHapticIdx,
                        title = "線性馬達震動強度",
                        summary = "測試確認時的觸覺回饋強度",
                        onSelectedIndexChange = { idx ->
                            val level = HapticStrength.entries[idx]
                            onUpdateFeedback { it.copy(hapticStrength = level) }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        TextButton(
                            text = "立即測試音效與震動",
                            onClick = { onTestFeedback(feedbackConfig) },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // 3. Appearance Card
            item {
                SmallTitle(text = "外觀與介面風格")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    val styleItems = remember { UiStyle.entries.map { it.label } }
                    val selectedStyleIdx = UiStyle.entries.indexOf(appearance.uiStyle).coerceAtLeast(0)
                    SuperDropdown(
                        items = styleItems,
                        selectedIndex = selectedStyleIdx,
                        title = "介面風格",
                        summary = appearance.uiStyle.desc,
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onSelectedIndexChange = { idx ->
                            onUpdateAppearance { it.copy(uiStyle = UiStyle.entries[idx]) }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SuperSwitch(
                        checked = appearance.liquidGlassNav,
                        onCheckedChange = { enabled ->
                            onUpdateAppearance { it.copy(liquidGlassNav = enabled) }
                        },
                        title = "液態玻璃懸浮導覽列",
                        summary = "採用 AGSL 即時透鏡折射、色彩飽和度增強與彈性拖曳水滴膠囊",
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                    )
                }
            }

            // 4. Security PIN & Backup
            item {
                SmallTitle(text = "FIDO2 PIN 與備份")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    SuperArrow(
                        title = if (pinState.isPinSet) "更改 FIDO2 PIN 碼" else "設定 FIDO2 PIN 碼",
                        summary = if (pinState.isPinSet) {
                            "已設定 PIN（剩餘錯誤次數：${pinState.pinRetries}）"
                        } else {
                            "尚未設定（搭配 USB-C 免生物辨識時強烈建議設定）"
                        },
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.Password,
                                contentDescription = null,
                                tint = colors.onSurfaceVariantActions,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onClick = { showPinDialog = true },
                    )
                    if (pinState.isPinSet) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SuperArrow(
                            title = "移除 FIDO2 PIN 碼",
                            summary = "清除目前本機 PIN 設定",
                            onClick = onClearPin,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SuperArrow(
                        title = "匯出加密備份",
                        summary = "PBKDF2-HMAC-SHA256 + AES-256-GCM 完整金鑰庫備份",
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.SettingsBackupRestore,
                                contentDescription = null,
                                tint = colors.onSurfaceVariantActions,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onClick = { showExportDialog = true },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SuperArrow(
                        title = "匯入備份檔",
                        summary = "從備份檔還原 Passkeys 與 PIN 至本機",
                        onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                    )
                }
            }

            // 5. About
            item {
                SmallTitle(text = "關於")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    SuperArrow(
                        title = "關於本應用",
                        summary = "開發署名（Nya White & AI）、GitHub 與 Telegram",
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onClick = onOpenAbout,
                    )
                }
            }

            // 6. Danger Zone
            item {
                SmallTitle(text = "危險操作")
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    SuperArrow(
                        title = "清除所有金鑰並重設",
                        titleColor = BasicComponentDefaults.titleColor(color = colors.error),
                        summary = "永久刪除所有本機 Passkeys 與 PIN",
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = colors.error,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onClick = { showResetDialog = true },
                    )
                }
            }
        }
    }

    if (showPinDialog) {
        var pinInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { androidx.compose.material3.Text("設定 FIDO2 PIN") },
            text = {
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it },
                    label = { androidx.compose.material3.Text("4～63 字元 PIN 碼") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    onSetPin(pinInput)
                    showPinDialog = false
                }) { androidx.compose.material3.Text("確定") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showPinDialog = false }) {
                    androidx.compose.material3.Text("取消")
                }
            },
        )
    }

    if (showExportDialog) {
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { androidx.compose.material3.Text("設定備份檔加密密碼") },
            text = {
                OutlinedTextField(
                    value = pw,
                    onValueChange = { pw = it },
                    label = { androidx.compose.material3.Text("加密密碼（請妥善保存）") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    enabled = pw.isNotEmpty(),
                    onClick = {
                        pendingExportPassword = pw
                        showExportDialog = false
                        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                        exportLauncher.launch("fidokey-backup-$stamp.json")
                    },
                ) { androidx.compose.material3.Text("選擇儲存位置") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showExportDialog = false }) {
                    androidx.compose.material3.Text("取消")
                }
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
            title = { androidx.compose.material3.Text("輸入備份檔解密密碼") },
            text = {
                Column {
                    androidx.compose.material3.Text(
                        "注意：匯入將會覆蓋目前的本機金鑰庫。",
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pw,
                        onValueChange = { pw = it },
                        label = { androidx.compose.material3.Text("解密密碼") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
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
                ) { androidx.compose.material3.Text("還原") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showImportDialog = false
                    pendingImportBytes = null
                }) { androidx.compose.material3.Text("取消") }
            },
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { androidx.compose.material3.Text("確定重設金鑰庫？") },
            text = { androidx.compose.material3.Text("所有已儲存的 Passkey 與 PIN 都會被永久清除，若沒有備份檔將無法復原。") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    onResetVault()
                    showResetDialog = false
                }) {
                    androidx.compose.material3.Text("確定清除", color = colors.error)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showResetDialog = false }) {
                    androidx.compose.material3.Text("取消")
                }
            },
        )
    }
}
