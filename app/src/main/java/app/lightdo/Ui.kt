@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.lightdo

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val Blue = Color(0xFF0A7AFF)
val Pink = Color(0xFFFF2D6F)
val Background = Color(0xFFF2F2F7)
val Card = Color.White
val Gray = Color(0xFF8E8E93)

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Lists("Lists", Icons.Filled.Menu),
    Notes("Notes", Icons.Filled.Edit),
    Calendar("Calendar", Icons.Filled.DateRange),
    Search("Search", Icons.Filled.Search),
}

private fun dueLabel(day: Long): String {
    val date = LocalDate.ofEpochDay(day)
    val today = LocalDate.now()
    return when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))
    }
}

@Composable
fun LightDoApp(store: Store) {
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var openList by rememberSaveable { mutableStateOf<String?>(null) }
    var noteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }

    noteId?.let { id ->
        NoteEditor(store, id) { noteId = null }
        return
    }

    fun go(next: Tab) { tab = next; openList = null }
    BackHandler(enabled = openList != null || tab != Tab.Home) {
        if (openList != null) openList = null else tab = Tab.Home
    }

    Box(Modifier.fillMaxSize().background(Background)) {
        key(tab, openList) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .statusBarsPadding().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val list = openList
                when {
                    list == "Today" -> {
                        Title("Today")
                        val today = LocalDate.now().toEpochDay()
                        TaskGroup(store, store.tasks.filter { it.due != null && it.due <= today })
                    }
                    list != null -> {
                        Title(list)
                        TaskGroup(store, store.tasks.filter { it.list == list })
                    }
                    tab == Tab.Home -> Home(store, { openList = it }, { go(Tab.Notes) })
                    tab == Tab.Lists -> {
                        Title("Lists")
                        ListGroup(store, allLists) { openList = it }
                    }
                    tab == Tab.Notes -> Notes(store) { noteId = it }
                    tab == Tab.Calendar -> CalendarScreen(store)
                    else -> SearchScreen(store) { noteId = it }
                }
                Spacer(Modifier.navigationBarsPadding().height(150.dp))
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = { if (tab == Tab.Notes && openList == null) noteId = store.newId() else adding = true }) {
                Icon(Icons.Filled.Add, null)
                Text(if (tab == Tab.Notes && openList == null) "New Note" else "Add Task")
            }
            Row(
                Modifier.fillMaxWidth().shadow(8.dp, CircleShape).background(Card, CircleShape).padding(6.dp),
            ) {
                Tab.entries.forEach {
                    val color = if (it == tab) Pink else Gray
                    Column(
                        Modifier.weight(1f).clip(CircleShape).clickable { go(it) }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(it.icon, null, tint = color)
                        Text(it.label, color = color, fontSize = 11.sp)
                    }
                }
            }
        }
    }

    if (adding) {
        val start = openList?.takeIf { name -> allLists.any { it.second == name } } ?: "Inbox"
        AddTaskSheet(start, openList == "Today", { adding = false }) { title, list, due ->
            store.addTask(title, list, due)
            adding = false
        }
    }
}

@Composable
private fun Title(text: String) =
    Text(text, Modifier.padding(top = 16.dp), fontSize = 34.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Header(text: String) =
    Text(text, Modifier.padding(top = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card), content = content)

@Composable
private fun Row2(title: String, subtitle: String, onClick: () -> Unit) =
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = Gray, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

@Composable
private fun Home(store: Store, openList: (String) -> Unit, openNotes: () -> Unit) {
    Title("Tasks")
    val focus = store.tasks.filter { !it.done }.minByOrNull { it.due ?: Long.MAX_VALUE }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF00C6C2), Pink, Color(0xFFFF9500))))
            .clickable { focus?.let { openList(it.list) } }.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Today's Focus", color = Color.White, fontWeight = FontWeight.SemiBold)
        Text(focus?.title ?: "All clear 🎉", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(
            focus?.let { it.list + (it.due?.let { d -> " • " + dueLabel(d) } ?: "") } ?: "Nothing left to do",
            color = Color.White,
        )
    }

    Header("Quick Lists")
    val today = LocalDate.now().toEpochDay()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        QuickCard("Today", store.tasks.count { !it.done && it.due != null && it.due <= today },
            listOf(Blue, Color(0xFF22C1FF)), Modifier.weight(1f)) { openList("Today") }
        QuickCard("Inbox", store.tasks.count { !it.done && it.list == "Inbox" },
            listOf(Color(0xFF9B4DE8), Color(0xFF5B86E5)), Modifier.weight(1f)) { openList("Inbox") }
    }
    Group { Row2("📝  Notes", "Quick Notes & Ideas", openNotes) }
    Header("Campus")
    ListGroup(store, campusLists, openList)
    Header("Personal")
    ListGroup(store, personalLists, openList)
}

