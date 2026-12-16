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
import ru.mesh.expressive.MainActivity
import ru.mesh.expressive.R
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.theme.UiOption
import ru.mesh.expressive.util.schoolCountdown
import ru.mesh.expressive.util.inProgressAt
import ru.mesh.expressive.util.parseLessonTime
import ru.mesh.expressive.util.roomLabel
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
            val week = if (session.isLoggedIn) session.cachedWeekSchedule.orEmpty() else emptyMap()
            val lessons = week[day.toString()].orEmpty().filterNot { it.isCanceled || (session.hideExtraActivities && it.isExtraActivity) }
            val time = now.toLocalTime()
            val timer = schoolCountdown(lessons, time)
            val pause = timer?.takeUnless { it.duringLesson }
            val current = lessons.firstOrNull { it.inProgressAt(time) }
            val alarm = context.getSystemService(AlarmManager::class.java)
            val exact = Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()
            val showClock = timer != null && exact
            val title = when {
                timer != null -> "До ${timer.bellTime}"
                !week.containsKey(day.toString()) -> "Нет расписания"
                current != null -> "Сейчас урок"
                lessons.isEmpty() -> "Уроков нет"
                lessons.any { parseLessonTime(it.startTime)?.isAfter(time) == true } -> "До первого урока"
                else -> "Уроки закончились"
            }
            val detail = when {
                pause != null -> listOf(pause.lesson.startTime, pause.lesson.subject,
                    pause.lesson.roomLabel().takeIf { options[UiOption.WIDGET_ROOM] == 0 }.orEmpty())
                    .filter(String::isNotBlank).joinToString(" · ")
                current != null -> "${current.subject} · до ${current.endTime}"
                !week.containsKey(day.toString()) -> "Откройте ReMesh для обновления"
                else -> lessons.mapNotNull { parseLessonTime(it.startTime) }.filter { it > time }.minOrNull()
                    ?.let { "Начало занятий в $it" } ?: day.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.forLanguageTag("ru")))
            }
            for (id in ids) {
            val views = sizedWidgetViews(manager, id) { width, height ->
                RemoteViews(context.packageName, R.layout.widget_next_lesson).apply {
                setTextViewText(R.id.widget_label, timer?.label ?: "Уроки и перемены")
                setTextViewText(R.id.widget_title, title)
                setTextViewText(R.id.widget_detail, detail)
                setViewVisibility(R.id.widget_title, if (showClock) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.widget_clock, if (showClock) View.VISIBLE else View.GONE)
                setChronometerCountDown(R.id.widget_clock, true)
                setChronometer(R.id.widget_clock, SystemClock.elapsedRealtime() + (timer?.remainingSeconds ?: 0) * 1000, null, showClock)
                val privateMode = WidgetAppearanceStore.flag(context,"timer", id, "private")
                val finish = if (WidgetAppearanceStore.flag(context,"timer", id, "end"))
                    lessons.filterNot { it.isCanceled }.mapNotNull { ru.mesh.expressive.util.parseLessonTime(it.endTime) }.maxOrNull()
                    else null
                val summary = if (privateMode && timer != null) "До " + timer.lesson.endTime else detail
                setTextViewText(R.id.widget_detail, if (finish == null) summary else "$summary · Конец $finish")
                applyStudio(context, "timer", id, options, width, height)
                setOnClickPendingIntent(R.id.widget_root, lessonIntent(context, session, timer?.lesson ?: current, 4204))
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
