@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package app.lightdo

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

private val Danger = Color(0xFFE5484D)
private val layouts = listOf("List", "Board", "Calendar")

private fun layoutIcon(layout: String) = when (layout) {
    "Board" -> Ion.Grid
    "Calendar" -> Ion.Month
    else -> Ion.Lists
}

private fun export(title: String, tasks: kotlin.collections.List<Task>) = Document(title, tasks.joinToString("\n") {
    (if (it.done) CHECKED else OPEN) + it.title + (it.due?.let { day -> " (" + dueLabel(day) + ")" } ?: "")
})

/** A menu row with its icon on the right, as on iOS. */
@Composable
fun MenuRow(text: String, icon: ImageVector, tint: Color = Color.Black, onClick: () -> Unit) =
    DropdownMenuItem(
        text = { Text(text, color = tint) },
        trailingIcon = { Icon(icon, null, Modifier.size(20.dp), tint = tint) },
        onClick = onClick,
    )

/** Rounded, slightly see-through popup. */
@Composable
fun GlassMenu(open: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    MaterialTheme(shapes = MaterialTheme.shapes.copy(extraSmall = RoundedCornerShape(18.dp))) {
        DropdownMenu(open, dismiss, Modifier.width(230.dp).background(Color(0xF2F9F9FB)), content = content)
    }
}

@Composable
fun ShareDialog(document: Document, dismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = Background) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Share as", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Group {
                Share.formats.forEach { (label, format) ->
                    Row(Modifier.fillMaxWidth().clickable { Share.send(context, document, format); dismiss() }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f))
                        Icon(Ion.Share, null, Modifier.size(20.dp), tint = Blue)
                    }
                }
            }
        }
    }
}

/** Rename, change emoji, view tags, share or delete one folder. */
@Composable
fun FolderOptions(store: Store, name: String, dismiss: () -> Unit, renamed: (String?) -> Unit, showTag: (String, String) -> Unit) {
    var step by remember { mutableStateOf("menu") }
    var draft by remember { mutableStateOf(name) }
    val tasks = store.tasks.filter { it.list == name }
    when (step) {
        "menu" -> ModalBottomSheet(onDismissRequest = dismiss, containerColor = Background) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Group {
                    listOf("rename" to "Rename", "emoji" to "Change emoji", "tags" to "View tags", "share" to "Share")
                        .forEach { (key, label) ->
                            Text(label, Modifier.fillMaxWidth().clickable { step = key }.padding(16.dp))
                        }
                }
                Group {
                    Text("Delete folder", Modifier.fillMaxWidth().clickable { step = "delete" }.padding(16.dp), color = Danger)
                }
            }
        }
        "rename" -> AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("Rename folder") },
            text = { OutlinedTextField(draft, { draft = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    if (store.renameList(name, draft.trim())) renamed(draft.trim())
                    dismiss()
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
        )
        "emoji" -> EmojiDialog(dismiss) { store.setEmoji(name, it); dismiss() }
        "tags" -> AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("Tags in $name") },
            text = {
                Column {
                    val tags = tasks.flatMap { tagList(it.tags) }.distinct()
                    if (tags.isEmpty()) Text("No tags yet", color = Gray)
                    tags.forEach { tag ->
                        Row(Modifier.fillMaxWidth().clickable { showTag(name, tag); dismiss() }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Ion.Tag, null, Modifier.size(20.dp), tint = tagColor(tag))
                            Text(tag, Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = dismiss) { Text("Close") } },
        )
        "share" -> ShareDialog(export(name, tasks), dismiss)
        "delete" -> AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("Delete $name?") },
            text = { Text("Its tasks move to Inbox.") },
            confirmButton = {
                TextButton(onClick = { store.deleteList(name); renamed(null); dismiss() }) { Text("Delete", color = Danger) }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Segmented(selected: String, pick: (String) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFE9E9EE)).padding(3.dp)) {
        layouts.forEach { layout ->
            val background by animateColorAsState(if (layout == selected) Card else Color.Transparent, label = "segment")
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(background).clickable { pick(layout) }
                .padding(horizontal = 14.dp, vertical = 8.dp)) {
                Icon(layoutIcon(layout), layout, Modifier.size(18.dp), tint = if (layout == selected) Blue else Gray)
            }
        }
    }
}

