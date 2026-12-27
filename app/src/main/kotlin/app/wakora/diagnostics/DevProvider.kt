package app.wakora.diagnostics

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.wakora.alarm.AlarmRingService
import app.wakora.data.Changelog
import app.wakora.wakora
import java.io.FileNotFoundException
import java.time.ZonedDateTime
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * The development interface: lets a computer connected through adb read and change what the user
 * sees and sets on the screen, without looking at the screen. Guarded by `android.permission.DUMP`,
 * which the adb shell holds and apps cannot get, so nothing else on the phone reaches it.
 * The commands are listed in the repository's CLAUDE.md; `tools/wakora-dev.sh` wraps them.
 *
 * - `content read --uri content://<app id>.dev/state`: alarms, settings and next rings ([DevState]).
 * - `content read --uri content://<app id>.dev/events[?days=N]`: the [EventLog], 7 days by default.
 * - `content write --uri content://<app id>.dev/alarm < alarm.json`: saves one alarm as the alarm
 *   editor does (a new id or 0 adds it), and plans it.
 * - `content write --uri content://<app id>.dev/settings < settings.json`: replaces the settings as
 *   the settings screen saves them.
 * - `content delete --uri content://<app id>.dev/alarm/<id>`: deletes an alarm as the list does.
 * - `echo <id> | content write --uri content://<app id>.dev/try`: rings an alarm now with all its
 *   settings, as "Try it now" in the alarm editor does; nothing about the alarm changes.
 *
 * Every change goes through the same code as the screen, so it is planned and stored the same way,
 * and is noted in the [EventLog].
 */
class DevProvider : ContentProvider() {

  override fun onCreate(): Boolean = true

  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    val path = uri.pathSegments
    return if (mode.startsWith("r")) {
      val text = when (path.firstOrNull()) {
        "state" -> state()
        "events" -> EventLog.read(uri.getQueryParameter("days")?.toLongOrNull() ?: EventLog.KEEP_DAYS).joinToString("\n", postfix = "\n")
        else -> throw FileNotFoundException("Unknown: ${uri.path}; read state or events")
      }
      send(text)
    } else {
      val apply: (String) -> Unit = when (path.firstOrNull()) {
        "alarm" -> ::saveAlarm
        "settings" -> ::saveSettings
        "try" -> ::tryNow
        else -> throw FileNotFoundException("Unknown: ${uri.path}; write alarm, settings or try")
      }
      receive(apply)
    }
  }

  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
    val path = uri.pathSegments
    val id = path.getOrNull(1)?.toIntOrNull()
    if (path.firstOrNull() != "alarm" || id == null) return 0
    val app = checkNotNull(context).wakora
    val deleted = runBlocking { app.controller.delete(id) }
    EventLog.i(TAG, if (deleted != null) "Alarm $id deleted through the development interface" else "Alarm $id to delete not found")
    return if (deleted != null) 1 else 0
  }

  private fun state(): String {
    val app = checkNotNull(context).wakora
    return runBlocking {
      DevStates.encode(
        DevStates.of(
          appVersion = Changelog.currentVersion(app),
          alarms = app.repository.all(),
          nextId = app.repository.nextId(),
          settings = app.settings.settings.first(),
          now = ZonedDateTime.now(),
        ),
      )
    }
  }

  private fun saveAlarm(text: String) {
    val app = checkNotNull(context).wakora
    val alarm = DevStates.decodeAlarm(text)
    val next = runBlocking { app.controller.save(alarm) }
    EventLog.i(TAG, "Alarm ${if (alarm.id > 0) alarm.id else "(new)"} saved through the development interface; next ring $next")
  }

  private fun saveSettings(text: String) {
    val app = checkNotNull(context).wakora
    runBlocking { app.settings.update { DevStates.decodeSettings(text, it) } }
    EventLog.i(TAG, "Settings saved through the development interface")
  }

  private fun tryNow(text: String) {
    val context = checkNotNull(context)
    val id = requireNotNull(text.trim().toIntOrNull()) { "Write the id of an alarm to try" }
    if (runBlocking { context.wakora.repository.get(id) } == null) return EventLog.w(TAG, "Alarm $id to try not found")
    EventLog.i(TAG, "Alarm $id tried now through the development interface")
    runBlocking { AlarmRingService.tryOutAsSet(context, id) }
  }

  /** A pipe the caller reads [text] from. */
  private fun send(text: String): ParcelFileDescriptor {
    val (read, write) = ParcelFileDescriptor.createPipe()
    thread(name = "DevProvider-read") {
      ParcelFileDescriptor.AutoCloseOutputStream(write).use { it.write(text.toByteArray()) }
    }
    return read
  }

  /** A pipe the caller writes into; once it is closed, [apply] gets all of it. */
  private fun receive(apply: (String) -> Unit): ParcelFileDescriptor {
    val (read, write) = ParcelFileDescriptor.createPipe()
    thread(name = "DevProvider-write") {
      val text = ParcelFileDescriptor.AutoCloseInputStream(read).use { it.readBytes().decodeToString() }
      try {
        apply(text)
      } catch (e: Exception) {
        EventLog.w(TAG, "Write through the development interface refused", e)
      }
    }
    return write
  }

  override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
  override fun getType(uri: Uri): String = "application/json"
  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

  private companion object {
    const val TAG = "DevProvider"
  }
}
