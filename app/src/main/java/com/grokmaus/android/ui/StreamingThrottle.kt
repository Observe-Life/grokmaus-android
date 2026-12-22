package com.grokmaus.android.ui

/** 流式回复的节流窗口（毫秒）。 */
const val STREAM_THROTTLE_MS = 60L

/**
 * 流式回复前沿节流（B8）：首值立即发射并占住窗口；窗口内到来的增量不丢弃，等窗口走完
 * 作为尾沿补发，终值必达。判定逻辑为纯函数（显式传 now），便于 JVM 单测；
 * Compose 侧用 collectLatest 配合（新增量会取消等待中的尾沿延迟，改以最新值重判）。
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

    /** 尾沿补发落定，以发射时刻重新起算窗口。 */
    fun completeTrailingEmission(now: Long) {
        lastEmitAt = now
    }
}
