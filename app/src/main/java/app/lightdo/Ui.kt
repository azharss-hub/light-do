@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package app.lightdo

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.ContextThemeWrapper
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.emoji2.emojipicker.EmojiPickerView
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

val Blue = Color(0xFF0A7AFF)
val Pink = Color(0xFFFF2D6F)
val Background = Color(0xFFF5F5F9)
val Card = Color.White
val Gray = Color(0xFF8E8E93)

private val Red = Color(0xFFE5484D)

/** Rounded surface with a soft, optionally tinted shadow. */
private fun Modifier.raised(radius: Dp, glow: Color = Color(0x40000000), elevation: Dp = 8.dp) =
    shadow(elevation, RoundedCornerShape(radius), ambientColor = glow, spotColor = glow)
        .clip(RoundedCornerShape(radius))

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Ion.Home),
    Lists("Folders", Ion.Lists),
    Notes("Notes", Ion.Notes),
    Calendar("Calendar", Ion.Calendar),
    Search("Search", Ion.Search),
}

fun dueLabel(day: Long): String {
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
    var day by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var tagFilter by rememberSaveable { mutableStateOf<String?>(null) }

    val editingNote = noteId
    val editingTask = store.tasks.firstOrNull { it.id == taskId }
    if (editingNote != null) {
        key(editingNote) {
            Entrance {
                NoteEditor(store, editingNote, { noteId = null }, { id -> noteId = id }) { id -> noteId = null; taskId = id }
            }
        }
        return
    }
    if (editingTask != null) {
        key(editingTask.id) {
            Entrance { TaskDetail(store, editingTask, { taskId = null }, { id -> taskId = id }) { id -> noteId = id } }
        }
        return
    }

    fun go(next: Tab) { tab = next; openList = null; tagFilter = null }
    BackHandler(enabled = openList != null || tab != Tab.Home) {
        if (openList != null) openList = null else tab = Tab.Home
    }
    val onNotes = tab == Tab.Notes && openList == null
    val openTask: (Long) -> Unit = { taskId = it }

    Box(Modifier.fillMaxSize().background(Background)) {
        Crossfade(targetState = tab to openList, label = "page") { (page, list) ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .statusBarsPadding().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    list == "Reminders" -> {
                        Title(list)
                        TaskGroup(store, store.tasks.filter { it.remind != null && !it.done }.sortedBy { it.remind }, openTask)
                    }
                    list != null -> FolderPage(store, list, tagFilter, { tagFilter = it }, openTask, { adding = true }) {
                        openList = it
                    }
                    page == Tab.Home -> Home(store, { openList = it }, { go(Tab.Notes) }, { go(Tab.Search) })
                    page == Tab.Lists -> {
                        Title("Folders")
                        Group { Row2("All Tasks", "Everything in one place") { openList = "All Tasks" } }
                        ListGroup(store, store.allLists) { openList = it }
                        AddList(store)
                    }
                    page == Tab.Notes -> Notes(store, { go(Tab.Search) }) { noteId = it }
                    page == Tab.Calendar -> CalendarScreen(store, day, { day = it }, tagFilter, { tagFilter = it }, openTask)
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
                modifier = Modifier.shadow(14.dp, CircleShape, ambientColor = Blue, spotColor = Blue),
                containerColor = Blue, contentColor = Color.White, shape = CircleShape,
            ) { Icon(if (onNotes) Ion.Compose else Ion.Add, if (onNotes) "New note" else "Add task") }
            Row(
                Modifier.fillMaxWidth().shadow(10.dp, CircleShape).background(Card.copy(alpha = 0.96f), CircleShape).padding(4.dp),
            ) {
                Tab.entries.forEach {
                    val color by animateColorAsState(if (it == tab) Pink else Gray, label = "tab")
                    val pill by animateColorAsState(if (it == tab) Color(0xFFEDEDF2) else Color.Transparent, label = "pill")
                    Column(
                        Modifier.weight(1f).clip(CircleShape)
                            .background(pill)
                            .clickable { go(it) }.padding(vertical = 6.dp),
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
        val startDue = when {
            openList == "Today" -> LocalDate.now().toEpochDay()
            openList == null && tab == Tab.Calendar -> day
            else -> null
        }
        QuickAdd(store, start, startDue, { adding = false }) { id, expand ->
            adding = false
            if (expand) taskId = id
        }
    }
}

/** Slides and fades its content in. */
@Composable
private fun Entrance(content: @Composable () -> Unit) {
    val state = remember { MutableTransitionState(false).apply { targetState = true } }
    Box(Modifier.fillMaxSize().background(Background)) {
        AnimatedVisibility(state, enter = fadeIn() + slideInHorizontally { it / 4 }) { content() }
    }
}

@Composable
fun Title(text: String) =
    Text(text, Modifier.padding(top = 8.dp), fontSize = 32.sp, fontWeight = FontWeight.Bold)

@Composable
fun Header(text: String) =
    Text(text, Modifier.padding(top = 6.dp), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)

@Composable
fun Group(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().raised(18.dp).background(Card).animateContentSize(), content = content)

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
private fun Home(store: Store, openList: (String) -> Unit, openNotes: () -> Unit, search: () -> Unit) {
    Row(verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f)) { Title("Tasks") }
        IconButton(onClick = search) { Icon(Ion.SearchLine, "Search", Modifier.size(28.dp)) }
        IconButton(onClick = { openList("Reminders") }) { Icon(Ion.Bell, "Reminders", Modifier.size(28.dp)) }
    }
    val focus = store.tasks.filter { !it.done && it.list != WONT_DO }.minByOrNull { it.due ?: Long.MAX_VALUE }
    Column(
        Modifier.fillMaxWidth().raised(26.dp, Pink, 18.dp)
            .background(Brush.linearGradient(listOf(Color(0xFF00C6C2), Pink, Color(0xFFFF9500))))
            .clickable { focus?.let { openList(it.list) } }.padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Today's Focus", color = Color.White, fontWeight = FontWeight.SemiBold)
        Text(focus?.title ?: "All clear", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            focus?.let { it.list + (it.due?.let { d -> " • " + dueLabel(d) } ?: "") } ?: "Nothing left to do",
            color = Color.White.copy(alpha = 0.85f),
        )
    }

    Header("Quick Lists")
    val today = LocalDate.now().toEpochDay()
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        QuickCard("Today", store.tasks.count { !it.done && it.due != null && it.due <= today && it.list != WONT_DO },
            listOf(Blue, Color(0xFF22C1FF)), Ion.Month, Modifier.weight(1f)) { openList("Today") }
        QuickCard("Inbox", store.tasks.count { !it.done && it.list == "Inbox" },
            listOf(Color(0xFF9B4DE8), Color(0xFF5B86E5)), Ion.Tray, Modifier.weight(1f)) { openList("Inbox") }
    }
    Group {
        Row(Modifier.fillMaxWidth().clickable(onClick = openNotes).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Emoji("📝", 36.dp)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text("Notes", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text("Quick Notes & Ideas", color = Gray, fontSize = 13.sp)
            }
            Icon(Ion.Next, null, Modifier.size(18.dp), tint = Color(0xFFC7C7CC))
        }
    }
    Header("My Folders")
    if (store.userLists.isNotEmpty()) ListGroup(store, store.userLists, openList)
    AddList(store)
}

