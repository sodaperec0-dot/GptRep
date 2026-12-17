package ru.mesh.expressive.ui.screens

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import ru.mesh.expressive.data.model.HomeworkItem
import ru.mesh.expressive.data.model.PersonalNoteKind
import ru.mesh.expressive.data.model.PersonalNoteTarget
import ru.mesh.expressive.data.model.PersonalStudyNote
import ru.mesh.expressive.service.StudyReminderJob
import ru.mesh.expressive.ui.viewmodel.MeshMainViewModel
import ru.mesh.expressive.util.MarksNotificationManager
import ru.mesh.expressive.util.homeworkDueDay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

internal enum class VipDiaryKind(val wire: String, val label: String) {
    HOMEWORK("homework", "Задания"), MARKS("marks", "Оценки"), SCHEDULE("schedule", "Расписание"), REMINDERS("reminders", "Напоминания"), OVERVIEW("overview", "Все данные · автоматически")
}
internal data class VipDiaryTarget(val target: PersonalNoteTarget, val homework: HomeworkItem? = null,
                                  val existing: PersonalStudyNote? = null)
internal data class VipDiaryRow(val text: String, val alias: String? = null, val target: VipDiaryTarget? = null, val category: VipDiaryKind? = null)
internal data class VipDiarySnapshot(val kind: VipDiaryKind, val profile: String, val now: String, val zone: String,
                                    val rows: List<VipDiaryRow>, val limited: Boolean) {
    fun json(): JSONObject = JSONObject().put("kind",kind.wire).put("now",now).put("zone",zone).put("limited",limited)
        .put("rows",JSONArray().apply { rows.forEach { row -> put(JSONObject().put("text",row.text).apply { row.alias?.let { put("id",it) }; row.category?.let { put("category",it.wire) } }) } })
    fun preview(): String = "$now · $zone\n\n" + rows.joinToString("\n\n") { (it.alias?.let { a -> "$a · " } ?: "") + it.text } +
        if(limited) "\n\nПоказана часть загруженных данных." else if(rows.isEmpty()) "Нет загруженных данных." else ""
}

