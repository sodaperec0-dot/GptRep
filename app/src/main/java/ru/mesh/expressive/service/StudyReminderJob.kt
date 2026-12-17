package ru.mesh.expressive.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import ru.mesh.expressive.MainActivity
import ru.mesh.expressive.R
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.util.MarksNotificationManager

class StudyReminderJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        if (!MarksNotificationManager.hasNotificationPermission(this)) return false
        val session = SessionManager(this)
        val noteScope = session.vipHistoryScope ?: return false
        val notes = session.studyNotes
        val now = System.currentTimeMillis()
        val due = notes.filter { !it.notified && it.remindAt != null && it.remindAt <= now }
        if (due.isNotEmpty()) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Личные напоминания", NotificationManager.IMPORTANCE_DEFAULT))
            if (manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE) {
                val owner = session.navigationOwner
                val open = if (owner != null) MarksNotificationManager.openDiary(this, owner, "NOTES") else {
                    val intent = Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra("mesh_open_study_notes", true)
                    PendingIntent.getActivity(this, JOB_ID, intent, PendingIntent.FLAG_IMMUTABLE)
                }
                val notification = NotificationCompat.Builder(this, CHANNEL)
                    .setSmallIcon(R.drawable.ic_remesh_notification)
                    .setContentTitle("Личные отметки")
                    .setContentText("Откройте дневник, чтобы посмотреть напоминания.")
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .build()
                if (session.vipHistoryScope != noteScope) return false
                val delivered = try {
                    when {
                        owner != null -> session.deliverForDiary(owner) {
                            manager.notify(MarksNotificationManager.tag(owner), JOB_ID, notification)
                        }
                        !session.isLoggedIn -> { manager.notify(JOB_ID, notification); true }
                        else -> false
                    }
                } catch (_: SecurityException) {
                    false
                }
                if (delivered) session.updateReminders(noteScope, due.associateWith { it.copy(notified = true) })
            }
        }
        val next = session.studyNotes.filter { !it.notified && (it.remindAt ?: 0) > now }.mapNotNull { it.remindAt }.minOrNull()
        if (next != null) android.os.Handler(mainLooper).post { enqueue(this, next) }
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val JOB_ID = 4202
        private const val CHANNEL = "study_note_reminders"

        internal fun reconcile(
            context: Context,
            session: SessionManager,
            scheduleByDay: Map<String, List<ru.mesh.expressive.data.model.LessonScheduleItem>>
        ): Boolean {
            if (scheduleByDay.isEmpty()) return false
            val now = java.time.Instant.now()
            val zone = java.time.ZoneId.systemDefault()
            val lessons = scheduleByDay.values.flatten()
            val noteScope = session.vipHistoryScope ?: return false
            val original = session.studyNotes
            val updated = original.map { note ->
                val previous = note.remindAt
                if (!note.followNextLesson || note.notified || (previous != null && previous <= now.toEpochMilli())) {
                    note
                } else {
                    val next = ru.mesh.expressive.util.nextStudyReminder(note.target, lessons, now, zone)
                    val previousDay = previous?.let {
                        java.time.Instant.ofEpochMilli(it).plusSeconds(900).atZone(zone).toLocalDate().toString()
                    }
                    if (next == null && previousDay != null && previousDay !in scheduleByDay) note
                    else note.copy(remindAt = next)
                }
            }
            if (updated == original) return false
            if (!session.updateReminders(noteScope, original.zip(updated).toMap())) return false
            schedule(context, session)
            return true
        }

        internal fun schedule(context: Context, session: SessionManager) {
            val soonest = session.studyNotes.filterNot { it.notified }.mapNotNull { it.remindAt }.minOrNull()
            if (soonest == null || !MarksNotificationManager.hasNotificationPermission(context)) {
                context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
            } else {
                enqueue(context, soonest)
            }
        }

        private fun enqueue(context: Context, time: Long) {
            val delay = (time - System.currentTimeMillis()).coerceAtLeast(0L)
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, StudyReminderJob::class.java))
                .setMinimumLatency(delay)
                .setOverrideDeadline(delay + 60_000L)
                .setPersisted(true)
                .build()
            context.getSystemService(JobScheduler::class.java).schedule(job)
        }
    }
}
