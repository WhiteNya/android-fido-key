package dev.antigravity.fidokey.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import dev.antigravity.fidokey.R
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperSwitch
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixDivider
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar

val LocalPageBackdrop = staticCompositionLocalOf<Backdrop?> { null }

private val LocalGlassOverlayHost = staticCompositionLocalOf<GlassOverlayHostState?> { null }

private class GlassOverlayEntry(
    val content: @Composable BoxScope.() -> Unit,
)

private class GlassOverlayHostState {
    val entries = mutableStateListOf<GlassOverlayEntry>()
}

@Composable
fun GlassOverlayHost(
    content: @Composable () -> Unit,
) {
    val host = remember { GlassOverlayHostState() }
    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalGlassOverlayHost provides host) {
            content()
        }
        host.entries.forEach { entry ->
            key(entry) {
                entry.content(this)
            }
        }
    }
}

@Composable
private fun GlassOverlayLayer(
    active: Boolean,
    content: @Composable BoxScope.() -> Unit,
) {
    val host = LocalGlassOverlayHost.current
    if (host == null) {
        if (active) Box(modifier = Modifier.fillMaxSize(), content = content)
        return
    }
    val currentContent by rememberUpdatedState(content)
    val entry = remember { GlassOverlayEntry { currentContent() } }
    DisposableEffect(host, active) {
        if (active) {
            host.entries.add(entry)
        }
        onDispose {
            host.entries.remove(entry)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdaptiveScaffold(
    title: String,
    smallTopBar: Boolean = false,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues, NestedScrollConnection, Modifier) -> Unit,
) {
    val style = LocalFidoStyle.current
    if (style.uiStyle == UiStyle.MIUIX) {
        val scrollBehavior = MiuixScrollBehavior()
        MiuixScaffold(
            topBar = {
                if (smallTopBar) {
                    SmallTopAppBar(
                        title = title,
                        scrollBehavior = scrollBehavior,
                        navigationIcon = navigationIcon ?: {},
                        actions = actions,
                    )
                } else {
                    MiuixTopAppBar(
                        title = title,
                        scrollBehavior = scrollBehavior,
                        navigationIcon = navigationIcon ?: {},
                        actions = actions,
                    )
                }
            },
            popupHost = { },
            contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
        ) { innerPadding ->
            content(
                innerPadding,
                scrollBehavior.nestedScrollConnection,
                Modifier
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
            )
        }
    } else {
        val scrollBehavior = if (smallTopBar) {
            TopAppBarDefaults.pinnedScrollBehavior()
        } else {
            TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                if (smallTopBar) {
                    TopAppBar(
                        title = { Text(title, fontWeight = FontWeight.Bold) },
                        navigationIcon = navigationIcon ?: {},
                        actions = actions,
                        scrollBehavior = scrollBehavior,
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    )
                } else {
                    MediumTopAppBar(
                        title = { Text(title, fontWeight = FontWeight.Bold) },
                        navigationIcon = navigationIcon ?: {},
                        actions = actions,
                        expandedHeight = 104.dp,
                        collapsedHeight = 56.dp,
                        scrollBehavior = scrollBehavior,
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    )
                }
            },
            contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
        ) { innerPadding ->
            content(
                innerPadding,
                scrollBehavior.nestedScrollConnection,
                Modifier
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
            )
        }
    }
}

@Composable
fun AdaptiveSectionTitle(text: String) {
    val style = LocalFidoStyle.current
    if (style.uiStyle == UiStyle.MIUIX) {
        SmallTitle(text = text)
    } else {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
fun AdaptiveCard(
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    contentColor: Color? = null,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalFidoStyle.current
    if (style.uiStyle == UiStyle.MIUIX) {
        val colors = if (containerColor != null) {
            CardDefaults.defaultColors(
                color = containerColor,
                contentColor = contentColor ?: MiuixTheme.colorScheme.onSurfaceContainer,
            )
        } else {
            CardDefaults.defaultColors()
        }
        Card(
            modifier = modifier,
            insideMargin = insideMargin,
            colors = colors,
            onClick = onClick,
            content = content,
        )
    } else {
        val bg = containerColor ?: MaterialTheme.colorScheme.surfaceContainer
        val fg = contentColor ?: MaterialTheme.colorScheme.onSurface
        val shape = RoundedCornerShape(style.cardRadius)
        if (onClick != null) {
            androidx.compose.material3.Card(
                onClick = onClick,
                modifier = modifier,
                shape = shape,
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = bg,
                    contentColor = fg,
                ),
            ) {
                Column(modifier = Modifier.padding(insideMargin), content = content)
            }
        } else {
            androidx.compose.material3.Card(
                modifier = modifier,
                shape = shape,
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = bg,
                    contentColor = fg,
                ),
            ) {
                Column(modifier = Modifier.padding(insideMargin), content = content)
            }
        }
    }
}

@Composable
fun AdaptiveDivider() {
    val style = LocalFidoStyle.current
    if (style.uiStyle == UiStyle.MIUIX) {
        MiuixDivider(modifier = Modifier.padding(horizontal = 16.dp))
    } else {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
    }
}

@Composable
fun AdaptiveSwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    summary: String? = null,
    leftAction: @Composable (() -> Unit)? = null,
) {
    val style = LocalFidoStyle.current
    if (style.uiStyle == UiStyle.MIUIX) {
        SuperSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            title = title,
            summary = summary,
            leftAction = leftAction,
        )
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leftAction != null) {
                leftAction()
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!summary.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
fun AdaptiveArrowRow(
    title: String,
    summary: String? = null,
    destructive: Boolean = false,
    leftAction: @Composable (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val style = LocalFidoStyle.current
    if (style.uiStyle == UiStyle.MIUIX) {
        val titleColor = if (destructive) {
            BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.error)
        } else {
            BasicComponentDefaults.titleColor()
        }
        SuperArrow(
            title = title,
            titleColor = titleColor,
            summary = summary,
            leftAction = leftAction,
            onClick = onClick,
        )
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leftAction != null) {
                leftAction()
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                if (!summary.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            androidx.compose.material3.Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun AdaptiveInfoRow(
    title: String,
    summary: String? = null,
    leftAction: @Composable (() -> Unit)? = null,
    rightActions: @Composable (RowScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val style = LocalFidoStyle.current
    if (style.uiStyle == UiStyle.MIUIX) {
        BasicComponent(
            title = title,
            summary = summary,
            leftAction = leftAction,
            rightActions = rightActions,
            onClick = onClick,
        )
    } else {
        val rowMod = if (onClick != null) {
            Modifier.clickable(onClick = onClick)
        } else {
            Modifier
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(rowMod)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leftAction != null) {
                leftAction()
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!summary.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (rightActions != null) {
                Row(verticalAlignment = Alignment.CenterVertically, content = rightActions)
            }
        }
    }
}

@Composable
fun AdaptiveSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    enabled: Boolean,
) {
    val style = LocalFidoStyle.current
    if (style.uiStyle == UiStyle.MIUIX) {
        MiuixSlider(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
        )
    } else {
        Slider(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
        )
    }
}

@Composable
fun AdaptivePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalFidoStyle.current
    if (style.uiStyle == UiStyle.MIUIX) {
        MiuixTextButton(
            text = text,
            onClick = onClick,
            colors = MiuixButtonDefaults.textButtonColorsPrimary(),
            modifier = modifier,
        )
    } else {
        Button(
            onClick = onClick,
            shape = RoundedCornerShape(14.dp),
            modifier = modifier.height(48.dp),
        ) {
            Text(text, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun AdaptiveTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    modifier: Modifier = Modifier,
) {
    val style = LocalFidoStyle.current
    if (style.uiStyle == UiStyle.MIUIX) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            label = label,
            useLabelAsPlaceholder = true,
            visualTransformation = visualTransformation,
            singleLine = true,
            modifier = modifier,
        )
    } else {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            visualTransformation = visualTransformation,
            singleLine = true,
            modifier = modifier,
        )
    }
}

private class AnchorBoundsRef(var rect: Rect = Rect.Zero)

@Composable
fun GlassDropdownRow(
    items: List<String>,
    selectedIndex: Int,
    title: String,
    summary: String? = null,
    leftAction: @Composable (() -> Unit)? = null,
    onSelectedIndexChange: (Int) -> Unit,
) {
    val style = LocalFidoStyle.current
    val accentColor = if (style.uiStyle == UiStyle.MIUIX) {
        MiuixTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.primary
    }
    val onSurfaceColor = if (style.uiStyle == UiStyle.MIUIX) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val actionHintColor = if (style.uiStyle == UiStyle.MIUIX) {
        MiuixTheme.colorScheme.onSurfaceVariantActions
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val backdrop = LocalPageBackdrop.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val config = LocalConfiguration.current

    var expanded by remember { mutableStateOf(false) }
    val transitionState = remember { MutableTransitionState(false) }
    LaunchedEffect(expanded) {
        transitionState.targetState = expanded
    }
    val isVisible = expanded || transitionState.currentState || transitionState.targetState

    val anchorRef = remember { AnchorBoundsRef() }
    var popupAnchor by remember { mutableStateOf(Rect.Zero) }
    var menuSize by remember { mutableStateOf(IntSize.Zero) }

    val selectedLabel = items.getOrNull(selectedIndex).orEmpty()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    anchorRef.rect = coords.boundsInRoot()
                }
            },
    ) {
        AdaptiveInfoRow(
            title = title,
            summary = summary,
            leftAction = leftAction,
            rightActions = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = selectedLabel,
                        fontSize = 14.sp,
                        color = actionHintColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    androidx.compose.material3.Icon(
                        imageVector = Icons.Rounded.UnfoldMore,
                        contentDescription = null,
                        tint = actionHintColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
            onClick = {
                popupAnchor = anchorRef.rect
                expanded = true
            },
        )
    }

    GlassOverlayLayer(active = isVisible) {
        BackHandler(enabled = expanded) {
            expanded = false
        }

        val screenWidthPx = with(density) { config.screenWidthDp.dp.toPx() }
        val screenHeightPx = with(density) { config.screenHeightDp.dp.toPx() }
        val marginPx = with(density) { 12.dp.toPx() }
        val topSafePx = WindowInsets.statusBars.getTop(density) + with(density) { 8.dp.toPx() }
        val bottomSafePx = WindowInsets.navigationBars.getBottom(density) + with(density) { 88.dp.toPx() }
        val gapPx = with(density) { 4.dp.toPx() }

        val estHeightPx = if (menuSize.height > 0) {
            menuSize.height.toFloat()
        } else {
            with(density) { (items.size * 42 + 16).coerceAtMost(340).dp.toPx() }
        }
        val estWidthPx = if (menuSize.width > 0) {
            menuSize.width.toFloat()
        } else {
            with(density) { 168.dp.toPx() }
        }

        val rowBottom = popupAnchor.bottom
        val rowTop = popupAnchor.top
        val maxY = (screenHeightPx - bottomSafePx - estHeightPx).coerceAtLeast(topSafePx)
        val opensUp = rowBottom + gapPx + estHeightPx > screenHeightPx - bottomSafePx &&
            rowTop - gapPx - estHeightPx >= topSafePx
        val yPx = if (opensUp) {
            (rowTop - gapPx - estHeightPx).coerceIn(topSafePx, maxY)
        } else {
            (rowBottom + gapPx).coerceIn(topSafePx, maxY)
        }
        val maxX = (screenWidthPx - estWidthPx - marginPx).coerceAtLeast(marginPx)
        val xPx = (popupAnchor.right - estWidthPx - with(density) { 8.dp.toPx() })
            .coerceIn(marginPx, maxX)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { expanded = false }
                },
        ) {
            AnimatedVisibility(
                visibleState = transitionState,
                enter = scaleIn(
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 380f),
                    initialScale = 0.66f,
                    transformOrigin = TransformOrigin(0.92f, if (opensUp) 1f else 0f),
                ) + fadeIn(tween(120)),
                exit = scaleOut(
                    animationSpec = spring(dampingRatio = 0.90f, stiffness = 500f),
                    targetScale = 0.72f,
                    transformOrigin = TransformOrigin(0.92f, if (opensUp) 1f else 0f),
                ) + fadeOut(tween(110)),
                modifier = Modifier
                    .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
                    .onSizeChanged { menuSize = it },
            ) {
                val menuShape = RoundedCornerShape(18.dp)
                val glassTint = if (style.isDark) {
                    Color(0xFF1C1E24).copy(alpha = 0.64f)
                } else {
                    Color(0xFFFDFEFF).copy(alpha = 0.74f)
                }
                val surfaceModifier = if (backdrop != null) {
                    Modifier.drawBackdrop(
                        backdrop = backdrop,
                        shape = { menuShape },
                        effects = {
                            vibrancy()
                            blur(24.dp.toPx())
                            lens(
                                refractionHeight = 16.dp.toPx(),
                                refractionAmount = 14.dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        },
                        highlight = { Highlight.Default },
                        shadow = {
                            Shadow(
                                radius = 24.dp,
                                color = Color.Black.copy(alpha = if (style.isDark) 0.45f else 0.16f),
                            )
                        },
                        innerShadow = {
                            InnerShadow(radius = 6.dp, alpha = 0.22f)
                        },
                        onDrawSurface = { drawRect(glassTint) },
                    )
                } else {
                    Modifier
                        .clip(menuShape)
                        .background(if (style.isDark) Color(0xFF24262C) else Color.White)
                }

                Column(
                    modifier = Modifier
                        .width(IntrinsicSize.Max)
                        .widthIn(min = 136.dp, max = 216.dp)
                        .heightIn(max = 340.dp)
                        .then(surfaceModifier)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp, horizontal = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items.forEachIndexed { index, label ->
                        val isSelected = index == selectedIndex
                        val pillBg = if (isSelected) {
                            accentColor.copy(alpha = if (style.isDark) 0.22f else 0.14f)
                        } else {
                            Color.Transparent
                        }
                        val rowTextColor = if (isSelected) accentColor else onSurfaceColor
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(pillBg)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectedIndexChange(index)
                                    expanded = false
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = label,
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = rowTextColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (isSelected) {
                                Spacer(Modifier.width(10.dp))
                                androidx.compose.material3.Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlassDialog(
    show: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    dismissText: String = stringResource(R.string.action_cancel),
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalFidoStyle.current
    val onSurfaceColor = if (style.uiStyle == UiStyle.MIUIX) {
        MiuixTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val backdrop = LocalPageBackdrop.current

    val transitionState = remember { MutableTransitionState(false) }
    LaunchedEffect(show) {
        transitionState.targetState = show
    }
    val isVisible = show || transitionState.currentState || transitionState.targetState

    GlassOverlayLayer(active = isVisible) {
        BackHandler(enabled = show) {
            onDismissRequest()
        }

        AnimatedVisibility(
            visibleState = transitionState,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.44f))
                    .pointerInput(Unit) {
                        detectTapGestures { onDismissRequest() }
                    }
                    .imePadding(),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedVisibility(
                    visibleState = transitionState,
                    enter = scaleIn(
                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 400f),
                        initialScale = 0.82f,
                    ) + fadeIn(tween(140)),
                    exit = scaleOut(
                        animationSpec = tween(130),
                        targetScale = 0.88f,
                    ) + fadeOut(tween(120)),
                ) {
                    val dialogShape = RoundedCornerShape(26.dp)
                    val glassTint = if (style.isDark) {
                        Color(0xFF1C1E24).copy(alpha = 0.70f)
                    } else {
                        Color(0xFFFCFCFE).copy(alpha = 0.78f)
                    }
                    val cardModifier = if (backdrop != null) {
                        Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shape = { dialogShape },
                            effects = {
                                vibrancy()
                                blur(28.dp.toPx())
                                lens(
                                    refractionHeight = 16.dp.toPx(),
                                    refractionAmount = 14.dp.toPx(),
                                    depthEffect = true,
                                    chromaticAberration = true,
                                )
                            },
                            highlight = { Highlight.Default },
                            shadow = {
                                Shadow(
                                    radius = 32.dp,
                                    color = Color.Black.copy(alpha = if (style.isDark) 0.50f else 0.22f),
                                )
                            },
                            innerShadow = { InnerShadow(radius = 6.dp, alpha = 0.22f) },
                            onDrawSurface = { drawRect(glassTint) },
                        )
                    } else {
                        Modifier
                            .clip(dialogShape)
                            .background(style.cardContainer)
                    }

                    Column(
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .widthIn(max = 380.dp)
                            .fillMaxWidth()
                            .then(cardModifier)
                            .pointerInput(Unit) { detectTapGestures { } }
                            .padding(22.dp),
                    ) {
                        Text(
                            text = title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = onSurfaceColor,
                        )
                        Spacer(Modifier.height(12.dp))
                        content()
                        Spacer(Modifier.height(18.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (style.uiStyle == UiStyle.MIUIX) {
                                MiuixTextButton(
                                    text = dismissText,
                                    onClick = onDismissRequest,
                                    modifier = Modifier.weight(1f),
                                )
                                MiuixTextButton(
                                    text = confirmText,
                                    onClick = onConfirm,
                                    enabled = confirmEnabled,
                                    colors = if (destructive) {
                                        MiuixButtonDefaults.textButtonColors(
                                            color = MiuixTheme.colorScheme.error,
                                            textColor = MiuixTheme.colorScheme.onError,
                                        )
                                    } else {
                                        MiuixButtonDefaults.textButtonColorsPrimary()
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                androidx.compose.material3.OutlinedButton(
                                    onClick = onDismissRequest,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp),
                                ) {
                                    Text(dismissText)
                                }
                                Button(
                                    onClick = onConfirm,
                                    enabled = confirmEnabled,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = if (destructive) {
                                        ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError,
                                        )
                                    } else {
                                        ButtonDefaults.buttonColors()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp),
                                ) {
                                    Text(confirmText)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlassSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    backdrop: Backdrop? = null,
    elevated: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val style = LocalFidoStyle.current
    val onSurface = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface
    val hintColor = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.onSurfaceVariantSummary else MaterialTheme.colorScheme.onSurfaceVariant
    val accent = if (style.uiStyle == UiStyle.MIUIX) MiuixTheme.colorScheme.primary else MaterialTheme.colorScheme.primary
    val pillShape = CircleShape

    val glassProgress by animateFloatAsState(
        targetValue = if (elevated) 1f else 0f,
        animationSpec = tween(220),
        label = "searchGlass",
    )

    val flatColor = style.cardContainer
    val glassTint = if (style.isDark) {
        Color(0xFF22242A).copy(alpha = 0.38f)
    } else {
        Color(0xFFFFFFFF).copy(alpha = 0.48f)
    }
    val surfaceColor = lerp(flatColor, glassTint, glassProgress)

    val surfaceModifier = if (backdrop != null && glassProgress > 0.01f) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { pillShape },
            effects = {
                vibrancy()
                blur((10.dp * glassProgress).toPx())
                lens((10.dp * glassProgress).toPx(), (10.dp * glassProgress).toPx())
            },
            highlight = { Highlight.Default.copy(alpha = glassProgress) },
            shadow = {
                Shadow(
                    radius = 12.dp,
                    color = Color.Black.copy(alpha = (if (style.isDark) 0.30f else 0.10f) * glassProgress),
                )
            },
            onDrawSurface = { drawRect(surfaceColor) },
        )
    } else {
        Modifier
            .clip(pillShape)
            .background(flatColor)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .then(surfaceModifier)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = hintColor,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 15.sp,
                    color = hintColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                ),
                cursorBrush = SolidColor(accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            androidx.compose.material3.Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_clear),
                tint = hintColor,
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onQueryChange("") },
            )
        }
    }
}
