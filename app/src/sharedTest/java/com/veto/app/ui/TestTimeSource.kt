package com.veto.app.ui

import com.veto.app.util.TimeSource

/** Relógio controlado manualmente pelos testes. */
class TestTimeSource(private var now: Long = 0L) : TimeSource {
    override fun currentTimeMillis(): Long = now
    fun setCurrentTime(time: Long) { now = time }
    fun advanceTimeBy(millis: Long) { now += millis }
}
