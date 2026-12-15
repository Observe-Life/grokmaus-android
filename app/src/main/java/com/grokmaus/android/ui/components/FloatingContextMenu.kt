package com.grokmaus.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.grokmaus.android.data.OFFICIAL_REACTIONS
import com.grokmaus.android.ui.theme.MausDimens
import com.grokmaus.android.ui.theme.MausMotion
import kotlin.math.roundToInt

data class FloatingMenuAction(
    val icon: ImageVector? = null,
    val label: String,
    val tint: Color? = null,
    val subtitle: String? = null,
    val trailingChecked: Boolean? = null,
    val sectionHeader: String? = null,
    val onClick: () -> Unit
)

enum class AnchorHorizontalAlign {
    START,
    CENTER,
    END
}

data class PopupPlacement(
    val offset: IntOffset,
    val expandUpward: Boolean,
    val pivotXFraction: Float
)

/**
 * Computes finger-anchored popup placement.
 * When [shadowPaddingPx] > 0, [popupSize] includes the outer transparent shadow canvas, while
 * clamping and anchoring operate on the visible card bounds so the card sits cleanly inside safe margins.
 */
fun computeFingerPopupPlacement(
    anchor: IntOffset,
    windowSize: IntSize,
    popupSize: IntSize,
    safeMarginPx: Int,
    topInsetPx: Int = 0,
    gapPx: Int = 24,
    shadowPaddingPx: Int = 0
): PopupPlacement {
    val cardWidth = (popupSize.width - shadowPaddingPx * 2).coerceAtLeast(1)
    val cardHeight = (popupSize.height - shadowPaddingPx * 2).coerceAtLeast(1)

    val maxX = (windowSize.width - cardWidth - safeMarginPx).coerceAtLeast(safeMarginPx)
    val rawX = anchor.x - cardWidth / 2
    val cardX = rawX.coerceIn(safeMarginPx, maxX)

    val pivotX = ((anchor.x - cardX).toFloat() / cardWidth.toFloat()).coerceIn(0.15f, 0.85f)

    val minY = safeMarginPx + topInsetPx
    val maxY = (windowSize.height - cardHeight - safeMarginPx).coerceAtLeast(minY)
    val spaceBelow = windowSize.height - safeMarginPx - (anchor.y + gapPx)
    val spaceAbove = (anchor.y - gapPx) - minY
    val expandUpward = spaceBelow < cardHeight && spaceAbove >= spaceBelow

    val rawY = if (expandUpward) {
        anchor.y - gapPx - cardHeight
    } else {
        anchor.y + gapPx
    }
    val cardY = rawY.coerceIn(minY, maxY)

    return PopupPlacement(
        offset = IntOffset(cardX - shadowPaddingPx, cardY - shadowPaddingPx),
        expandUpward = expandUpward,
        pivotXFraction = pivotX
    )
}

/**
 * Computes button-anchored dropdown popup placement with [shadowPaddingPx] unclipped shadow allowance.
 */
