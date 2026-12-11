@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.lightdo

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val Blue = Color(0xFF0A7AFF)
val Pink = Color(0xFFFF2D6F)
val Background = Color(0xFFF2F2F7)
val Card = Color.White
val Gray = Color(0xFF8E8E93)

private val Red = Color(0xFFE5484D)

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Ion.Home),
    Lists("Lists", Ion.Lists),
    Notes("Notes", Ion.Notes),
    Calendar("Calendar", Ion.Calendar),
    Search("Search", Ion.Search),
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
    var taskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }

    val editingNote = noteId
    val editingTask = store.tasks.firstOrNull { it.id == taskId }
    if (editingNote != null) {
        NoteEditor(store, editingNote) { noteId = null }
        return
    }
    if (editingTask != null) {
        TaskDetail(store, editingTask, { taskId = null }) { id -> taskId = null; noteId = id }
        return
    }

    fun go(next: Tab) { tab = next; openList = null }
    BackHandler(enabled = openList != null || tab != Tab.Home) {
        if (openList != null) openList = null else tab = Tab.Home
    }
    val onNotes = tab == Tab.Notes && openList == null
    val openTask: (Long) -> Unit = { taskId = it }

    Box(Modifier.fillMaxSize().background(Background)) {
        key(tab, openList) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .statusBarsPadding().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val list = openList
                when {
                    list != null -> {
                        val today = LocalDate.now().toEpochDay()
                        val shown = when (list) {
                            "Today" -> store.tasks.filter { it.due != null && it.due <= today && it.list != WONT_DO }
                            "All Tasks" -> store.tasks.filter { it.list != WONT_DO }
                            else -> store.tasks.filter { it.list == list }
                        }
                        Title(list)
                        TextButton(onClick = { store.toggleMatrixView() }) {
                            Text(if (store.matrixView) "Layout: Matrix" else "Layout: List")
                        }
                        if (store.matrixView) Matrix(store, shown, openTask) else TaskGroup(store, shown, openTask)
                    }
                    tab == Tab.Home -> Home(store, { openList = it }, { go(Tab.Notes) })
                    tab == Tab.Lists -> {
                        Title("Lists")
                        Group { Row2("All Tasks", "List or Eisenhower matrix") { openList = "All Tasks" } }
                        ListGroup(store, store.allLists) { openList = it }
                        AddList(store)
                    }
                    tab == Tab.Notes -> Notes(store, { go(Tab.Search) }) { noteId = it }
                    tab == Tab.Calendar -> CalendarScreen(store, openTask)
                    else -> SearchScreen(store, openTask) { noteId = it }
                }
                Spacer(Modifier.navigationBarsPadding().height(150.dp))
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FloatingActionButton(
                { if (onNotes) noteId = store.newId() else adding = true },
                containerColor = Blue, contentColor = Color.White, shape = CircleShape,
            ) { Icon(if (onNotes) Ion.Compose else Ion.Add, if (onNotes) "New note" else "Add task") }
            Row(
                Modifier.fillMaxWidth().shadow(10.dp, CircleShape).background(Card.copy(alpha = 0.96f), CircleShape).padding(4.dp),
            ) {
                Tab.entries.forEach {
                    val color = if (it == tab) Pink else Gray
                    Column(
                        Modifier.weight(1f).clip(CircleShape).clickable { go(it) }.padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(it.icon, null, Modifier.size(22.dp), tint = color)
                        Text(it.label, color = color, fontSize = 10.sp, lineHeight = 12.sp)
                    }
                }
            }
        }
    }

    if (adding) {
        val start = openList?.takeIf { name -> store.allLists.any { it.second == name } } ?: "Inbox"
        QuickAdd(store, start, openList == "Today", { adding = false }) { id, expand ->
            adding = false
            if (expand) taskId = id
        }
    }
}

@Composable
private fun Title(text: String) =
    Text(text, Modifier.padding(top = 8.dp), fontSize = 32.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Header(text: String) =
    Text(text, Modifier.padding(top = 6.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card), content = content)

@Composable
private fun Row2(title: String, subtitle: String, emoji: String? = null, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (emoji != null) {
            Emoji(emoji, 28.dp)
            Spacer(Modifier.width(12.dp))
        }
        Column {
            Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Gray, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

@Composable
private fun Home(store: Store, openList: (String) -> Unit, openNotes: () -> Unit) {
    Title("Tasks")
    val focus = store.tasks.filter { !it.done && it.list != WONT_DO }.minByOrNull { it.due ?: Long.MAX_VALUE }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF00C6C2), Pink, Color(0xFFFF9500))))
            .clickable { focus?.let { openList(it.list) } }.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Today's Focus", color = Color.White, fontWeight = FontWeight.SemiBold)
        Text(focus?.title ?: "All clear", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(
            focus?.let { it.list + (it.due?.let { d -> " • " + dueLabel(d) } ?: "") } ?: "Nothing left to do",
            color = Color.White,
        )
    }

    Header("Quick Lists")
    val today = LocalDate.now().toEpochDay()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        QuickCard("Today", store.tasks.count { !it.done && it.due != null && it.due <= today && it.list != WONT_DO },
            listOf(Blue, Color(0xFF22C1FF)), Modifier.weight(1f)) { openList("Today") }
        QuickCard("Inbox", store.tasks.count { !it.done && it.list == "Inbox" },
            listOf(Color(0xFF9B4DE8), Color(0xFF5B86E5)), Modifier.weight(1f)) { openList("Inbox") }
    }
    Group { Row2("Notes", "Quick Notes & Ideas", "📝", openNotes) }
    Header("My Lists")
    if (store.userLists.isNotEmpty()) ListGroup(store, store.userLists, openList)
    AddList(store)
}

@Composable
private fun QuickCard(title: String, count: Int, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) =
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(colors))
            .clickable(onClick = onClick).padding(14.dp),
    ) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold)
        Text(if (count == 1) "1 task" else "$count tasks", color = Color.White)
    }