/** Never serialize the full model: no account IDs, auth tokens, names, URLs or attachments. */
internal fun vipDiarySnapshot(vm: MeshMainViewModel, kind: VipDiaryKind): VipDiarySnapshot? {
    if (kind == VipDiaryKind.OVERVIEW) return vipDiaryOverview(vm)
    val session=vm.sessionManager
    val profile=session.vipHistoryScope ?: return null
    val notes=session.studyNotes.associateBy { it.target.key }
    val zone=ZoneId.systemDefault()
    val now=LocalDateTime.now(zone).truncatedTo(ChronoUnit.MINUTES).format(DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm"))
    val rows=mutableListOf<VipDiaryRow>()
    var limited=false
    fun add(row: VipDiaryRow) {
        // Keep the exact serialized snapshot bounded independently from the chat context.
        if(rows.size>=32) { limited=true;return }
        val candidate=VipDiarySnapshot(kind,profile,now,zone.id,rows+row,true)
        if(candidate.json().toString().vipBytes()>4500) { limited=true;return }
        rows.add(row)
    }
    fun short(value: String, n: Int=150) = value.replace(Regex("[\\r\\n]+")," ").take(n)
    fun target(key: String, subject: String, subjectId: Long, hw: HomeworkItem?=null): VipDiaryTarget =
        VipDiaryTarget(PersonalNoteTarget(key,subject,subjectId),hw,notes[key])
    when(kind) {
        VipDiaryKind.OVERVIEW -> return null // handled above
        VipDiaryKind.HOMEWORK -> vm.homeworkList.value.sortedWith(compareBy<HomeworkItem> { it.isDone }.thenBy { homeworkDueDay(it) ?: LocalDate.MAX }).forEachIndexed { i, hw ->
            if(i>=32) { limited=true;return@forEachIndexed }
            val day=homeworkDueDay(hw)?.toString() ?: "дата неизвестна"
            val text="${short(hw.subject,60)} · $day · ${if(hw.isDone) "выполнено" else "не выполнено"}\n${short(hw.description,170)}"
            val valid=hw.id.isNotBlank() && vm.homeworkList.value.count { it.id==hw.id }==1
            add(VipDiaryRow(text,if(valid) "H${i+1}" else null,if(valid) target("homework:${hw.id}",hw.subject,hw.subjectId,hw.copy()) else null))
        }
        VipDiaryKind.MARKS -> {
            var index=0
            vm.subjectSummaries.value.forEach { subject ->
                add(VipDiaryRow("${short(subject.subject,65)} · средний балл ${subject.averageMark} (загруженные данные)"))
                subject.marks.sortedByDescending { it.date }.take(5).forEach markLoop@ { mark ->
                    if(index>=32) { limited=true;return@markLoop }
                    index++
                    val valid=mark.id.isNotBlank() && vm.subjectSummaries.value.sumOf { sub -> sub.marks.count { it.id==mark.id } }==1
                    add(VipDiaryRow("${short(subject.subject,65)} · ${short(mark.date,25)} · оценка ${short(mark.rawValue,20)} · вес ${mark.weight}",if(valid) "M$index" else null,if(valid) target("mark:${mark.id}",subject.subject,subject.subjectId) else null))
                }
                if(subject.marks.size>5) limited=true
            }
        }
        VipDiaryKind.SCHEDULE -> {
            val today=LocalDate.now(zone)
            val days=(vm.weekSchedule.value + mapOf(today.toString() to (vm.weekSchedule.value[today.toString()] ?: vm.scheduleToday.value),today.plusDays(1).toString() to (vm.weekSchedule.value[today.plusDays(1).toString()] ?: vm.scheduleTomorrow.value)))
            days.toSortedMap().filterKeys { it>=today.toString() }.forEach { (day,lessons) ->
                lessons.forEach { lesson -> add(VipDiaryRow("$day · ${short(lesson.startTime,25)}–${short(lesson.endTime,25)} · ${short(lesson.subject,65)} · каб. ${short(lesson.room,20)}${if(lesson.isCanceled) " · отменён" else if(lesson.isReplacement) " · замена" else ""}")) }
            }
        }
        VipDiaryKind.REMINDERS -> session.studyNotes.filter { it.remindAt!=null || it.followNextLesson }.forEachIndexed { i,n ->
            if(i>=32) { limited=true;return@forEachIndexed }
            val time=n.remindAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime().toString() } ?: "ожидает расписание"
            add(VipDiaryRow("${short(n.target.subject,60)} · ${n.kind.label} · $time · ${if(n.notified) "уже отправлено" else "ожидается"}","R${i+1}",VipDiaryTarget(n.target,existing=n)))
        }
    }
    return VipDiarySnapshot(kind,profile,now,zone.id,rows.toList(),limited)
}

/** Round-robin selection: each category gets space, while IDs remain local aliases. */
private fun vipDiaryOverview(vm: MeshMainViewModel): VipDiarySnapshot? {
    val snapshots = VipDiaryKind.entries.filter { it != VipDiaryKind.OVERVIEW }.map { vipDiarySnapshot(vm,it) ?: return null }
    val first = snapshots.first()
    if (snapshots.any { it.profile != first.profile || it.zone != first.zone }) return null
    val rows = mutableListOf<VipDiaryRow>()
    var limited = snapshots.any { it.limited }
    for (i in 0 until 32) {
        for (snapshot in snapshots) {
            val row = snapshot.rows.getOrNull(i) ?: continue
            val labelled = row.copy(text = (snapshot.kind.label + " · " + row.text).take(350), category=snapshot.kind)
            val candidate = VipDiarySnapshot(VipDiaryKind.OVERVIEW,first.profile,first.now,first.zone,rows+labelled,true)
            if (rows.size >= 32 || candidate.json().toString().vipBytes() > 4500) limited = true
            else rows += labelled
        }
    }
    return VipDiarySnapshot(VipDiaryKind.OVERVIEW,first.profile,first.now,first.zone,rows,limited)
}

