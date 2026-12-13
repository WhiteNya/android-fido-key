package dev.antigravity.fidokey.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.sign
import top.yukonga.miuix.kmp.basic.NavigationBar as MiuixNavigationBar

data class NavTabItem(
    val title: String,
    val icon: ImageVector,
)

private val LocalLiquidTabScale = staticCompositionLocalOf { { 1f } }

@Composable
fun FidoBottomNavigation(
    tabs: List<NavTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    liquidGlass: Boolean,
    uiStyle: UiStyle,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    if (!liquidGlass) {
        if (uiStyle == UiStyle.MIUIX) {
            MiuixNavigationBar(
                items = tabs.map { NavigationItem(label = it.title, icon = it.icon) },
                selected = selectedIndex,
                onClick = onSelect,
                modifier = modifier,
            )
        } else {
            NavigationBar(modifier = modifier) {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedIndex == index,
                        onClick = { onSelect(index) },
                        icon = { Icon(tab.icon, contentDescription = tab.title) },
                        label = { Text(tab.title) },
                    )
                }
            }
        }
        return
    }

    val style = LocalFidoStyle.current
    val isDark = style.isDark
    val accentColor = if (uiStyle == UiStyle.MIUIX) {
        MiuixTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.primary
    }
    val baseContentColor = if (isDark) Color(0xFFF3F4F8) else Color(0xFF1F2329)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        LiquidGlassTabsBar(
            tabsCount = tabs.size.coerceAtLeast(1),
            selectedIndex = selectedIndex,
            onTabSelected = onSelect,
            backdrop = backdrop,
            isDark = isDark,
            accentColor = accentColor,
            modifier = Modifier.fillMaxWidth(),
        ) { notifyTap, isAccentLayer ->
            tabs.forEachIndexed { index, tab ->
                val isSelected = index == selectedIndex
                val tint = if (isAccentLayer) {
                    Color.Black
                } else if (isSelected) {
                    accentColor
                } else {
                    baseContentColor.copy(alpha = 0.85f)
                }
                LiquidGlassTabSlot(
                    selected = isSelected,
                    onAccessibilityClick = { notifyTap(index) },
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.title,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = tab.title,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = if (isSelected || isAccentLayer) FontWeight.SemiBold else FontWeight.Medium,
                        color = tint,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.LiquidGlassTabSlot(
    selected: Boolean,
    onAccessibilityClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scaleProvider = LocalLiquidTabScale.current
    Column(
        modifier = modifier
            .semantics(mergeDescendants = true) {
                this.selected = selected
                role = Role.Tab
                onClick {
                    onAccessibilityClick()
                    true
                }
            }
            .fillMaxHeight()
            .weight(1f)
            .graphicsLayer {
                val s = scaleProvider()
                scaleX = s
                scaleY = s
            },
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

@Composable
private fun LiquidGlassTabsBar(
    tabsCount: Int,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    backdrop: Backdrop,
    isDark: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.(onTap: (Int) -> Unit, isAccentLayer: Boolean) -> Unit,
) {
    val containerColor = if (isDark) {
        Color(0xFF14161B).copy(alpha = 0.18f)
    } else {
        Color(0xFFFAFAFC).copy(alpha = 0.24f)
    }
    val tabsBackdrop = rememberLayerBackdrop()
    val pillShape = remember { CircleShape }
    val haptic = LocalHapticFeedback.current

    BoxWithConstraints(
        modifier = modifier.selectableGroup(),
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val totalWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val horizontalPadHalfPx = with(density) { 4.dp.toPx() }
        val tabWidthPx = ((totalWidthPx - horizontalPadHalfPx * 2f) / tabsCount).coerceAtLeast(1f)
        val tabWidthDp = with(density) { tabWidthPx.toDp() }
        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val animationScope = rememberCoroutineScope()
        val onTabSelectedState by rememberUpdatedState(onTabSelected)

        fun indexAt(positionX: Float): Int {
            val logicalX = if (isLtr) positionX else totalWidthPx - positionX
            return ((logicalX - horizontalPadHalfPx) / tabWidthPx)
                .toInt()
                .coerceIn(0, tabsCount - 1)
        }

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density, totalWidthPx) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / totalWidthPx).fastCoerceIn(-1f, 1f)
                with(density) { 4.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction)) }
            }
        }

        var currentIndex by remember { mutableIntStateOf(selectedIndex.coerceIn(0, tabsCount - 1)) }
        var lastHoveredIndex by remember { mutableIntStateOf(currentIndex) }

        val dampedDragAnimation = remember(animationScope, tabsCount, tabWidthPx, totalWidthPx, isLtr) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = currentIndex.toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 76f / 56f,
                onDragStarted = { pos ->
                    val idx = indexAt(pos.x)
                    lastHoveredIndex = idx
                    updateValue(idx.toFloat())
                },
                onDragStopped = {
                    val target = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    val changed = currentIndex != target
                    currentIndex = target
                    updateValue(target.toFloat())
                    if (changed) {
                        onTabSelectedState(target)
                    }
                    animationScope.launch {
                        offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                    }
                },
                onDrag = { _, dragAmount ->
                    val nextVal = (targetValue + dragAmount.x / tabWidthPx * if (isLtr) 1f else -1f)
                        .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    updateValue(nextVal)
                    val hovered = nextVal.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    if (hovered != lastHoveredIndex) {
                        lastHoveredIndex = hovered
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                },
            )
        }

        val tapTab: (Int) -> Unit = remember(dampedDragAnimation, onTabSelectedState) {
            { index ->
                val clamped = index.coerceIn(0, tabsCount - 1)
                currentIndex = clamped
                dampedDragAnimation.animateToValue(clamped.toFloat())
                onTabSelectedState(clamped)
            }
        }

        LaunchedEffect(selectedIndex) {
            val clamped = selectedIndex.coerceIn(0, tabsCount - 1)
            if (currentIndex != clamped) {
                currentIndex = clamped
                dampedDragAnimation.animateToValue(clamped.toFloat())
            }
        }

        val interactiveHighlight = remember(animationScope, tabWidthPx, isLtr) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, _ ->
                    Offset(
                        x = if (isLtr) {
                            (dampedDragAnimation.value + 0.5f) * tabWidthPx + panelOffset
                        } else {
                            size.width - (dampedDragAnimation.value + 0.5f) * tabWidthPx + panelOffset
                        },
                        y = size.height / 2f,
                    )
                },
            )
        }

        // Unified gesture: tap anywhere to select immediately; long-press (>= 220ms) to drag the droplet
        val barGestureModifier = Modifier.pointerInput(tabsCount, tabWidthPx, totalWidthPx, isLtr) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var lastPos = down.position

                val lifted = withTimeoutOrNull(220L) {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                        lastPos = change.position
                        if (change.changedToUpIgnoreConsumed()) {
                            change.consume()
                            return@withTimeoutOrNull true
                        }
                    }
                    @Suppress("UNREACHABLE_CODE")
                    false
                } == true

                if (lifted) {
                    val target = indexAt(lastPos.x)
                    currentIndex = target
                    dampedDragAnimation.animateToValue(target.toFloat())
                    onTabSelectedState(target)
                    return@awaitEachGesture
                }

                // Long-press entered: lift droplet & allow smooth drag across tabs
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                interactiveHighlight.onPress(lastPos)
                dampedDragAnimation.press()
                val startIdx = indexAt(lastPos.x)
                lastHoveredIndex = startIdx
                dampedDragAnimation.updateValue(startIdx.toFloat())

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.changedToUpIgnoreConsumed()) {
                        change.consume()
                        break
                    }
                    val delta = change.positionChange()
                    if (delta != Offset.Zero) {
                        change.consume()
                        lastPos = change.position
                        interactiveHighlight.onMove(lastPos)
                        val nextVal = (dampedDragAnimation.targetValue + delta.x / tabWidthPx * if (isLtr) 1f else -1f)
                            .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                        dampedDragAnimation.updateValue(nextVal)
                        val hovered = nextVal.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                        if (hovered != lastHoveredIndex) {
                            lastHoveredIndex = hovered
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        animationScope.launch {
                            offsetAnimation.snapTo(offsetAnimation.value + delta.x)
                        }
                    }
                }

                val target = dampedDragAnimation.targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                val changed = currentIndex != target
                currentIndex = target
                dampedDragAnimation.updateValue(target.toFloat())
                dampedDragAnimation.release()
                interactiveHighlight.onRelease()
                if (changed) {
                    onTabSelectedState(target)
                }
                animationScope.launch {
                    offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(barGestureModifier),
            contentAlignment = Alignment.CenterStart,
        ) {
            // 1. Base Liquid Glass Capsule
            Row(
                modifier = Modifier
                    .graphicsLayer { translationX = panelOffset }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { pillShape },
                        effects = {
                            vibrancy()
                            blur(8.dp.toPx())
                            lens(22.dp.toPx(), 22.dp.toPx(), depthEffect = true)
                        },
                        highlight = { Highlight.Default },
                        shadow = {
                            Shadow(
                                radius = 20.dp,
                                color = Color.Black.copy(alpha = if (isDark) 0.42f else 0.16f),
                            )
                        },
                        layerBlock = {
                            val progress = dampedDragAnimation.pressProgress
                            val scale = lerp(1f, 1f + 16.dp.toPx() / size.width, progress)
                            scaleX = scale
                            scaleY = scale
                        },
                        onDrawSurface = { drawRect(containerColor) },
                    )
                    .then(interactiveHighlight.modifier)
                    .height(64.dp)
                    .fillMaxWidth()
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = { content(tapTab, false) },
            )

            // 2. Hidden accent-tinted layer captured into tabsBackdrop for active lens refraction
            CompositionLocalProvider(
                LocalLiquidTabScale provides {
                    lerp(1f, 1.18f, dampedDragAnimation.pressProgress)
                },
            ) {
                Row(
                    modifier = Modifier
                        .clearAndSetSemantics {}
                        .alpha(0f)
                        .layerBackdrop(tabsBackdrop)
                        .graphicsLayer { translationX = panelOffset }
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { pillShape },
                            effects = {
                                val progress = dampedDragAnimation.pressProgress
                                if (progress > 0.01f) {
                                    vibrancy()
                                    blur(8.dp.toPx())
                                    lens(22.dp.toPx() * progress, 22.dp.toPx() * progress)
                                }
                            },
                            highlight = {
                                Highlight.Default.copy(alpha = dampedDragAnimation.pressProgress)
                            },
                            onDrawSurface = { drawRect(containerColor) },
                        )
                        .then(interactiveHighlight.modifier)
                        .height(56.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                    verticalAlignment = Alignment.CenterVertically,
                    content = { content(tapTab, true) },
                )
            }

            // 3. Floating Draggable Liquid Droplet Pill (combines live content + accented tabs backdrop)
            val combinedBackdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop)
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .graphicsLayer {
                        val xOffset = dampedDragAnimation.value * tabWidthPx
                        translationX = if (isLtr) xOffset + panelOffset else -xOffset + panelOffset
                    }
                    .drawBackdrop(
                        backdrop = combinedBackdrop,
                        shape = { pillShape },
                        effects = {
                            val progress = dampedDragAnimation.pressProgress
                            if (progress > 0.01f) {
                                lens(
                                    refractionHeight = 12.dp.toPx() * progress,
                                    refractionAmount = 16.dp.toPx() * progress,
                                    depthEffect = true,
                                    chromaticAberration = true,
                                )
                            }
                        },
                        highlight = {
                            val progress = dampedDragAnimation.pressProgress
                            Highlight.Default.copy(alpha = lerp(0.45f, 1f, progress))
                        },
                        shadow = {
                            Shadow(alpha = dampedDragAnimation.pressProgress)
                        },
                        innerShadow = {
                            InnerShadow(
                                radius = 8.dp * dampedDragAnimation.pressProgress,
                                alpha = dampedDragAnimation.pressProgress,
                            )
                        },
                        layerBlock = {
                            scaleX = dampedDragAnimation.scaleX
                            scaleY = dampedDragAnimation.scaleY
                            val v = dampedDragAnimation.velocity / 10f
                            scaleX /= 1f - (v * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                            scaleY *= 1f - (v * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                        },
                        onDrawSurface = {
                            val progress = dampedDragAnimation.pressProgress
                            drawRect(
                                color = if (!isDark) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.10f),
                                alpha = 1f - progress,
                            )
                            drawRect(Color.Black.copy(alpha = 0.03f * progress))
                        },
                    )
                    .height(56.dp)
                    .width(tabWidthDp),
            )
        }
    }
}