@Composable
private fun ListGroup(store: Store, lists: List<Pair<String, String>>, open: (String) -> Unit) = Group {
    lists.forEachIndexed { i, (emoji, name) ->
        if (i > 0) HorizontalDivider(Modifier.padding(start = 50.dp), color = Background)
        Row(Modifier.fillMaxWidth().clickable { open(name) }.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Emoji(emoji)
            Spacer(Modifier.width(12.dp))
            Text(name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            val count = store.tasks.count { it.list == name && !it.done }
            if (count > 0) Text("$count", color = Gray)
        }
    }
}

@Composable
private fun TaskGroup(store: Store, tasks: kotlin.collections.List<Task>, open: (Long) -> Unit) {
    if (tasks.isEmpty()) {
        Text("No tasks yet", color = Gray)
        return
    }
    Group {
        tasks.sortedWith(compareBy<Task> { it.done }.thenByDescending { it.pinned }).forEach { task ->
            key(task.id) {
                Row(
                    Modifier.fillMaxWidth().clickable { open(task.id) }.padding(end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundCheck(task.done) { store.update(task.copy(done = it)) }
                    Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (task.pinned) Emoji("📌", 16.dp)
                            Text(task.title, textDecoration = if (task.done) TextDecoration.LineThrough else null,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (task.tags.isNotBlank()) Text(task.tags, color = Blue, fontSize = 13.sp)
                    }
                    if (task.quadrant > 0) Icon(Ion.Flag, quadrants[task.quadrant].first,
                        Modifier.padding(end = 8.dp).size(16.dp), tint = quadrants[task.quadrant].second)
                    task.due?.let {
                        val late = !task.done && it < LocalDate.now().toEpochDay()
                        Text(dueLabel(it), color = if (late) Red else Gray, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

private fun noteDate(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH))

@Composable
private fun NoteGrid(notes: kotlin.collections.List<Note>, open: (Long) -> Unit) {
    notes.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            pair.forEach { note ->
                Column(Modifier.weight(1f).clickable { open(note.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(
                        Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(16.dp))
                            .background(Card).padding(14.dp),
                    ) {
                        note.body.split("\n").take(8).forEach {
                            Text(it, fontSize = 14.sp, color = if (it.startsWith(CHECKED)) Gray else Color.Unspecified,
                                textDecoration = if (it.startsWith(CHECKED)) TextDecoration.LineThrough else null,
                                maxLines = if (isChecklist(note.body)) 1 else 8, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(note.title.ifBlank { "Text note" }, Modifier.padding(top = 8.dp),
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(noteDate(note.updated), color = Gray, fontSize = 13.sp)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Notes(store: Store, search: () -> Unit, open: (Long) -> Unit) {
    val count = store.notes.size
    Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Title("All notes")
            Text(if (count == 1) "1 note" else "$count notes", color = Gray)
        }
        TextButton(onClick = { store.toggleNoteRows() }) { Text(if (store.noteRows) "Grid" else "List") }
        IconButton(onClick = search) { Icon(Ion.Search, "Search") }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFFFF5A52), Color(0xFF1E8CFF)))).padding(20.dp),
    ) {
        Text("Recent Notes • Overview", color = Color.White, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Emoji("🗒️", 28.dp)
            Text(if (count == 1) " 1 Note Saved" else " $count Notes Saved",
                color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        store.notes.maxOfOrNull { it.updated }?.let {
            Text("Last updated ${noteDate(it)}", color = Color.White, fontSize = 13.sp)
        }
    }
    val sorted = store.notes.sortedByDescending { it.updated }
    if (!store.noteRows) {
        NoteGrid(sorted, open)
    } else if (sorted.isNotEmpty()) {
        Group {
            sorted.forEach { note ->
                Row2(note.title.ifBlank { "Text note" },
                    noteDate(note.updated) + "  " + note.tags.ifBlank { note.body.replace('\n', ' ') }) { open(note.id) }
            }
        }
    }
}

@Composable
private fun CalendarScreen(store: Store, open: (Long) -> Unit) {
    Title("Calendar")
    val dated = store.tasks.filter { it.due != null && it.list != WONT_DO }.groupBy { it.due!! }.toSortedMap()
    if (dated.isEmpty()) Text("No scheduled tasks", color = Gray)
    dated.forEach { (day, tasks) ->
        Header(dueLabel(day))
        TaskGroup(store, tasks, open)
    }
}

@Composable
private fun SearchScreen(store: Store, openTask: (Long) -> Unit, openNote: (Long) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Title("Search")
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text("Tasks and notes") })
    if (query.isNotBlank()) {
        TaskGroup(store, store.tasks.filter { (it.title + " " + it.tags).contains(query, ignoreCase = true) }, openTask)
        NoteGrid(store.notes.filter { (it.title + "\n" + it.body + "\n" + it.tags).contains(query, ignoreCase = true) }, openNote)
    }
}

private fun isChecklist(text: String) = text.startsWith(OPEN) || text.startsWith(CHECKED)

@Composable
private fun plainField() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
)

/** Each line of [text] is one item, prefixed with OPEN or CHECKED. */
@Composable
private fun Checklist(text: String, remindable: Boolean = false, onChange: (String) -> Unit) {
    val lines = if (text.isEmpty()) emptyList() else text.split("\n")
    var focusLine by remember { mutableStateOf(-1) }
    fun replace(change: MutableList<String>.() -> Unit) = onChange(lines.toMutableList().apply(change).joinToString("\n"))
    fun insert(at: Int) {
        replace { add(at, OPEN) }
        focusLine = at
    }

    lines.forEachIndexed { i, line ->
        val checked = line.startsWith(CHECKED)
        val prefix = if (checked) CHECKED else OPEN
        val rest = line.removePrefix(CHECKED).removePrefix(OPEN)
        val content = rest.substringBefore(AT)
        val at = rest.substringAfter(AT, "").toLongOrNull()
        val suffix = if (at == null) "" else AT + at
        val ask = rememberReminderPicker { time ->
            replace { set(i, prefix + content + (if (time == null) "" else AT + time)) }
        }
        val focus = remember { FocusRequester() }
        LaunchedEffect(focusLine) {
            if (focusLine == i) {
                focus.requestFocus()
                focusLine = -1
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundCheck(checked) { on -> replace { set(i, (if (on) CHECKED else OPEN) + rest) } }
            BasicTextField(
                value = content,
                onValueChange = { value -> replace { set(i, prefix + value.replace("\n", " ") + suffix) } },
                modifier = Modifier.weight(1f).focusRequester(focus),
                singleLine = true,
                textStyle = TextStyle(fontSize = 16.sp, color = if (checked) Gray else Color.Black,
                    textDecoration = if (checked) TextDecoration.LineThrough else null),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { insert(i + 1) }),
            )
            if (remindable) {
                TextButton(onClick = { ask(at) }) {
                    if (at == null) Icon(Ion.Alarm, "Reminder", Modifier.size(18.dp), tint = Gray)
                    else Text(timeLabel(at), fontSize = 12.sp)
                }
            }
            IconButton(onClick = { replace { removeAt(i) } }) { Icon(Ion.Close, "Remove", tint = Gray) }
        }
    }
    TextButton(onClick = { insert(lines.size) }) { Text("+ Add item") }
}

@Composable
private fun NoteEditor(store: Store, id: Long, close: () -> Unit) {
    val existing = store.notes.firstOrNull { it.id == id }
    var title by rememberSaveable(id) { mutableStateOf(existing?.title ?: "") }
    var body by rememberSaveable(id) { mutableStateOf(existing?.body ?: "") }
    var tags by rememberSaveable(id) { mutableStateOf(existing?.tags ?: "") }
    // Saved on every change so nothing is lost if the app is closed.
    fun save() = store.putNote(Note(id, title, body, tags = tags))
    BackHandler(onBack = close)

    Column(Modifier.fillMaxSize().background(Card).systemBarsPadding().imePadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = close) { Icon(Ion.Back, "Back") }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                body = if (isChecklist(body)) {
                    body.split("\n").joinToString("\n") { it.removePrefix(OPEN).removePrefix(CHECKED) }
                } else {
                    body.split("\n").joinToString("\n") { OPEN + it }
                }
                save()
            }) { Icon(Ion.Lists, "Checklist") }
            IconButton(onClick = { store.deleteNote(id); close() }) { Icon(Ion.Trash, "Delete") }
        }
        TextField(title, { title = it; save() }, Modifier.fillMaxWidth(), singleLine = true,
            colors = plainField(), textStyle = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
            placeholder = { Text("Title", fontSize = 22.sp) })
        TextField(tags, { tags = it; save() }, Modifier.fillMaxWidth(), singleLine = true,
            colors = plainField(), textStyle = TextStyle(fontSize = 14.sp, color = Blue),
            placeholder = { Text("#tags", fontSize = 14.sp) })
        if (isChecklist(body)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Checklist(body) { body = it; save() }
            }
        } else {
            TextField(body, { body = it; save() }, Modifier.fillMaxWidth().weight(1f),
                colors = plainField(), placeholder = { Text("Start writing…") })
        }
    }
}

@Composable
private fun DueDialog(current: Long?, dismiss: () -> Unit, pick: (Long?) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = current?.let { it * 86_400_000L })
    DatePickerDialog(
        onDismissRequest = dismiss,
        confirmButton = {
            TextButton(onClick = { pick(state.selectedDateMillis?.let { it / 86_400_000L }) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { pick(null) }) { Text("No date") } },
    ) { DatePicker(state) }
}

@Composable
private fun MoveSheet(store: Store, current: String, dismiss: () -> Unit, pick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var newList by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = dismiss, containerColor = Background) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Move to", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Search") })
            Group {
                @Composable
                fun Item(emoji: String, name: String) {
                    if (!name.contains(query, ignoreCase = true)) return
                    Row(Modifier.fillMaxWidth().clickable { pick(name) }.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Emoji(emoji)
                        Spacer(Modifier.width(12.dp))
                        Text(name, Modifier.weight(1f))
                        if (name == current) Icon(Ion.Check, "Selected", tint = Blue)
                    }
                }
                store.allLists.forEach { (emoji, name) -> Item(emoji, name) }
                val draft = newList
                if (draft == null) {
                    TextButton(onClick = { newList = "" }, Modifier.padding(8.dp)) { Text("+ Add List") }
                } else {
                    OutlinedTextField(draft, { newList = it }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true,
                        placeholder = { Text("List name") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            if (draft.isNotBlank()) store.addList(draft.trim())
                            newList = null
                        }))
                }
            }
        }
    }
}

