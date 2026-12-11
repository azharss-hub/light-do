package app.lightdo

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

const val OPEN = "☐ "
const val CHECKED = "☑ "
const val WONT_DO = "Won't Do"
/** Separates a checklist line from its reminder time (epoch millis). */
const val AT = "\u001F"

data class Task(
    val id: Long,
    val title: String,
    val list: String,
    val due: Long?,
    val done: Boolean = false,
    /** Eisenhower quadrant 1..4, or 0 when unsorted. */
    val quadrant: Int = 0,
    val remind: Long? = null,
    val pinned: Boolean = false,
    val tags: String = "",
    val subtasks: String = "",
    /** One picture per line, see [Picture]. */
    val images: String = "",
    /** Ids of mentioned notes, comma separated. Notes read these to list their tasks. */
    val links: String = "",
    val desc: String = "",
)

data class Note(val id: Long, val title: String, val body: String, val updated: Long = System.currentTimeMillis(), val tags: String = "",
    val images: String = "", val marks: String = "",
    val links: String = "")

class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("lightdo", Context.MODE_PRIVATE)
    val tasks = mutableStateListOf<Task>()
    val notes = mutableStateListOf<Note>()
    private val customLists = mutableStateListOf<String>()
    private var lastId = 0L

    val userLists: List<Pair<String, String>>
        get() = customLists.map { emojiFor(it) to it }
    val allLists: List<Pair<String, String>>
        get() = listOf("📥" to "Inbox") + userLists +
            (if (tasks.any { it.list == WONT_DO }) listOf("❎" to WONT_DO) else emptyList())

    var matrixView by mutableStateOf(prefs.getBoolean("matrixView", false))
        private set
    var noteRows by mutableStateOf(prefs.getBoolean("noteRows", false))
        private set

    fun toggleMatrixView() {
        matrixView = !matrixView
        prefs.edit().putBoolean("matrixView", matrixView).apply()
    }

    var toolOrder by mutableStateOf(prefs.getString("toolOrder", "") ?: "")
        private set

    fun saveToolOrder(order: String) {
        toolOrder = order
        prefs.edit().putString("toolOrder", order).apply()
    }

    var layout by mutableStateOf(prefs.getString("layout", "List") ?: "List")
        private set
    var hideDone by mutableStateOf(prefs.getBoolean("hideDone", false))
        private set

    fun pickLayout(value: String) {
        layout = value
        prefs.edit().putString("layout", value).apply()
    }

    fun toggleHideDone() {
        hideDone = !hideDone
        prefs.edit().putBoolean("hideDone", hideDone).apply()
    }

    fun setEmoji(name: String, emoji: String) {
        prefs.edit().putString("emoji:$name", emoji).apply()
        val i = customLists.indexOf(name)
        if (i >= 0) {
            customLists.removeAt(i)
            customLists.add(i, name)
        }
    }

    fun renameList(old: String, new: String): Boolean {
        val i = customLists.indexOf(old)
        if (i < 0 || new.isBlank() || new in listOf("All Tasks", "Today", "Reminders") ||
            allLists.any { it.second.equals(new, ignoreCase = true) }
        ) return false
        prefs.edit().putString("emoji:$new", emojiFor(old)).remove("emoji:$old").apply()
        customLists[i] = new
        tasks.indices.forEach { if (tasks[it].list == old) tasks[it] = tasks[it].copy(list = new) }
        save()
        return true
    }

    /** Removes a folder; its tasks move to Inbox. */
    fun deleteList(name: String) {
        if (!customLists.remove(name)) return
        prefs.edit().remove("emoji:$name").apply()
        tasks.indices.forEach { if (tasks[it].list == name) tasks[it] = tasks[it].copy(list = "Inbox") }
        save()
    }

    fun toggleNoteRows() {
        noteRows = !noteRows
        prefs.edit().putBoolean("noteRows", noteRows).apply()
    }

    init {
        JSONArray(prefs.getString("tasks", "[]")).forEachObject {
            tasks.add(Task(it.getLong("id"), it.getString("title"), it.getString("list"),
                if (it.has("due")) it.getLong("due") else null, it.getBoolean("done"),
                it.optInt("quadrant", if (it.optBoolean("flag")) 1 else 0),
                if (it.has("remind")) it.getLong("remind") else null,
                it.optBoolean("pinned"), it.optString("tags"), it.optString("subtasks"),
                it.optString("images"), it.optString("links"), it.optString("desc")))
        }
        JSONArray(prefs.getString("notes", "[]")).forEachObject {
            val id = it.getLong("id")
            notes.add(Note(id, it.getString("title"), it.getString("body"), it.optLong("updated", id), it.optString("tags"),
                it.optString("images"), it.optString("marks"), it.optString("links")))
        }
        val saved = JSONArray(prefs.getString("lists", "[]"))
        for (i in 0 until saved.length()) customLists.add(saved.getString(i))
        // Keep lists that existing tasks still belong to.
        tasks.map { it.list }.distinct().forEach {
            if (it != "Inbox" && it != WONT_DO && it !in customLists) customLists.add(it)
        }
        scheduleReminders()
    }

    fun newId(): Long {
        lastId = maxOf(System.currentTimeMillis(), lastId + 1)
        return lastId
    }

    fun addTask(title: String, list: String, due: LocalDate?, quadrant: Int): Long {
        val task = Task(newId(), title, list, due?.toEpochDay(), quadrant = quadrant)
        tasks.add(task)
        save()
        return task.id
    }

    fun update(task: Task) {
        val i = tasks.indexOfFirst { it.id == task.id }
        if (i >= 0) tasks[i] = task
        save()
    }

    fun delete(task: Task) {
        tasks.removeAll { it.id == task.id }
        save()
    }

    private fun emojiFor(name: String): String = prefs.getString("emoji:$name", null) ?: when (name) {
        "Learning" -> "📖"
        "Satgas" -> "🔴"
        "Event Kampus" -> "🎉"
        "Angkatan 2024" -> "🎖️"
        "Personal" -> "🏠"
        "Fitness" -> "🏃"
        else -> "📋"
    }

    fun addList(name: String, emoji: String = "📋") {
        if (allLists.none { it.second.equals(name, ignoreCase = true) }) {
            prefs.edit().putString("emoji:$name", emoji).apply()
            customLists.add(name)
        }
        save()
    }

    /** Saves a note; a completely empty note is removed. */
    fun putNote(note: Note) {
        val i = notes.indexOfFirst { it.id == note.id }
        if (note.title.isBlank() && note.body.isBlank() && note.images.isBlank()) {
            if (i >= 0) notes.removeAt(i)
        } else if (i >= 0) notes[i] = note else notes.add(0, note)
        save()
    }

    fun deleteNote(id: Long) {
        notes.removeAll { it.id == id }
        save()
    }

    private fun save() {
        val t = JSONArray()
        tasks.forEach {
            t.put(JSONObject().put("id", it.id).put("title", it.title).put("list", it.list)
                .put("due", it.due).put("done", it.done).put("quadrant", it.quadrant).put("remind", it.remind).put("pinned", it.pinned)
                .put("tags", it.tags).put("subtasks", it.subtasks)
                .put("images", it.images).put("links", it.links).put("desc", it.desc))
        }
        val n = JSONArray()
        notes.forEach {
            n.put(JSONObject().put("id", it.id).put("title", it.title).put("body", it.body).put("updated", it.updated).put("tags", it.tags)
                .put("images", it.images).put("marks", it.marks).put("links", it.links))
        }
        val l = JSONArray()
        customLists.forEach { l.put(it) }
        prefs.edit().putString("tasks", t.toString()).putString("notes", n.toString())
            .putString("lists", l.toString()).apply()
        scheduleReminders()
    }

    private fun scheduleReminders() {
        val now = System.currentTimeMillis()
        val alarms = JSONArray()
        fun add(key: String, at: Long?, text: String) {
            if (at != null && at > now) alarms.put(JSONObject().put("key", key).put("at", at).put("text", text))
        }
        tasks.filter { !it.done && it.list != WONT_DO }.forEach { task ->
            add("${task.id}", task.remind, task.title)
            task.subtasks.split("\n").forEachIndexed { i, line ->
                if (line.startsWith(OPEN)) {
                    val text = line.removePrefix(OPEN).substringBefore(AT)
                    add("${task.id}-$i", line.substringAfter(AT, "").toLongOrNull(), "$text (${task.title})")
                }
            }
        }
        Reminders.replace(context, alarms)
    }

    private fun JSONArray.forEachObject(block: (JSONObject) -> Unit) {
        for (i in 0 until length()) block(getJSONObject(i))
    }
}

