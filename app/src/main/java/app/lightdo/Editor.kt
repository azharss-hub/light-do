@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.lightdo

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// ---- formatting marks ----

/** A style over [start, end) of a note body. [arg] is a size in sp or a palette index. */
data class Mark(val type: String, val start: Int, val end: Int, val arg: Int = 0)

private fun decodeMarks(value: String) = value.split(";").mapNotNull {
    val p = it.split(":")
    if (p.size == 4) Mark(p[0], p[1].toInt(), p[2].toInt(), p[3].toInt()) else null
}

private fun encodeMarks(marks: List<Mark>) = marks.joinToString(";") { "${it.type}:${it.start}:${it.end}:${it.arg}" }

/** Joins touching marks of the same style and drops empty ones. */
private fun merge(marks: List<Mark>): List<Mark> {
    val result = mutableListOf<Mark>()
    marks.filter { it.end > it.start }.sortedWith(compareBy<Mark>({ it.type }, { it.arg }, { it.start })).forEach {
        val last = result.lastOrNull()
        if (last != null && last.type == it.type && last.arg == it.arg && it.start <= last.end) {
            result[result.lastIndex] = last.copy(end = maxOf(last.end, it.end))
        } else result.add(it)
    }
    return result
}

/** Moves marks along with an edit that turned [old] into [new]. */
private fun shift(marks: List<Mark>, old: String, new: String, active: Map<String, Int>): List<Mark> {
    var prefix = 0
    val limit = minOf(old.length, new.length)
    while (prefix < limit && old[prefix] == new[prefix]) prefix++
    var suffix = 0
    while (suffix < limit - prefix && old[old.length - 1 - suffix] == new[new.length - 1 - suffix]) suffix++
    val oldEnd = old.length - suffix
    val newEnd = new.length - suffix
    val delta = new.length - old.length
    val moved = marks.map {
        val start = if (it.start >= oldEnd) it.start + delta else minOf(it.start, prefix)
        val end = when {
            it.end <= prefix -> it.end
            it.end >= oldEnd -> it.end + delta
            else -> prefix
        }
        it.copy(start = start, end = end)
    }
    if (newEnd <= prefix) return merge(moved)
    // Newly typed text takes exactly the active styles.
    val cut = moved.flatMap { remove(it, prefix, newEnd) }
    return merge(cut + active.map { (type, arg) -> Mark(type, prefix, newEnd, arg) })
}

private fun remove(mark: Mark, from: Int, to: Int): List<Mark> = listOf(
    mark.copy(end = minOf(mark.end, from)),
    mark.copy(start = maxOf(mark.start, to)),
).filter { it.end > it.start }

private fun activeAt(marks: List<Mark>, cursor: Int) =
    marks.filter { it.start < cursor && cursor <= it.end }.associate { it.type to it.arg }

private val textColors = listOf(
    Color.Black, Color(0xFFE5484D), Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF0A7AFF), Color(0xFF8B5CF6),
)
private val highlights = listOf(
    Color.Transparent, Color(0xFFFFF3A3), Color(0xFFC8F7C5), Color(0xFFCDE7FF), Color(0xFFFFD6E7),
)
private val sizes = listOf(12, 14, 16, 20, 24, 32)

private class MarkStyles(private val marks: List<Mark>) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val length = text.length
        val styled = buildAnnotatedString {
            append(text.text)
            fun add(style: SpanStyle, start: Int, end: Int) {
                val from = start.coerceIn(0, length)
                val to = end.coerceIn(0, length)
                if (to > from) addStyle(style, from, to)
            }
            marks.forEach {
                val style = when (it.type) {
                    "b" -> SpanStyle(fontWeight = FontWeight.Bold)
                    "i" -> SpanStyle(fontStyle = FontStyle.Italic)
                    "u" -> SpanStyle(textDecoration = TextDecoration.Underline)
                    "s" -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                    "size" -> SpanStyle(fontSize = it.arg.sp)
                    "color" -> SpanStyle(color = textColors[it.arg.coerceIn(textColors.indices)])
                    "hl" -> SpanStyle(background = highlights[it.arg.coerceIn(highlights.indices)])
                    else -> SpanStyle()
                }
                add(style, it.start, it.end)
            }
            // Underline and strikethrough on the same text must be combined.
            val both = TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
            marks.filter { it.type == "u" }.forEach { u ->
                marks.filter { it.type == "s" }.forEach { s ->
                    add(SpanStyle(textDecoration = both), maxOf(u.start, s.start), minOf(u.end, s.end))
                }
            }
        }
        return TransformedText(styled, OffsetMapping.Identity)
    }
}