@Composable
private fun QuickAdd(
    store: Store,
    startList: String,
    startToday: Boolean,
    dismiss: () -> Unit,
    added: (Long, Boolean) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var list by rememberSaveable { mutableStateOf(startList) }
    var due by rememberSaveable { mutableStateOf(if (startToday) LocalDate.now().toEpochDay() else null) }
    var quadrant by rememberSaveable { mutableStateOf(0) }
    var pickDate by remember { mutableStateOf(false) }
    var pickList by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    fun submit(expand: Boolean) {
        if (title.isBlank()) return
        added(store.addTask(title.trim(), list, due?.let { LocalDate.ofEpochDay(it) }, quadrant), expand)
    }

    ModalBottomSheet(onDismissRequest = dismiss, containerColor = Card, dragHandle = null) {
        Column(Modifier.padding(12.dp).imePadding()) {
            TextField(title, { title = it }, Modifier.fillMaxWidth().focusRequester(focus), colors = plainField(),
                placeholder = { Text("What would you like to do?") })
            LaunchedEffect(Unit) { focus.requestFocus() }
            Text(list + (due?.let { " • " + dueLabel(it) } ?: ""), Modifier.padding(start = 16.dp), color = Gray, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { pickDate = true }) {
                    Icon(Ion.Calendar, "Date", tint = if (due != null) Blue else Gray)
                }
                FlagButton(quadrant) { quadrant = it }
                IconButton(onClick = { pickList = true }) { Icon(Ion.Lists, "Move", tint = Gray) }
                Box {
                    var more by remember { mutableStateOf(false) }
                    IconButton(onClick = { more = true }) { Icon(Ion.More, "More", tint = Gray) }
                    DropdownMenu(more, { more = false }) {
                        DropdownMenuItem(text = { Text("Full screen") }, enabled = title.isNotBlank(),
                            onClick = { more = false; submit(true) })
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(width = 72.dp, height = 40.dp).clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(Color(0xFFFF7A59), Color(0xFFB65CF0), Blue)))
                        .clickable { submit(false) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Ion.Send, "Add task", tint = Color.White) }
            }
        }
    }
    if (pickDate) DueDialog(due, { pickDate = false }) { due = it; pickDate = false }
    if (pickList) MoveSheet(store, list, { pickList = false }) { list = it; pickList = false }
}

@Composable
private fun ActionTile(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) =
    Column(Modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(color.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center) { Icon(icon, null, tint = color) }
        Text(label, Modifier.padding(top = 6.dp), fontSize = 13.sp)
    }

