package com.pageswipe.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * v3.6.4 auto backup: a daily backup plus one ~2 minutes after a big change (an import, a Merge restore, 25 shelf
 * edits), through WorkManager. It reads the app's saved state from disk (no UI), saves like Quick save, keeps the
 * newest N (7 / 14 / 30, default 14) and is silent unless it fails: then one low-importance "Backups" notification
 * (only when notifications are allowed, and not the same problem twice in three days), else a line the next time the
 * app opens.
 */
class BackupWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        if (!BackupPrefs.autoOn(app)) return Result.success()
        val reason = inputData.getString(KEY_REASON) ?: "daily"
        val outcome = withContext(Dispatchers.IO) { runCatching { BackupAuto.run(app, reason) } }
        val failure = outcome.fold(
            onSuccess = { it },
            onFailure = { t ->
                BackupLog.add(app, "auto ($reason) failed: ${BackupLog.describe(t)}")
                BackupAuto.Failure("the backup couldn't be saved", "error")
            }
        )
        if (failure != null) BackupAuto.report(app, failure)
        return Result.success()
    }

    companion object {
        const val KEY_REASON = "reason"
    }
}

object BackupAuto {
    class Failure(val reason: String, val kind: String)

    /** One auto backup from the saved state on disk. Null on success (or when there's nothing to back up yet). */
    fun run(context: Context, reason: String): Failure? {
        val app = context.applicationContext
        val state = CompleteProfileVault.loadSavedForBackup(app)
        if (state == null || state.books.none { it.vibe != ShelfVibe.UNRATED || it.isUserAdded }) {
            BackupLog.add(app, "auto ($reason) skipped: nothing of the reader's on the shelf yet")
            return null
        }
        val password = if (BackupPrefs.protectOn(app)) {
            BackupPrefs.rememberedPassword(app) ?: run {
                BackupLog.add(app, "auto ($reason) failed: the phone's backup password is no longer available")
                return Failure("Leafwhirl needs your backup password again (Backup & restore › Protect backups with a password)", "password")
            }
        } else {
            null
        }
        try {
            val snap = BackupFiles.snapshot(app, state)
            return when (val r = BackupFiles.save(app, snap, replace = false, keepNewest = BackupPrefs.autoKeep(app), password = password, trigger = "auto ($reason)")) {
                is BackupFiles.SaveResult.Saved -> {
                    BackupPrefs.noteBackupSaved(app, r.where)
                    null
                }
                is BackupFiles.SaveResult.Failed -> Failure(r.reason, r.kind)
            }
        } finally {
            password?.fill(' ')
        }
    }

    /** Tells the reader once: a quiet notification when allowed, else a line the next time the app opens. */
    fun report(context: Context, failure: Failure) {
        val app = context.applicationContext
        // The same problem is told at most once in three days.
        if (!BackupPrefs.claimFailureNotice(app, failure.kind)) return
        val line = "The auto backup didn't save: ${failure.reason}."
        val allowed = (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            runCatching { NotificationManagerCompat.from(app).areNotificationsEnabled() }.getOrDefault(false)
        if (!allowed) {
            BackupPrefs.setPendingNotice(app, line)
            return
        }
        runCatching {
            val manager = app.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(CHANNEL_ID, "Backups", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Only when an automatic backup couldn't be saved."
            channel.setShowBadge(false)
            manager?.createNotificationChannel(channel)
        }
        val open = Intent(app, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            app,
            NOTIFICATION_ID,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val note = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_book)
            .setContentTitle("Backup didn't save")
            .setContentText(failure.reason.replaceFirstChar { it.uppercase() } + ".")
            .setStyle(NotificationCompat.BigTextStyle().bigText(failure.reason.replaceFirstChar { it.uppercase() } + "."))
            .setColor(0xFFC9A86A.toInt())
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        try {
            NotificationManagerCompat.from(app).notify(NOTIFICATION_ID, note)
        } catch (e: SecurityException) {
            // Notifications were turned off between the check and the post: the line waits for the next open.
            BackupPrefs.setPendingNotice(app, line)
        }
    }

    private const val CHANNEL_ID = "leafwhirl_backups"
    private const val NOTIFICATION_ID = 6401
}

/** v3.6.4: keeps the two WorkManager jobs in step with the Auto backup setting. */
object BackupSchedule {
    private const val DAILY = "leafwhirl_backup_daily"
    private const val SOON = "leafwhirl_backup_after_change"
    const val BIG_CHANGE_EDITS = 25

    private fun constraints(): Constraints = Constraints.Builder()
        .setRequiresBatteryNotLow(true)
        .setRequiresStorageNotLow(true)
        .build()

    /** Daily backup on (KEEP: an existing schedule is left as it is) or both jobs off. Safe on every start. */
    fun sync(context: Context) {
        runCatching {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (BackupPrefs.autoOn(context)) {
                val daily = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS)
                    .setInitialDelay(1, TimeUnit.HOURS)
                    .setConstraints(constraints())
                    .setInputData(workDataOf(BackupWorker.KEY_REASON to "daily"))
                    .build()
                wm.enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, daily)
            } else {
                wm.cancelUniqueWork(DAILY)
                wm.cancelUniqueWork(SOON)
            }
        }
    }

    /** One backup about two minutes after a big change (REPLACE: a newer change restarts the wait). */
    fun afterBigChange(context: Context, reason: String) {
        if (!BackupPrefs.autoOn(context)) return
        runCatching {
            val soon = OneTimeWorkRequestBuilder<BackupWorker>()
                .setInitialDelay(2, TimeUnit.MINUTES)
                .setConstraints(constraints())
                .setInputData(workDataOf(BackupWorker.KEY_REASON to reason))
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(SOON, ExistingWorkPolicy.REPLACE, soon)
            BackupPrefs.resetEdits(context)
        }
    }
}
