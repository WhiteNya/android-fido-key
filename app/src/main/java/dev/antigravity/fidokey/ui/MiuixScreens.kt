package dev.antigravity.fidokey.ui

import android.content.ComponentName
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.antigravity.fidokey.R
import dev.antigravity.fidokey.protocol.AuditEvent
import dev.antigravity.fidokey.protocol.CredentialRecord
import dev.antigravity.fidokey.protocol.PinState
import dev.antigravity.fidokey.transport.nfc.FidoHceService
import dev.antigravity.fidokey.transport.usb.GadgetDiagnostics
import dev.antigravity.fidokey.transport.usb.UsbServiceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun StatusScreen(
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
    val style = LocalFidoStyle.current
    val isDark = style.isDark
    val primaryColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.primary else MaterialTheme.colorScheme.primary
    val onSurfaceColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface
    val secondaryTextColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.onSurfaceVariantSummary else MaterialTheme.colorScheme.onSurfaceVariant
    val iconTintColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.onSurfaceVariantActions else MaterialTheme.colorScheme.onSurfaceVariant
    val errorColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.error else MaterialTheme.colorScheme.error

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
    val isUsbConnected = usbState is UsbServiceState.Running && usbState.usbConnected

    AdaptiveScaffold(title = stringResource(R.string.title_home)) { innerPadding, _, scrollModifier ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(scrollModifier),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + bottomSpace,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null,
        ) {
            // 1. KernelSU-style Hero Banner Card (tap anywhere to toggle USB-C mode)
            item(key = "hero") {
                val (heroBg, heroFg, heroAccent) = if (style.uiStyle == UiStyle.MATERIAL) {
                    when {
                        isUsbConnected -> Triple(
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer,
                            MaterialTheme.colorScheme.primary,
                        )
                        usbState is UsbServiceState.Running || usbState is UsbServiceState.Starting -> Triple(
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.onTertiaryContainer,
                            MaterialTheme.colorScheme.tertiary,
                        )
                        usbState is UsbServiceState.Error -> Triple(
                            MaterialTheme.colorScheme.errorContainer,
                            MaterialTheme.colorScheme.onErrorContainer,
                            MaterialTheme.colorScheme.error,
                        )
                        else -> Triple(
                            MaterialTheme.colorScheme.surfaceContainer,
                            MaterialTheme.colorScheme.onSurface,
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        )
                    }
                } else {
                    when {
                        isUsbConnected -> Triple(
                            if (isDark) Color(0xFF173322) else Color(0xFFDCF3E4),
                            if (isDark) Color(0xFFF0FAF3) else Color(0xFF0E331C),
                            if (isDark) Color(0xFF30D158) else Color(0xFF1A8C3C),
                        )
                        usbState is UsbServiceState.Running || usbState is UsbServiceState.Starting -> Triple(
                            if (isDark) Color(0xFF132946) else Color(0xFFDCEBFF),
                            if (isDark) Color(0xFFEAF2FF) else Color(0xFF0D284D),
                            primaryColor,
                        )
                        usbState is UsbServiceState.Error -> Triple(
                            if (isDark) Color(0xFF3E191B) else Color(0xFFFDE2E2),
                            if (isDark) Color(0xFFFFECEC) else Color(0xFF5A1114),
                            errorColor,
                        )
                        else -> Triple(
                            style.cardContainer,
                            onSurfaceColor,
                            secondaryTextColor.copy(alpha = 0.55f),
                        )
                    }
                }

                val heroTitle = when (usbState) {
                    is UsbServiceState.Running -> stringResource(if (usbState.usbConnected) R.string.hero_usb_running else R.string.hero_usb_standby)
                    is UsbServiceState.Starting -> stringResource(R.string.hero_usb_starting)
                    is UsbServiceState.Error -> stringResource(R.string.hero_usb_error)
                    is UsbServiceState.Stopped -> stringResource(R.string.hero_usb_stopped)
                }
                val heroSub = when (usbState) {
                    is UsbServiceState.Running -> if (usbState.usbConnected) {
                        stringResource(R.string.hero_sub_running, usbState.deviceNode)
                    } else {
                        stringResource(R.string.hero_sub_standby)
                    }
                    is UsbServiceState.Starting -> stringResource(R.string.hero_sub_starting)
                    is UsbServiceState.Error -> usbState.message
                    is UsbServiceState.Stopped -> stringResource(R.string.hero_sub_stopped)
                }
                val badgeText = when {
                    isUsbConnected -> stringResource(R.string.hero_badge_usb)
                    isUsbActive -> stringResource(R.string.hero_badge_standby)
                    else -> stringResource(R.string.hero_badge_off)
                }

                AdaptiveCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = heroBg,
                    contentColor = heroFg,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 104.dp)
                            .clip(RoundedCornerShape(style.cardRadius))
                            .clickable { onToggleUsb(!isUsbActive) },
                    ) {
                        Icon(
                            imageVector = when {
                                isUsbConnected -> Icons.Rounded.CheckCircleOutline
                                usbState is UsbServiceState.Error -> Icons.Rounded.ErrorOutline
                                else -> Icons.Rounded.Usb
                            },
                            contentDescription = null,
                            tint = heroAccent,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = 20.dp, y = 20.dp)
                                .size(104.dp),
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                                .padding(end = 84.dp),
                        ) {
                            Text(
                                text = heroTitle,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                color = heroFg,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = heroSub,
                                    fontSize = 13.sp,
                                    color = heroFg.copy(alpha = 0.85f),
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(heroAccent.copy(alpha = if (isDark) 0.25f else 0.16f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = badgeText,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = heroAccent,
                                    )
                                }
                            }
                            if (!usbError.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = usbError,
                                    fontSize = 12.sp,
                                    color = errorColor,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.hero_protocol_footer),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = heroFg,
                            )
                        }
                    }
                }
            }

            // 2. KernelSU-style 4-row Hardware & Transport Info Card
            item(key = "hardware") {
                AdaptiveCard(modifier = Modifier.fillMaxWidth()) {
                    val nfcSummary = when {
                        nfcAdapter == null -> stringResource(R.string.info_nfc_missing)
                        !nfcEnabled -> stringResource(R.string.info_nfc_disabled)
                        cardEmulationOnlyActive -> stringResource(R.string.info_nfc_card_only)
                        hceRegistered -> stringResource(R.string.info_nfc_ready)
                        else -> stringResource(R.string.info_nfc_registered)
                    }
                    AdaptiveInfoRow(
                        title = stringResource(R.string.info_nfc_title),
                        summary = nfcSummary,
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.Nfc,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                    )

                    val d = diagnostics
                    AdaptiveInfoRow(
                        title = stringResource(R.string.info_root_title),
                        summary = when {
                            d == null -> stringResource(R.string.info_root_checking)
                            d.hasRoot -> stringResource(R.string.info_root_ok)
                            else -> d.detail.ifBlank { stringResource(R.string.info_root_denied) }
                        },
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                tint = iconTintColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                    )

                    AdaptiveInfoRow(
                        title = stringResource(R.string.info_configfs_title),
                        summary = when {
                            d == null -> stringResource(R.string.info_root_checking)
                            d.hasConfigFsGadget -> stringResource(R.string.info_configfs_supported, d.udcName.ifBlank { "-" })
                            else -> stringResource(R.string.info_configfs_unsupported)
                        },
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.Usb,
                                contentDescription = null,
                                tint = iconTintColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                    )

                    AdaptiveInfoRow(
                        title = stringResource(R.string.info_hid_title),
                        summary = when {
                            d == null -> stringResource(R.string.info_root_checking)
                            d.hasHidFunctionSupport -> stringResource(R.string.info_hid_supported)
                            else -> stringResource(R.string.info_hid_unsupported)
                        },
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.DeveloperBoard,
                                contentDescription = null,
                                tint = iconTintColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        rightActions = {
                            IconButton(onClick = onRefreshDiagnostics) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.cd_refresh),
                                    tint = iconTintColor,
                                )
                            }
                        },
                        onClick = onRefreshDiagnostics,
                    )
                }
            }

            // 3. Recent Activity Card
            item(key = "activity") {
                AdaptiveSectionTitle(stringResource(R.string.section_recent_activity))
                AdaptiveCard(modifier = Modifier.fillMaxWidth()) {
                    if (auditEvents.isEmpty()) {
                        AdaptiveInfoRow(
                            title = stringResource(R.string.activity_empty_title),
                            summary = stringResource(R.string.activity_empty_summary),
                            leftAction = {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = iconTintColor,
                                    modifier = Modifier.padding(end = 16.dp),
                                )
                            },
                        )
                    } else {
                        val fmt = remember { SimpleDateFormat("MM/dd HH:mm:ss", Locale.getDefault()) }
                        val recent = auditEvents.take(15)
                        recent.forEachIndexed { index, ev ->
                            AdaptiveInfoRow(
                                title = "${ev.action} · ${ev.rpId}",
                                summary = ev.detail.ifBlank { null },
                                rightActions = {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = ev.transport.name,
                                            fontSize = 12.sp,
                                            color = primaryColor,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            text = fmt.format(Date(ev.timestampEpochMs)),
                                            fontSize = 11.sp,
                                            color = secondaryTextColor,
                                        )
                                    }
                                },
                            )
                            if (index < recent.lastIndex) {
                                AdaptiveDivider()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PasskeysScreen(
    bottomSpace: Dp,
    credentials: List<CredentialRecord>,
    onDelete: (CredentialRecord) -> Unit,
) {
    val style = LocalFidoStyle.current
    val iconTintColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.onSurfaceVariantActions else MaterialTheme.colorScheme.onSurfaceVariant
    val secondaryTextColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.onSurfaceVariantSummary else MaterialTheme.colorScheme.onSurfaceVariant
    val errorColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.error else MaterialTheme.colorScheme.error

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

    AdaptiveScaffold(title = stringResource(R.string.title_passkeys)) { innerPadding, _, scrollModifier ->
        val listBackdrop = rememberLayerBackdrop()
        val listState = rememberLazyListState()
        val isScrolled by remember {
            derivedStateOf {
                listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(listBackdrop)
                    .then(scrollModifier),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = innerPadding.calculateTopPadding() + 68.dp,
                    bottom = innerPadding.calculateBottomPadding() + bottomSpace,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                overscrollEffect = null,
            ) {
                item(key = "keys_card") {
                    AdaptiveSectionTitle(stringResource(R.string.section_saved_keys, filtered.size))
                    AdaptiveCard(modifier = Modifier.fillMaxWidth()) {
                        if (filtered.isEmpty()) {
                            AdaptiveInfoRow(
                                title = stringResource(if (credentials.isEmpty()) R.string.passkeys_empty_title else R.string.passkeys_no_match_title),
                                summary = stringResource(if (credentials.isEmpty()) R.string.passkeys_empty_summary else R.string.passkeys_no_match_summary),
                                leftAction = {
                                    Icon(
                                        imageVector = Icons.Rounded.Key,
                                        contentDescription = null,
                                        tint = iconTintColor,
                                        modifier = Modifier.padding(end = 16.dp),
                                    )
                                },
                            )
                        } else {
                            filtered.forEachIndexed { index, cred ->
                                val account = cred.userName ?: cred.userDisplayName ?: stringResource(R.string.passkeys_no_username)
                                val typeTag = stringResource(
                                    if (cred.discoverable) R.string.passkeys_type_resident else R.string.passkeys_type_non_resident,
                                )
                                val meta = stringResource(
                                    R.string.passkeys_meta_fmt,
                                    typeTag,
                                    cred.signCount,
                                    fmt.format(Date(cred.createdAtEpochMs)),
                                )
                                AdaptiveInfoRow(
                                    title = cred.rpId,
                                    summary = "$account\n$meta",
                                    rightActions = {
                                        IconButton(onClick = { pendingDelete = cred }) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(R.string.cd_delete),
                                                tint = errorColor,
                                            )
                                        }
                                    },
                                )
                                if (index < filtered.lastIndex) {
                                    AdaptiveDivider()
                                }
                            }
                        }
                    }
                }
            }

            GlassSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = stringResource(R.string.search_passkeys_placeholder),
                backdrop = listBackdrop,
                elevated = isScrolled,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(
                        start = 12.dp,
                        end = 12.dp,
                        top = innerPadding.calculateTopPadding() + 8.dp,
                    ),
            )
        }
    }

    GlassDialog(
        show = pendingDelete != null,
        title = stringResource(R.string.dialog_delete_title),
        onDismissRequest = { pendingDelete = null },
        confirmText = stringResource(R.string.action_delete),
        destructive = true,
        onConfirm = {
            pendingDelete?.let(onDelete)
            pendingDelete = null
        },
    ) {
        val target = pendingDelete
        if (target != null) {
            Text(
                text = stringResource(R.string.dialog_delete_msg, target.rpId, target.userName.orEmpty()),
                fontSize = 14.sp,
                color = secondaryTextColor,
            )
        }
    }
}