@Composable
private fun TaskDetail(store: Store, task: Task, close: () -> Unit, openNote: (Long) -> Unit) {
    var title by rememberSaveable(task.id) { mutableStateOf(task.title) }
    var pickDate by remember { mutableStateOf(false) }
    var pickList by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var showTags by rememberSaveable(task.id) { mutableStateOf(task.tags.isNotEmpty()) }
    val context = LocalContext.current
    BackHandler(onBack = close)
    val askReminder = rememberReminderPicker { store.update(task.copy(remind = it)) }

    fun addSubtask() = store.update(task.copy(
        subtasks = if (task.subtasks.isEmpty()) OPEN else task.subtasks + "\n" + OPEN))

    Column(Modifier.fillMaxSize().background(Background).systemBarsPadding().imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = close) { Icon(Ion.Back, "Back") }
            TextButton(onClick = { pickList = true }) {
                Text(task.list, color = Color.Black, fontWeight = FontWeight.SemiBold)
                Icon(Ion.Down, null, tint = Gray)
            }
            Spacer(Modifier.weight(1f))
            FlagButton(task.quadrant) { store.update(task.copy(quadrant = it)) }
            IconButton(onClick = { menu = true }) { Icon(Ion.More, "More") }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Group {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundCheck(task.done) { store.update(task.copy(done = it)) }
                    Text(task.due?.let { dueLabel(it) } ?: "Date", Modifier.weight(1f).clickable { pickDate = true }
                        .padding(vertical = 14.dp), color = if (task.due != null) Blue else Gray)
                }
                TextButton(onClick = { askReminder(task.remind) }, Modifier.padding(start = 8.dp)) {
                    Icon(Ion.Alarm, null, Modifier.size(18.dp))
                    Text("  " + (task.remind?.let { timeLabel(it) } ?: "Add reminder"))
                }
                TextField(title, {
                    title = it
                    if (it.isNotBlank()) store.update(task.copy(title = it))
                }, Modifier.fillMaxWidth(), colors = plainField(),
                    textStyle = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    placeholder = { Text("What would you like to do?") })
                if (showTags) {
                    TextField(task.tags, { store.update(task.copy(tags = it)) }, Modifier.fillMaxWidth(),
                        singleLine = true, colors = plainField(), placeholder = { Text("#tags") })
                }
                if (task.subtasks.isNotEmpty()) {
                    Checklist(task.subtasks, remindable = true) { store.update(task.copy(subtasks = it)) }
                }
            }
        }

        Row(Modifier.shadow(6.dp, CircleShape).background(Card, CircleShape).padding(horizontal = 8.dp)) {
            IconButton(onClick = { showTags = true }) { Icon(Ion.Tag, "Tags", tint = Gray) }
            IconButton(onClick = ::addSubtask) { Icon(Ion.Lists, "Add subtask", tint = Gray) }
        }
    }

    if (pickDate) DueDialog(task.due, { pickDate = false }) { store.update(task.copy(due = it)); pickDate = false }
    if (pickList) MoveSheet(store, task.list, { pickList = false }) { store.update(task.copy(list = it)); pickList = false }
    if (menu) {
        ModalBottomSheet(onDismissRequest = { menu = false }, containerColor = Background) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    ActionTile(if (task.pinned) "Unpin" else "Pin", Ion.Pin, Color(0xFFF59E0B)) {
                        store.update(task.copy(pinned = !task.pinned)); menu = false
                    }
                    ActionTile("Share", Ion.Share, Color(0xFF10B981)) {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                            listOf(task.title, withoutTimes(task.subtasks)).filter { it.isNotBlank() }.joinToString("\n"))
                        context.startActivity(Intent.createChooser(send, null))
                        menu = false
                    }
                    ActionTile("Won't Do", Ion.Close, Color(0xFF6366F1)) {
                        store.update(task.copy(list = WONT_DO)); menu = false; close()
                    }
                    ActionTile("Delete", Ion.Trash, Red) { menu = false; close(); store.delete(task) }
                }
                Group {
                    Row2("Add Subtask", "Break it into smaller steps") { addSubtask(); menu = false }
                    Row2("Convert to Note", "Move this task to Notes") {
                        val id = store.newId()
                        store.putNote(Note(id, task.title, withoutTimes(task.subtasks), tags = task.tags))
                        store.delete(task)
                        openNote(id)
                    }
                    Row2("Tags", "Label this task") { showTags = true; menu = false }
                }
            }
        }
    }
}

private val quadrants = listOf(
    "No flag" to Color(0xFF8E8E93),
    "Urgent & important" to Color(0xFFE5484D),
    "Important, not urgent" to Color(0xFFF59E0B),
    "Urgent, not important" to Color(0xFF0A7AFF),
    "Neither" to Color(0xFF10B981),
)

@Composable
private fun FlagButton(quadrant: Int, pick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Ion.Flag, "Flag", tint = quadrants[quadrant].second) }
        DropdownMenu(open, { open = false }) {
            quadrants.forEachIndexed { i, (label, color) ->
                DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(Ion.Flag, null, tint = color) },
                    onClick = { pick(i); open = false })
            }
        }
    }
}

@Composable
private fun Matrix(store: Store, tasks: kotlin.collections.List<Task>, open: (Long) -> Unit) {
    listOf(1, 2, 3, 4).chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { q ->
                Column(
                    Modifier.weight(1f).heightIn(min = 180.dp).clip(RoundedCornerShape(16.dp))
                        .background(Card).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(quadrants[q].first, color = quadrants[q].second, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    tasks.filter { it.quadrant == q && !it.done }.forEach { task ->
                        Text(task.title, Modifier.fillMaxWidth().clickable { open(task.id) },
                            maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                    }
                }
            }
        }
    }
    Header("Unsorted & done")
    TaskGroup(store, tasks.filter { it.quadrant == 0 || it.done }, open)
}

@Composable
private fun AddList(store: Store) {
    var name by rememberSaveable { mutableStateOf("") }
    var emoji by rememberSaveable { mutableStateOf("📋") }
    fun add() {
        if (name.isNotBlank()) store.addList(name.trim(), emoji)
        name = ""
        emoji = "📋"
    }
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text("+ New list") },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { add() }))
    if (name.isNotBlank()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listEmoji.forEach {
                Box(Modifier.clip(CircleShape).background(if (it == emoji) Card else Color.Transparent)
                    .clickable { emoji = it }.padding(8.dp)) { Emoji(it, 28.dp) }
            }
        }
        TextButton(onClick = { add() }) { Text("Create list") }
    }
}

