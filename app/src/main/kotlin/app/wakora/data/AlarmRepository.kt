package app.wakora.data

import android.content.Context
import androidx.datastore.core.DataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Persists alarms. All writes are atomic through DataStore. */
class AlarmRepository(private val store: DataStore<AlarmStore>) {

  // Webhooks always come and are stored with an id, see [withAutomationIds].
  val alarms: Flow<List<Alarm>> = store.data.map { s -> s.alarms.map(Alarm::withAutomationIds).sortedBy { it.hour * 60 + it.minute } }

  suspend fun all(): List<Alarm> = store.data.first().alarms.map(Alarm::withAutomationIds)

  /** Id the next new alarm gets. */
  suspend fun nextId(): Int = store.data.first().nextId

  suspend fun get(id: Int): Alarm? = all().firstOrNull { it.id == id }

  /** Inserts a new alarm and returns it with its assigned id. */
  suspend fun add(build: (id: Int) -> Alarm): Alarm {
    var created: Alarm? = null
    store.updateData { s ->
      val alarm = build(s.nextId).withAutomationIds()
      created = alarm
      s.copy(alarms = s.alarms + alarm, nextId = s.nextId + 1)
    }
    return checkNotNull(created)
  }

  suspend fun update(alarm: Alarm) {
    store.updateData { s -> s.copy(alarms = s.alarms.map { if (it.id == alarm.id) alarm.withAutomationIds() else it }) }
  }

  suspend fun delete(id: Int): Alarm? {
    var removed: Alarm? = null
    store.updateData { s ->
      removed = s.alarms.firstOrNull { it.id == id }
      s.copy(alarms = s.alarms.filterNot { it.id == id })
    }
    return removed
  }

  /** Removes automations of retired types; true if anything changed. */
  suspend fun dropRetiredAutomations(): Boolean {
    var changed = false
    store.updateData { s ->
      if (s.alarms.none { a -> a.automations.any { it.type != AutomationType.WEBHOOK } }) return@updateData s
      changed = true
      s.copy(alarms = s.alarms.map(Alarm::withAutomationIds).map { a -> a.copy(automations = a.automations.filter { it.type == AutomationType.WEBHOOK }) })
    }
    return changed
  }

  /** Changes every alarm with [transform]. */
  suspend fun updateAll(transform: (Alarm) -> Alarm) {
    store.updateData { s -> s.copy(alarms = s.alarms.map { transform(it.withAutomationIds()).withAutomationIds() }) }
  }

  /** Changes the automations of every alarm with [transform]; returns how many changed. */
  suspend fun updateAutomations(transform: (List<Automation>) -> List<Automation>): Int {
    var changed = 0
    store.updateData { s ->
      changed = 0
      s.copy(alarms = s.alarms.map(Alarm::withAutomationIds).map { a ->
        val next = transform(a.automations)
        changed += next.zip(a.automations).count { (n, o) -> n != o }
        if (next == a.automations) a else a.copy(automations = next)
      })
    }
    return changed
  }

    /** Replaces all alarms, e.g. from a backup. */
  suspend fun replaceAll(alarms: List<Alarm>, nextId: Int) {
    store.updateData { AlarmStore(alarms = alarms.map(Alarm::withAutomationIds), nextId = nextId) }
  }

  /** Re-inserts a previously deleted alarm (undo). */
  suspend fun restore(alarm: Alarm) {
    store.updateData { s ->
      if (s.alarms.any { it.id == alarm.id }) s else s.copy(alarms = s.alarms + alarm)
    }
  }

  companion object {
    fun create(context: Context): AlarmRepository =
      AlarmRepository(jsonDataStore(context, "alarms.json", AlarmStore.serializer(), AlarmStore()))
  }
}
