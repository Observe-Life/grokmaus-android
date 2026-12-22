package com.grokmaus.android

import com.grokmaus.android.ui.STREAM_THROTTLE_MS
import com.grokmaus.android.ui.StreamingThrottle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 流式回复前沿节流（B8）纯逻辑回归：首值立即发射、窗口内不丢增量、尾沿补发终值必达。 */
class StreamingThrottleTest {

    @Test
    fun `首值立即发射并占住窗口`() {
        val t = StreamingThrottle(STREAM_THROTTLE_MS)
        assertTrue(t.tryBeginEmission(0))
        // 窗口内的后续增量：不发射（等尾沿补发），也不重置窗口起点
        assertFalse(t.tryBeginEmission(30))
        assertFalse(t.tryBeginEmission(59))
    }

    @Test
    fun `窗口走完后的增量再次立即发射`() {
        val t = StreamingThrottle(STREAM_THROTTLE_MS)
        assertTrue(t.tryBeginEmission(0))
        assertFalse(t.tryBeginEmission(20))
        assertTrue(t.tryBeginEmission(60))
    }

    @Test
    fun `尾沿补发落定后重新起算窗口`() {
        val t = StreamingThrottle(STREAM_THROTTLE_MS)
        assertTrue(t.tryBeginEmission(0))
        assertFalse(t.tryBeginEmission(40))
        t.completeTrailingEmission(40)
        assertFalse(t.tryBeginEmission(80)) // 80-40=40 < 60，窗口未过
        assertTrue(t.tryBeginEmission(100)) // 100-40=60 >= 60
    }

    @Test
    fun `快速增量序列只在窗口边界发射且终值可补发`() {
        val t = StreamingThrottle(STREAM_THROTTLE_MS)
        // 对应 ChatScreen 的 due/trailing 双分支：20/40 在首值窗口内被尾沿吸收，
        // 60 距首值已满窗口走 due 分支，80/100 在其窗口内等尾沿。
        val arrivals = listOf(0L, 20L, 40L, 60L, 80L, 100L)
        val emitted = arrivals.filter { t.tryBeginEmission(it) }
        assertEquals(listOf(0L, 60L), emitted)
        // 序列结束：末值 100 属尾沿，补发落定后窗口重开（终值不丢）。
        t.completeTrailingEmission(100)
        assertTrue(t.tryBeginEmission(160))
    }
}