@Composable
private fun RoundCheck(checked: Boolean, change: (Boolean) -> Unit) =
    Box(Modifier.size(44.dp).clip(CircleShape).clickable { change(!checked) }, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(if (checked) Blue else Color.Transparent)
                .border(1.5.dp, if (checked) Blue else Color(0xFFC7C7CC), CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (checked) Icon(Ion.Check, "Done", Modifier.size(16.dp), tint = Color.White) }
    }

private fun withoutTimes(text: String) = text.split("\n").joinToString("\n") { it.substringBefore(AT) }

private fun timeLabel(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH))

private fun showDateTime(context: Context, current: Long?, pick: (Long?) -> Unit) {
    val start = current?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() }
        ?: LocalDateTime.now().plusHours(1)
    val dialog = android.app.DatePickerDialog(context, { _, year, month, day ->
        android.app.TimePickerDialog(context, { _, hour, minute ->
            pick(LocalDateTime.of(year, month + 1, day, hour, minute)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        }, start.hour, start.minute, true).show()
    }, start.year, start.monthValue - 1, start.dayOfMonth)
    if (current != null) {
        dialog.setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "Remove") { _, _ -> pick(null) }
    }
    dialog.show()
}

/** Returns a function that asks for notification permission if needed, then for date and time. */
@Composable
private fun rememberReminderPicker(pick: (Long?) -> Unit): (Long?) -> Unit {
    val context = LocalContext.current
    val latest by rememberUpdatedState(pick)
    var pending by remember { mutableStateOf<Long?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        showDateTime(context, pending) { latest(it) }
    }
    return { current ->
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pending = current
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            showDateTime(context, current) { latest(it) }
        }
    }
}@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.lightdo

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val Blue = Color(0xFF0A7AFF)
val Pink = Color(0xFFFF2D6F)
val Background = Color(0xFFF2F2F7)
val Card = Color.White
val Gray = Color(0xFF8E8E93)

private fun outline(path: String) =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(pathData = addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 2f)
        .build()

