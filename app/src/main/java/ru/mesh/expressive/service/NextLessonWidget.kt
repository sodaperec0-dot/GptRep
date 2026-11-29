package ru.mesh.expressive.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        render(context, manager, appWidgetIds)
    }

    companion object {
        internal fun refresh(context: Context) {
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
            val view = RemoteViews(context.packageName, R.layout.widget_next_lesson).apply {
                setTextViewText(R.id.widget_label, next?.label ?: "Следующий урок")
                setTextViewText(R.id.widget_title, next?.lesson?.subject ?: if (week.isEmpty()) "Нет расписания" else "Ближайших уроков нет")
                setTextViewText(R.id.widget_detail, text)
                setInt(R.id.widget_root, "setBackgroundResource", when (options[UiOption.WIDGET_STYLE]) {
                    1 -> R.drawable.widget_lesson_blue
                    2 -> R.drawable.widget_lesson_dark
                    else -> R.drawable.widget_lesson_background
                })
                setOnClickPendingIntent(R.id.widget_root, open)
            }
            manager.updateAppWidget(ids, view)
        }
    }
}
