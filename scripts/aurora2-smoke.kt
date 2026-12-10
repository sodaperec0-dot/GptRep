import ru.mesh.expressive.shared.AuroraGlass
import ru.mesh.expressive.shared.WidgetGeometry
import ru.mesh.expressive.ui.layout.DashboardLayout
fun main() {
    check(AuroraGlass.opacity(.65f) == .65f)
    check(AuroraGlass.opacity(Float.NaN) == AuroraGlass.defaultOpacity)
    check(AuroraGlass.opacity(-1f) == AuroraGlass.minOpacity)
    check(WidgetGeometry.calculate(110, 48, 32, 36, 2).let { it.padding <= 4 && it.title <= 17 && !it.showDetail })
    check(WidgetGeometry.calculate(300, 150, 12, 24, 1).let { it.padding == 12 && it.title == 24 && it.showDetail })
    check(WidgetGeometry.calculate(300, 150, 12, 24, 0).showDetail == false)
    check("RECENT_MARKS" in DashboardLayout.decode("").visible)
    val old = DashboardLayout.decode("DAY,SUMMARY|DAY")
    check(old.visible == setOf("DAY") && "RECENT_MARKS" in old.order)
    println("Aurora 2: opacity, widget constraints, migration passed")
}
