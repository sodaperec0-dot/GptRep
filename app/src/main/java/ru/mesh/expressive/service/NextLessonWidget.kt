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
            val next = upcomingLesson(week[day.toString()].orEmpty(), week[day.plusDays(1).toString()].orEmpty(), now.toLocalTime())
            val intent = Intent(context, MainActivity::class.java).putExtra("mesh_open_tomorrow", true)
            val open = PendingIntent.getActivity(context, 4203, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val room = next?.lesson?.roomLabel().orEmpty().takeIf { options[UiOption.WIDGET_ROOM] == 0 }
            val text = if (next != null) listOfNotNull(next.lesson.startTime, room).filter(String::isNotBlank).joinToString(" · ")
                else if (week.containsKey(day.toString()) && week.containsKey(day.plusDays(1).toString())) "Сегодня и завтра"
                else "Откройте ReMesh, чтобы обновить расписание"
            for (id in ids) {
            val view = sizedWidgetViews(manager, id) { width, height ->
                RemoteViews(context.packageName, R.layout.widget_next_lesson).apply {
                setTextViewText(R.id.widget_label, next?.label ?: "Следующий урок")
                setTextViewText(R.id.widget_title, next?.lesson?.subject ?: if (week.isEmpty()) "Нет расписания" else "Ближайших уроков нет")
                setTextViewText(R.id.widget_detail, text)
                applyStudio(context, "lesson", id, options, width, height)
                setOnClickPendingIntent(R.id.widget_root, open)
            }
            }
            manager.updateAppWidget(id, view)
            }
        }
    }
}