/** The page for a folder, "All Tasks" or "Today". */
@Composable
fun FolderPage(
    store: Store,
    name: String,
    tag: String?,
    pickTag: (String?) -> Unit,
    open: (Long) -> Unit,
    add: () -> Unit,
    renamed: (String?) -> Unit,
) {
    var filter by rememberSaveable(name) { mutableStateOf("All") }
    var sort by rememberSaveable(name) { mutableStateOf("Default") }
    var menu by remember { mutableStateOf<String?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var sharing by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }

    val today = LocalDate.now().toEpochDay()
    val all = when (name) {
        "Today" -> store.tasks.filter { it.due != null && it.due <= today && it.list != WONT_DO }
        "All Tasks" -> store.tasks.filter { it.list != WONT_DO }
        else -> store.tasks.filter { it.list == name }
    }
    var shown = all.filter { tag == null || tag in tagList(it.tags) }
    shown = when (filter) {
        "Active" -> shown.filter { !it.done }
        "Scheduled" -> shown.filter { it.due != null }
        "Completed" -> shown.filter { it.done }
        "Flagged" -> shown.filter { it.quadrant > 0 }
        else -> shown
    }
    if (store.hideDone && filter != "Completed") shown = shown.filter { !it.done }
    shown = when (sort) {
        "Date" -> shown.sortedBy { it.due ?: Long.MAX_VALUE }
        "Priority" -> shown.sortedBy { if (it.quadrant == 0) 9 else it.quadrant }
        "Title" -> shown.sortedBy { it.title.lowercase() }
        else -> shown
    }
    val isFolder = name != "Today" && name != "All Tasks" && name != "Inbox" && name != WONT_DO

    Row(verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f)) { Title(name) }
        TagFilter(store, tag, pickTag)
        Box {
            IconButton(onClick = { menu = "main" }) { Icon(Ion.More, "Options", Modifier.size(24.dp)) }
            GlassMenu(menu != null, { menu = null }) {
                when (menu) {
                    "sort" -> listOf("Default", "Date", "Priority", "Title").forEach {
                        MenuRow(it, if (sort == it) Ion.Check else Ion.Order) { sort = it; menu = null }
                    }
                    "layout" -> layouts.forEach {
                        MenuRow(it, layoutIcon(it), if (store.layout == it) Blue else Color.Black) {
                            store.pickLayout(it)
                            menu = null
                        }
                    }
                    "filter" -> listOf("All", "Active", "Scheduled", "Completed", "Flagged").forEach {
                        MenuRow(it, if (filter == it) Ion.Check else Ion.Flag) { filter = it; menu = null }
                    }
                    else -> {
                        MenuRow("Select Tasks", Ion.Check) { selecting = true; menu = null }
                        MenuRow("Sort by", Ion.Order) { menu = "sort" }
                        MenuRow("View Layout", layoutIcon(store.layout)) { menu = "layout" }
                        MenuRow("Filter Tasks", Ion.Search) { menu = "filter" }
                        MenuRow(if (store.hideDone) "Show Completed" else "Hide Completed", Ion.Checklist) {
                            store.toggleHideDone()
                            menu = null
                        }
                        MenuRow("Export", Ion.Share) { sharing = true; menu = null }
                        if (isFolder) MenuRow("Folder Options", Ion.More) { options = true; menu = null }
                    }
                }
            }
        }
    }

    Column(
        Modifier.fillMaxWidth()
            .shadow(14.dp, RoundedCornerShape(24.dp), ambientColor = Pink, spotColor = Pink)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFFF5A52), Pink, Color(0xFFFF9558), Color(0xFF00C6C2))))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val active = all.count { !it.done }
        Text(if (isFolder) "Folder Overview" else "Task Overview", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        Text(name, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(if (active == 1) "1 active task remaining" else "$active active tasks remaining", color = Color.White)
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Layout", Modifier.weight(1f), color = Gray, fontSize = 13.sp)
        Segmented(store.layout) { store.pickLayout(it) }
    }

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("All", "Active", "Scheduled", "Completed", "Flagged").forEach {
            val background by animateColorAsState(if (filter == it) Color(0xFFDCEBFF) else Card, label = "chip")
            Text(it, Modifier.clip(CircleShape).background(background).clickable { filter = it }
                .padding(horizontal = 16.dp, vertical = 9.dp), color = if (filter == it) Blue else Color.Black, fontSize = 14.sp)
        }
    }

    if (selecting) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${selected.size} selected", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            TextButton(onClick = {
                store.tasks.filter { it.id in selected }.forEach { store.update(it.copy(done = true)) }
                selected = setOf()
                selecting = false
            }) { Text("Complete") }
            TextButton(onClick = {
                store.tasks.filter { it.id in selected }.forEach { store.delete(it) }
                selected = setOf()
                selecting = false
            }) { Text("Delete", color = Danger) }
            TextButton(onClick = { selected = setOf(); selecting = false }) { Text("Cancel") }
        }
    }

    val toggle: (Long) -> Unit = { selected = if (it in selected) selected - it else selected + it }
    when {
        selecting -> TaskGroup(store, shown, toggle, selected)
        store.layout == "Board" -> Matrix(store, shown, open)
        store.layout == "Calendar" -> {
            val dated = shown.filter { it.due != null }.groupBy { it.due!! }.toSortedMap()
            if (dated.isEmpty()) Text("No scheduled tasks", color = Gray)
            dated.forEach { (day, tasks) ->
                Header(dueLabel(day))
                TaskGroup(store, tasks, open)
            }
        }
        else -> TaskGroup(store, shown, open)
    }
    Group {
        Row(Modifier.fillMaxWidth().clickable(onClick = add).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ion.Add, null, Modifier.size(20.dp), tint = Gray)
            Text("Add task to $name", Modifier.padding(start = 14.dp), color = Gray)
        }
    }

    if (sharing) ShareDialog(export(name, shown)) { sharing = false }
    if (options) FolderOptions(store, name, { options = false }, renamed) { _, picked -> pickTag(picked) }
}