/** Check the original user command and all currently loaded targets, not just the model's selection. */
internal fun vipCanAutoExecute(vm: MeshMainViewModel, question: String, action: VipDiaryAction): Boolean {
    if (vm.sessionManager.vipHistoryScope != action.profile) return false
    val target = action.target
    val subject = target.target.subject
    val unique = when {
        action.name == "clear_reminder" -> vm.sessionManager.studyNotes.count { it.target.subject.equals(subject,true) && (it.remindAt != null || it.followNextLesson) } == 1
        target.homework != null -> vm.homeworkList.value.count { it.subject.equals(subject,true) } == 1
        target.existing != null -> vm.sessionManager.studyNotes.count { it.target.subject.equals(subject,true) && (it.remindAt != null || it.followNextLesson) } == 1
        else -> false
    }
    if (!unique) return false
    val zone = ZoneId.systemDefault()
    if (action.zone != null && action.zone != zone.id) return false
    val time = action.time?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }
    return VipAgentPolicy.allows(question,subject,action.name,action.done,time,LocalDateTime.now(zone))
}

internal data class VipDiaryAction(val name: String, val target: VipDiaryTarget, val preview: String,
                                   val profile: String, val done: Boolean?=null, val time: Long?=null, val zone: String?=null, val noteText: String?=null)

internal fun vipDiaryAction(raw: JSONObject, snapshot: VipDiarySnapshot): VipDiaryAction? {
    val alias=raw.opt("target") as? String ?: return null
    val target=snapshot.rows.singleOrNull { it.alias==alias }?.target ?: return null
    val name=raw.opt("name") as? String ?: return null
    val keys=raw.keys().asSequence().toSet()
    val label=snapshot.rows.single { it.alias==alias }.text
    return when(name) {
        "set_homework_done" -> {
            if(snapshot.kind !in setOf(VipDiaryKind.HOMEWORK,VipDiaryKind.OVERVIEW) || !alias.startsWith("H") || target.homework==null || keys!=setOf("name","target","done")) return null
            val done=raw.opt("done") as? Boolean ?: return null
            VipDiaryAction(name,target,"${if(done) "Отметить выполненным" else "Отметить невыполненным"}:\n$label",snapshot.profile,done=done)
        }
        "set_reminder" -> {
            if(snapshot.kind==VipDiaryKind.SCHEDULE || keys!=setOf("name","target","when")) return null
            val whenText=raw.opt("when") as? String ?: return null
            val time=vipReminderInstant(whenText,snapshot.zone,Instant.now()) ?: return null
            VipDiaryAction(name,target,"Напоминание: ${whenText.replace('T',' ')} (${snapshot.zone})\n$label" + if(target.existing?.remindAt!=null || target.existing?.followNextLesson==true) "\nЗаменит прежнее напоминание." else "",snapshot.profile,time=time.toEpochMilli(),zone=snapshot.zone)
        }
        "set_study_note" -> {
            if(snapshot.kind!=VipDiaryKind.OVERVIEW || keys!=setOf("name","target","text")) return null
            val text=raw.opt("text") as? String ?: return null
            if(text.isBlank() || text.length>500 || text.vipBytes()>1000) return null
            VipDiaryAction(name,target,"Сохранить личную заметку:\n$label\n$text" + if(target.existing?.text?.isNotBlank()==true) "\nПредыдущий текст будет заменён." else "",snapshot.profile,noteText=text)
        }
        "clear_reminder" -> {
            if(snapshot.kind !in setOf(VipDiaryKind.REMINDERS,VipDiaryKind.OVERVIEW) || !alias.startsWith("R") || target.existing==null || keys!=setOf("name","target")) return null
            VipDiaryAction(name,target,"Отключить напоминание, сохранив заметку:\n$label",snapshot.profile)
        }
        else -> null
    }
}

