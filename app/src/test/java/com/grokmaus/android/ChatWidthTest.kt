package com.grokmaus.android

import androidx.compose.ui.unit.dp
import com.grokmaus.android.ui.theme.MausDimens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 回答区加宽：列表非对称留白（左 4.4% / 右 10.6%，360dp 屏 ≈ 16/38dp）与气泡封顶 600dp 回归。 */
class ChatWidthTest {

    @Test
    fun chatListPadding_asymmetricRatiosMatchDesign() {
        // 360dp 屏：左 15.84→16dp，右 38.16dp（实测口径 16/38）
        assertEquals(16f, MausDimens.chatListPaddingStart(360.dp).value, 0.01f)
        assertEquals(38.16f, MausDimens.chatListPaddingEnd(360.dp).value, 0.01f)
        // 320dp 小屏：比例算出更小值时回落到 16/38 下限
        assertEquals(16f, MausDimens.chatListPaddingStart(320.dp).value, 0.01f)
        assertEquals(38f, MausDimens.chatListPaddingEnd(320.dp).value, 0.01f)
        // 大屏按比例放大
        assertEquals(44f, MausDimens.chatListPaddingStart(1000.dp).value, 0.01f)
        assertEquals(106f, MausDimens.chatListPaddingEnd(1000.dp).value, 0.01f)
    }

    @Test
    fun bubbleWidth_85PercentWith600DpCap() {
        // M8：测试直接调用生产函数（MausDimens.chatBubbleMaxWidth），ChatScreen 用同一份实现
        assertEquals(600f, MausDimens.ChatBubbleMaxWidthCap.value, 0.01f)

        // 360dp 屏：85% = 306dp，未触顶
        assertEquals(306f, MausDimens.chatBubbleMaxWidth(360.dp).value, 0.01f)

        // 800dp 大屏：85% = 680dp，封顶 600
        assertEquals(600f, MausDimens.chatBubbleMaxWidth(800.dp).value, 0.01f)

        // 小屏回落：320dp × 85% = 272dp
        assertEquals(272f, MausDimens.chatBubbleMaxWidth(320.dp).value, 0.01f)
    }

    @Test
    fun textColumnWidth_matchesDesignTarget306Dp() {
        // 方案目标：360dp 屏文本列 ≈306dp = 屏宽 − (16 + 38) 留白
        val column = 360f - MausDimens.chatListPaddingStart(360.dp).value - MausDimens.chatListPaddingEnd(360.dp).value
        assertTrue("column=$column", column in 305f..307f)
    }
}
