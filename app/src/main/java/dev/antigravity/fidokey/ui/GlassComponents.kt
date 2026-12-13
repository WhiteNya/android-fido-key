package dev.antigravity.fidokey.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UnfoldMore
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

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

@Composable
fun GlassDropdownRow(
    items: List<String>,
    selectedIndex: Int,
    title: String,
    summary: String? = null,
    leftAction: @Composable (() -> Unit)? = null,
    onSelectedIndexChange: (Int) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val style = LocalFidoStyle.current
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

    var anchorBounds by remember { mutableStateOf(Rect.Zero) }
    var menuSize by remember { mutableStateOf(IntSize.Zero) }

    val selectedLabel = items.getOrNull(selectedIndex).orEmpty()

    BasicComponent(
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
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onSurfaceVariantActions,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.Rounded.UnfoldMore,
                    contentDescription = null,
                    tint = colors.onSurfaceVariantActions,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        modifier = Modifier.onGloballyPositioned { coords ->
            anchorBounds = coords.boundsInRoot()
        },
        onClick = { expanded = true },
    )

    GlassOverlayLayer(active = isVisible) {
        BackHandler(enabled = expanded) {
            expanded = false
        }

        val screenWidthPx = with(density) { config.screenWidthDp.dp.toPx() }
        val screenHeightPx = with(density) { config.screenHeightDp.dp.toPx() }
        val marginPx = with(density) { 16.dp.toPx() }
        val topSafePx = with(density) { 48.dp.toPx() }
        val bottomSafePx = with(density) { 112.dp.toPx() }
        val gapPx = with(density) { 4.dp.toPx() }

        val estHeightPx = if (menuSize.height > 0) {
            menuSize.height.toFloat()
        } else {
            with(density) { (items.size * 50 + 16).dp.toPx() }
        }
        val estWidthPx = if (menuSize.width > 0) {
            menuSize.width.toFloat()
        } else {
            with(density) { 230.dp.toPx() }
        }

        val opensUp = anchorBounds.bottom + gapPx + estHeightPx > screenHeightPx - bottomSafePx &&
            anchorBounds.top - gapPx - estHeightPx > topSafePx
        val yPx = if (opensUp) {
            (anchorBounds.top - gapPx - estHeightPx).coerceAtLeast(topSafePx)
        } else {
            (anchorBounds.bottom + gapPx).coerceAtMost(screenHeightPx - bottomSafePx - estHeightPx)
        }
        val xPx = (anchorBounds.right - estWidthPx - marginPx)
            .coerceIn(marginPx, (screenWidthPx - estWidthPx - marginPx).coerceAtLeast(marginPx))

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
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 480f),
                    initialScale = 0.84f,
                    transformOrigin = TransformOrigin(1f, if (opensUp) 1f else 0f),
                ) + fadeIn(tween(150)),
                exit = scaleOut(
                    animationSpec = tween(140),
                    targetScale = 0.86f,
                    transformOrigin = TransformOrigin(1f, if (opensUp) 1f else 0f),
                ) + fadeOut(tween(120)),
                modifier = Modifier
                    .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
                    .onSizeChanged { menuSize = it },
            ) {
                val menuShape = RoundedCornerShape(22.dp)
                val glassTint = if (style.isDark) {
                    Color(0xFF1C1E24).copy(alpha = 0.64f)
                } else {
                    Color(0xFFFDFEFF).copy(alpha = 0.72f)
                }
                val surfaceModifier = if (backdrop != null) {
                    Modifier.drawBackdrop(
                        backdrop = backdrop,
                        shape = { menuShape },
                        effects = {
                            vibrancy()
                            blur(24.dp.toPx())
                            lens(
                                refractionHeight = 18.dp.toPx(),
                                refractionAmount = 16.dp.toPx(),
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        },
                        highlight = { Highlight.Default },
                        shadow = {
                            Shadow(
                                radius = 28.dp,
                                color = Color.Black.copy(alpha = if (style.isDark) 0.48f else 0.18f),
                            )
                        },
                        innerShadow = {
                            InnerShadow(radius = 6.dp, alpha = 0.25f)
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
                        .widthIn(min = 205.dp, max = 276.dp)
                        .then(surfaceModifier)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items.forEachIndexed { index, label ->
                        val isSelected = index == selectedIndex
                        val pillBg = if (isSelected) {
                            colors.primary.copy(alpha = if (style.isDark) 0.20f else 0.13f)
                        } else {
                            Color.Transparent
                        }
                        val rowTextColor = if (isSelected) colors.primary else colors.onSurface
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(pillBg)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectedIndexChange(index)
                                    expanded = false
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = label,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = rowTextColor,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(18.dp),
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
    dismissText: String = "取消",
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val style = LocalFidoStyle.current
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
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
                        initialScale = 0.90f,
                    ) + fadeIn(tween(160)),
                    exit = scaleOut(
                        animationSpec = tween(130),
                        targetScale = 0.92f,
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
                            .background(colors.surfaceContainer)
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
                            style = MiuixTheme.textStyles.title4,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                        )
                        Spacer(Modifier.height(12.dp))
                        content()
                        Spacer(Modifier.height(18.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TextButton(
                                text = dismissText,
                                onClick = onDismissRequest,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = confirmText,
                                onClick = onConfirm,
                                enabled = confirmEnabled,
                                colors = if (destructive) {
                                    ButtonDefaults.textButtonColors(
                                        color = colors.error,
                                        textColor = colors.onError,
                                    )
                                } else {
                                    ButtonDefaults.textButtonColorsPrimary()
                                },
                                modifier = Modifier.weight(1f),
                            )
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
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val style = LocalFidoStyle.current
    val pillShape = CircleShape

    val glassTint = if (style.isDark) {
        Color(0xFF22242A).copy(alpha = 0.56f)
    } else {
        Color(0xFFFFFFFF).copy(alpha = 0.68f)
    }
    val surfaceModifier = if (backdrop != null) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { pillShape },
            effects = {
                vibrancy()
                blur(14.dp.toPx())
                lens(10.dp.toPx(), 10.dp.toPx())
            },
            highlight = { Highlight.Default },
            onDrawSurface = { drawRect(glassTint) },
        )
    } else {
        Modifier
            .clip(pillShape)
            .background(colors.surfaceContainer)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .then(surfaceModifier)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = colors.onSurfaceVariantActions,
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
                    style = MiuixTheme.textStyles.body1,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = colors.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                ),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "清除",
                tint = colors.onSurfaceVariantActions,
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
