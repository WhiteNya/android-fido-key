package dev.antigravity.fidokey.ui

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val cardEmulationOnlyActive = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as FidoApplication
        setContent {
            val dark = isSystemInDarkTheme()
            val cardOnly by cardEmulationOnlyActive
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                FidoKeyApp(app, cardEmulationOnlyActive = cardOnly)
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
    cardEmulationOnlyActive: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val usbState by UsbFidoService.stateFlow.collectAsState()
    val usbError by UsbFidoService.lastErrorFlow.collectAsState()
    val credentials by app.store.credentialsFlow.collectAsState()
    val pinState by app.store.pinStateFlow.collectAsState()
    val auditEvents by app.store.auditFlow.collectAsState()
    val nfcAutoApprove by app.approvalCoordinator.nfcAutoApproveFlow.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var diagnostics by remember { mutableStateOf<GadgetDiagnostics?>(null) }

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("FIDO2 實體安全金鑰") },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Security, contentDescription = null) },
                    label = { Text("狀態") },
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Key, contentDescription = null) },
                    label = { Text("金鑰 (${credentials.size})") },
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("設定") },
                )
            }
        },
    ) { padding ->
        when (selectedTab) {
            0 -> StatusTab(
                modifier = Modifier.padding(padding),
                usbState = usbState,
                usbError = usbError,
                cardEmulationOnlyActive = cardEmulationOnlyActive,
                diagnostics = diagnostics,
                auditEvents = auditEvents,
                onToggleUsb = { enable ->
                    if (enable) UsbFidoService.start(context) else UsbFidoService.stop(context)
                },
                onRefreshDiagnostics = {
                    scope.launch {
                        diagnostics = withContext(Dispatchers.IO) {
                            UsbGadgetController(context).checkRootAndHidSupport()
                        }
                    }
                },
            )

            1 -> PasskeysTab(
                modifier = Modifier.padding(padding),
                credentials = credentials,
                onDelete = { record ->
                    app.store.deleteCredential(record.credentialId)
                    scope.launch { snackbarHostState.showSnackbar("已刪除 ${record.rpId} 的金鑰") }
                },
            )

            2 -> SettingsTab(
                modifier = Modifier.padding(padding),
                pinState = pinState,
                nfcAutoApprove = nfcAutoApprove,
                onToggleNfcAutoApprove = { enabled ->
                    app.approvalCoordinator.setNfcAutoApprove(enabled)
                },
                onSetPin = { newPin ->
                    runCatching {
                        app.pinHandler.setLocalPin(newPin)
                    }.onSuccess {
                        scope.launch { snackbarHostState.showSnackbar("已更新 FIDO2 PIN 碼") }
                    }.onFailure {
                        scope.launch { snackbarHostState.showSnackbar("PIN 必須為 4～63 個字元") }
                    }
                },
                onClearPin = {
                    app.pinHandler.clearLocalPin()
                    scope.launch { snackbarHostState.showSnackbar("已清除 FIDO2 PIN 碼") }
                },
                onExportBackup = { password ->
                    BackupManager.exportBackup(app.store.exportSnapshot(), password.toCharArray())
                },
                onImportBackup = { bytes, password ->
                    val snapshot = BackupManager.importBackup(bytes, password.toCharArray())
                    app.store.importSnapshot(snapshot)
                    app.pinHandler.resetSession()
                    snapshot.credentials.size
                },
                onResetVault = {
                    app.store.resetAll()
                    app.pinHandler.resetSession()
                    scope.launch { snackbarHostState.showSnackbar("已重設所有 Passkeys 與 PIN") }
                },
                onMessage = { msg ->
                    scope.launch { snackbarHostState.showSnackbar(msg) }
                },
            )
        }
    }
}

@Composable
private fun StatusTab(
    modifier: Modifier,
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
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (usbState is UsbServiceState.Running) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                ),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Usb, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text("USB-C FIDO2 金鑰模式", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    when (usbState) {
                                        is UsbServiceState.Stopped -> "未啟用（不影響傳檔與充電）"
                                        is UsbServiceState.Starting -> "正在掛載 hid.fido 裝置…"
                                        is UsbServiceState.Running -> "運作中：${usbState.deviceNode}（已保留 ADB）"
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
            Card(modifier = Modifier.fillMaxWidth()) {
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
            Card(modifier = Modifier.fillMaxWidth()) {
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
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${ev.action} · ${ev.rpId}", fontWeight = FontWeight.Medium)
                            if (ev.detail.isNotBlank()) {
                                Text(ev.detail, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(ev.transport.name, style = MaterialTheme.typography.labelSmall)
                            Text(fmt.format(Date(ev.timestampEpochMs)), style = MaterialTheme.typography.labelSmall)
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
            .padding(16.dp),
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
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.credentialId.contentHashCode() }) { cred ->
                    Card(modifier = Modifier.fillMaxWidth()) {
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
                                )
                                Text(
                                    "建立：${fmt.format(Date(cred.createdAtEpochMs))}",
                                    style = MaterialTheme.typography.labelSmall,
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

@Composable
private fun SettingsTab(
    modifier: Modifier,
    pinState: PinState,
    nfcAutoApprove: Boolean,
    onToggleNfcAutoApprove: (Boolean) -> Unit,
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
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("NFC 靠卡即確認（推薦）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "點亮螢幕時靠卡直接通過並響鈴震動提示（鎖屏畫面也可用），避免彈出指紋視窗時 iPhone NFC 感應逾時。",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Switch(
                            checked = nfcAutoApprove,
                            onCheckedChange = onToggleNfcAutoApprove,
                        )
                    }
                    OutlinedButton(onClick = { FeedbackPlayer.playSuccess(context) }) {
                        Text("測試音效與震動")
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("FIDO2 PIN 碼", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        if (pinState.isPinSet) "已設定 PIN（剩餘錯誤次數：${pinState.pinRetries}）" else "尚未設定 PIN（部分網站要求設定 PIN 才能建立 Passkey）",
                        style = MaterialTheme.typography.bodySmall,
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

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("加密備份與換機還原", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "使用 PBKDF2-HMAC-SHA256 + AES-256-GCM 匯出完整 Passkey 與 PIN 備份檔，可在其他手機還原。",
                        style = MaterialTheme.typography.bodySmall,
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

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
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
