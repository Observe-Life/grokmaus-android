package com.grokmaus.android.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object MausDimens {
    val ScreenHorizontal = 16.dp
    val TopFloatingBarHeight = 44.dp
    val TopBarVerticalPadding = 10.dp
    val SectionSpacing = 18.dp

    val ChatListTopClearance = 88.dp
    val ChatListBottomClearance = 16.dp

    // Strict 4-tier corner radius hierarchy
    val RadiusPill = 999.dp
    val RadiusContainer = 20.dp
    val RadiusItem = 12.dp
    val RadiusSmall = 8.dp

    val BubbleCorner = RadiusContainer
    val BubbleGroupedCorner = RadiusSmall
    val CardCorner = RadiusContainer

    val MenuCorner = RadiusContainer
    val PopupShadowCanvasPadding = 28.dp
    val MenuBorderWidth = 0.5.dp
    val MenuDropdownVerticalGap = 10.dp
    val PopupSafeMargin = 16.dp

    // 回答区加宽：气泡宽度封顶（原 320dp → 600dp，比例上限 78% → 85%）
    val ChatBubbleMaxWidthCap = 600.dp

    // 气泡宽度公式（ChatScreen 与 ChatWidthTest 共用一份实现，防止测试自证）
    fun chatBubbleMaxWidth(screenWidthDp: Dp): Dp =
        (screenWidthDp * 0.85f).coerceAtMost(ChatBubbleMaxWidthCap)

    // 聊天列表非对称留白：左 4.4% / 右 10.6% 屏宽（360dp 屏 ≈ 16dp / 38dp）
    fun chatListPaddingStart(screenWidthDp: Dp): Dp = (screenWidthDp * 0.044f).coerceAtLeast(16.dp)
    fun chatListPaddingEnd(screenWidthDp: Dp): Dp = (screenWidthDp * 0.106f).coerceAtLeast(38.dp)
}

object MausMotion {
    val PageTransitionEasing = CubicBezierEasing(0.18f, 0.90f, 0.20f, 1.0f)
    const val PageEnterDurationMs = 320
    const val PageExitDurationMs = 300
    const val PageTransitionDurationMs = 320
    const val PageFadeDurationMs = 240

    val MenuSpring = spring<Float>(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMediumLow
    )

    val ButtonSpring = spring<Float>(
        dampingRatio = 0.72f,
        stiffness = Spring.StiffnessMedium
    )
}
