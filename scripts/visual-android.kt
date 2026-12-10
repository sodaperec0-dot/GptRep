import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.data.model.*
import ru.mesh.expressive.util.dashboardPeriodAverage
import java.time.LocalDate
import kotlin.math.abs

fun main() {
    var count = 0
    fun expect(ok: Boolean) { count++; check(ok) { "visual Android case $count" } }
    for (p in 50..100) {
        val config = UiCustomization().withGlassDockPercent(p)
        expect(UiCustomization.decode(config.encode()) == config)
        expect(config.displayValue(UiOption.GLASS_DOCK) == "$p%")
        expect(abs(config.glassAlpha(UiOption.GLASS_DOCK, .65f) - p / 100f) < .00001f)
        expect(config.update(UiOption.HIGH_CONTRAST, 1).glassAlpha(UiOption.GLASS_DOCK, .65f) == 1f)
        expect(config.update(UiOption.GLASS_DOCK, 0).glassAlpha(UiOption.GLASS_DOCK, .65f) == .65f)
        expect(config.update(UiOption.GLASS_DOCK, 2).glassAlpha(UiOption.GLASS_DOCK, .65f) == .88f)
    }
    for (dp in 0..20) {
        val config = UiCustomization().withGlassBlurDp(dp)
        expect(UiCustomization.decode(config.encode()).glassBlur == dp)
        expect(config.displayValue(UiOption.GLASS_BLUR) == "$dp dp")
        expect(config.update(UiOption.GLASS_BLUR, 1).glassBlur == 4)
    }
    expect(UiCustomization.decode("GLASS_DOCK_PERCENT:49,GLASS_BLUR_DP:21").encode().isEmpty())
    expect(UiCustomization.decode("GLASS_DOCK:2,GLASS_BLUR:3").glassBlur == 20)
    expect(UiCustomization.decode("DOCK_LABELS:3")[UiOption.DOCK_LABELS] == 3)
    val subjects = listOf(SubjectSummary(marks = listOf(MarkItem(value=5,rawValue="5",date="2026-12-01T10:00:00"), MarkItem(value=2,rawValue="2",date="2026-12-03",weight=2.0), MarkItem(value=5,rawValue="5",date="2026-11-30"), MarkItem(value=5,rawValue="5",date="2026-12-02bad"))), SubjectSummary(averageMark=5.0))
    val from = LocalDate.parse("2026-12-01"); val until = LocalDate.parse("2026-12-05")
    expect(dashboardPeriodAverage(subjects, from, until, true) == 3.0)
    expect(dashboardPeriodAverage(subjects, from, until, false) == 3.5)
    expect(dashboardPeriodAverage(subjects, until, from, false) == null)
    expect(dashboardPeriodAverage(emptyList(), from, until, true) == null)
    expect(dashboardPeriodAverage(subjects, from, from, true) == 5.0)
    expect(dashboardPeriodAverage(listOf(SubjectSummary(marks=listOf(MarkItem(value=4,rawValue="4",date="2026-12-03")))), from, until, true) == 4.0)
    for (n in -100..200) {
        val tuning = ru.mesh.expressive.shared.MotionTuning(n,n,n)
        val options = UiCustomization().withMotionTuning(tuning)
        expect(UiCustomization.decode(options.encode()).motionTuning == tuning.sanitized())
    }
    expect(UiCustomization.decode("MOTION_SPEED:3").motionSpeed==150)
    expect(UiCustomization.decode("MOTION_SPEED_PERCENT:999,MOTION_DEPTH_PERCENT:-1,MOTION_SPRING_PERCENT:101").motionTuning == ru.mesh.expressive.shared.MotionTuning())
    expect(UiCustomization().withMotionTuning(ru.mesh.expressive.shared.MotionTuning(115,60,40)).update(UiOption.MOTION_SPEED,3).motionSpeed == 150)
    for (option in listOf(UiOption.REACTIVE_GLASS,UiOption.AURORA_ISLAND,UiOption.RADIAL_ACTIONS,UiOption.MOTION_MORPH)) for (i in option.choices.indices) {
        expect(UiCustomization.decode(UiCustomization().update(option,i).encode())[option]==i)
    }
    println("Visual Android: $count PASS")
}
