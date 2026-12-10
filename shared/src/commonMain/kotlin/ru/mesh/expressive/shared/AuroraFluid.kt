package ru.mesh.expressive.shared

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI

enum class IslandMode { HIDDEN, OFFLINE, SYNC, MARK, TIMER }
object AuroraFluid {
    fun radialAvailable(width: Float, fontScale: Float): Boolean = width.isFinite() && width >= 320f && fontScale.isFinite() && fontScale in 0.5f..1.3f
    fun radialPoint(index: Int, count: Int = 4): Pair<Float, Float> {
        require(count in 2..4 && index in 0 until count)
        val angle = -PI / 2 + index * 2 * PI / count
        return cos(angle).toFloat() to sin(angle).toFloat()
    }
    fun island(offline: Boolean, refreshing: Boolean, timer: Boolean, newMark: Boolean = false): IslandMode = when {
        offline -> IslandMode.OFFLINE
        refreshing -> IslandMode.SYNC
        newMark -> IslandMode.MARK
        timer -> IslandMode.TIMER
        else -> IslandMode.HIDDEN
    }
    fun recentMark(eventAccount: String, currentAccount: String, eventMillis: Long, nowMillis: Long): Boolean =
        eventAccount.isNotBlank() && eventAccount == currentAccount && eventMillis >= 0L && nowMillis >= eventMillis && nowMillis - eventMillis < 12_000L
    fun clock(seconds: Long): String {
        val safe = seconds.coerceIn(0L, 86399L)
        return "${(safe/60).toString().padStart(2,'0')}:${(safe%60).toString().padStart(2,'0')}"
    }
    fun duration(base: Int, speed: Int): Int = (base.coerceIn(0, 10000)*100 / speed.coerceIn(50,150))
    fun focusBlocks(order: List<String>, focus: Boolean): List<String> =
        if (focus) order.filterNot { it in setOf("RECENT_MARKS", "SERVICES", "VACATIONS") } else order
    fun wallpaperPalette(preset: String): List<Long> = when(preset) {
        "space" -> listOf(0xFF080C24,0xFF241653,0xFF7657C4,0xFF126C84)
        "flow" -> listOf(0xFF151B46,0xFF6047AC,0xFFA888F5,0xFF158B92)
        "waves" -> listOf(0xFF0D1734,0xFF453A88,0xFFB29CEC,0xFF297B9E)
        else -> listOf(0xFF1E2A44,0xFF6666A3,0xFFA9B9E4,0xFF63A9A1)
    }
    fun preset(value: String): String = value.takeIf { it in listOf("space", "flow", "waves", "ambient") }.orEmpty()
}

/** All controls are bounded before storage and before calculating an animation. */
data class MotionTuning(val speed: Int = 100, val spring: Int = 40, val depth: Int = 25) {
    fun sanitized() = MotionTuning(speed.coerceIn(50,150),spring.coerceIn(0,100),depth.coerceIn(0,100))
    fun pressedScale(base: Float): Float {
        if (!base.isFinite()) return 1f
        return (1f - (1f - base.coerceIn(.9f,1f)) * (sanitized().depth / 25f)).coerceIn(.9f,1f)
    }
    fun duration(base: Int) = AuroraFluid.duration(base,sanitized().speed)
}
