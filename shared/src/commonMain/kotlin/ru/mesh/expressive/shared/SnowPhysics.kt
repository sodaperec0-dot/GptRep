package ru.mesh.expressive.shared

import kotlin.math.*
import kotlin.random.Random

/** Stable keys preserve the four original saved modes. Speeds are dp/s. */
enum class SnowProfile(val key: String, val title: String, val count: Int, val speed: Float, val wind: Float, val scale: Float) {
    HEADER("HEADER", "Снег в шапке", 28, 30f, 4f, 1f),
    BACKGROUND("BACKGROUND", "Классический снег", 100, 52f, 12f, 1f),
    BLIZZARD("BLIZZARD", "Метель", 320, 170f, 115f, .8f),
    CUSTOM("CUSTOM", "Свой режим", 60, 65f, 25f, 1f),
    FLURRY("FLURRY", "Лёгкие хлопья", 65, 24f, -8f, 1.3f),
    POWDER("POWDER", "Снежная пыль", 420, 82f, 36f, .45f),
    BIG_FLAKES("BIG_FLAKES", "Крупные снежинки", 90, 36f, 5f, 2.2f),
    SPACE("SPACE", "Звёздная пыль", 180, 18f, 10f, .65f),
    FIREFLIES("FIREFLIES", "Светлячки", 100, -22f, 12f, 1.2f),
    RAIN("RAIN", "Ледяной дождь", 260, 235f, 55f, .75f);
    companion object { fun fromKey(key: String) = entries.firstOrNull { it.key == key } ?: HEADER }
}

enum class SnowParticleShape(val key: String, val title: String) {
    CIRCLE("CIRCLE", "Круг"), SNOWFLAKE("SNOWFLAKE", "Снежинка"), STAR("STAR", "Звезда"),
    DIAMOND("DIAMOND", "Кристалл"), SPARK("SPARK", "Искра"), STREAK("STREAK", "Штрих"),
    MIXED("MIXED", "Смешанные");
    companion object { fun fromKey(key: String) = entries.firstOrNull { it.key == key } ?: CIRCLE }
}

data class SnowAppearance(val opacity: Float = .8f, val sway: Float = 12f, val spin: Float = 1f, val palette: String = "AUTO", val glow: Boolean = false) {
    fun normalized() = copy(opacity = SnowPhysics.finite(opacity, .8f, .1f, 1f), sway = SnowPhysics.finite(sway, 12f, 0f, 60f), spin = SnowPhysics.finite(spin, 1f, 0f, 3f), palette = palette.takeIf { it in palettes } ?: "AUTO")
    fun encode(): String = normalized().let { "${it.opacity}|${it.sway}|${it.spin}|${it.palette}|${it.glow}" }
    companion object {
        val palettes = listOf("AUTO", "WHITE", "ICE", "AURORA", "GOLD")
        fun decode(raw: String): SnowAppearance {
            val p = raw.split('|'); if (p.size != 5) return SnowAppearance()
            return SnowAppearance(p[0].toFloatOrNull() ?: .8f, p[1].toFloatOrNull() ?: 12f, p[2].toFloatOrNull() ?: 1f, p[3], p[4] == "true").normalized()
        }
    }
}

