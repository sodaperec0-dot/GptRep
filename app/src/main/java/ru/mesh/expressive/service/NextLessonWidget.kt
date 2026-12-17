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
import ru.mesh.expressive.util.lessonsOn
import ru.mesh.expressive.util.upcomingAt
import ru.mesh.expressive.util.parseLessonTime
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
            val calendar = session.widgetSchedule()
            val target = calendar.days.upcomingAt(now, calendar.hideExtra)
            val next = target?.upcoming
            val lesson = next?.lesson
            val open = lessonIntent(context, calendar.owner, lesson, 4203)
            val known = day.toString() in calendar.covered && day.plusDays(1).toString() in calendar.covered
            val end = target?.let { calendar.days.lessonsOn(it.day, calendar.hideExtra) }
                .orEmpty().filterNot { it.isCanceled }.mapNotNull { parseLessonTime(it.endTime) }.maxOrNull()
            for (id in ids) {
                val privateMode = WidgetAppearanceStore.flag(context, "lesson", id, "private")
                val showEnd = WidgetAppearanceStore.flag(context, "lesson", id, "end")
                val title = when {
                    lesson != null && privateMode -> "Занятие"
                    lesson != null -> lesson.subject.ifBlank { "Занятие" }
                    calendar.owner == null -> "Войдите в ReMesh"
                    !known -> "Расписание неполное"
                    else -> "Ближайших уроков нет"
                }
                val detail = when {
                    lesson != null -> listOfNotNull(lesson.startTime,
                        lesson.roomLabel().takeIf { !privateMode && options[UiOption.WIDGET_ROOM] == 0 })
                        .filter(String::isNotBlank).joinToString(" · ")
                    known -> "Сегодня и завтра"
                    else -> "Откройте ReMesh, чтобы обновить расписание"
                }
                val view = sizedWidgetViews(manager, id) { width, height ->
                    RemoteViews(context.packageName, R.layout.widget_next_lesson).apply {
                        setTextViewText(R.id.widget_label, next?.label ?: "Следующий урок")
                        setTextViewText(R.id.widget_title, title)
                        setTextViewText(R.id.widget_detail, if (showEnd && end != null) "$detail · Конец $end" else detail)
                        applyStudio(context, "lesson", id, options, width, height)
                        setOnClickPendingIntent(R.id.widget_root, open)
                    }
                }
                manager.updateAppWidget(id, view)
            }
        }
    }
}

internal fun lessonIntent(
    context: Context, owner: String?, lesson: ru.mesh.expressive.data.model.LessonScheduleItem?, request: Int
): PendingIntent {
    val key = lesson?.let { lessonKey(owner, it) }.orEmpty()
    // Extras alone do not distinguish PendingIntents. Old widget instances must keep their own destination.
    val intent = Intent(context, MainActivity::class.java)
        .setAction("${context.packageName}.OPEN_LESSON.$key")
        .putExtra("widget_lesson", key)
    return PendingIntent.getActivity(context, request, intent, PendingIntent.FLAG_IMMUTABLE)
}