private val FlagIcon = outline("M5,21 L5,4 C9,2 13,6 19,4 L19,14 C13,16 9,12 5,14")
private val TagIcon = outline("M3,3 L12,3 L21,12 L12,21 L3,12 Z M7.5,7.5 L8.5,8.5")
private val Red = Color(0xFFE5484D)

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
    var taskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }

    val editingNote = noteId
    val editingTask = store.tasks.firstOrNull { it.id == taskId }
    if (editingNote != null) {
        NoteEditor(store, editingNote) { noteId = null }
        return
    }
    if (editingTask != null) {
        TaskDetail(store, editingTask, { taskId = null }) { id -> taskId = null; noteId = id }
        return
    }

    fun go(next: Tab) { tab = next; openList = null }
    BackHandler(enabled = openList != null || tab != Tab.Home) {
        if (openList != null) openList = null else tab = Tab.Home
    }
    val onNotes = tab == Tab.Notes && openList == null
    val openTask: (Long) -> Unit = { taskId = it }

    Box(Modifier.fillMaxSize().background(Background)) {
        key(tab, openList) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .statusBarsPadding().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val list = openList
                when {
                    list != null -> {
                        val today = LocalDate.now().toEpochDay()
                        val shown = when (list) {
                            "Today" -> store.tasks.filter { it.due != null && it.due <= today && it.list != WONT_DO }
                            "All Tasks" -> store.tasks.filter { it.list != WONT_DO }
                            else -> store.tasks.filter { it.list == list }
                        }
                        Title(list)
                        TextButton(onClick = { store.toggleMatrixView() }) {
                            Text(if (store.matrixView) "Layout: Matrix" else "Layout: List")
                        }
                        if (store.matrixView) Matrix(store, shown, openTask) else TaskGroup(store, shown, openTask)
                    }
                    tab == Tab.Home -> Home(store, { openList = it }, { go(Tab.Notes) })
                    tab == Tab.Lists -> {
                        Title("Lists")
                        Group { Row2("All Tasks", "List or Eisenhower matrix") { openList = "All Tasks" } }
                        ListGroup(store, store.allLists) { openList = it }
                        AddList(store)
                    }
                    tab == Tab.Notes -> Notes(store, { go(Tab.Search) }) { noteId = it }
                    tab == Tab.Calendar -> CalendarScreen(store, openTask)
                    else -> SearchScreen(store, openTask) { noteId = it }
                }
                Spacer(Modifier.navigationBarsPadding().height(150.dp))
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (onNotes) {
                FloatingActionButton({ noteId = store.newId() }, containerColor = Blue,
                    contentColor = Color.White, shape = CircleShape) { Icon(Icons.Filled.Edit, "New note") }
            } else {
                Button(onClick = { adding = true }) {
                    Icon(Icons.Filled.Add, null)
                    Text("Add Task")
                }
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
        val start = openList?.takeIf { name -> store.allLists.any { it.second == name } } ?: "Inbox"
        QuickAdd(store, start, openList == "Today", { adding = false }) { id, expand ->
            adding = false
            if (expand) taskId = id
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
    val focus = store.tasks.filter { !it.done && it.list != WONT_DO }.minByOrNull { it.due ?: Long.MAX_VALUE }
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
        QuickCard("Today", store.tasks.count { !it.done && it.due != null && it.due <= today && it.list != WONT_DO },
            listOf(Blue, Color(0xFF22C1FF)), Modifier.weight(1f)) { openList("Today") }
        QuickCard("Inbox", store.tasks.count { !it.done && it.list == "Inbox" },
            listOf(Color(0xFF9B4DE8), Color(0xFF5B86E5)), Modifier.weight(1f)) { openList("Inbox") }
    }
    Group { Row2("📝  Notes", "Quick Notes & Ideas", openNotes) }
    Header("My Lists")
    if (store.userLists.isNotEmpty()) ListGroup(store, store.userLists, openList)
    AddList(store)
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
private fun TaskGroup(store: Store, tasks: kotlin.collections.List<Task>, open: (Long) -> Unit) {
    if (tasks.isEmpty()) {
        Text("No tasks yet", color = Gray)
        return
    }
    Group {
        tasks.sortedWith(compareBy<Task> { it.done }.thenByDescending { it.pinned }).forEach { task ->
            key(task.id) {
                Row(
                    Modifier.fillMaxWidth().clickable { open(task.id) }.padding(end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(task.done, { store.update(task.copy(done = it)) })
                    Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                        Text((if (task.pinned) "📌 " else "") + task.title,
                            textDecoration = if (task.done) TextDecoration.LineThrough else null,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (task.tags.isNotBlank()) Text(task.tags, color = Blue, fontSize = 13.sp)
                    }
                    if (task.quadrant > 0) Icon(FlagIcon, quadrants[task.quadrant].first,
                        Modifier.padding(end = 8.dp).size(16.dp), tint = quadrants[task.quadrant].second)
                    task.due?.let {
                        val late = !task.done && it < LocalDate.now().toEpochDay()
                        Text(dueLabel(it), color = if (late) Red else Gray, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

private fun noteDate(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH))

@Composable
private fun NoteGrid(notes: kotlin.collections.List<Note>, open: (Long) -> Unit) {
    notes.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            pair.forEach { note ->
                Column(Modifier.weight(1f).clickable { open(note.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(
                        Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(16.dp))
                            .background(Card).padding(14.dp),
                    ) {
                        note.body.split("\n").take(8).forEach {
                            Text(it, fontSize = 14.sp, color = if (it.startsWith(CHECKED)) Gray else Color.Unspecified,
                                textDecoration = if (it.startsWith(CHECKED)) TextDecoration.LineThrough else null,
                                maxLines = if (isChecklist(note.body)) 1 else 8, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(note.title.ifBlank { "Text note" }, Modifier.padding(top = 8.dp),
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(noteDate(note.updated), color = Gray, fontSize = 13.sp)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Notes(store: Store, search: () -> Unit, open: (Long) -> Unit) {
    val count = store.notes.size
    Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Title("All notes")
            Text(if (count == 1) "1 note" else "$count notes", color = Gray)
        }
        TextButton(onClick = { store.toggleNoteRows() }) { Text(if (store.noteRows) "Grid" else "List") }
        IconButton(onClick = search) { Icon(Icons.Filled.Search, "Search") }
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFFFF5A52), Color(0xFF1E8CFF)))).padding(20.dp),
    ) {
        Text("Recent Notes • Overview", color = Color.White, fontSize = 13.sp)
        Text(if (count == 1) "🗒️ 1 Note Saved" else "🗒️ $count Notes Saved",
            color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        store.notes.maxOfOrNull { it.updated }?.let {
            Text("Last updated ${noteDate(it)}", color = Color.White, fontSize = 13.sp)
        }
    }
    val sorted = store.notes.sortedByDescending { it.updated }
    if (!store.noteRows) {
        NoteGrid(sorted, open)
    } else if (sorted.isNotEmpty()) {
        Group {
            sorted.forEach { note ->
                Row2(note.title.ifBlank { "Text note" },
                    noteDate(note.updated) + "  " + note.tags.ifBlank { note.body.replace('\n', ' ') }) { open(note.id) }
            }
        }
    }
}

@Composable
private fun CalendarScreen(store: Store, open: (Long) -> Unit) {
    Title("Calendar")
    val dated = store.tasks.filter { it.due != null && it.list != WONT_DO }.groupBy { it.due!! }.toSortedMap()
    if (dated.isEmpty()) Text("No scheduled tasks", color = Gray)
    dated.forEach { (day, tasks) ->
        Header(dueLabel(day))
        TaskGroup(store, tasks, open)
    }
}

@Composable
private fun SearchScreen(store: Store, openTask: (Long) -> Unit, openNote: (Long) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Title("Search")
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text("Tasks and notes") })
    if (query.isNotBlank()) {
        TaskGroup(store, store.tasks.filter { (it.title + " " + it.tags).contains(query, ignoreCase = true) }, openTask)
        NoteGrid(store.notes.filter { (it.title + "\n" + it.body + "\n" + it.tags).contains(query, ignoreCase = true) }, openNote)
    }
}

private fun isChecklist(text: String) = text.startsWith(OPEN) || text.startsWith(CHECKED)

@Composable
private fun plainField() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
)

/** Each line of [text] is one item, prefixed with OPEN or CHECKED. */
@Composable
private fun Checklist(text: String, remindable: Boolean = false, onChange: (String) -> Unit) {
    val lines = if (text.isEmpty()) emptyList() else text.split("\n")
    var focusLine by remember { mutableStateOf(-1) }
    fun replace(change: MutableList<String>.() -> Unit) = onChange(lines.toMutableList().apply(change).joinToString("\n"))
    fun insert(at: Int) {
        replace { add(at, OPEN) }
        focusLine = at
    }

    lines.forEachIndexed { i, line ->
        val checked = line.startsWith(CHECKED)
        val prefix = if (checked) CHECKED else OPEN
        val rest = line.removePrefix(CHECKED).removePrefix(OPEN)
        val content = rest.substringBefore(AT)
        val at = rest.substringAfter(AT, "").toLongOrNull()
        val suffix = if (at == null) "" else AT + at
        val ask = rememberReminderPicker { time ->
            replace { set(i, prefix + content + (if (time == null) "" else AT + time)) }
        }
        val focus = remember { FocusRequester() }
        LaunchedEffect(focusLine) {
            if (focusLine == i) {
                focus.requestFocus()
                focusLine = -1
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked, { on -> replace { set(i, (if (on) CHECKED else OPEN) + rest) } })
            BasicTextField(
                value = content,
                onValueChange = { value -> replace { set(i, prefix + value.replace("\n", " ") + suffix) } },
                modifier = Modifier.weight(1f).focusRequester(focus),
                singleLine = true,
                textStyle = TextStyle(fontSize = 16.sp, color = if (checked) Gray else Color.Black,
                    textDecoration = if (checked) TextDecoration.LineThrough else null),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { insert(i + 1) }),
            )
            if (remindable) {
                TextButton(onClick = { ask(at) }) {
                    Text(if (at == null) "⏰" else timeLabel(at), fontSize = 12.sp)
                }
            }
            IconButton(onClick = { replace { removeAt(i) } }) { Icon(Icons.Filled.Close, "Remove", tint = Gray) }
        }
    }
    TextButton(onClick = { insert(lines.size) }) { Text("+ Add item") }
}

@Composable
private fun NoteEditor(store: Store, id: Long, close: () -> Unit) {
    val existing = store.notes.firstOrNull { it.id == id }
    var title by rememberSaveable(id) { mutableStateOf(existing?.title ?: "") }
    var body by rememberSaveable(id) { mutableStateOf(existing?.body ?: "") }
    var tags by rememberSaveable(id) { mutableStateOf(existing?.tags ?: "") }
    // Saved on every change so nothing is lost if the app is closed.
    fun save() = store.putNote(Note(id, title, body, tags = tags))
    BackHandler(onBack = close)

    Column(Modifier.fillMaxSize().background(Card).systemBarsPadding().imePadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                body = if (isChecklist(body)) {
                    body.split("\n").joinToString("\n") { it.removePrefix(OPEN).removePrefix(CHECKED) }
                } else {
                    body.split("\n").joinToString("\n") { OPEN + it }
                }
                save()
            }) { Icon(Icons.AutoMirrored.Filled.List, "Checklist") }
            IconButton(onClick = { store.deleteNote(id); close() }) { Icon(Icons.Filled.Delete, "Delete") }
        }
        TextField(title, { title = it; save() }, Modifier.fillMaxWidth(), singleLine = true,
            colors = plainField(), textStyle = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
            placeholder = { Text("Title", fontSize = 22.sp) })
        TextField(tags, { tags = it; save() }, Modifier.fillMaxWidth(), singleLine = true,
            colors = plainField(), textStyle = TextStyle(fontSize = 14.sp, color = Blue),
            placeholder = { Text("#tags", fontSize = 14.sp) })
        if (isChecklist(body)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Checklist(body) { body = it; save() }
            }
        } else {
            TextField(body, { body = it; save() }, Modifier.fillMaxWidth().weight(1f),
                colors = plainField(), placeholder = { Text("Start writing…") })
        }
    }
}

@Composable
private fun DueDialog(current: Long?, dismiss: () -> Unit, pick: (Long?) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = current?.let { it * 86_400_000L })
    DatePickerDialog(
        onDismissRequest = dismiss,
        confirmButton = {
            TextButton(onClick = { pick(state.selectedDateMillis?.let { it / 86_400_000L }) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { pick(null) }) { Text("No date") } },
    ) { DatePicker(state) }
}

@Composable
private fun MoveSheet(store: Store, current: String, dismiss: () -> Unit, pick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var newList by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = dismiss, containerColor = Background) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Move to", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Search") })
            Group {
                @Composable
                fun Item(emoji: String, name: String) {
                    if (!name.contains(query, ignoreCase = true)) return
                    Row(Modifier.fillMaxWidth().clickable { pick(name) }.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(emoji, Modifier.width(36.dp))
                        Text(name, Modifier.weight(1f))
                        if (name == current) Icon(Icons.Filled.Check, "Selected", tint = Blue)
                    }
                }
                store.allLists.forEach { (emoji, name) -> Item(emoji, name) }
                val draft = newList
                if (draft == null) {
                    TextButton(onClick = { newList = "" }, Modifier.padding(8.dp)) { Text("+ Add List") }
                } else {
                    OutlinedTextField(draft, { newList = it }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true,
                        placeholder = { Text("List name") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            if (draft.isNotBlank()) store.addList(draft.trim())
                            newList = null
                        }))
                }
            }
        }
    }
}

