import ru.mesh.expressive.ui.theme.*
import ru.mesh.expressive.data.model.*
import ru.mesh.expressive.util.*
import java.time.*

fun main() {
    var passed=0; var failed=0
    fun case(name:String, block:()->Unit) { try {block(); passed++; println("PASS $name")} catch(e:Throwable){failed++;println("FAIL $name: ${e.message}")} }
    for (option in UiOption.entries) {
        for (invalid in listOf(-1, option.choices.size, Int.MAX_VALUE)) case("invalid option ${option.name} $invalid is ignored") {
            val original=UiCustomization().update(option,1)
            check(original.update(option,invalid)==original)
        }
        case("valid ${option.name} survives persistence") { for(v in option.choices.indices) { val c=UiCustomization().update(option,v); check(UiCustomization.decode(c.encode())==c) } }
    }
    for (option in listOf(UiOption.GLASS_CARD,UiOption.GLASS_DOCK,UiOption.GLASS_TOP)) for (i in 0..5) case("high contrast $option $i") {
        check(UiCustomization().update(UiOption.HIGH_CONTRAST,1).update(option,i).glassAlpha(option,.65f)==1f)
    }
    for (value in listOf(Float.NaN,Float.POSITIVE_INFINITY,-1f,2f)) case("invalid inherited glass opacity $value") { check(UiCustomization().glassAlpha(UiOption.GLASS_CARD,value) in .5f..1f) }
    for (weight in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,Double.MAX_VALUE, .05, .5,1.0,2.0)) case("consistent finite averages for weight $weight") {
        val subject=SubjectSummary(marks=listOf(MarkItem(value=2,rawValue="2",weight=weight), MarkItem(value=5,rawValue="5",weight=1.0)))
        val r=MarkCalculatorEngine.calculate(subject,MarkCalculatorEngine.buildInitialExistingMarks(subject),emptyList(),true,RoundingLimits())
        check(r.baseAverage.isFinite() && r.baseAverage in 2.0..5.0);check(r.simAverage.isFinite() && kotlin.math.abs(r.baseAverage-r.simAverage)<1e-8)
    }
    for (weight in listOf(Double.NaN,Double.POSITIVE_INFINITY,-1.0,0.0,Double.MAX_VALUE)) case("invalid virtual weight $weight does not poison result") {
        val s=SubjectSummary(marks=listOf(MarkItem(value=4,rawValue="4")))
        val r=MarkCalculatorEngine.calculate(s,MarkCalculatorEngine.buildInitialExistingMarks(s),listOf(VirtualMark(1,5,weight)),true,RoundingLimits());check(r.simAverage.isFinite() && r.simAverage in 4.0..5.0)
    }
    for (avg in listOf(Double.NaN,Double.POSITIVE_INFINITY,-1.0,7.0)) case("invalid server average $avg ignored") {check(SubjectSummary(averageMark=avg).getEffectiveAverage(true)==0.0)}
    for (date in listOf("2026-02-30","2024-13-01","bad","2024-01-01junk")) case("invalid correction deadline $date not expired") { check(!MarkItem(value=0,rawValue=".",isPoint=true,pointDate=date).isPointExpired) }
    for (date in listOf("2026-02-30T10:00:00","2026-01-01T25:00:00","2026-01-01Txx","2026-01-01T10:99:00")) case("invalid date/time unchanged $date") { check(DateUtils.formatRelativeDateTime(date)==date) }
    val reversed=LessonScheduleItem(id="bad",subject="Bad",startTime="10:45",endTime="10:00")
    val good=LessonScheduleItem(id="good",subject="Good",startTime="11:00",endTime="11:45")
    case("next lesson ignores reversed interval") {check(upcomingLesson(listOf(reversed,good),emptyList(),LocalTime.of(9,0))?.lesson?.id=="good")}
    case("tomorrow ignores reversed interval") {check(upcomingLesson(emptyList(),listOf(reversed,good),LocalTime.of(20,0))?.lesson?.id=="good")}
    println("TOTAL ${passed+failed} PASS $passed FAIL $failed"); check(failed==0)
}
