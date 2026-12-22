package com.grokmaus.android

import com.grokmaus.android.ui.throttledLeading
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** 前沿节流 Flow 算子编排层回归（第 4 轮复审 N2）：虚拟时间驱动，clock 注入 testScheduler.currentTime。 */
class StreamingThrottleFlowTest {

    @Test
    fun rapidSequence_emitsOnlyAtWindowBoundaries_finalValueAlwaysArrives() = runTest {
        val emitted = mutableListOf<Int>()
        // 每 20ms 一个增量，窗口 60ms：应只在窗口边界发射（t0/t60/t120/t180），终值必达。
        flow {
            repeat(10) { emit(it); delay(20) }
        }.throttledLeading(60, clock = { testScheduler.currentTime })
            .collect { emitted.add(it) }
        assertEquals(listOf(0, 3, 6, 9), emitted)
    }

    @Test
    fun burst_emitsFirstValue_thenTrailingFlush_thenLaterValuesNormally() = runTest {
        val emitted = mutableListOf<Int>()
        flow {
            emit(1); emit(2) // 同一时刻连发：首值立即发，次值走尾沿补发
            delay(100)
            emit(3) // 距尾沿 40ms < 60ms：仍走尾沿补发
        }.throttledLeading(60, clock = { testScheduler.currentTime })
            .collect { emitted.add(it) }
        assertEquals(listOf(1, 2, 3), emitted)
    }

    @Test
    fun bypass_valuesEmitImmediatelyWithoutThrottling() = runTest {
        val emitted = mutableListOf<Int?>()
        flow {
            emit(1); emit(null); emit(2) // 同一时刻：1 发射、null 清空旁路、2 尾沿补发
            delay(200)
            emit(null) // 清空信号必达，不被窗口吞掉
        }.throttledLeading(60, clock = { testScheduler.currentTime }, bypass = { it == null })
            .collect { emitted.add(it) }
        assertEquals(listOf<Int?>(1, null, 2, null), emitted)
    }
}