fun computeAnchoredDropPlacement(
    anchorBounds: IntRect,
    windowSize: IntSize,
    popupSize: IntSize,
    safeMarginPx: Int,
    topInsetPx: Int = 0,
    gapPx: Int = 20,
    shadowPaddingPx: Int = 0,
    preferUpward: Boolean = false,
    horizontalAlign: AnchorHorizontalAlign = AnchorHorizontalAlign.START
): PopupPlacement {
    val cardWidth = (popupSize.width - shadowPaddingPx * 2).coerceAtLeast(1)
    val cardHeight = (popupSize.height - shadowPaddingPx * 2).coerceAtLeast(1)

    val maxX = (windowSize.width - cardWidth - safeMarginPx).coerceAtLeast(safeMarginPx)
    val rawX = when (horizontalAlign) {
        AnchorHorizontalAlign.START -> anchorBounds.left
        AnchorHorizontalAlign.CENTER -> anchorBounds.left + (anchorBounds.width - cardWidth) / 2
        AnchorHorizontalAlign.END -> anchorBounds.right - cardWidth
    }
    val cardX = rawX.coerceIn(safeMarginPx, maxX)

    val anchorCenterX = anchorBounds.left + anchorBounds.width / 2
    val pivotX = ((anchorCenterX - cardX).toFloat() / cardWidth.toFloat()).coerceIn(0.12f, 0.88f)

    val minY = safeMarginPx + topInsetPx
    val maxY = (windowSize.height - cardHeight - safeMarginPx).coerceAtLeast(minY)
    val spaceBelow = windowSize.height - safeMarginPx - (anchorBounds.bottom + gapPx)
    val spaceAbove = (anchorBounds.top - gapPx) - minY

    val expandUpward = if (preferUpward) {
        spaceAbove >= cardHeight || spaceAbove >= spaceBelow
    } else {
        spaceBelow < cardHeight && spaceAbove > spaceBelow
    }

    val cardY = if (expandUpward) {
        (anchorBounds.top - gapPx - cardHeight).coerceIn(minY, maxY)
    } else {
        (anchorBounds.bottom + gapPx).coerceIn(minY, maxY)
    }

    return PopupPlacement(
        offset = IntOffset(cardX - shadowPaddingPx, cardY - shadowPaddingPx),
        expandUpward = expandUpward,
        pivotXFraction = pivotX
    )
}

class FingerPopupPositionProvider(
    private val anchorWindowOffset: IntOffset,
    private val safeMarginPx: Int,
    private val topInsetPx: Int,
    private val gapPx: Int,
    private val shadowPaddingPx: Int,
    private val onPlacementResolved: (PopupPlacement) -> Unit
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val placement = computeFingerPopupPlacement(
            anchor = anchorWindowOffset,
            windowSize = windowSize,
            popupSize = popupContentSize,
            safeMarginPx = safeMarginPx,
            topInsetPx = topInsetPx,
            gapPx = gapPx,
            shadowPaddingPx = shadowPaddingPx
        )
        onPlacementResolved(placement)
        return placement.offset
    }
}

private class AnchoredDropPositionProvider(
    private val anchorWindowBounds: IntRect,
    private val safeMarginPx: Int,
    private val topInsetPx: Int,
    private val gapPx: Int,
    private val shadowPaddingPx: Int,
    private val preferUpward: Boolean,
    private val horizontalAlign: AnchorHorizontalAlign,
    private val onPlacementResolved: (PopupPlacement) -> Unit
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val effectiveAnchor = if (anchorWindowBounds.width > 0 || anchorWindowBounds.height > 0) {
            anchorWindowBounds
        } else {
            anchorBounds
        }
        val placement = computeAnchoredDropPlacement(
            anchorBounds = effectiveAnchor,
            windowSize = windowSize,
            popupSize = popupContentSize,
            safeMarginPx = safeMarginPx,
            topInsetPx = topInsetPx,
            gapPx = gapPx,
            shadowPaddingPx = shadowPaddingPx,
            preferUpward = preferUpward,
            horizontalAlign = horizontalAlign
        )
        onPlacementResolved(placement)
        return placement.offset
    }
}

/**
 * Non-reactive holder so PopupPositionProvider updates pivot/direction without triggering
 * a second composition pass (eliminates first-frame flicker on popup open).
 */
private class PlacementHolder(var value: PopupPlacement)

/**
 * Hardware-accelerated continuous Gaussian shadow inside [MausDimens.PopupShadowCanvasPadding] (28dp)
 * with Popup clipping disabled, giving uniform radial feathering without concentric bands or corners.
 */
fun Modifier.softFloatingShadow(
    cornerRadius: Dp,
    isDarkTheme: Boolean
): Modifier = this.shadow(
    elevation = if (isDarkTheme) 12.dp else 9.dp,
    shape = RoundedCornerShape(cornerRadius),
    clip = false,
    ambientColor = Color.Black.copy(alpha = if (isDarkTheme) 0.52f else 0.16f),
    spotColor = Color.Black.copy(alpha = if (isDarkTheme) 0.62f else 0.22f)
)

