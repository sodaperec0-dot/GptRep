import ru.mesh.expressive.shared.*
import ru.mesh.expressive.ui.layout.*
import ru.mesh.expressive.ui.theme.normalizeHex
import kotlin.random.Random

fun main() {
    var passed = 0; var failed = 0
    fun scenario(name: String, block: () -> Unit) {
        try { block(); passed++; println("PASS $name") } catch (e: Throwable) { failed++; println("FAIL $name: ${e.message}") }
    }
    scenario("layout invalid color does not become default style") { check(DashboardLayout.decode("DAY|DAY||DAY:xyz:80").style("DAY") == null) }
    scenario("layout extra fields rejected") { check(DashboardLayout.decode("DAY|DAY||DAY:abcdef:80:extra").style("DAY") == null) }
    scenario("layout invalid direct opacity clamped and round trips") { val d = DashboardLayout.decode("").customize("DAY", DashboardBlockStyle(0xAABBCC, 5)); check(d.style("DAY")?.opacity == 50); check(DashboardLayout.decode(d.encode()) == d) }
    scenario("layout invalid direct RGB rejected") { val d=DashboardLayout.decode("").customize("DAY", DashboardBlockStyle(-1,80)); check(d.style("DAY") == null) }
    scenario("homework differing explicit target dates not merged without entry ID") { val a=HomeworkIdentity(null,12,"Математика","Решить", "2026-12-08"); check(!sameHomework(a,a.copy(targetDate="2026-12-09"))) }
    scenario("teacher placeholder specialty hidden") { check(LessonTeacher("Иванова Елена", "не указано").visibleSpecialty == null) }
    scenario("teacher matching different full names does not inherit specialty") { check(mergeLessonTeacher(LessonTeacher("Иванова Елена Александровна","Математика"), LessonTeacher("Иванова Екатерина Александровна",null)).visibleSpecialty == null) }
    scenario("teacher specialty without identity must not attach to previous teacher") { check(mergeLessonTeacher(LessonTeacher("Иванова Елена", "Математика"), LessonTeacher(null,"Физика")).visibleSpecialty == "Математика") }
    val rng = Random(20261208)
    repeat(300) { i -> scenario("layout random roundtrip $i") {
        var d = DashboardLayout.decode("")
        repeat(20) { val id = DashboardLayout.ids.random(rng); d = when(rng.nextInt(4)) {0 -> d.toggle(id); 1 -> d.move(id,if(rng.nextBoolean()) 1 else -1); 2 -> d.resize(id); else -> d.customize(id, DashboardBlockStyle(rng.nextInt(0x1000000),rng.nextInt(50,101))) } }
        check(d.order.toSet() == DashboardLayout.ids.toSet()); check(d.order.size == DashboardLayout.ids.size); check(DashboardLayout.decode(d.encode()) == d)
    } }
    for(w in listOf(0,48,110,114,115,139,140,300,600)) for(h in listOf(0,48,61,62,79,80,99,100,200)) for(f in 0..2) scenario("widget ${w}x${h} format=$f") { val x=WidgetGeometry.calculate(w,h,100,100,f); check(x.padding in 4..32); check(x.title in 12..36); check(x.clock >= x.title); if(w<140||h<80||f==0) check(!x.showDetail); if(w<115||h<62) check(!x.showLabel) }
    for(i in 0..99) scenario("HEX sample $i") { val hex=rng.nextInt(0x1000000).toString(16).padStart(6,'0'); check(normalizeHex(" #$hex ")==hex.uppercase()); check(normalizeHex(hex+"z")==null) }
    val token="a".repeat(43)
    for(prefix in listOf("http://diktan.ru/#","https://diktan.ru.evil/#","https://diktan.ru@evil/#","https://diktan.ru:443/#","https://diktan.ru/#/","https://diktan.ru/?x=1#","https://diktan.ru/#%20")) scenario("recovery invalid origin $prefix") { check(ReMeshCredential.parse(prefix+token)==null) }
    println("TOTAL ${passed+failed} PASS $passed FAIL $failed"); check(failed==0)
}
