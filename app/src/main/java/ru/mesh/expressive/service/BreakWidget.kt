package ru.mesh.expressive.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import ru.mesh.expressive.R
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.util.lessonsOn
import ru.mesh.expressive.util.parseLessonTime
import java.time.ZonedDateTime

class BreakWidget : AppWidgetProvider() {
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) =
        refresh(context)

    override fun onDeleted(context: Context, ids: IntArray) = WidgetAppearanceStore.remove(context, "timer", ids)

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        NextLessonWidget.refresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            BOUNDARY, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> NextLessonWidget.refresh(context)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onDisabled(context: Context) {
        refresh(context)
    }

    companion object {
        private const val BOUNDARY = "ru.mesh.expressive.WIDGET_BOUNDARY"

        private fun boundaryIntent(context: Context) = PendingIntent.getBroadcast(
            context, 0, Intent(context, BreakWidget::class.java).setAction(BOUNDARY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        internal fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, BreakWidget::class.java))
            val nextIds = manager.getAppWidgetIds(ComponentName(context, NextLessonWidget::class.java))
            if (ids.isEmpty() && nextIds.isEmpty()) {
                context.getSystemService(AlarmManager::class.java).cancel(boundaryIntent(context))
                return
            }
            val session = SessionManager(context)
            val options = UiCustomization.decode(session.uiCustomizationSpec)
            val now = ZonedDateTime.now()
            val day = now.toLocalDate()
            val calendar = session.widgetSchedule()
            val week = calendar.days
            val lessons = week.lessonsOn(day, calendar.hideExtra).filterNot { it.isCanceled }
            val time = now.toLocalTime()
            val moment = timerWidgetMoment(lessons, time)
            val timer = moment.timer
            val alarm = context.getSystemService(AlarmManager::class.java)
            val exact = Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()
            val showClock = timer != null && exact
            val title = when {
                timer != null -> "До ${timer.bellTime}"
                moment.duringLesson -> "Сейчас занятие"
                moment.lesson != null -> "До первого урока"
                calendar.owner == null -> "Войдите в ReMesh"
                day.toString() !in calendar.covered -> "Нет расписания"
                lessons.isEmpty() -> "Уроков нет"
                else -> "Уроки закончились"
            }
            val open = lessonIntent(context, calendar.owner, moment.lesson, 4204)
            val end = lessons.mapNotNull { parseLessonTime(it.endTime) }.maxOrNull()
            for (id in ids) {
                val privateMode = WidgetAppearanceStore.flag(context, "timer", id, "private")
                val showEnd = WidgetAppearanceStore.flag(context, "timer", id, "end")
                val detail = moment.detail(privateMode, options[UiOption.WIDGET_ROOM] == 0).ifBlank {
                    if (day.toString() !in calendar.covered) "Откройте ReMesh для обновления"
                    else day.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.forLanguageTag("ru")))
                }
                val views = sizedWidgetViews(manager, id) { width, height ->
                    RemoteViews(context.packageName, R.layout.widget_next_lesson).apply {
                        setTextViewText(R.id.widget_label, timer?.label ?: "Уроки и перемены")
                        setTextViewText(R.id.widget_title, title)
                        setTextViewText(R.id.widget_detail, if (showEnd && end != null) "$detail · Конец $end" else detail)
                        setViewVisibility(R.id.widget_title, if (showClock) View.GONE else View.VISIBLE)
                        setViewVisibility(R.id.widget_clock, if (showClock) View.VISIBLE else View.GONE)
                        setChronometerCountDown(R.id.widget_clock, true)
                        setChronometer(R.id.widget_clock, SystemClock.elapsedRealtime() + (timer?.remainingSeconds ?: 0) * 1000, null, showClock)
                        applyStudio(context, "timer", id, options, width, height)
                        setOnClickPendingIntent(R.id.widget_root, open)
                    }
                }
                manager.updateAppWidget(id, views)
            }

            val nextBoundary = lessons.flatMap { listOf(it.startTime, it.endTime) }.mapNotNull(::parseLessonTime)
                .filter { it > time }.minOrNull()
            val trigger = nextBoundary?.let { day.atTime(it).atZone(now.zone) } ?: day.plusDays(1).atStartOfDay(now.zone)
            val atMillis = trigger.toInstant().toEpochMilli()
            val action = boundaryIntent(context)
            val hasLaterDay = week.keys.any { date -> date > day.toString() }
            if (nextBoundary == null && !week.containsKey(day.toString()) && !hasLaterDay) {
                alarm.cancel(action)
                return
            }
            if (exact && nextBoundary != null) {
                try {
                    alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, action)
                } catch (_: SecurityException) {
                    // The user can revoke exact alarm access between check and scheduling.
                    alarm.set(AlarmManager.RTC, atMillis, action)
                }
            } else {
                alarm.set(AlarmManager.RTC, atMillis, action)
            }
        }
    }
}

internal fun RemoteViews.styleWidget(options: UiCustomization) {
    setInt(R.id.widget_root, "setBackgroundResource", when (options[UiOption.WIDGET_STYLE]) {
        1 -> R.drawable.widget_lesson_blue
        2 -> R.drawable.widget_lesson_dark
        else -> R.drawable.widget_lesson_background
    })
}