/** Execute after explicit confirmation or a locally verified auto-permission. Revalidate profile, object and state. */
internal fun vipExecuteDiaryAction(context: Context, vm: MeshMainViewModel, action: VipDiaryAction): String {
    val session=vm.sessionManager
    if(session.vipHistoryScope!=action.profile) return "Действие отменено: профиль изменился."
    val target=action.target
    fun currentHomework()=target.homework?.let { original -> vm.homeworkList.value.singleOrNull { it.id==original.id && it.subject==original.subject && it.rawDueDate==original.rawDueDate && it.rawTargetDate==original.rawTargetDate && it.description==original.description } }
    if(action.name=="set_homework_done") {
        val hw=currentHomework() ?: return "Действие не выполнено: задание изменилось или недоступно."
        val done=action.done ?: return "Некорректное действие."
        if(hw.isDone==done) return "Задание уже имеет нужный статус."
        if(hw.isDone!=target.homework?.isDone) return "Статус изменился. Запроси новое действие."
        if (hw.pendingCompletion != null) return "Предыдущая отметка не подтверждена. Проверь задание в разделе ДЗ."
        vm.toggleHomework(hw)
        return when (vm.completion.value[hw.id]) {
            ru.mesh.expressive.data.model.HomeworkSync.LOCAL -> "Изменена личная отметка на устройстве."
            ru.mesh.expressive.data.model.HomeworkSync.SENDING -> "Ожидается подтверждение сервера. Статус можно проверить в разделе ДЗ."
            ru.mesh.expressive.data.model.HomeworkSync.CONFIRMED -> "Сервер подтвердил отметку о выполнении."
            else -> "Изменение не подтверждено. Проверь задание в разделе ДЗ."
        }
    }
    val latest=session.studyNotes
    val old=latest.singleOrNull { it.target.key==target.target.key }
    if(old!=target.existing) return "Напоминание изменилось. Запроси действие заново."
    if(target.homework!=null && currentHomework()==null) return "Задание больше недоступно."
    if(target.target.key.startsWith("mark:") && old==null && vm.subjectSummaries.value.none { s -> s.marks.any { "mark:${it.id}"==target.target.key && s.subject==target.target.subject } }) return "Оценка больше недоступна."
    val updated=when(action.name) {
        "set_reminder" -> {
            val time=action.time ?: return "Некорректное время."
            if(time<=System.currentTimeMillis() || action.zone!=ZoneId.systemDefault().id) return "Время уже прошло или часовой пояс изменился."
            (old ?: PersonalStudyNote(target.target,PersonalNoteKind.REMINDER,"",null)).copy(remindAt=time,notified=false,followNextLesson=false)
        }
        "set_study_note" -> {
            val text=action.noteText ?: return "Текст отсутствует."
            if(text.isBlank() || text.length>500 || text.vipBytes()>1000) return "Некорректный текст заметки."
            (old ?: PersonalStudyNote(target.target,PersonalNoteKind.REMINDER,"",null)).copy(text=text)
        }
        "clear_reminder" -> (old ?: return "Напоминание уже удалено.").copy(remindAt=null,followNextLesson=false,notified=false)
        else -> return "Действие не поддерживается."
    }
    if (!session.editNote(action.profile, old, updated)) {
        return "Запись изменилась или недоступна. Открой заметки и проверь текущее состояние."
    }
    vm.studyNotesRevision.value++
    StudyReminderJob.schedule(context,session)
    return if(action.name=="set_study_note") "Личная заметка сохранена. Время напоминания не изменено."
    else if(action.name=="clear_reminder") "Напоминание отключено. Личная заметка сохранена."
    else if(!MarksNotificationManager.hasNotificationPermission(context)) "Напоминание сохранено, но уведомления запрещены. Разреши их в настройках Android."
    else "Напоминание сохранено и передано планировщику Android. Система может доставить его с задержкой."
}