fun Modifier.fingerLongPressClickable(
    onClick: () -> Unit,
    onLongPress: (windowOffset: IntOffset) -> Unit
): Modifier = composed {
    val currentClick by rememberUpdatedState(onClick)
    val currentLongPress by rememberUpdatedState(onLongPress)
    var boxWindowPos by remember { mutableStateOf(Offset.Zero) }
    val view = LocalView.current
    val hapticsEnabled = LocalMausHapticsEnabled.current

    this
        .onGloballyPositioned { coords ->
            boxWindowPos = coords.positionInWindow()
        }
        .pointerInput(Unit) {
            detectTapGestures(
                onTap = { currentClick() },
                onLongPress = { localOffset ->
                    performMausHaptic(view, hapticsEnabled, heavy = true)
                    currentLongPress(
                        IntOffset(
                            (boxWindowPos.x + localOffset.x).roundToInt(),
                            (boxWindowPos.y + localOffset.y).roundToInt()
                        )
                    )
                }
            )
        }
}

/**
 * Tap-only gesture recognizer that preserves nested long-press (e.g. SelectionContainer text drag).
 */
fun Modifier.fingerTapClickable(
    onTap: (windowOffset: IntOffset) -> Unit
): Modifier = composed {
    val currentTap by rememberUpdatedState(onTap)
    var boxWindowPos by remember { mutableStateOf(Offset.Zero) }

    this
        .onGloballyPositioned { coords ->
            boxWindowPos = coords.positionInWindow()
        }
        .pointerInput(Unit) {
            detectTapGestures(
                onTap = { localOffset ->
                    currentTap(
                        IntOffset(
                            (boxWindowPos.x + localOffset.x).roundToInt(),
                            (boxWindowPos.y + localOffset.y).roundToInt()
                        )
                    )
                }
            )
        }
}

@Composable
fun AnchoredActionMenu(
    anchorOffset: IntOffset,
    onDismiss: () -> Unit,
    actions: List<FloatingMenuAction>,
    headerTitle: String? = null,
    headerSubtitle: String? = null,
    menuWidth: Dp = 196.dp
) {
    val density = LocalDensity.current
    val safeMarginPx = with(density) { MausDimens.PopupSafeMargin.roundToPx() }
    val topInsetPx = with(density) { 42.dp.roundToPx() }
    val gapPx = with(density) { 12.dp.roundToPx() }
    val shadowPaddingPx = with(density) { MausDimens.PopupShadowCanvasPadding.roundToPx() }

    val frozenAnchor = remember { anchorOffset }
    val placementHolder = remember(frozenAnchor) {
        PlacementHolder(PopupPlacement(frozenAnchor, expandUpward = false, pivotXFraction = 0.5f))
    }
    val scaleAnim = remember { Animatable(0.95f) }
    LaunchedEffect(Unit) {
        scaleAnim.animateTo(1f, tween(130, easing = MausMotion.PageTransitionEasing))
    }

    val provider = remember(frozenAnchor, safeMarginPx, topInsetPx, gapPx, shadowPaddingPx) {
        FingerPopupPositionProvider(
            anchorWindowOffset = frozenAnchor,
            safeMarginPx = safeMarginPx,
            topInsetPx = topInsetPx,
            gapPx = gapPx,
            shadowPaddingPx = shadowPaddingPx,
            onPlacementResolved = { placementHolder.value = it }
        )
    }

    val surfaceColor = MaterialTheme.colorScheme.surface
    val isDark = surfaceColor.luminance() < 0.5f
    val borderColor = if (isDark) Color(0x28FFFFFF) else Color(0x16000000)
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant

    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true, clippingEnabled = false)
    ) {
        Box(
            modifier = Modifier.padding(MausDimens.PopupShadowCanvasPadding)
        ) {
            Surface(
                shape = RoundedCornerShape(MausDimens.MenuCorner),
                color = surfaceColor,
                shadowElevation = 0.dp,
                tonalElevation = 0.dp,
                border = BorderStroke(MausDimens.MenuBorderWidth, borderColor),
                modifier = Modifier
                    .width(menuWidth)
                    .graphicsLayer {
                        val s = scaleAnim.value
                        val pl = placementHolder.value
                        scaleX = s
                        scaleY = s
                        clip = false
                        transformOrigin = TransformOrigin(
                            pl.pivotXFraction,
                            if (pl.expandUpward) 1f else 0f
                        )
                    }
                    .softFloatingShadow(MausDimens.MenuCorner, isDark)
            ) {
                MenuActionColumn(
                    actions = actions,
                    headerTitle = headerTitle,
                    headerSubtitle = headerSubtitle,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    onDismiss = onDismiss
                )
            }
        }
    }
}

