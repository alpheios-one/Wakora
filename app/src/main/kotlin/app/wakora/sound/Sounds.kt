package app.wakora.sound

import android.content.ContentResolver
import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.net.toUri
import app.wakora.R
import app.wakora.data.DeviceStorage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Alarm sounds: what the user chose, the files they imported, and the fallback chain that makes
 * sure an alarm always makes a sound.
 *
 * A sound is stored as a URI string. Imported files are copied into the app's own storage, so
 * deleting the original does not silence the alarm; if even that copy is gone, the chain moves on.
 */
object Sounds {
  private const val TAG = "Sounds"
  private const val DIR = "sounds"

  /** The sound shipped with the app; it cannot go missing. */
  fun builtIn(context: Context): Uri = Uri.Builder()
    .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
    .authority(context.packageName)
    .appendPath("raw")
    // By name, not by id: ids may change between versions, and the URI is stored in the settings.
    .appendPath(context.resources.getResourceEntryName(R.raw.wakora_tone))
    .build()

  /** Names of the user's radio stations by address; kept current from the settings by the app. */
  @Volatile var streamNames: Map<String, String> = emptyMap()

  /** Whether [uri] is an internet radio stream rather than a sound on the phone. */
  fun isStream(uri: String?): Boolean = uri != null && (uri.startsWith("https://", ignoreCase = true) || uri.startsWith("http://", ignoreCase = true))

  fun isBuiltIn(context: Context, uri: String?) = uri != null && uri == builtIn(context).toString()

  private fun dir(context: Context) = File(DeviceStorage.filesDir(context), DIR)

  fun isImported(context: Context, uri: String?): Boolean =
    uri != null && uri.toUri().scheme == ContentResolver.SCHEME_FILE && uri.toUri().path?.startsWith(dir(context).path) == true

  /**
   * Sounds to try, in order: the alarm's own, the default from the settings, the system alarm,
   * ringtone and notification sounds, and finally the built-in one. Missing ones are left out.
   * The ringing service still falls back to a generated tone if every entry fails to play.
   */
  fun candidates(context: Context, alarmSound: String?, defaultSound: String?): List<Uri> {
    val system = listOf(RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE, RingtoneManager.TYPE_NOTIFICATION)
      .mapNotNull { RingtoneManager.getActualDefaultRingtoneUri(context, it) }
    // Streams are played and watched by the ringing service itself; this list is what follows them.
    val chosen = listOfNotNull(alarmSound, defaultSound).filterNot { isStream(it) }.map { it.toUri() }
    return (chosen + system + builtIn(context)).distinct().filter { isAvailable(context, it) }
  }

  /** Whether [uri] still points to something that can be opened. */
  fun isAvailable(context: Context, uri: Uri): Boolean = when (uri.scheme) {
    ContentResolver.SCHEME_FILE -> uri.path?.let { File(it) }?.let { it.isFile && it.length() > 0 } == true
    else -> try {
      context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } == true
    } catch (e: Exception) {
      Log.w(TAG, "Sound not available: $uri", e)
      false
    }
  }

  /** A stream counts as available: whether it plays is only known when it rings, with a fallback then. */
  fun isAvailable(context: Context, uri: String?): Boolean = uri == null || isStream(uri) || isAvailable(context, uri.toUri())

  /** Display name of [uri], or null for the system default alarm sound. */
  fun title(context: Context, uri: String?): String {
    if (isStream(uri)) return streamNames[uri] ?: uri?.toUri()?.host ?: uri.orEmpty()
    val resolved = uri?.toUri() ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
    return when {
      resolved == null -> context.getString(R.string.sound_builtin)
      isBuiltIn(context, resolved.toString()) -> context.getString(R.string.sound_builtin)
      resolved.scheme == ContentResolver.SCHEME_FILE -> File(resolved.path.orEmpty()).nameWithoutExtension
      else -> runCatching { RingtoneManager.getRingtone(context, resolved)?.getTitle(context) }.getOrNull() ?: "—"
    }
  }

  /** Copies the audio file at [source] into app storage (an own file; as many as wanted); returns its new URI, or null on failure. */
  suspend fun import(context: Context, source: Uri): String? = withContext(Dispatchers.IO) {
    try {
      val name = displayName(context, source)
      val target = uniqueFile(dir(context).apply { mkdirs() }, name)
      context.contentResolver.openInputStream(source)?.use { input -> target.outputStream().use { input.copyTo(it) } }
        ?: return@withContext null
      if (target.length() == 0L) {
        target.delete()
        null
      } else {
        Uri.fromFile(target).toString()
      }
    } catch (e: Exception) {
      Log.w(TAG, "Import failed: $source", e)
      null
    }
  }

  /** The user's own files, oldest first. They stay until the user deletes them, used or not. */
  fun ownSounds(context: Context): List<String> =
    dir(context).listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() }?.map { Uri.fromFile(it).toString() }.orEmpty()

  /** Deletes one of the user's own files. */
  suspend fun deleteOwn(context: Context, uri: String) = withContext(Dispatchers.IO) {
    if (isImported(context, uri)) uri.toUri().path?.let { File(it).delete() }
  }

  private fun displayName(context: Context, uri: Uri): String {
    val raw = runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
      }
    }.getOrNull() ?: uri.lastPathSegment ?: "sound"
    // Keep the name readable but safe as a file name.
    return raw.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").take(80).ifBlank { "sound" }
  }

  private fun uniqueFile(dir: File, name: String): File {
    var file = File(dir, name)
    var n = 2
    while (file.exists()) {
      file = File(dir, "${name.substringBeforeLast('.')} ($n)${name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }}")
      n++
    }
    return file
  }
}