@Composable
private fun QuickAdd(
    store: Store,
    startList: String,
    startToday: Boolean,
    dismiss: () -> Unit,
    added: (Long, Boolean) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var list by rememberSaveable { mutableStateOf(startList) }
    var due by rememberSaveable { mutableStateOf(if (startToday) LocalDate.now().toEpochDay() else null) }
    var quadrant by rememberSaveable { mutableStateOf(0) }
    var pickDate by remember { mutableStateOf(false) }
    var pickList by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    fun submit(expand: Boolean) {
        if (title.isBlank()) return
        added(store.addTask(title.trim(), list, due?.let { LocalDate.ofEpochDay(it) }, quadrant), expand)
    }

    ModalBottomSheet(onDismissRequest = dismiss, containerColor = Card, dragHandle = null) {
        Column(Modifier.padding(12.dp).imePadding()) {
            TextField(title, { title = it }, Modifier.fillMaxWidth().focusRequester(focus), colors = plainField(),
                placeholder = { Text("What would you like to do?") })
            LaunchedEffect(Unit) { focus.requestFocus() }
            Text(list + (due?.let { " • " + dueLabel(it) } ?: ""), Modifier.padding(start = 16.dp), color = Gray, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { pickDate = true }) {
                    Icon(Icons.Filled.DateRange, "Date", tint = if (due != null) Blue else Gray)
                }
                FlagButton(quadrant) { quadrant = it }
                IconButton(onClick = { pickList = true }) { Icon(Icons.AutoMirrored.Filled.List, "Move", tint = Gray) }
                Box {
                    var more by remember { mutableStateOf(false) }
                    IconButton(onClick = { more = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Gray) }
                    DropdownMenu(more, { more = false }) {
                        DropdownMenuItem(text = { Text("Full screen") }, enabled = title.isNotBlank(),
                            onClick = { more = false; submit(true) })
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.size(width = 72.dp, height = 40.dp).clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(Color(0xFFFF7A59), Color(0xFFB65CF0), Blue)))
                        .clickable { submit(false) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Filled.Send, "Add task", tint = Color.White) }
            }
        }
    }
    if (pickDate) DueDialog(due, { pickDate = false }) { due = it; pickDate = false }
    if (pickList) MoveSheet(store, list, { pickList = false }) { list = it; pickList = false }
}

@Composable
private fun ActionTile(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) =
    Column(Modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(color.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center) { Icon(icon, null, tint = color) }
        Text(label, Modifier.padding(top = 6.dp), fontSize = 13.sp)
    }