object Reminders {
    private fun pending(context: Context, key: String, text: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setData(Uri.parse("lightdo://reminder/$key"))
            .putExtra("text", text)
        return PendingIntent.getBroadcast(context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Cancels the previously scheduled alarms and sets [alarms] instead. */
    fun replace(context: Context, alarms: JSONArray) {
        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val old = prefs.getString("alarms", "[]") ?: "[]"
        if (old == alarms.toString()) return
        val manager = context.getSystemService(AlarmManager::class.java)
        val previous = JSONArray(old)
        for (i in 0 until previous.length()) {
            val a = previous.getJSONObject(i)
            manager.cancel(pending(context, a.getString("key"), a.getString("text")))
        }
        prefs.edit().putString("alarms", alarms.toString()).apply()
        set(context, alarms)
    }

    fun restore(context: Context) {
        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        set(context, JSONArray(prefs.getString("alarms", "[]")))
    }

    private fun set(context: Context, alarms: JSONArray) {
        val manager = context.getSystemService(AlarmManager::class.java)
        for (i in 0 until alarms.length()) {
            val a = alarms.getJSONObject(i)
            if (a.getLong("at") <= System.currentTimeMillis()) continue
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.getLong("at"),
                pending(context, a.getString("key"), a.getString("text")))
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Reminders.restore(context)
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, "reminders")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Reminder")
            .setContentText(intent.getStringExtra("text"))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(intent.dataString.hashCode(), notification)
    }
}