@Composable
private fun QuickCard(
    title: String,
    count: Int,
    colors: kotlin.collections.List<Color>,
    icon: ImageVector,
    modifier: Modifier,
    onClick: () -> Unit,
) =
    Row(
        modifier.raised(22.dp, colors.first(), 12.dp).background(Brush.linearGradient(colors))
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(if (count == 1) "1 task" else "$count tasks", color = Color.White.copy(alpha = 0.9f))
        }
        Icon(icon, null, Modifier.size(28.dp), tint = Color.White)
    }

@Composable
private fun ListGroup(store: Store, lists: List<Pair<String, String>>, open: (String) -> Unit) {
    var options by remember { mutableStateOf<String?>(null) }
    Group {
    lists.forEachIndexed { i, (emoji, name) ->
        if (i > 0) HorizontalDivider(Modifier.padding(start = 50.dp), color = Background)
        val custom = store.userLists.any { it.second == name }
        Row(Modifier.fillMaxWidth()
            .combinedClickable(onClick = { open(name) }, onLongClick = { if (custom) options = name })
            .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Emoji(emoji)
            Spacer(Modifier.width(12.dp))
            Text(name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            val count = store.tasks.count { it.list == name && !it.done }
            if (count > 0) Text("$count", color = Gray)
            if (custom) Icon(Ion.More, "Folder options", Modifier.padding(start = 8.dp).clip(CircleShape)
                .clickable { options = name }.padding(4.dp).size(18.dp), tint = Gray)
        }
    }
}
    options?.let { FolderOptions(store, it, { options = null }, {}) { folder, _ -> open(folder) } }
}

@Composable
fun TaskGroup(
    store: Store,
    tasks: kotlin.collections.List<Task>,
    open: (Long) -> Unit,
    selected: Set<Long>? = null,
) {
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
                    if (selected != null) RoundCheck(task.id in selected) { open(task.id) }
                    else RoundCheck(task.done) { store.update(task.copy(done = it)) }
                    Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (task.pinned) Emoji("📌", 16.dp)
                            Text(task.title, textDecoration = if (task.done) TextDecoration.LineThrough else null,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (task.desc.isNotBlank()) {
                            Text(task.desc.replace('\n', ' '), color = Gray, fontSize = 13.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                        if (task.subtasks.isNotEmpty()) {
                            val lines = task.subtasks.split("\n")
                            Text("${lines.count { it.startsWith(CHECKED) }}/${lines.size} subtasks", color = Blue, fontSize = 12.sp)
                        }
                        val tags = tagList(task.tags)
                        if (tags.isNotEmpty() || task.images.isNotEmpty()) {
                            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                tags.forEach { Icon(Ion.Tag, it, Modifier.size(15.dp), tint = tagColor(it)) }
                                if (task.images.isNotEmpty()) Icon(Ion.Picture, "Has picture", Modifier.size(15.dp), tint = Gray)
                            }
                        }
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
                        pictures(note.images).firstOrNull()?.let { picture ->
                            val context = LocalContext.current
                            val bitmap = remember(picture.file) {
                                BitmapFactory.decodeFile(Images.file(context, picture.file).path,
                                    BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
                            }
                            if (bitmap != null) {
                                Image(bitmap, null, Modifier.fillMaxWidth().height(80.dp).padding(bottom = 6.dp)
                                    .clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                            }
                        }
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
private fun CalendarScreen(
    store: Store,
    selected: Long,
    select: (Long) -> Unit,
    tag: String?,
    pickTag: (String?) -> Unit,
    open: (Long) -> Unit,
) {
    val today = LocalDate.now()
    val chosenDate = LocalDate.ofEpochDay(selected)
    val month = YearMonth.from(chosenDate)
    fun show(target: YearMonth) =
        select((if (target == YearMonth.from(today)) today else target.atDay(1)).toEpochDay())
    val dated = store.tasks
        .filter { it.due != null && it.list != WONT_DO && (tag == null || tag in tagList(it.tags)) }
        .groupBy { it.due!! }
    // Always six full weeks, so the card never changes height.
    val first = month.atDay(1)
    val start = first.minusDays((first.dayOfWeek.value - 1).toLong())

    Row(verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f)) { Title("Calendar") }
        if (chosenDate != today) TextButton(onClick = { select(today.toEpochDay()) }) { Text("Today") }
        TagFilter(store, tag, pickTag)
    }
    Group {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.padding(start = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)),
                    Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                listOf(Triple(Ion.Prev, "Previous month", -1L), Triple(Ion.Next, "Next month", 1L)).forEach { (icon, label, step) ->
                    Box(
                        Modifier.padding(start = 8.dp).size(34.dp).clip(CircleShape).background(Background)
                            .clickable { show(month.plusMonths(step)) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(icon, label, Modifier.size(16.dp), tint = Blue) }
                }
            }
            Row {
                listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN").forEach {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(it, color = Gray, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            for (week in 0 until 6) {
                Row {
                    for (weekday in 0 until 7) {
                        val date = start.plusDays((week * 7 + weekday).toLong())
                        val epoch = date.toEpochDay()
                        val chosen = epoch == selected
                        val inMonth = YearMonth.from(date) == month
                        Column(
                            Modifier.weight(1f).height(46.dp).clickable { select(epoch) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(
                                    if (chosen) Blue else if (date == today) Color(0x1AFF2D6F) else Color.Transparent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${date.dayOfMonth}", fontSize = 15.sp,
                                    fontWeight = if (chosen || date == today) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        chosen -> Color.White
                                        date == today -> Pink
                                        inMonth -> Color.Black
                                        else -> Color(0xFFC7C7CC)
                                    })
                            }
                            val hasTask = dated[epoch]?.any { !it.done } == true
                            Box(Modifier.size(5.dp).background(if (hasTask) Pink else Color.Transparent, CircleShape))
                        }
                    }
                }
            }
        }
    }
    Header(dueLabel(selected))
    TaskGroup(store, dated[selected].orEmpty(), open)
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

fun isChecklist(text: String) = text.startsWith(OPEN) || text.startsWith(CHECKED)

@Composable
fun plainField() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
)

/** Each line of [text] is one item, prefixed with OPEN or CHECKED. */
@Composable
fun Checklist(text: String, remindable: Boolean = false, onChange: (String) -> Unit) {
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
    var creating by remember { mutableStateOf(false) }

    GlassSheet(dismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Move to", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFFE6E6EB)).clickable(onClick = dismiss),
                contentAlignment = Alignment.Center) { Icon(Ion.Close, "Close", Modifier.size(14.dp), tint = Gray) }
        }
        SheetField(query, { query = it }, "Search", Ion.Search)
        Group {
            val matches = store.allLists.filter { it.second.contains(query, ignoreCase = true) }
            matches.forEachIndexed { i, (emoji, name) ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 52.dp), color = Background)
                Row(Modifier.fillMaxWidth().background(if (name == current) Color(0x140A7AFF) else Color.Transparent)
                    .clickable { pick(name) }.padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Emoji(emoji)
                    Spacer(Modifier.width(14.dp))
                    Text(name, Modifier.weight(1f))
                    if (name == current) Icon(Ion.Check, "Selected", Modifier.size(20.dp), tint = Blue)
                }
            }
            TextButton(onClick = { creating = true }, Modifier.padding(8.dp)) { Text("+ Add Folder") }
        }
    }
    if (creating) NewListDialog(store) { creating = false }
}