@Composable
private fun QuickCard(title: String, count: Int, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) =
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(colors))
            .clickable(onClick = onClick).padding(18.dp),
    ) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold)
        Text(if (count == 1) "1 task" else "$count tasks", color = Color.White)
    }

@Composable
private fun ListGroup(store: Store, lists: List<Pair<String, String>>, open: (String) -> Unit) = Group {
    lists.forEachIndexed { i, (emoji, name) ->
        if (i > 0) HorizontalDivider(Modifier.padding(start = 52.dp), color = Background)
        Row(Modifier.fillMaxWidth().clickable { open(name) }.padding(16.dp)) {
            Text(emoji, Modifier.width(36.dp))
            Text(name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            val count = store.tasks.count { it.list == name && !it.done }
            if (count > 0) Text("$count", color = Gray)
        }
    }
}

@Composable
private fun TaskGroup(store: Store, tasks: List<Task>) {
    if (tasks.isEmpty()) {
        Text("No tasks yet", color = Gray)
        return
    }
    Group {
        tasks.sortedBy { it.done }.forEach { task ->
            key(task.id) {
                Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = task.done, onClick = { store.toggle(task) })
                    Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                        Text(task.title, textDecoration = if (task.done) TextDecoration.LineThrough else null)
                        task.due?.let { Text(dueLabel(it), color = Gray, fontSize = 13.sp) }
                    }
                    IconButton(onClick = { store.delete(task) }) { Icon(Icons.Filled.Close, "Delete", tint = Gray) }
                }
            }
        }
    }
}

@Composable
private fun NoteGroup(notes: List<Note>, open: (Long) -> Unit) = Group {
    notes.forEach { Row2(it.title.ifBlank { "Untitled" }, it.body.replace('\n', ' ')) { open(it.id) } }
}

@Composable
private fun Notes(store: Store, open: (Long) -> Unit) {
    Title("Notes")
    if (store.notes.isEmpty()) Text("No notes yet", color = Gray) else NoteGroup(store.notes, open)
}

@Composable
private fun CalendarScreen(store: Store) {
    Title("Calendar")
    val dated = store.tasks.filter { it.due != null }.groupBy { it.due!! }.toSortedMap()
    if (dated.isEmpty()) Text("No scheduled tasks", color = Gray)
    dated.forEach { (day, tasks) ->
        Header(dueLabel(day))
        TaskGroup(store, tasks)
    }
}

@Composable
private fun SearchScreen(store: Store, openNote: (Long) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Title("Search")
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text("Tasks and notes") })
    if (query.isNotBlank()) {
        TaskGroup(store, store.tasks.filter { it.title.contains(query, ignoreCase = true) })
        NoteGroup(store.notes.filter { (it.title + "\n" + it.body).contains(query, ignoreCase = true) }, openNote)
    }
}

@Composable
private fun NoteEditor(store: Store, id: Long, close: () -> Unit) {
    val existing = store.notes.firstOrNull { it.id == id }
    var title by rememberSaveable(id) { mutableStateOf(existing?.title ?: "") }
    var body by rememberSaveable(id) { mutableStateOf(existing?.body ?: "") }
    // Saved on every keystroke so nothing is lost if the app is closed.
    fun save() = store.putNote(Note(id, title, body))
    BackHandler(onBack = close)

    Column(Modifier.fillMaxSize().background(Card).systemBarsPadding().imePadding().padding(16.dp)) {
        TextButton(onClick = close) { Text("‹ Notes") }
        TextField(title, { title = it; save() }, Modifier.fillMaxWidth(), placeholder = { Text("Title") })
        TextField(body, { body = it; save() }, Modifier.fillMaxWidth().weight(1f),
            placeholder = { Text("Start writing…") })
    }
}

@Composable
private fun AddTaskSheet(
    startList: String,
    startToday: Boolean,
    dismiss: () -> Unit,
    add: (String, String, LocalDate?) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var list by rememberSaveable { mutableStateOf(startList) }
    var offset by rememberSaveable { mutableStateOf(if (startToday) 0 else -1) }

    ModalBottomSheet(onDismissRequest = dismiss, containerColor = Background) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("What do you need to do?") })
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                allLists.forEach { (emoji, name) ->
                    FilterChip(list == name, { list = name }, { Text("$emoji $name") })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-1 to "No date", 0 to "Today", 1 to "Tomorrow", 7 to "Next week").forEach { (days, label) ->
                    FilterChip(offset == days, { offset = days }, { Text(label) })
                }
            }
            Button(
                onClick = {
                    add(title.trim(), list, if (offset < 0) null else LocalDate.now().plusDays(offset.toLong()))
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Add Task") }
        }
    }
}