@Composable
private fun TaskDetail(store: Store, task: Task, close: () -> Unit, openNote: (Long) -> Unit) {
    var title by rememberSaveable(task.id) { mutableStateOf(task.title) }
    var pickDate by remember { mutableStateOf(false) }
    var pickList by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var showTags by rememberSaveable(task.id) { mutableStateOf(task.tags.isNotEmpty()) }
    val context = LocalContext.current
    BackHandler(onBack = close)
    val askReminder = rememberReminderPicker { store.update(task.copy(remind = it)) }

    fun addSubtask() = store.update(task.copy(
        subtasks = if (task.subtasks.isEmpty()) OPEN else task.subtasks + "\n" + OPEN))

    Column(Modifier.fillMaxSize().background(Background).systemBarsPadding().imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            TextButton(onClick = { pickList = true }) {
                Text(task.list, color = Color.Black, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Filled.ArrowDropDown, null, tint = Gray)
            }
            Spacer(Modifier.weight(1f))
            FlagButton(task.quadrant) { store.update(task.copy(quadrant = it)) }
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Group {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(task.done, { store.update(task.copy(done = it)) })
                    Text(task.due?.let { dueLabel(it) } ?: "Date", Modifier.weight(1f).clickable { pickDate = true }
                        .padding(vertical = 14.dp), color = if (task.due != null) Blue else Gray)
                }
                TextButton(onClick = { askReminder(task.remind) }, Modifier.padding(start = 8.dp)) {
                    Text(task.remind?.let { "⏰ " + timeLabel(it) } ?: "⏰ Add reminder")
                }
                TextField(title, {
                    title = it
                    if (it.isNotBlank()) store.update(task.copy(title = it))
                }, Modifier.fillMaxWidth(), colors = plainField(),
                    textStyle = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    placeholder = { Text("What would you like to do?") })
                if (showTags) {
                    TextField(task.tags, { store.update(task.copy(tags = it)) }, Modifier.fillMaxWidth(),
                        singleLine = true, colors = plainField(), placeholder = { Text("#tags") })
                }
                if (task.subtasks.isNotEmpty()) {
                    Checklist(task.subtasks, remindable = true) { store.update(task.copy(subtasks = it)) }
                }
            }
        }

        Row(Modifier.shadow(6.dp, CircleShape).background(Card, CircleShape).padding(horizontal = 8.dp)) {
            IconButton(onClick = { showTags = true }) { Icon(TagIcon, "Tags", tint = Gray) }
            IconButton(onClick = ::addSubtask) { Icon(Icons.AutoMirrored.Filled.List, "Add subtask", tint = Gray) }
        }
    }

    if (pickDate) DueDialog(task.due, { pickDate = false }) { store.update(task.copy(due = it)); pickDate = false }
    if (pickList) MoveSheet(store, task.list, { pickList = false }) { store.update(task.copy(list = it)); pickList = false }
    if (menu) {
        ModalBottomSheet(onDismissRequest = { menu = false }, containerColor = Background) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    ActionTile(if (task.pinned) "Unpin" else "Pin", Icons.Filled.KeyboardArrowUp, Color(0xFFF59E0B)) {
                        store.update(task.copy(pinned = !task.pinned)); menu = false
                    }
                    ActionTile("Share", Icons.Filled.Share, Color(0xFF10B981)) {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                            listOf(task.title, withoutTimes(task.subtasks)).filter { it.isNotBlank() }.joinToString("\n"))
                        context.startActivity(Intent.createChooser(send, null))
                        menu = false
                    }
                    ActionTile("Won't Do", Icons.Filled.Close, Color(0xFF6366F1)) {
                        store.update(task.copy(list = WONT_DO)); menu = false; close()
                    }
                    ActionTile("Delete", Icons.Filled.Delete, Red) { menu = false; close(); store.delete(task) }
                }
                Group {
                    Row2("Add Subtask", "Break it into smaller steps") { addSubtask(); menu = false }
                    Row2("Convert to Note", "Move this task to Notes") {
                        val id = store.newId()
                        store.putNote(Note(id, task.title, withoutTimes(task.subtasks), tags = task.tags))
                        store.delete(task)
                        openNote(id)
                    }
                    Row2("Tags", "Label this task") { showTags = true; menu = false }
                }
            }
        }
    }
}

private val quadrants = listOf(
    "No flag" to Color(0xFF8E8E93),
    "Urgent & important" to Color(0xFFE5484D),
    "Important, not urgent" to Color(0xFFF59E0B),
    "Urgent, not important" to Color(0xFF0A7AFF),
    "Neither" to Color(0xFF10B981),
)

@Composable
private fun FlagButton(quadrant: Int, pick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(FlagIcon, "Flag", tint = quadrants[quadrant].second) }
        DropdownMenu(open, { open = false }) {
            quadrants.forEachIndexed { i, (label, color) ->
                DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(FlagIcon, null, tint = color) },
                    onClick = { pick(i); open = false })
            }
        }
    }
}

@Composable
private fun Matrix(store: Store, tasks: kotlin.collections.List<Task>, open: (Long) -> Unit) {
    listOf(1, 2, 3, 4).chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { q ->
                Column(
                    Modifier.weight(1f).heightIn(min = 180.dp).clip(RoundedCornerShape(16.dp))
                        .background(Card).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(quadrants[q].first, color = quadrants[q].second, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    tasks.filter { it.quadrant == q && !it.done }.forEach { task ->
                        Text(task.title, Modifier.fillMaxWidth().clickable { open(task.id) },
                            maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                    }
                }
            }
        }
    }
    Header("Unsorted & done")
    TaskGroup(store, tasks.filter { it.quadrant == 0 || it.done }, open)
}

@Composable
private fun AddList(store: Store) {
    var name by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text("+ New list") },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            if (name.isNotBlank()) store.addList(name.trim())
            name = ""
        }))
}

private fun withoutTimes(text: String) = text.split("\n").joinToString("\n") { it.substringBefore(AT) }

private fun timeLabel(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH))

private fun showDateTime(context: Context, current: Long?, pick: (Long?) -> Unit) {
    val start = current?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime() }
        ?: LocalDateTime.now().plusHours(1)
    val dialog = android.app.DatePickerDialog(context, { _, year, month, day ->
        android.app.TimePickerDialog(context, { _, hour, minute ->
            pick(LocalDateTime.of(year, month + 1, day, hour, minute)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        }, start.hour, start.minute, true).show()
    }, start.year, start.monthValue - 1, start.dayOfMonth)
    if (current != null) {
        dialog.setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "Remove") { _, _ -> pick(null) }
    }
    dialog.show()
}

/** Returns a function that asks for notification permission if needed, then for date and time. */
@Composable
private fun rememberReminderPicker(pick: (Long?) -> Unit): (Long?) -> Unit {
    val context = LocalContext.current
    val latest by rememberUpdatedState(pick)
    var pending by remember { mutableStateOf<Long?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        showDateTime(context, pending) { latest(it) }
    }
    return { current ->
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pending = current
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            showDateTime(context, current) { latest(it) }
        }
    }
}
