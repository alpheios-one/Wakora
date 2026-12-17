package app.wakora.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal val storeJson = Json {
  ignoreUnknownKeys = true
  encodeDefaults = true
}

/** DataStore serializer that keeps one value as JSON. */
internal class JsonSerializer<T>(
  private val serializer: KSerializer<T>,
  override val defaultValue: T,
) : Serializer<T> {

  override suspend fun readFrom(input: InputStream): T =
    try {
      storeJson.decodeFromString(serializer, input.readBytes().decodeToString())
    } catch (e: SerializationException) {
      throw CorruptionException("Cannot read store", e)
    } catch (e: IllegalArgumentException) {
      // Thrown by init blocks when stored values are out of range.
      throw CorruptionException("Invalid store data", e)
    }

  override suspend fun writeTo(t: T, output: OutputStream) {
    output.write(storeJson.encodeToString(serializer, t).encodeToByteArray())
  }
}

internal fun <T> jsonDataStore(context: Context, fileName: String, serializer: KSerializer<T>, default: T): DataStore<T> =
  DataStoreFactory.create(
    serializer = JsonSerializer(serializer, default),
    corruptionHandler = ReplaceFileCorruptionHandler { default },
    produceFile = { File(DeviceStorage.filesDir(context), "datastore/$fileName") },
  )