@Composable
fun SettingsScreen(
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
    val style = LocalFidoStyle.current
    val primaryColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.primary else MaterialTheme.colorScheme.primary
    val onSurfaceColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface
    val secondaryTextColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.onSurfaceVariantSummary else MaterialTheme.colorScheme.onSurfaceVariant
    val iconTintColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.onSurfaceVariantActions else MaterialTheme.colorScheme.onSurfaceVariant
    val errorColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.error else MaterialTheme.colorScheme.error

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
                        ?: error(context.getString(R.string.err_write_file))
                }
            }.onSuccess {
                onMessage(context.getString(R.string.msg_export_ok))
            }.onFailure {
                onMessage(context.getString(R.string.msg_export_fail, it.message.orEmpty()))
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
                onMessage(context.getString(R.string.msg_import_read_fail))
            } else {
                pendingImportBytes = bytes
                showImportDialog = true
            }
        }
    }

    AdaptiveScaffold(title = stringResource(R.string.title_settings)) { innerPadding, _, scrollModifier ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(scrollModifier),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + bottomSpace,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null,
        ) {
            // 1. Verification & Notifications
            item(key = "verification") {
                AdaptiveSectionTitle(stringResource(R.string.section_verification))
                AdaptiveCard(modifier = Modifier.fillMaxWidth()) {
                    AdaptiveSwitchRow(
                        checked = nfcAutoApprove,
                        onCheckedChange = onToggleNfcAutoApprove,
                        title = stringResource(R.string.setting_nfc_auto_title),
                        summary = stringResource(R.string.setting_nfc_auto_summary),
                    )
                    AdaptiveDivider()
                    AdaptiveSwitchRow(
                        checked = usbAutoApprove,
                        onCheckedChange = onToggleUsbAutoApprove,
                        title = stringResource(R.string.setting_usb_auto_title),
                        summary = stringResource(R.string.setting_usb_auto_summary),
                    )
                    AdaptiveDivider()
                    AdaptiveSwitchRow(
                        checked = notifyOnVerify,
                        onCheckedChange = onToggleNotifyOnVerify,
                        title = stringResource(R.string.setting_notify_title),
                        summary = stringResource(R.string.setting_notify_summary),
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                    )
                }
            }

            // 2. Sound & Haptics
            item(key = "feedback") {
                AdaptiveSectionTitle(stringResource(R.string.section_feedback))
                AdaptiveCard(modifier = Modifier.fillMaxWidth()) {
                    val soundItems = SoundPreset.entries.map { stringResource(it.labelRes) }
                    val selectedSoundIdx = SoundPreset.entries.indexOf(feedbackConfig.soundPreset).coerceAtLeast(0)
                    GlassDropdownRow(
                        items = soundItems,
                        selectedIndex = selectedSoundIdx,
                        title = stringResource(R.string.setting_sound_preset),
                        summary = stringResource(feedbackConfig.soundPreset.descRes),
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onSelectedIndexChange = { idx ->
                            val preset = SoundPreset.entries[idx]
                            onUpdateFeedback { it.copy(soundPreset = preset) }
                        },
                    )
                    AdaptiveDivider()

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
                                text = stringResource(R.string.setting_sound_volume),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = onSurfaceColor,
                            )
                            Text(
                                text = "${(feedbackConfig.soundVolume * 100).roundToInt()}%",
                                fontSize = 13.sp,
                                color = secondaryTextColor,
                            )
                        }
                        AdaptiveSlider(
                            value = feedbackConfig.soundVolume,
                            onValueChange = { v -> onUpdateFeedback { it.copy(soundVolume = v) } },
                            enabled = feedbackConfig.soundPreset != SoundPreset.SILENT,
                        )
                    }
                    AdaptiveDivider()

                    val hapticItems = HapticStrength.entries.map { stringResource(it.labelRes) }
                    val selectedHapticIdx = HapticStrength.entries.indexOf(feedbackConfig.hapticStrength).coerceAtLeast(0)
                    GlassDropdownRow(
                        items = hapticItems,
                        selectedIndex = selectedHapticIdx,
                        title = stringResource(R.string.setting_haptic_strength),
                        summary = stringResource(R.string.setting_haptic_summary),
                        onSelectedIndexChange = { idx ->
                            val level = HapticStrength.entries[idx]
                            onUpdateFeedback { it.copy(hapticStrength = level) }
                        },
                    )
                    AdaptiveDivider()

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        AdaptivePrimaryButton(
                            text = stringResource(R.string.btn_test_feedback),
                            onClick = { onTestFeedback(feedbackConfig) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // 3. Appearance & Language (Style changes ONLY, layout remains identical)
            item(key = "appearance") {
                AdaptiveSectionTitle(stringResource(R.string.section_appearance))
                AdaptiveCard(modifier = Modifier.fillMaxWidth()) {
                    val styleItems = UiStyle.entries.map { stringResource(it.labelRes) }
                    val selectedStyleIdx = UiStyle.entries.indexOf(appearance.uiStyle).coerceAtLeast(0)
                    GlassDropdownRow(
                        items = styleItems,
                        selectedIndex = selectedStyleIdx,
                        title = stringResource(R.string.setting_ui_style),
                        summary = stringResource(appearance.uiStyle.descRes),
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onSelectedIndexChange = { idx ->
                            onUpdateAppearance { it.copy(uiStyle = UiStyle.entries[idx]) }
                        },
                    )
                    AdaptiveDivider()

                    val langItems = AppLanguage.entries.map { stringResource(it.labelRes) }
                    val selectedLangIdx = AppLanguage.entries.indexOf(appearance.language).coerceAtLeast(0)
                    GlassDropdownRow(
                        items = langItems,
                        selectedIndex = selectedLangIdx,
                        title = stringResource(R.string.setting_language),
                        summary = stringResource(appearance.language.labelRes),
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onSelectedIndexChange = { idx ->
                            onUpdateAppearance { it.copy(language = AppLanguage.entries[idx]) }
                        },
                    )
                    AdaptiveDivider()

                    AdaptiveSwitchRow(
                        checked = appearance.liquidGlassNav,
                        onCheckedChange = { enabled ->
                            onUpdateAppearance { it.copy(liquidGlassNav = enabled) }
                        },
                        title = stringResource(R.string.setting_liquid_glass),
                        summary = stringResource(R.string.setting_liquid_glass_summary),
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                    )
                }
            }

            // 4. Security PIN & Backup
            item(key = "pin_backup") {
                AdaptiveSectionTitle(stringResource(R.string.section_pin_backup))
                AdaptiveCard(modifier = Modifier.fillMaxWidth()) {
                    AdaptiveArrowRow(
                        title = stringResource(if (pinState.isPinSet) R.string.setting_pin_change else R.string.setting_pin_set),
                        summary = if (pinState.isPinSet) {
                            stringResource(R.string.setting_pin_summary_set, pinState.pinRetries)
                        } else {
                            stringResource(R.string.setting_pin_summary_unset)
                        },
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.Password,
                                contentDescription = null,
                                tint = iconTintColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onClick = { showPinDialog = true },
                    )
                    if (pinState.isPinSet) {
                        AdaptiveDivider()
                        AdaptiveArrowRow(
                            title = stringResource(R.string.setting_pin_clear),
                            summary = stringResource(R.string.setting_pin_clear_summary),
                            onClick = onClearPin,
                        )
                    }
                    AdaptiveDivider()
                    AdaptiveArrowRow(
                        title = stringResource(R.string.setting_export),
                        summary = stringResource(R.string.setting_export_summary),
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.SettingsBackupRestore,
                                contentDescription = null,
                                tint = iconTintColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onClick = { showExportDialog = true },
                    )
                    AdaptiveDivider()
                    AdaptiveArrowRow(
                        title = stringResource(R.string.setting_import),
                        summary = stringResource(R.string.setting_import_summary),
                        onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                    )
                }
            }

            // 5. About
            item(key = "about") {
                AdaptiveSectionTitle(stringResource(R.string.section_about))
                AdaptiveCard(modifier = Modifier.fillMaxWidth()) {
                    AdaptiveArrowRow(
                        title = stringResource(R.string.setting_about_title),
                        summary = stringResource(R.string.setting_about_summary),
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onClick = onOpenAbout,
                    )
                }
            }

            // 6. Danger Zone
            item(key = "danger") {
                AdaptiveSectionTitle(stringResource(R.string.section_danger))
                AdaptiveCard(modifier = Modifier.fillMaxWidth()) {
                    AdaptiveArrowRow(
                        title = stringResource(R.string.setting_reset_title),
                        summary = stringResource(R.string.setting_reset_summary),
                        destructive = true,
                        leftAction = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = errorColor,
                                modifier = Modifier.padding(end = 16.dp),
                            )
                        },
                        onClick = { showResetDialog = true },
                    )
                }
            }
        }
    }

    var pinInput by remember(showPinDialog) { mutableStateOf("") }
    GlassDialog(
        show = showPinDialog,
        title = stringResource(R.string.dialog_pin_title),
        onDismissRequest = { showPinDialog = false },
        confirmText = stringResource(R.string.action_confirm),
        onConfirm = {
            onSetPin(pinInput)
            showPinDialog = false
        },
    ) {
        AdaptiveTextField(
            value = pinInput,
            onValueChange = { pinInput = it },
            label = stringResource(R.string.dialog_pin_label),
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    var exportPw by remember(showExportDialog) { mutableStateOf("") }
    GlassDialog(
        show = showExportDialog,
        title = stringResource(R.string.dialog_export_title),
        onDismissRequest = { showExportDialog = false },
        confirmText = stringResource(R.string.dialog_export_btn),
        confirmEnabled = exportPw.isNotEmpty(),
        onConfirm = {
            pendingExportPassword = exportPw
            showExportDialog = false
            val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
            exportLauncher.launch("fidokey-backup-$stamp.json")
        },
    ) {
        AdaptiveTextField(
            value = exportPw,
            onValueChange = { exportPw = it },
            label = stringResource(R.string.dialog_export_label),
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    var importPw by remember(showImportDialog) { mutableStateOf("") }
    GlassDialog(
        show = showImportDialog,
        title = stringResource(R.string.dialog_import_title),
        onDismissRequest = {
            showImportDialog = false
            pendingImportBytes = null
        },
        confirmText = stringResource(R.string.dialog_import_btn),
        confirmEnabled = importPw.isNotEmpty(),
        onConfirm = {
            val bytes = pendingImportBytes ?: return@GlassDialog
            showImportDialog = false
            pendingImportBytes = null
            scope.launch {
                runCatching {
                    withContext(Dispatchers.Default) { onImportBackup(bytes, importPw) }
                }.onSuccess { count ->
                    onMessage(context.getString(R.string.msg_import_ok, count))
                }.onFailure {
                    onMessage(context.getString(R.string.msg_import_fail, it.message.orEmpty()))
                }
            }
        },
    ) {
        Text(
            text = stringResource(R.string.dialog_import_warn),
            fontSize = 14.sp,
            color = secondaryTextColor,
        )
        Spacer(Modifier.height(10.dp))
        AdaptiveTextField(
            value = importPw,
            onValueChange = { importPw = it },
            label = stringResource(R.string.dialog_import_label),
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    GlassDialog(
        show = showResetDialog,
        title = stringResource(R.string.dialog_reset_title),
        onDismissRequest = { showResetDialog = false },
        confirmText = stringResource(R.string.dialog_reset_btn),
        destructive = true,
        onConfirm = {
            onResetVault()
            showResetDialog = false
        },
    ) {
        Text(
            text = stringResource(R.string.dialog_reset_msg),
            fontSize = 14.sp,
            color = secondaryTextColor,
        )
    }
}
