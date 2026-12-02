package ru.mesh.expressive.service

import android.Manifest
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
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import ru.mesh.expressive.MainActivity
import ru.mesh.expressive.R
import ru.mesh.expressive.data.local.SessionManager
import ru.mesh.expressive.data.remote.VipAccounts
import java.security.MessageDigest

internal object SupportNotifications {
    const val OPEN_INBOX = "remesh_open_support_inbox"
    private const val CHANNEL = "remesh_support"
    private const val JOB_ID = 4603
    private const val NOTIFICATION_ID = 4604
    val openInbox = MutableStateFlow(false)

    private fun prefs(context: Context) = context.getSharedPreferences("remesh_support_notifications", Context.MODE_PRIVATE)
    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)

    fun setEnabled(context: Context, enabled: Boolean): Boolean {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        val ok = if (enabled) {
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, SupportNotificationJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60_000L)
                .setPersisted(true)
                .build()
            scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS
        } else {
            scheduler.cancel(JOB_ID)
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
            true
        }
        prefs(context).edit().putBoolean("enabled", enabled && ok).apply()
        return ok
    }

    suspend fun check(context: Context) {
        if (!enabled(context) || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        val session = SessionManager(context)
        val invite = session.vipInvite
        if (invite.isBlank()) return
        val latest = VipAccounts.latestSupport(invite)
        if (latest == 0L || session.vipInvite != invite || !enabled(context)) return
        val key = MessageDigest.getInstance("SHA-256").digest(invite.toByteArray()).joinToString("") { "%02x".format(it) }
        val prefs = prefs(context)
        if (latest <= prefs.getLong(key, 0L)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Поддержка ReMesh", NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(CHANNEL).importance == NotificationManager.IMPORTANCE_NONE) return
        val intent = Intent(context, MainActivity::class.java).putExtra(OPEN_INBOX, true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(context, NOTIFICATION_ID, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(NOTIFICATION_ID, NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_remesh_notification)
            .setContentTitle("Поддержка ReMesh")
            .setContentText("Новое обращение от пользователя")
            .setContentIntent(pending).setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build())
        prefs.edit().putLong(key, latest).apply()
    }
}

class SupportNotificationJob : JobService() {
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        running = CoroutineScope(Dispatchers.Main).launch {
            try {
                SupportNotifications.check(applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The next scheduled check retries transient failures.
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return false
    }

    override fun onDestroy() {
        running?.cancel()
        super.onDestroy()
    }
}