@Composable
fun AnchoredDropPopup(
    anchorBounds: IntRect,
    onDismiss: () -> Unit,
    actions: List<FloatingMenuAction>,
    preferUpward: Boolean = false,
    horizontalAlign: AnchorHorizontalAlign = AnchorHorizontalAlign.START,
    menuWidth: Dp = 204.dp,
    maxMenuHeight: Dp = 320.dp,
    headerTitle: String? = null,
    followAnchor: Boolean = false
) {
    val density = LocalDensity.current
    val safeMarginPx = with(density) { MausDimens.PopupSafeMargin.roundToPx() }
    val topInsetPx = with(density) { 42.dp.roundToPx() }
    val gapPx = with(density) { MausDimens.MenuDropdownVerticalGap.roundToPx() }
    val shadowPaddingPx = with(density) { MausDimens.PopupShadowCanvasPadding.roundToPx() }

    val resolvedAnchor = if (followAnchor) anchorBounds else remember { anchorBounds }
    val placementHolder = remember {
        PlacementHolder(
            PopupPlacement(
                offset = IntOffset(resolvedAnchor.left, resolvedAnchor.bottom),
                expandUpward = preferUpward,
                pivotXFraction = 0.5f
            )
        )
    }
    val scaleAnim = remember { Animatable(0.95f) }
    LaunchedEffect(Unit) {
        scaleAnim.animateTo(1f, tween(130, easing = MausMotion.PageTransitionEasing))
    }

    val provider = remember(resolvedAnchor, safeMarginPx, topInsetPx, gapPx, shadowPaddingPx, preferUpward, horizontalAlign) {
        AnchoredDropPositionProvider(
            anchorWindowBounds = resolvedAnchor,
            safeMarginPx = safeMarginPx,
            topInsetPx = topInsetPx,
            gapPx = gapPx,
            shadowPaddingPx = shadowPaddingPx,
            preferUpward = preferUpward,
            horizontalAlign = horizontalAlign,
            onPlacementResolved = { placementHolder.value = it }
        )
    }

    val surfaceColor = MaterialTheme.colorScheme.surface
    val isDark = surfaceColor.luminance() < 0.5f
    val borderColor = if (isDark) Color(0x28FFFFFF) else Color(0x16000000)
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant

    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true, clippingEnabled = false)
    ) {
        Box(
            modifier = Modifier.padding(MausDimens.PopupShadowCanvasPadding)
        ) {
            Surface(
                shape = RoundedCornerShape(MausDimens.MenuCorner),
                color = surfaceColor,
                shadowElevation = 0.dp,
                tonalElevation = 0.dp,
                border = BorderStroke(MausDimens.MenuBorderWidth, borderColor),
                modifier = Modifier
                    .width(menuWidth)
                    .graphicsLayer {
                        val s = scaleAnim.value
                        val pl = placementHolder.value
                        scaleX = s
                        scaleY = s
                        clip = false
                        transformOrigin = TransformOrigin(
                            pl.pivotXFraction,
                            if (pl.expandUpward) 1f else 0f
                        )
                    }
                    .softFloatingShadow(MausDimens.MenuCorner, isDark)
            ) {
                MenuActionColumn(
                    actions = actions,
                    headerTitle = headerTitle,
                    headerSubtitle = null,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    maxListHeight = maxMenuHeight,
                    onDismiss = onDismiss
                )
            }
        }
    }
}

