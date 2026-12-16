package ru.mesh.expressive.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import ru.mesh.expressive.MainActivity
import ru.mesh.expressive.R
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.util.roomLabel
import ru.mesh.expressive.util.upcomingLesson
import java.time.LocalDateTime

class NextLessonWidget : AppWidgetProvider() {
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        render(context, manager, intArrayOf(id))

    override fun onDeleted(context: Context, ids: IntArray) = WidgetAppearanceStore.remove(context, "lesson", ids)

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        refresh(context)
    }

    override fun onDisabled(context: Context) = BreakWidget.refresh(context)

    companion object {
        internal fun refresh(context: Context) {
            BreakWidget.refresh(context)
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, NextLessonWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val session = SessionManager(context)
            val options = UiCustomization.decode(session.uiCustomizationSpec)
            val now = LocalDateTime.now()
            val day = now.toLocalDate()
            val week = if (session.isLoggedIn) session.cachedWeekSchedule.orEmpty() else emptyMap()
            val future = ru.mesh.expressive.util.nextLessonDate(day, week)
            fun visible(date: java.time.LocalDate) = week[date.toString()].orEmpty()
                .filterNot { session.hideExtraActivities && it.isExtraActivity }
            val next = upcomingLesson(visible(day), visible(future), now.toLocalTime())
            val date = if (next?.label == "Первый урок завтра") future else day
            val open = lessonIntent(context, session, next?.lesson, 4203)
            val room = next?.lesson?.roomLabel().orEmpty().takeIf { options[UiOption.WIDGET_ROOM] == 0 }
            val text = if (next != null) listOfNotNull(next.lesson.startTime, room).filter(String::isNotBlank).joinToString(" · ")
                else if (week.containsKey(day.toString()) && week.containsKey(day.plusDays(1).toString())) "Сегодня и завтра"
                else "Откройте ReMesh, чтобы обновить расписание"
            for (id in ids) {
            val view = sizedWidgetViews(manager, id) { width, height ->
                RemoteViews(context.packageName, R.layout.widget_next_lesson).apply {
                setTextViewText(R.id.widget_label, if (date > day.plusDays(1)) "Следующий урок · " + date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM")) else next?.label ?: "Следующий урок")
                setTextViewText(R.id.widget_title, next?.lesson?.subject ?: if (week.isEmpty()) "Нет расписания" else "Ближайших уроков нет")
                setTextViewText(R.id.widget_detail, text)
                val privateMode = WidgetAppearanceStore.flag(context,"lesson", id, "private")
                val finish = if (WidgetAppearanceStore.flag(context,"lesson", id, "end"))
                    visible(date).filterNot { it.isCanceled }.mapNotNull { ru.mesh.expressive.util.parseLessonTime(it.endTime) }.maxOrNull()
                    else null
                if (privateMode && next != null) setTextViewText(R.id.widget_title, "Занятие")
                val summary = if (privateMode && next != null) next.lesson.startTime else text
                setTextViewText(R.id.widget_detail, if (finish == null) summary else "$summary · Конец $finish")
                applyStudio(context, "lesson", id, options, width, height)
                setOnClickPendingIntent(R.id.widget_root, open)
            }
            }
            manager.updateAppWidget(id, view)
            }
        }
    }
}

internal fun lessonKey(owner: String?, lesson: ru.mesh.expressive.data.model.LessonScheduleItem): String {
    val key = listOf(owner, lesson.id, lesson.date, lesson.startTime, lesson.subject).joinToString("\u0000")
    return android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256")
        .digest(key.toByteArray()), android.util.Base64.NO_WRAP)
}

internal fun lessonIntent(context: Context, session: SessionManager,
    lesson: ru.mesh.expressive.data.model.LessonScheduleItem?, request: Int): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).putExtra("widget_lesson",
        lesson?.let { lessonKey(session.vipHistoryScope, it) }.orEmpty())
    return PendingIntent.getActivity(context, request, intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
