import ru.mesh.expressive.util.*
import ru.mesh.expressive.data.model.*
import java.time.*
import java.util.TimeZone
fun main() {
 var p=0; var f=0
 fun case(name:String,body:()->Unit) { try {body();p++;println("PASS $name")} catch(e:Throwable){f++;println("FAIL $name: ${e.message}")} }
 case("reject 24:00 rollover") { check(parseLessonTime("24:00")==null) }
 for(t in listOf("8:30","08:30","23:59","00:00")) case("valid time $t") {check(parseLessonTime(t)!=null)}
 for(t in listOf("25:00","8:99","x","","-1:00")) case("invalid time $t") {check(parseLessonTime(t)==null)}
 for(date in listOf("2026-02-30","31.04.2026","31.04","2026-13-01","00.12")) case("reject invalid study date $date") {check(DateUtils.normalizePeriodDate(date,2025)=="")}
 case("leap day preserved") {check(DateUtils.normalizePeriodDate("29.02.2028",2027)=="2028-02-29")}
 case("invalid relative date not normalized to another day") {check(DateUtils.formatRelativeDate("2026-02-30")=="2026-02-30")}
 case("invalid point date not normalized to another day") {check(DateUtils.formatPointDate("2026-02-30")=="2026-02-30")}
 for (year in 2024..2028) for(month in 1..12) case("calendar rollover $year-$month") {val d=LocalDate.of(year,month,1).minusDays(1);val dates=dashboardDates(d);check(dates.tomorrow==d.plusDays(1));check(dates.nextSchoolDay.dayOfWeek !in listOf(DayOfWeek.SATURDAY,DayOfWeek.SUNDAY));check(!dates.nextSchoolDay.isBefore(dates.tomorrow))}
 val lesson=LessonScheduleItem(id="a",subject="Алгебра",subjectId=42,date="2026-12-08",startTime="10:00",endTime="10:45")
 val now=Instant.parse("2026-12-08T09:30:00Z")
 case("reminder 15 minutes before lesson") {check(nextStudyReminder(PersonalNoteTarget("a","Алгебра",42),listOf(lesson),now,ZoneOffset.UTC)==Instant.parse("2026-12-08T09:45:00Z").toEpochMilli())}
 case("canceled lesson no reminder") {check(nextStudyReminder(PersonalNoteTarget("a","Алгебра",42),listOf(lesson.copy(isCanceled=true)),now,ZoneOffset.UTC)==null)}
 case("past lesson no reminder") {check(nextStudyReminder(PersonalNoteTarget("a","Алгебра",42),listOf(lesson),now.plusSeconds(3600),ZoneOffset.UTC)==null)}
 case("overlapping subjects not matched by same name") {check(nextStudyReminder(PersonalNoteTarget("a","Алгебра",41),listOf(lesson),now,ZoneOffset.UTC)==null)}
 println("TOTAL ${p+f} PASS $p FAIL $f");check(f==0)
}
