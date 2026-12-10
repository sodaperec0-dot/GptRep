import ru.mesh.expressive.shared.AuroraMotion

fun main() {
    var count = 0
    fun expect(ok: Boolean) { count++; check(ok) { "visual motion case $count" } }
    for (p in -100..200) {
        expect(AuroraMotion.opacityPercent(p) == p.coerceIn(50, 100))
        expect(AuroraMotion.blurRadius(p) == p.coerceIn(0, 20))
    }
    for (width in listOf(240f, 280f, 320f, 360f, 600f)) for (countTabs in 2..6) {
        val selected = AuroraMotion.dockWeight(true, width, countTabs, 1f)
        expect(selected >= 1f && selected <= 1.65f)
        expect(AuroraMotion.dockWeight(false, width, countTabs, 1f) == 1f)
        expect(AuroraMotion.dockWeight(true, width, countTabs, 2f) == 1f)
    }
    expect(AuroraMotion.dockWeight(true, 400f, 5, 1f) > 1f)
    expect(AuroraMotion.dockWeight(true, 240f, 5, 1f) == 1f)
    expect(AuroraMotion.dockWeight(true, Float.NaN, 5, 1f) == 1f)
    expect(AuroraMotion.dockWeight(true, 400f, 0, 1f) == 1f)
    expect(!AuroraMotion.opensMenu(39f)); expect(AuroraMotion.opensMenu(40f)); expect(!AuroraMotion.opensMenu(-100f)); expect(!AuroraMotion.opensMenu(Float.NaN))
    println("Visual motion: $count PASS")
}