@Composable
private fun MenuActionColumn(
    actions: List<FloatingMenuAction>,
    headerTitle: String?,
    headerSubtitle: String?,
    primaryText: Color,
    secondaryText: Color,
    maxListHeight: Dp = 360.dp,
    onDismiss: () -> Unit
) {
    val activeItemBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)

    Column(
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (!headerTitle.isNullOrBlank()) {
            val hasSubtitle = !headerSubtitle.isNullOrBlank()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = 12.dp,
                        vertical = if (hasSubtitle) 7.dp else 5.dp
                    )
            ) {
                Text(
                    text = headerTitle,
                    color = if (hasSubtitle) primaryText else secondaryText,
                    fontSize = if (hasSubtitle) 14.5.sp else 12.sp,
                    lineHeight = if (hasSubtitle) 20.sp else 16.sp,
                    fontWeight = if (hasSubtitle) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (hasSubtitle) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = headerSubtitle.orEmpty(),
                        color = secondaryText,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        val view = LocalView.current
        val hapticsEnabled = LocalMausHapticsEnabled.current

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxListHeight)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            actions.forEachIndexed { idx, action ->
                if (!action.sectionHeader.isNullOrBlank()) {
                    Text(
                        text = action.sectionHeader,
                        color = secondaryText.copy(alpha = 0.85f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = if (idx == 0) 4.dp else 10.dp,
                            bottom = 2.dp
                        )
                    )
                }
                val isSelected = action.trailingChecked == true
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(MausDimens.RadiusItem))
                        .background(if (isSelected) activeItemBg else Color.Transparent)
                        .clickable {
                            performMausHaptic(view, hapticsEnabled, heavy = false)
                            onDismiss()
                            action.onClick()
                        }
                        .padding(horizontal = 12.dp, vertical = 12.5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (action.icon != null) {
                        Icon(
                            imageVector = action.icon,
                            contentDescription = null,
                            tint = action.tint ?: primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = action.label,
                            color = action.tint ?: primaryText,
                            fontSize = 15.sp,
                            lineHeight = 21.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!action.subtitle.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = action.subtitle,
                                color = secondaryText.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (isSelected) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = primaryText,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AnchoredMessageReactionMenu(
    anchorOffset: IntOffset,
    myReaction: String?,
    copyableText: String,
    isBotMessage: Boolean,
    isSpeakingThis: Boolean,
    onDismiss: () -> Unit,
    onSelectEmoji: (String) -> Unit,
    onFreeCopy: () -> Unit,
    onCopy: () -> Unit,
    onQuoteReply: () -> Unit,
    onToggleSpeak: () -> Unit
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val hapticsEnabled = LocalMausHapticsEnabled.current
    val safeMarginPx = with(density) { MausDimens.PopupSafeMargin.roundToPx() }
    val topInsetPx = with(density) { 42.dp.roundToPx() }
    val gapPx = with(density) { 14.dp.roundToPx() }
    val shadowPaddingPx = with(density) { MausDimens.PopupShadowCanvasPadding.roundToPx() }
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }

    val frozenAnchor = remember { anchorOffset }
    val alignEnd = frozenAnchor.x > screenWidthPx / 2

    val placementHolder = remember(frozenAnchor) {
        PlacementHolder(PopupPlacement(frozenAnchor, expandUpward = false, pivotXFraction = 0.5f))
    }
    val scaleAnim = remember { Animatable(0.95f) }
    LaunchedEffect(Unit) {
        scaleAnim.animateTo(1f, tween(130, easing = MausMotion.PageTransitionEasing))
    }

    val provider = remember(frozenAnchor, safeMarginPx, topInsetPx, gapPx, shadowPaddingPx) {
        FingerPopupPositionProvider(
            anchorWindowOffset = frozenAnchor,
            safeMarginPx = safeMarginPx,
            topInsetPx = topInsetPx,
            gapPx = gapPx,
            shadowPaddingPx = shadowPaddingPx,
            onPlacementResolved = { placementHolder.value = it }
        )
    }

    val surfaceColor = MaterialTheme.colorScheme.surface
    val isDark = surfaceColor.luminance() < 0.5f
    val borderColor = if (isDark) Color(0x28FFFFFF) else Color(0x16000000)
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant
    val softSurface = MaterialTheme.colorScheme.surfaceVariant

    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true, clippingEnabled = false)
    ) {
        Box(
            modifier = Modifier.padding(MausDimens.PopupShadowCanvasPadding)
        ) {
            Column(
                horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.graphicsLayer {
                    val s = scaleAnim.value
                    val pl = placementHolder.value
                    scaleX = s
                    scaleY = s
                    clip = false
                    transformOrigin = TransformOrigin(
                        pl.pivotXFraction,
                        if (pl.expandUpward) 1f else 0f
                    )
                }
            ) {
                // Top Emoji Reaction Strip (Continuous hardware shadow, zero flicker)
                Surface(
                    shape = RoundedCornerShape(MausDimens.RadiusPill),
                    color = surfaceColor,
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp,
                    border = BorderStroke(MausDimens.MenuBorderWidth, borderColor),
                    modifier = Modifier.softFloatingShadow(MausDimens.RadiusPill, isDark)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OFFICIAL_REACTIONS.forEach { emoji ->
                            val selected = myReaction == emoji
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) softSurface else Color.Transparent)
                                    .border(
                                        width = if (selected) 1.dp else 0.dp,
                                        color = if (selected) primaryText.copy(alpha = 0.28f) else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        performMausHaptic(view, hapticsEnabled, heavy = false)
                                        onDismiss()
                                        onSelectEmoji(emoji)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = emoji, fontSize = 19.sp)
                            }
                        }
                    }
                }

                // Vertical Action Menu Card (No dark backdrop, no dividers, continuous shadow)
                if (copyableText.isNotEmpty()) {
                    val actions = buildList {
                        add(
                            FloatingMenuAction(
                                icon = Icons.Outlined.TextFields,
                                label = "自由复制",
                                onClick = onFreeCopy
                            )
                        )
                        add(
                            FloatingMenuAction(
                                icon = Icons.Outlined.ContentCopy,
                                label = "复制全文",
                                onClick = onCopy
                            )
                        )
                        add(
                            FloatingMenuAction(
                                icon = Icons.AutoMirrored.Outlined.Reply,
                                label = "引用回复",
                                onClick = onQuoteReply
                            )
                        )
                        if (isBotMessage) {
                            add(
                                FloatingMenuAction(
                                    icon = if (isSpeakingThis) Icons.Outlined.StopCircle else Icons.AutoMirrored.Outlined.VolumeUp,
                                    label = if (isSpeakingThis) "停止朗读" else "语音朗读",
                                    onClick = onToggleSpeak
                                )
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(MausDimens.MenuCorner),
                        color = surfaceColor,
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp,
                        border = BorderStroke(MausDimens.MenuBorderWidth, borderColor),
                        modifier = Modifier
                            .width(184.dp)
                            .softFloatingShadow(MausDimens.MenuCorner, isDark)
                    ) {
                        MenuActionColumn(
                            actions = actions,
                            headerTitle = null,
                            headerSubtitle = null,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            onDismiss = onDismiss
                        )
                    }
                }
            }
        }
    }
}