@Composable
private fun QuickAdd(
    store: Store,
    startList: String,
    startDue: Long?,
    dismiss: () -> Unit,
    added: (Long, Boolean) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var list by rememberSaveable { mutableStateOf(startList) }
    var due by rememberSaveable { mutableStateOf(startDue) }
    var quadrant by rememberSaveable { mutableStateOf(0) }
    var pickDate by remember { mutableStateOf(false) }
    var pickList by remember { mutableStateOf(false) }
    var images by rememberSaveable { mutableStateOf("") }
    var desc by rememberSaveable { mutableStateOf("") }
    val pickImage = rememberImagePicker { images = addPicture(images, it) }
    val focus = remember { FocusRequester() }

    fun submit(expand: Boolean) {
        if (title.isBlank()) return
        val id = store.addTask(title.trim(), list, due?.let { LocalDate.ofEpochDay(it) }, quadrant)
        store.tasks.firstOrNull { it.id == id }?.let { store.update(it.copy(images = images, desc = desc.trim())) }
        added(id, expand)
    }

    ModalBottomSheet(onDismissRequest = dismiss, containerColor = Card, dragHandle = null) {
        Column(Modifier.padding(12.dp).imePadding()) {
            TextField(title, { title = it }, Modifier.fillMaxWidth().focusRequester(focus), colors = plainField(),
                placeholder = { Text("What would you like to do?") })
            LaunchedEffect(Unit) { focus.requestFocus() }
            TextField(desc, { desc = it }, Modifier.fillMaxWidth(), colors = plainField(), maxLines = 3,
                placeholder = { Text("Description", color = Gray) })
            Text(list + (due?.let { " • " + dueLabel(it) } ?: "") + pictures(images).size.let { if (it > 0) " • $it image" else "" }, Modifier.padding(start = 16.dp), color = Gray, fontSize = 13.sp)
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
                        DropdownMenuItem(text = { Text("Image") }, leadingIcon = { Icon(Ion.Picture, null, Modifier.size(20.dp)) },
                            onClick = { more = false; pickImage() })
                        DropdownMenuItem(text = { Text("Full screen") }, enabled = title.isNotBlank(),
                            leadingIcon = { Icon(Ion.Expand, null, Modifier.size(20.dp)) },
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
private fun TaskDetail(
    store: Store,
    task: Task,
    close: () -> Unit,
    openTask: (Long) -> Unit,
    openNote: (Long) -> Unit,
) {
    var title by rememberSaveable(task.id) { mutableStateOf(task.title) }
    var pickDate by remember { mutableStateOf(false) }
    var pickList by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var tagging by remember { mutableStateOf(false) }
    var mentioning by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var desc by rememberSaveable(task.id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(task.desc, TextRange(task.desc.length)))
    }
    val pickImage = rememberImagePicker { store.update(task.copy(images = addPicture(task.images, it))) }
    val mentioned = mentionables(store, task.id).filter { it.id in linkIds(task.links) }.map { it.id to it.name }
    fun link(id: Long) = store.update(
        (store.tasks.firstOrNull { it.id == task.id } ?: task).let {
            it.copy(links = (linkIds(it.links) + id).distinct().joinToString(","))
        },
    )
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
            IconButton(onClick = { tagging = true }) {
                Icon(Ion.Tag, "Tags", Modifier.size(22.dp),
                    tint = tagList(task.tags).firstOrNull()?.let { tagColor(it) } ?: Gray)
            }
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
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Background)
                TextField(desc, { desc = it; store.update(task.copy(desc = it.text)) }, Modifier.fillMaxWidth(),
                    colors = plainField(), placeholder = { Text("Add note or description… (@ to mention)", color = Gray) })
                mentionQuery(desc)?.let { (start, query) ->
                    MentionSuggestions(mentionables(store, task.id), query) { mention ->
                        desc = insertMention(desc, start, mention)
                        store.update(task.copy(desc = desc.text, links = (linkIds(task.links) + mention.id).distinct().joinToString(",")))
                    }
                }
                if (tagList(task.tags).isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().clickable { tagging = true }.padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        tagList(task.tags).forEach {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Ion.Tag, null, Modifier.size(16.dp), tint = tagColor(it))
                                Text(" $it", fontSize = 13.sp, color = Gray)
                            }
                        }
                    }
                }
                MentionChips(mentioned, { id -> if (store.tasks.any { it.id == id }) openTask(id) else openNote(id) }) { id ->
                    store.update(task.copy(links = (linkIds(task.links) - id).joinToString(",")))
                }
                Pictures(task.images) { store.update(task.copy(images = it)) }
                if (task.subtasks.isNotEmpty()) {
                    Checklist(task.subtasks, remindable = true) { store.update(task.copy(subtasks = it)) }
                }
            }
        }

        Row(Modifier.shadow(6.dp, CircleShape).background(Card, CircleShape).padding(horizontal = 8.dp)) {
            IconButton(onClick = { tagging = true }) { Icon(Ion.Tag, "Tags", tint = Gray) }
            IconButton(onClick = pickImage) { Icon(Ion.Picture, "Add image", tint = Gray) }
            IconButton(onClick = { mentioning = true }) { Icon(Ion.At, "Mention note", tint = Gray) }
            IconButton(onClick = ::addSubtask) { Icon(Ion.Lists, "Add subtask", tint = Gray) }
        }
    }

    if (tagging) TagDialog(store, task.tags, { store.update(task.copy(tags = it)) }) { tagging = false }
    if (mentioning) {
        MentionSheet(mentionables(store, task.id), { mentioning = false }) {
            link(it.id)
            mentioning = false
        }
    }
    if (sharing) {
        ShareDialog(Document(task.title, listOf(task.desc, withoutTimes(task.subtasks)).filter { it.isNotBlank() }
            .joinToString("\n"), task.images)) { sharing = false }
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
                    ActionTile("Share", Ion.Share, Color(0xFF10B981)) { sharing = true; menu = false }
                    ActionTile("Won't Do", Ion.Close, Color(0xFF6366F1)) {
                        store.update(task.copy(list = WONT_DO)); menu = false; close()
                    }
                    ActionTile("Delete", Ion.Trash, Red) { menu = false; close(); store.delete(task) }
                }
                Group {
                    Row2("Add Subtask", "Break it into smaller steps") { addSubtask(); menu = false }
                    Row2("Convert to Note", "Move this task to Notes") {
                        val id = store.newId()
                        store.putNote(Note(id, task.title, listOf(task.desc, withoutTimes(task.subtasks)).filter { it.isNotBlank() }
                            .joinToString("\n"), tags = task.tags, images = task.images))
                        store.delete(task)
                        openNote(id)
                    }
                    Row2("Tags", "Label this task") { tagging = true; menu = false }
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
fun Matrix(store: Store, tasks: kotlin.collections.List<Task>, open: (Long) -> Unit) {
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
    var creating by rememberSaveable { mutableStateOf(false) }
    Group {
        Row(Modifier.fillMaxWidth().clickable { creating = true }.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Ion.Add, null, Modifier.size(22.dp), tint = Blue)
            Text("New folder", Modifier.padding(start = 12.dp), color = Blue, fontWeight = FontWeight.SemiBold)
        }
    }
    if (creating) NewListDialog(store) { creating = false }
}

