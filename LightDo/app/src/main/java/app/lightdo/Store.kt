package app.lightdo

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class Task(val id: Long, val title: String, val list: String, val due: Long?, val done: Boolean = false)
data class Note(val id: Long, val title: String, val body: String)

val campusLists = listOf("📖" to "Learning", "🔴" to "Satgas", "🎉" to "Event Kampus", "🎖️" to "Angkatan 2024")
val personalLists = listOf("🏠" to "Personal", "❎" to "Won't Do")
val allLists = listOf("📥" to "Inbox") + campusLists + personalLists

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("lightdo", Context.MODE_PRIVATE)
    val tasks = mutableStateListOf<Task>()
    val notes = mutableStateListOf<Note>()
    private var lastId = 0L

    init {
        JSONArray(prefs.getString("tasks", "[]")).forEachObject {
            tasks.add(Task(it.getLong("id"), it.getString("title"), it.getString("list"),
                if (it.has("due")) it.getLong("due") else null, it.getBoolean("done")))
        }
        JSONArray(prefs.getString("notes", "[]")).forEachObject {
            notes.add(Note(it.getLong("id"), it.getString("title"), it.getString("body")))
        }
    }

    fun newId(): Long {
        lastId = maxOf(System.currentTimeMillis(), lastId + 1)
        return lastId
    }

    fun addTask(title: String, list: String, due: LocalDate?) {
        tasks.add(Task(newId(), title, list, due?.toEpochDay()))
        save()
    }

    fun toggle(task: Task) {
        val i = tasks.indexOfFirst { it.id == task.id }
        if (i >= 0) tasks[i] = task.copy(done = !task.done)
        save()
    }

    fun delete(task: Task) {
        tasks.removeAll { it.id == task.id }
        save()
    }

    /** Saves a note; a completely empty note is removed. */
    fun putNote(note: Note) {
        val i = notes.indexOfFirst { it.id == note.id }
        if (note.title.isBlank() && note.body.isBlank()) {
            if (i >= 0) notes.removeAt(i)
        } else if (i >= 0) notes[i] = note else notes.add(0, note)
        save()
    }

    private fun save() {
        val t = JSONArray()
        tasks.forEach {
            t.put(JSONObject().put("id", it.id).put("title", it.title).put("list", it.list)
                .put("due", it.due).put("done", it.done))
        }
        val n = JSONArray()
        notes.forEach { n.put(JSONObject().put("id", it.id).put("title", it.title).put("body", it.body)) }
        prefs.edit().putString("tasks", t.toString()).putString("notes", n.toString()).apply()
    }

    private fun JSONArray.forEachObject(block: (JSONObject) -> Unit) {
        for (i in 0 until length()) block(getJSONObject(i))
    }
}