// ---- toolbar ----

private val defaultTools = listOf(
    "b", "i", "u", "s", "size", "color", "hl", "bullet", "indent", "outdent", "check", "draw", "image", "mention",
)

private val toolNames = mapOf(
    "b" to "Bold", "i" to "Italic", "u" to "Underline", "s" to "Strikethrough", "size" to "Font size",
    "color" to "Text color", "hl" to "Highlight", "bullet" to "Bullet point", "indent" to "Indent",
    "outdent" to "Outdent", "check" to "Checklist", "draw" to "Draw", "image" to "Image", "mention" to "Mention task",
)

private fun tools(saved: String): List<String> {
    val order = saved.split(",").filter { it in defaultTools }
    return order + (defaultTools - order.toSet())
}

private val toolIcons: Map<String, ImageVector>
    get() = mapOf(
        "color" to Ion.Palette, "hl" to Ion.Highlight, "bullet" to Ion.Lists, "indent" to Ion.Indent,
        "outdent" to Ion.Outdent, "check" to Ion.Checklist, "draw" to Ion.Brush, "image" to Ion.Picture,
        "mention" to Ion.At,
    )

@Composable
private fun ToolIcon(tool: String, tint: Color) {
    val icon = toolIcons[tool]
    if (icon != null) {
        Icon(icon, toolNames[tool], Modifier.size(22.dp), tint = tint)
    } else {
        Text(
            when (tool) { "b" -> "B"; "i" -> "I"; "u" -> "U"; "s" -> "S"; else -> "Aa" },
            color = tint, fontSize = 19.sp,
            fontWeight = if (tool == "b") FontWeight.Bold else FontWeight.Medium,
            fontStyle = if (tool == "i") FontStyle.Italic else FontStyle.Normal,
            textDecoration = when (tool) {
                "u" -> TextDecoration.Underline
                "s" -> TextDecoration.LineThrough
                else -> TextDecoration.None
            },
        )
    }
}

@Composable
private fun ArrangeDialog(store: Store, dismiss: () -> Unit) {
    val order = tools(store.toolOrder)
    fun move(from: Int, to: Int) {
        if (to !in order.indices) return
        store.saveToolOrder(order.toMutableList().apply { add(to, removeAt(from)) }.joinToString(","))
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Arrange toolbar") },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                order.forEachIndexed { i, tool ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) { ToolIcon(tool, Color.Black) }
                        Text(toolNames.getValue(tool), Modifier.weight(1f).padding(start = 12.dp))
                        IconButton(onClick = { move(i, i - 1) }, enabled = i > 0) {
                            Icon(Ion.Down, "Move earlier", Modifier.size(18.dp).rotate(180f))
                        }
                        IconButton(onClick = { move(i, i + 1) }, enabled = i < order.lastIndex) {
                            Icon(Ion.Down, "Move later", Modifier.size(18.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Done") } },
    )
}

// ---- drawing ----

private data class Line(val color: Color, val points: List<Offset>)

@Composable
private fun DrawDialog(dismiss: () -> Unit, done: (Bitmap) -> Unit) {
    var lines by remember { mutableStateOf(listOf<Line>()) }
    var color by remember { mutableStateOf(Color.Black) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val width = with(androidx.compose.ui.platform.LocalDensity.current) { 4.dp.toPx() }

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false,
        dismissOnClickOutside = false)) {
        Column(Modifier.padding(16.dp).clip(RoundedCornerShape(24.dp)).background(Background).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Canvas(
                Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(16.dp)).background(Color.White)
                    .onSizeChanged { size = it }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { lines = lines + Line(color, listOf(it)) },
                        ) { change, _ ->
                            change.consume()
                            val last = lines.last()
                            lines = lines.dropLast(1) + last.copy(points = last.points + change.position)
                        }
                    },
            ) {
                lines.forEach { line ->
                    val path = Path()
                    path.moveTo(line.points.first().x, line.points.first().y)
                    line.points.drop(1).forEach { path.lineTo(it.x, it.y) }
                    drawPath(path, line.color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                textColors.forEach {
                    Box(Modifier.padding(4.dp).size(28.dp).clip(CircleShape).background(it)
                        .border(3.dp, if (it == color) Color.White else Color.Transparent, CircleShape)
                        .clickable { color = it })
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { lines = lines.dropLast(1) }) { Icon(Ion.Undo, "Undo", Modifier.size(22.dp)) }
            }
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = dismiss) { Text("Cancel") }
                TextButton(enabled = lines.isNotEmpty() && size.width > 0, onClick = {
                    val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(bitmap)
                    canvas.drawColor(android.graphics.Color.WHITE)
                    lines.forEach { line ->
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            this.color = line.color.toArgb()
                            style = Paint.Style.STROKE
                            strokeWidth = width
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                        }
                        val path = android.graphics.Path()
                        path.moveTo(line.points.first().x, line.points.first().y)
                        line.points.drop(1).forEach { path.lineTo(it.x, it.y) }
                        canvas.drawPath(path, paint)
                    }
                    done(bitmap)
                }) { Text("Insert") }
            }
        }
    }
}

