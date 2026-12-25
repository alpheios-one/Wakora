package app.wakora.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.wakora.diagnostics.EventLog
import app.wakora.wakora
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/** Makes the daily backup kept in the app, while [AppSettings.autoBackup] is on. */
class DailyBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

  override suspend fun doWork(): Result {
    val app = applicationContext.wakora
    val settings = app.settings.settings.first()
    if (!settings.autoBackup) return Result.success()
    return try {
      val saved = KeptBackups.keepDaily(applicationContext, settings)
      EventLog.i(TAG, "Daily backup kept: ${saved.name}")
      Result.success()
    } catch (e: Exception) {
      EventLog.w(TAG, "Daily backup failed", e)
      Result.retry()
    }
  }

  companion object {
    private const val TAG = "DailyBackup"
    private const val WORK = "daily-backup"

    /**
     * Plans the daily backup, or stops it, as [on] says; planning it again keeps its rhythm. Background
     * work is not available before the first unlock after a reboot; the
     * [app.wakora.alarm.SystemEventReceiver] plans it once the phone is unlocked.
     */
    fun plan(context: Context, on: Boolean) {
      if (!DeviceStorage.isUnlocked(context)) return
      val work = WorkManager.getInstance(context)
      if (!on) return work.cancelUniqueWork(WORK).let { }
      val request = PeriodicWorkRequestBuilder<DailyBackupWorker>(1, TimeUnit.DAYS).build()
      work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

  }
}

/** The backups kept in the app: what goes into them and where they lie. */
object KeptBackups {
  fun store(context: Context) = BackupStore(File(context.filesDir, BackupStore.FOLDER))

  /** All alarms and settings as a backup file, as "Save to file" writes it. */
  suspend fun currentText(context: Context): String {
    val app = context.wakora
    val backup = Backups.create(app.repository.all(), app.repository.nextId(), app.settings.settings.first(), Changelog.currentVersion(context))
    return Backups.encode(backup)
  }

  /** Keeps a backup made by hand now, and drops what is older than [keepDays] days. */
  suspend fun keepManual(context: Context, keepDays: Int): StoredBackup {
    val store = store(context)
    val saved = store.saveManual(currentText(context))
    store.prune(keepDays.coerceIn(1, BackupStore.MAX_KEEP_DAYS))
    return saved
  }

  suspend fun keepDaily(context: Context, settings: AppSettings): StoredBackup =
    store(context).saveDaily(currentText(context), settings.backupKeepDays.coerceIn(1, BackupStore.MAX_KEEP_DAYS))
}