@Composable
private fun NewListDialog(store: Store, dismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var emoji by rememberSaveable { mutableStateOf("📋") }
    var picking by remember { mutableStateOf(false) }
    fun create() {
        if (name.isBlank()) return
        store.addList(name.trim(), emoji)
        dismiss()
    }
    Dialog(onDismissRequest = dismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Card).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("New Folder", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Box(
                Modifier.size(84.dp).clip(CircleShape).background(Background).clickable { picking = true },
                contentAlignment = Alignment.Center,
            ) { Emoji(emoji, 48.dp) }
            Text("Tap to change emoji", color = Gray, fontSize = 12.sp)
            TextField(
                name, { name = it }, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)), singleLine = true,
                placeholder = { Text("Folder name") },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Background, unfocusedContainerColor = Background,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { create() }),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = dismiss, Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Background, contentColor = Color.Black),
                ) { Text("Cancel") }
                Button(onClick = { create() }, Modifier.weight(1f), enabled = name.isNotBlank()) { Text("Create") }
            }
        }
    }
    if (picking) EmojiDialog({ picking = false }) { emoji = it; picking = false }
}

/** Every emoji the phone can draw, grouped by category. */
@Composable
fun EmojiDialog(dismiss: () -> Unit, pick: (String) -> Unit) {
    val latest by rememberUpdatedState(pick)
    Dialog(onDismissRequest = dismiss) {
        AndroidView(
            factory = { context ->
                EmojiPickerView(ContextThemeWrapper(context, androidx.appcompat.R.style.Theme_AppCompat_Light)).apply {
                    setOnEmojiPickedListener { latest(it.emoji) }
                }
            },
            modifier = Modifier.fillMaxWidth().height(420.dp).clip(RoundedCornerShape(24.dp)).background(Card),
        )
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
}