// ---- editor ----

@Composable
fun NoteEditor(
    store: Store,
    id: Long,
    close: () -> Unit,
    openNote: (Long) -> Unit,
    openTask: (Long) -> Unit,
) {
    val existing = store.notes.firstOrNull { it.id == id }
    val context = LocalContext.current
    var title by rememberSaveable(id) { mutableStateOf(existing?.title ?: "") }
    var tags by rememberSaveable(id) { mutableStateOf(existing?.tags ?: "") }
    var images by rememberSaveable(id) { mutableStateOf(existing?.images ?: "") }
    var savedMarks by rememberSaveable(id) { mutableStateOf(existing?.marks ?: "") }
    var body by rememberSaveable(id, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(existing?.body ?: ""))
    }
    var active by remember { mutableStateOf(mapOf<String, Int>()) }
    var drawing by remember { mutableStateOf(false) }
    var arranging by remember { mutableStateOf(false) }
    var mentioning by remember { mutableStateOf(false) }
    var links by rememberSaveable(id) { mutableStateOf(existing?.links ?: "") }
    var editingPicture by remember { mutableStateOf(-1) }
    var movingPicture by remember { mutableStateOf(-1) }
    var tagging by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<String?>(null) }

    // Saved on every change so nothing is lost if the app is closed.
    fun save() = store.putNote(Note(id, title, body.text, tags = tags, images = images, marks = savedMarks, links = links))
    val pickImage = rememberImagePicker { images = addPicture(images, it); save() }
    BackHandler(onBack = close)

    val checklist = isChecklist(body.text)
    val marks = decodeMarks(savedMarks)

    fun edit(value: TextFieldValue) {
        if (value.text != body.text) {
            savedMarks = encodeMarks(shift(marks, body.text, value.text, active))
            body = value
            save()
        } else {
            if (value.selection != body.selection && value.selection.collapsed) {
                active = activeAt(marks, value.selection.start)
            }
            body = value
        }
    }

    /** Applies a style to the selection, or to what is typed next. Arg 0 clears a valued style. */
    fun format(type: String, arg: Int, toggle: Boolean) {
        val from = body.selection.min
        val to = body.selection.max
        if (from == to) {
            active = if ((toggle && type in active) || (!toggle && arg == 0)) active - type else active + (type to arg)
            return
        }
        val covered = marks.any { it.type == type && it.start <= from && it.end >= to }
        var result = marks.flatMap { if (it.type == type) remove(it, from, to) else listOf(it) }
        if ((toggle && !covered) || (!toggle && arg != 0)) result = result + Mark(type, from, to, arg)
        savedMarks = encodeMarks(merge(result))
        save()
    }

    /** Adds or removes [prefix] at the start of the cursor's line. */
    fun linePrefix(prefix: String, add: Boolean) {
        val text = body.text
        val cursor = body.selection.min
        val start = if (cursor == 0) 0 else text.lastIndexOf('\n', cursor - 1) + 1
        if (add) {
            edit(TextFieldValue(text.substring(0, start) + prefix + text.substring(start),
                TextRange(cursor + prefix.length)))
        } else if (text.startsWith(prefix, start)) {
            edit(TextFieldValue(text.removeRange(start, start + prefix.length),
                TextRange(maxOf(start, cursor - prefix.length))))
        }
    }

    fun setText(text: String) {
        body = TextFieldValue(text, TextRange(text.length))
        savedMarks = ""
        save()
    }

    fun use(tool: String) {
        when (tool) {
            "b", "i", "u", "s" -> format(tool, 0, true)
            "size", "color", "hl" -> menu = tool
            "bullet" -> {
                val text = body.text
                val cursor = body.selection.min
                val start = if (cursor == 0) 0 else text.lastIndexOf('\n', cursor - 1) + 1
                linePrefix("• ", !text.startsWith("• ", start))
            }
            "indent" -> linePrefix("    ", true)
            "outdent" -> linePrefix("    ", false)
            "check" -> setText(
                if (checklist) body.text.split("\n").joinToString("\n") { it.removePrefix(OPEN).removePrefix(CHECKED) }
                else body.text.split("\n").joinToString("\n") { OPEN + it }
            )
            "draw" -> drawing = true
            "image" -> pickImage()
            "mention" -> if (checklist) {
                mentioning = true
            } else {
                val at = body.selection.min
                val space = if (at > 0 && !body.text[at - 1].isWhitespace()) " " else ""
                val text = body.text.substring(0, at) + space + "@" + body.text.substring(body.selection.max)
                edit(TextFieldValue(text, TextRange(at + space.length + 1)))
            }
        }
    }

    // Things this note mentions, plus tasks that mention this note.
    val mentions = mentionables(store, id).filter { item ->
        item.id in linkIds(links) || (item.kind == "Task" && store.tasks.any { it.id == item.id && id in linkIds(it.links) })
    }
    val openMention: (Long) -> Unit = { target ->
        if (store.tasks.any { it.id == target }) openTask(target) else openNote(target)
    }
    val link: (Mention) -> Unit = { mention ->
        links = (linkIds(links) + mention.id).distinct().joinToString(",")
        save()
    }

    Column(Modifier.fillMaxSize().background(Card).systemBarsPadding().imePadding()) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = close) { Icon(Ion.Back, "Back") }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { tagging = true }) {
                Icon(Ion.Tag, "Tags", Modifier.size(22.dp), tint = tagList(tags).firstOrNull()?.let { tagColor(it) } ?: Gray)
            }
            IconButton(onClick = { sharing = true }) { Icon(Ion.Share, "Share", Modifier.size(22.dp), tint = Gray) }
            IconButton(onClick = { store.deleteNote(id); close() }) {
                Icon(Ion.Trash, "Delete", Modifier.size(22.dp), tint = Gray)
            }
        }

        val placed: (Int, Int, Int) -> Unit = { index, x, y ->
            val list = pictures(images).toMutableList()
            list[index] = list[index].copy(x = x, y = y)
            images = encodePictures(list)
            save()
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            TextField(title, { title = it; save() }, Modifier.fillMaxWidth(), singleLine = true,
                colors = plainField(), textStyle = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                placeholder = { Text("Title", fontSize = 24.sp) })
            if (tagList(tags).isNotEmpty()) {
                Row(Modifier.padding(horizontal = 16.dp).clickable { tagging = true },
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    tagList(tags).forEach {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Ion.Tag, null, Modifier.size(14.dp), tint = tagColor(it))
                            Text(" $it", fontSize = 13.sp, color = Gray)
                        }
                    }
                }
            }
            MentionChips(mentions.map { it.id to it.name }, openMention) { target ->
                links = (linkIds(links) - target).joinToString(",")
                store.tasks.firstOrNull { it.id == target }?.let { task ->
                    store.update(task.copy(links = (linkIds(task.links) - id).joinToString(",")))
                }
                save()
            }
            InlinePictures(images, "above") { editingPicture = it }
            if (checklist) {
                Checklist(body.text) { setText(it) }
            } else {
                val all = pictures(images)
                Box(Modifier.fillMaxWidth().then(if (all.any { it.floating }) Modifier.heightIn(min = 420.dp) else Modifier)) {
                    all.forEachIndexed { i, picture ->
                        if (picture.mode == "behind" && movingPicture != i) {
                            key(picture.file) {
                                FloatingPicture(picture, false, { x, y -> placed(i, x, y) }) { editingPicture = i }
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().padding(16.dp)) {
                        if (body.text.isEmpty()) Text("Start writing…", color = Gray)
                        BasicTextField(
                            value = body,
                            onValueChange = { edit(it) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                            textStyle = TextStyle(fontSize = 16.sp, color = Color.Black),
                            visualTransformation = MarkStyles(marks),
                        )
                    }
                    all.forEachIndexed { i, picture ->
                        if (picture.mode == "front" || (picture.mode == "behind" && movingPicture == i)) {
                            key(picture.file) {
                                FloatingPicture(picture, movingPicture == i, { x, y -> placed(i, x, y) }) { editingPicture = i }
                            }
                        }
                    }
                }
            }
            InlinePictures(images, "below") { editingPicture = it }
            // Pictures behind the text cannot be tapped, so they are listed here.
            pictures(images).forEachIndexed { i, picture ->
                if (picture.mode == "behind") {
                    TextButton(onClick = { editingPicture = i }) { Text("Edit background picture ${i + 1}") }
                }
            }
        }

        val query = if (checklist) null else mentionQuery(body)
        if (query != null) {
            MentionSuggestions(mentionables(store, id), query.second) { mention ->
                edit(insertMention(body, query.first, mention))
                link(mention)
            }
        }
        if (movingPicture >= 0) {
            TextButton(onClick = { movingPicture = -1 }, Modifier.align(Alignment.CenterHorizontally)) {
                Text("Done moving picture")
            }
        }
        if (menu != null) {
            Row(Modifier.fillMaxWidth().background(Background).horizontalScroll(rememberScrollState()).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                when (menu) {
                    "size" -> sizes.forEach { size ->
                        TextButton(onClick = { format("size", size, false); menu = null }) { Text("$size") }
                    }
                    "color" -> textColors.forEachIndexed { i, color ->
                        Box(Modifier.padding(8.dp).size(30.dp).clip(CircleShape).background(color)
                            .clickable { format("color", i, false); menu = null })
                    }
                    else -> highlights.forEachIndexed { i, color ->
                        Box(Modifier.padding(8.dp).size(30.dp).clip(CircleShape).background(color)
                            .border(1.dp, Gray, CircleShape).clickable { format("hl", i, false); menu = null })
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().background(Background).horizontalScroll(rememberScrollState())) {
            tools(store.toolOrder).forEach { tool ->
                val enabled = !checklist || tool in listOf("check", "draw", "image", "mention")
                val tint = if (!enabled) Color(0xFFC7C7CC) else if (tool in active) Blue else Color(0xFF3A3A3C)
                IconButton(onClick = { use(tool) }, enabled = enabled) { ToolIcon(tool, tint) }
            }
            IconButton(onClick = { arranging = true }) {
                Icon(Ion.Order, "Arrange toolbar", Modifier.size(22.dp), tint = Gray)
            }
        }
    }

    if (sharing) ShareDialog(Document(title.ifBlank { "Note" }, body.text, images)) { sharing = false }
    if (arranging) ArrangeDialog(store) { arranging = false }
    if (tagging) TagDialog(store, tags, { tags = it; save() }) { tagging = false }
    if (drawing) {
        DrawDialog({ drawing = false }) {
            images = addPicture(images, Images.save(context, it))
            drawing = false
            save()
        }
    }
    if (mentioning) {
        MentionSheet(mentionables(store, id), { mentioning = false }) {
            link(it)
            mentioning = false
        }
    }
    if (editingPicture >= 0) {
        PictureEditor(images, editingPicture, true, { images = it; save() }, { movingPicture = editingPicture }) {
            editingPicture = -1
        }
    }
}
