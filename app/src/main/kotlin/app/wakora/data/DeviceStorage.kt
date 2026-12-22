package app.wakora.data

import android.content.Context
import android.os.UserManager
import android.util.Log
import java.io.File

/**
 * Where Wakora keeps its data: the device protected storage, which Android opens right after a
 * reboot, before the user unlocks the phone for the first time (Direct Boot). Alarms are planned
 * and ring in that state too, as with the system clock. Alarm times, labels and own sounds are
 * nothing that needs the stronger, credential protected storage.
 */
object DeviceStorage {
  private const val TAG = "DeviceStorage"
  private const val STORE_DIR = "datastore"
  private const val SOUND_DIR = "sounds"

  fun filesDir(context: Context): File = context.createDeviceProtectedStorageContext().filesDir

  /** False between a reboot and the first unlock; the credential protected storage is closed then. */
  fun isUnlocked(context: Context): Boolean = context.getSystemService(UserManager::class.java).isUserUnlocked

  /**
   * Moves the data of versions before Direct Boot support out of the credential protected storage,
   * once, and points stored sound paths at the moved files. Needs the phone unlocked; must run
   * before any store is opened.
   */
  fun migrate(context: Context) {
    if (!isUnlocked(context)) return
    val oldRoot = context.filesDir
    val newRoot = filesDir(context)
    if (oldRoot.canonicalPath == newRoot.canonicalPath) return
    try {
      val oldSounds = File(oldRoot, SOUND_DIR)
      val newSounds = File(newRoot, SOUND_DIR)
      oldSounds.listFiles()?.forEach { file ->
        val target = File(newSounds, file.name)
        newSounds.mkdirs()
        if (target.exists() || file.copyTo(target).length() == file.length()) file.delete()
      }
      oldSounds.delete()

      val oldStores = File(oldRoot, STORE_DIR)
      val newStores = File(newRoot, STORE_DIR)
      oldStores.listFiles()?.forEach { file ->
        val target = File(newStores, file.name)
        if (!file.name.endsWith(".json") || target.exists()) {
          file.delete()
          return@forEach
        }
        newStores.mkdirs()
        // Own sounds are stored as file URIs; they now live in the new folder.
        var text = file.readText()
        for (old in listOf(oldSounds.path, oldSounds.canonicalPath)) text = text.replace(old, newSounds.path)
        val temp = File(newStores, "${file.name}.tmp")
        temp.writeText(text)
        if (temp.renameTo(target)) {
          file.delete()
          // A store written by such an old version: let StoredDataUpgrade apply every step again.
          File(newStores, StoredDataUpgrade.VERSION_FILE).delete()
        }
      }
      oldStores.delete()
    } catch (e: Exception) {
      // Whatever is left stays in place and is tried again on the next start.
      Log.w(TAG, "Moving data to device protected storage failed", e)
    }
  }
}
