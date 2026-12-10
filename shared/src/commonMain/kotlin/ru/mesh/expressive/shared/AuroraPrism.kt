package ru.mesh.expressive.shared

import kotlin.math.PI
import kotlin.math.cos
import kotlin.random.Random

/** Geometry and bounded presentation values shared by Android and future iOS UI. */
object AuroraPrism {
    data class SkyStar(val x: Float, val y: Float, val brightness: Float, val twinkle: Boolean)

    /** Fixed offline starfield. The denser diagonal band is separate from the background stars. */
    fun skyStars(): List<SkyStar> {
        val random = Random(7040)
        return List(132) { i ->
            val x = random.nextFloat()
            val y = if (i < 96) random.nextFloat() else
                (.85f - .60f * x + (random.nextFloat() - .5f) * .28f).coerceIn(0f,1f)
            SkyStar(x,y,random.nextFloat(),i % 9 == 0)
        }
    }

    fun starOpacity(star: SkyStar, phase: Float): Float {
        val p = if (phase.isFinite()) phase.coerceIn(0f,1f) else 0f
        val wave = if (star.twinkle) (.82 + .18 * cos(2 * PI * p)).toFloat() else 1f
        return ((.14f + .72f * star.brightness) * wave).coerceIn(0f,1f)
    }

    fun elapsedFraction(remaining: Long, total: Long): Float = if (total <= 0L) 0f else
        (1.0 - remaining.coerceIn(0L,total).toDouble()/total.toDouble()).toFloat().coerceIn(0f,1f)

    fun wallpaperBlur(base: Float, extra: Int): Float =
        ((if (base.isFinite()) base.coerceIn(0f,40f) else 0f) + extra.coerceIn(0,40)).coerceAtMost(40f)

    /** Reserve vertical space for the optional additional action, including on landscape screens. */
    fun radialExtent(width: Float, height: Float): Float? =
        if (!width.isFinite() || !height.isFinite()) null else minOf(width,height-56f,360f).takeIf { it >= 320f }

    /** Ease-out for radial displacement, without overshoot or invalid geometry. */
    fun reveal(progress: Float): Float {
        val p = if (progress.isFinite()) progress.coerceIn(0f,1f) else 0f
        return 1f-(1f-p)*(1f-p)
    }
}
