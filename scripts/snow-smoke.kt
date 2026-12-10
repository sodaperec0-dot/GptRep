import ru.mesh.expressive.shared.*
import kotlin.math.abs

fun main() {
    var checks = 0
    fun expect(value: Boolean, label: String) { check(value) { label }; checks++ }
    expect(SnowProfile.fromKey("HEADER").key == "HEADER", "legacy header")
    expect(SnowProfile.fromKey("BACKGROUND").key == "BACKGROUND", "legacy background")
    expect(SnowProfile.fromKey("BLIZZARD").key == "BLIZZARD", "legacy blizzard")
    expect(SnowProfile.fromKey("CUSTOM").key == "CUSTOM", "legacy custom")
    expect(SnowProfile.fromKey("broken") == SnowProfile.HEADER, "unknown mode")
    expect(SnowParticleShape.fromKey("broken") == SnowParticleShape.CIRCLE, "unknown shape")
    expect(SnowAppearance.decode("bad") == SnowAppearance(), "invalid appearance")
    for (profile in SnowProfile.entries) {
        expect(profile.count in 10..500, "preset count")
        expect(profile.speed in -260f..260f, "preset speed")
        expect(profile.wind in -200f..200f, "preset wind")
        expect(profile.scale in .3f..3f, "preset scale")
    }
    for (n in listOf(Int.MIN_VALUE, -1, 0, 10, 60, 150, 500, Int.MAX_VALUE)) {
        expect(SnowPhysics.count(n) in 10..500, "count clamp")
        expect(SnowPhysics.activeCount(n, false, false) in 10..500, "count active")
        expect(SnowPhysics.activeCount(n, false, true) <= 64, "static budget")
        expect(SnowPhysics.activeCount(n, true, false) <= 160, "header budget")
    }
    for (v in listOf(Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, -999f, 0f, .5f, 100f, 999f)) {
        expect(SnowPhysics.speed(v) in -260f..260f, "speed")
        expect(SnowPhysics.wind(v) in -200f..200f, "wind")
        expect(SnowPhysics.scale(v) in .3f..3f, "size")
        val style = SnowAppearance(v, v, v, "bad", true).normalized()
        expect(style.opacity in 0.1f..1f && style.sway in 0f..60f && style.spin in 0f..3f, "style")
        expect(SnowAppearance.decode(style.encode()) == style, "style roundtrip")
    }
    val a = SnowPhysics.seeds(42)
    expect(a == SnowPhysics.seeds(42), "deterministic")
    expect(a.size == 500, "pool")
    for (i in 0 until 500) {
        val seed = a[i]
        for (t in listOf(0.0, 1.0, 60.0, 3600.0)) {
            for (direction in listOf(-1f, 1f)) {
                val pos = SnowPhysics.position(seed, t, 360f, 800f, 110f * direction, -75f, 24f)
                expect(pos.x in -.1f..1.1f && pos.y in -.1f..1.1f, "bounds")
            }
        }
        expect(SnowPhysics.position(seed, 0.0, 0f, 0f, 0f, 0f, 0f).x.isFinite(), "zero size")
    }
    val seed = a[0]
    val still = SnowPhysics.position(seed, 0.0, 360f, 800f, 0f, 0f, 0f)
    val later = SnowPhysics.position(seed, 100.0, 360f, 800f, 0f, 0f, 0f)
    expect(still == later, "stationary")
    for (i in 0 until 500) {
        val p = SnowPhysics.positionAtDistance(a[i], 4.0, 360f, 800f, 90.0, -180.0, 12f)
        expect(p.x in -.1f..1.1f && p.y in -.1f..1.1f, "integrated position")
        expect(SnowPhysics.positionAtDistance(a[i], 4.0, 360f, 800f, Double.NaN, Double.POSITIVE_INFINITY, 12f).x.isFinite(), "invalid displacement")
    }
    for (profile in SnowProfile.entries) {
        val config = SnowConfiguration.defaults(profile)
        expect(SnowConfiguration.decode(config.encode()) == config, "preset snapshot roundtrip")
        val edited = config.copy(count = 490, wind = -170f, appearance = SnowAppearance(.7f, 18f, 2f, "ICE", true))
        expect(SnowConfiguration.decode(edited.encode()) == edited, "edited snapshot roundtrip")
        expect(config.count == profile.count, "default is independent of edits")
    }
    expect(SnowConfiguration.decode("broken") == null, "corrupt snapshot")
    expect(SnowConfiguration.decode("1;NaN;NaN;Infinity;bad;bad") == null, "malformed snapshot")
    val legacy = SnowConfiguration.fromLegacy(142, 120f, -80f, 1.8f, "SNOWFLAKE")
    expect(legacy.count == 142 && legacy.speed == 120f && legacy.wind == -80f && legacy.scale == 1.8f && legacy.shape == SnowParticleShape.SNOWFLAKE, "legacy custom settings retained")
    println("Snow: $checks checks passed")
}