data class SnowSeed(val x: Float, val y: Float, val radius: Float, val speedFactor: Float, val windFactor: Float, val phase: Float, val rotation: Float, val alpha: Float)
data class SnowPoint(val x: Float, val y: Float)
object SnowPhysics {
    const val MAX_PARTICLES = 500
    fun finite(v: Float, fallback: Float, min: Float, max: Float) = if (v.isFinite()) v.coerceIn(min, max) else fallback
    fun count(v: Int) = v.coerceIn(10, MAX_PARTICLES)
    fun speed(v: Float) = finite(v, 65f, -260f, 260f)
    fun wind(v: Float) = finite(v, 25f, -200f, 200f)
    fun scale(v: Float) = finite(v, 1f, .3f, 3f)
    fun activeCount(v: Int, header: Boolean, still: Boolean) = count(v).coerceAtMost(if (still) 64 else if (header) 160 else MAX_PARTICLES)
    fun seeds(seed: Int): List<SnowSeed> {
        val r = Random(seed)
        return List(MAX_PARTICLES) { SnowSeed(r.nextFloat(), r.nextFloat(), 1.1f + r.nextFloat()*2.5f, .55f + r.nextFloat()*.9f, .6f + r.nextFloat()*.8f, r.nextFloat()*6.283185f, (r.nextFloat()-.5f)*2f, .45f + r.nextFloat()*.55f) }
    }
    private fun wrap(v: Double): Float = (((v + .1) % 1.2 + 1.2) % 1.2 - .1).toFloat().coerceIn(-.1f, 1.1f)
    fun position(seed: SnowSeed, time: Double, widthDp: Float, heightDp: Float, speed: Float, wind: Float, sway: Float): SnowPoint {
        val t = if (time.isFinite()) time.coerceAtLeast(0.0) else 0.0
        return positionAtDistance(seed, t, widthDp, heightDp, wind(wind)*t, speed(speed)*t, sway)
    }
    fun positionAtDistance(seed: SnowSeed, time: Double, widthDp: Float, heightDp: Float, travelX: Double, travelY: Double, sway: Float): SnowPoint {
        val t = if (time.isFinite()) time.coerceAtLeast(0.0) else 0.0
        val w = finite(widthDp, 1f, 1f, 100000f); val h = finite(heightDp, 1f, 1f, 100000f)
        val x = if (travelX.isFinite()) travelX else 0.0
        val y = if (travelY.isFinite()) travelY else 0.0
        return SnowPoint(wrap(seed.x + x*seed.windFactor/w + sin(t*.8 + seed.phase)*finite(sway, 12f, 0f, 60f)/w), wrap(seed.y + y*seed.speedFactor/h))
    }
}

/** Each preset keeps its own editable parameters; legacy custom values are migrated on demand. */
data class SnowConfiguration(
    val count: Int, val speed: Float, val wind: Float, val scale: Float,
    val shape: SnowParticleShape, val appearance: SnowAppearance
) {
    fun normalized() = copy(count = SnowPhysics.count(count), speed = SnowPhysics.speed(speed), wind = SnowPhysics.wind(wind), scale = SnowPhysics.scale(scale), appearance = appearance.normalized())
    fun encode(): String = normalized().let { "${it.count};${it.speed};${it.wind};${it.scale};${it.shape.key};${it.appearance.encode()}" }
    companion object {
        fun defaults(p: SnowProfile) = SnowConfiguration(p.count, p.speed, p.wind, p.scale, when (p) {
            SnowProfile.BIG_FLAKES -> SnowParticleShape.SNOWFLAKE
            SnowProfile.SPACE -> SnowParticleShape.STAR
            SnowProfile.FIREFLIES -> SnowParticleShape.SPARK
            SnowProfile.RAIN -> SnowParticleShape.STREAK
            SnowProfile.FLURRY -> SnowParticleShape.MIXED
            else -> SnowParticleShape.CIRCLE
        }, when (p) {
            SnowProfile.SPACE -> SnowAppearance(.9f, 20f, .4f, "AURORA", true)
            SnowProfile.FIREFLIES -> SnowAppearance(.85f, 28f, .4f, "GOLD", true)
            SnowProfile.RAIN -> SnowAppearance(.6f, 2f, 0f, "ICE")
            SnowProfile.BLIZZARD -> SnowAppearance(.9f, 24f, 1.4f, "AUTO")
            else -> SnowAppearance()
        })
        fun fromLegacy(count: Int, speed: Float, wind: Float, scale: Float, shape: String) = SnowConfiguration(count, speed, wind, scale, SnowParticleShape.fromKey(shape), SnowAppearance()).normalized()
        fun decode(raw: String): SnowConfiguration? {
            val p = raw.split(';'); if (p.size != 6) return null
            val n = p[0].toIntOrNull() ?: return null
            val s = p[1].toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
            val w = p[2].toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
            val z = p[3].toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
            val shape = SnowParticleShape.entries.firstOrNull { it.key == p[4] } ?: return null
            return SnowConfiguration(n, s, w, z, shape, SnowAppearance.decode(p[5])).normalized()
        }
    }
}
