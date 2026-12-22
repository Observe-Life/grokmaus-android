package com.grokmaus.android.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transformLatest

/** 流式回复的节流窗口（毫秒）。 */
const val STREAM_THROTTLE_MS = 60L

/**
 * 流式回复前沿节流（B8）：首值立即发射并占住窗口；窗口内到来的增量不丢弃，等窗口走完
 * 作为尾沿补发，终值必达。判定逻辑为纯函数（显式传 now），便于 JVM 单测；
 * Compose 侧经 [throttledLeading] 算子编排（窗口内新增值会取消等待中的尾沿延迟，改以最新值重判）。
 */
class StreamingThrottle(private val intervalMs: Long) {
    private var lastEmitAt = Long.MIN_VALUE

    /**
     * true：立即发射（首值或距上次发射已过窗口）。
     * false：窗口未过，调用方等满窗口后作尾沿补发，再调 [completeTrailingEmission] 重开窗口。
     */
    fun tryBeginEmission(now: Long): Boolean {
        if (lastEmitAt != Long.MIN_VALUE && now - lastEmitAt < intervalMs) return false
        lastEmitAt = now
        return true
    }

    /** 尾沿补发落定（或 bypass 直发）后，以发射时刻重新起算窗口。 */
    fun completeTrailingEmission(now: Long) {
        lastEmitAt = now
    }
}

/**
 * 前沿节流 Flow 算子（B8 编排层抽取，可 JVM 虚拟时间单测）：首值立即发射并占住窗口；
 * 窗口内的后续值不丢弃，等窗口走完作尾沿补发，终值必达。[bypass] 的值（如清空信号）
 * 立即发射并重开窗口，下一增量不受旧窗口约束。[clock] 由调用方注入（Android 侧传
 * SystemClock.elapsedRealtime 单调钟）。
 *
 * B9：编排用 [transformLatest] 而非 flow{} 内 collectLatest——collectLatest 的 action 跑在
 * 子协程，对 flow{} 构造器的 SafeCollector emit 会触发 "Emission from another coroutine"
 * 不变量异常；transformLatest 的子协程发射经内部 channel 合并到收集协程，是该场景的官方写法，
 * 不变量合规。节流状态按「算子应用」持有一份：ChatScreen 侧 LaunchedEffect 每次重建链路
 * 即新开一份，单测各自独立收集，均不跨收集复用。
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun <T> Flow<T>.throttledLeading(
    intervalMs: Long,
    clock: () -> Long,
    bypass: (T) -> Boolean = { false },
): Flow<T> {
    val throttle = StreamingThrottle(intervalMs)
    return transformLatest { value ->
        if (bypass(value)) {
            emit(value)
            throttle.completeTrailingEmission(clock())
        } else if (throttle.tryBeginEmission(clock())) {
            emit(value)
            delay(intervalMs)
        } else {
            delay(intervalMs)
            emit(value)
            throttle.completeTrailingEmission(clock())
        }
    }
}
