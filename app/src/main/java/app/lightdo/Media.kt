@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.lightdo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import kotlin.math.roundToInt

/** Stored as "file|width percent|corner radius|mode|x|y|align", one per line. */
data class Picture(
    val file: String,
    val width: Int = 100,
    val corner: Int = 16,
    /** "below", "above", "behind" or "front" of the text. Only notes use anything but "below". */
    val mode: String = "below",
    val x: Int = 0,
    val y: Int = 0,
    /** -1 left, 0 centre, 1 right. */
    val align: Int = 0,
) {
    fun encode() = "$file|$width|$corner|$mode|$x|$y|$align"
    val floating get() = mode == "behind" || mode == "front"
}

fun pictures(value: String): List<Picture> = value.split("\n").filter { it.isNotBlank() }.map {
    val p = it.split("|")
    fun number(i: Int, other: Int) = p.getOrNull(i)?.toIntOrNull() ?: other
    Picture(p[0], number(1, 100), number(2, 16), p.getOrNull(3) ?: "below", number(4, 0), number(5, 0), number(6, 0))
}

fun encodePictures(list: List<Picture>) = list.joinToString("\n") { it.encode() }

fun addPicture(value: String, file: String) = encodePictures(pictures(value) + Picture(file))

object Images {
    fun file(context: Context, name: String) = File(File(context.filesDir, "images").apply { mkdirs() }, name)

    fun save(context: Context, bitmap: Bitmap): String {
        val name = "img-${System.currentTimeMillis()}.jpg"
        file(context, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        return name
    }

    /** Copies a picked photo into the app, scaled down to at most 1600 px. */
    fun import(context: Context, uri: Uri): String? = runCatching {
        val bitmap = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > 1600) {
                    decoder.setTargetSize(info.size.width * 1600 / longest, info.size.height * 1600 / longest)
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val options = BitmapFactory.Options().apply {
                inSampleSize = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 1600)
            }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }!!
        }
        save(context, bitmap)
    }.getOrNull()
}

@Composable
fun rememberImagePicker(picked: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val latest by rememberUpdatedState(picked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { Images.import(context, it) }?.let { latest(it) }
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

@Composable
private fun rememberPicture(file: String): ImageBitmap? {
    val context = LocalContext.current
    return remember(file) { BitmapFactory.decodeFile(Images.file(context, file).path)?.asImageBitmap() }
}

/** The pictures of one [mode] stacked in the page flow; tap one to edit it. */
@Composable
fun InlinePictures(value: String, mode: String, edit: (Int) -> Unit) {
    pictures(value).forEachIndexed { i, picture ->
        val bitmap = rememberPicture(picture.file)
        if (picture.mode == mode && bitmap != null) {
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = when (picture.align) {
                    -1 -> Alignment.CenterStart
                    1 -> Alignment.CenterEnd
                    else -> Alignment.Center
                },
            ) {
                Image(
                    bitmap, "Picture",
                    Modifier.fillMaxWidth(picture.width / 100f).clip(RoundedCornerShape(picture.corner.dp))
                        .clickable { edit(i) },
                    contentScale = ContentScale.FillWidth,
                )
            }
        }
    }
}

/** A picture placed freely behind or in front of the text. It can be dragged while [moving]. */
@Composable
fun FloatingPicture(picture: Picture, moving: Boolean, moved: (Int, Int) -> Unit, tap: () -> Unit) {
    val bitmap = rememberPicture(picture.file) ?: return
    val density = LocalDensity.current
    val latest by rememberUpdatedState(moved)
    var x by remember(picture.x) { mutableStateOf(picture.x.toFloat()) }
    var y by remember(picture.y) { mutableStateOf(picture.y.toFloat()) }
    var gesture = Modifier.offset(x.dp, y.dp).fillMaxWidth(picture.width / 100f)
        .clip(RoundedCornerShape(picture.corner.dp))
    gesture = if (moving) {
        gesture.border(2.dp, Blue, RoundedCornerShape(picture.corner.dp)).pointerInput(picture.file) {
            detectDragGestures(onDragEnd = { latest(x.roundToInt(), y.roundToInt()) }) { change, amount ->
                change.consume()
                x += with(density) { amount.x.toDp().value }
                y += with(density) { amount.y.toDp().value }
            }
        }
    } else if (picture.mode == "front") {
        gesture.clickable(onClick = tap)
    } else gesture
    Image(bitmap, "Picture", gesture, contentScale = ContentScale.FillWidth)
}

/** Size, corners, crop and removal; notes ([layout] = true) can also change the wrapping. */
@Composable
fun PictureEditor(
    value: String,
    index: Int,
    layout: Boolean,
    change: (String) -> Unit,
    move: () -> Unit,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val list = pictures(value)
    val current = list.getOrNull(index) ?: return
    var cropping by remember { mutableStateOf(false) }
    fun update(picture: Picture) = change(encodePictures(list.toMutableList().also { it[index] = picture }))

    if (cropping) {
        CropDialog(current.file, { cropping = false }) {
            update(current.copy(file = Images.save(context, it)))
            cropping = false
        }
        return
    }
    GlassSheet(dismiss) {
        Text("Picture", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("Size ${current.width}%", color = Gray, fontSize = 13.sp)
        Slider(current.width.toFloat(), { update(current.copy(width = it.roundToInt())) }, valueRange = 20f..100f)
        Text("Edges", color = Gray, fontSize = 13.sp)
        Choices(listOf("Square" to "0", "Rounded" to "16", "Soft" to "48"), "${current.corner}") {
            update(current.copy(corner = it.toInt()))
        }
        if (layout) {
            Text("Text wrapping", color = Gray, fontSize = 13.sp)
            Choices(listOf("Above text" to "above", "Below text" to "below", "Behind" to "behind", "In front" to "front"),
                current.mode) { update(current.copy(mode = it)) }
        }
        if (!current.floating) {
            Text("Position", color = Gray, fontSize = 13.sp)
            Choices(listOf("Left" to "-1", "Center" to "0", "Right" to "1"), "${current.align}") {
                update(current.copy(align = it.toInt()))
            }
        }
        Group {
            if (current.floating) SheetRow("Move by dragging") { move(); dismiss() }
            SheetRow("Crop") { cropping = true }
            if (index > 0) {
                SheetRow("Move earlier") {
                    change(encodePictures(list.toMutableList().apply { add(index - 1, removeAt(index)) }))
                    dismiss()
                }
            }
            SheetRow("Remove", Color(0xFFE5484D)) {
                dismiss()
                change(encodePictures(list.toMutableList().also { it.removeAt(index) }))
            }
        }
    }
}

/** Drag a corner to resize the frame, or drag inside to move it. */
@Composable
private fun CropDialog(file: String, dismiss: () -> Unit, done: (Bitmap) -> Unit) {
    val context = LocalContext.current
    val source = remember(file) { BitmapFactory.decodeFile(Images.file(context, file).path) } ?: return
    var frame by remember { mutableStateOf(Rect(0f, 0f, 1f, 1f)) }
    var handle by remember { mutableStateOf(-1) }
    var area by remember { mutableStateOf(IntSize.Zero) }

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false,
        dismissOnClickOutside = false)) {
        Column(Modifier.padding(16.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFF1C1C1E)).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.heightIn(max = 460.dp).aspectRatio(source.width.toFloat() / source.height)
                    .onSizeChanged { area = it }
                    .pointerInput(file) {
                        detectDragGestures(onDragStart = { start ->
                            val point = Offset(start.x / area.width, start.y / area.height)
                            val corners = listOf(frame.topLeft, frame.topRight, frame.bottomLeft, frame.bottomRight)
                            val nearest = corners.indices.minByOrNull { (corners[it] - point).getDistance() }!!
                            handle = if ((corners[nearest] - point).getDistance() < 0.18f) nearest else 4
                        }) { change, amount ->
                            change.consume()
                            val dx = amount.x / area.width
                            val dy = amount.y / area.height
                            frame = if (handle == 4) {
                                frame.translate(dx.coerceIn(minOf(0f, -frame.left), maxOf(0f, 1f - frame.right)),
                                    dy.coerceIn(minOf(0f, -frame.top), maxOf(0f, 1f - frame.bottom)))
                            } else {
                                val left = if (handle == 0 || handle == 2) (frame.left + dx).coerceIn(0f, maxOf(0f, frame.right - 0.1f)) else frame.left
                                val right = if (handle == 1 || handle == 3) (frame.right + dx).coerceIn(minOf(1f, frame.left + 0.1f), 1f) else frame.right
                                val top = if (handle == 0 || handle == 1) (frame.top + dy).coerceIn(0f, maxOf(0f, frame.bottom - 0.1f)) else frame.top
                                val bottom = if (handle == 2 || handle == 3) (frame.bottom + dy).coerceIn(minOf(1f, frame.top + 0.1f), 1f) else frame.bottom
                                Rect(left, top, right, bottom)
                            }
                        }
                    },
            ) {
                Image(source.asImageBitmap(), "Crop", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                Canvas(Modifier.fillMaxSize()) {
                    val topLeft = Offset(frame.left * size.width, frame.top * size.height)
                    val box = Size(frame.width * size.width, frame.height * size.height)
                    drawRect(Color.White, topLeft, box, style = Stroke(2.dp.toPx()))
                    listOf(topLeft, topLeft + Offset(box.width, 0f), topLeft + Offset(0f, box.height),
                        topLeft + Offset(box.width, box.height)).forEach { drawCircle(Color.White, 8.dp.toPx(), it) }
                }
            }
            Row {
                TextButton(onClick = dismiss) { Text("Cancel", color = Color.White) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    val left = (frame.left * source.width).toInt().coerceIn(0, source.width - 1)
                    val top = (frame.top * source.height).toInt().coerceIn(0, source.height - 1)
                    val width = (frame.width * source.width).toInt().coerceIn(1, source.width - left)
                    val height = (frame.height * source.height).toInt().coerceIn(1, source.height - top)
                    done(Bitmap.createBitmap(source, left, top, width, height))
                }) { Text("Done", color = Color(0xFFFFD60A), fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** Pictures of a task. */
@Composable
fun Pictures(value: String, change: (String) -> Unit) {
    var editing by remember { mutableStateOf(-1) }
    InlinePictures(value, "below") { editing = it }
    if (editing >= 0) PictureEditor(value, editing, false, change, {}) { editing = -1 }
}

// ---- sheets ----

/** Rounded, slightly see-through bottom sheet. */
@Composable
fun GlassSheet(dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xF5F2F2F7),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun SheetRow(text: String, color: Color = Color.Black, onClick: () -> Unit) =
    Text(text, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp), color = color)

@Composable
private fun Choices(options: List<Pair<String, String>>, selected: String, pick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, key) ->
            Text(label, Modifier.clip(CircleShape).background(if (key == selected) Blue else Card)
                .clickable { pick(key) }.padding(horizontal = 16.dp, vertical = 9.dp),
                color = if (key == selected) Color.White else Color.Black, fontSize = 14.sp)
        }
    }
}

/** The rounded gray input used inside sheets. */
@Composable
fun SheetField(value: String, change: (String) -> Unit, hint: String, icon: ImageVector, done: () -> Unit = {}) {
    TextField(
        value, change, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)), singleLine = true,
        placeholder = { Text(hint, color = Gray) },
        leadingIcon = { Icon(icon, null, Modifier.size(18.dp), tint = Gray) },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color(0xFFE6E6EB), unfocusedContainerColor = Color(0xFFE6E6EB),
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { done() }),
    )
}

// ---- mentions ----

fun linkIds(links: String) = links.split(",").mapNotNull { it.toLongOrNull() }

/** Something that can be mentioned; [kind] is "Note" or "Task". */
data class Mention(val id: Long, val name: String, val kind: String)

fun mentionables(store: Store, self: Long): List<Mention> =
    store.notes.filter { it.id != self }.map { Mention(it.id, it.title.ifBlank { "Text note" }, "Note") } +
        store.tasks.filter { it.id != self }.map { Mention(it.id, it.title, "Task") }

/** The "@query" being typed just before the cursor: its start index and the query. */
fun mentionQuery(value: TextFieldValue): Pair<Int, String>? {
    if (!value.selection.collapsed) return null
    val cursor = value.selection.start
    if (cursor == 0) return null
    val at = value.text.lastIndexOf('@', cursor - 1)
    if (at < 0 || (at > 0 && !value.text[at - 1].isWhitespace())) return null
    val query = value.text.substring(at + 1, cursor)
    return if (query.length > 30 || query.contains('\n') || query.startsWith(" ")) null else at to query
}

fun insertMention(value: TextFieldValue, start: Int, mention: Mention): TextFieldValue {
    val inserted = "@" + mention.name + "\u00A0"
    val text = value.text.substring(0, start) + inserted + value.text.substring(value.selection.start)
    return TextFieldValue(text, TextRange(start + inserted.length))
}

@Composable
private fun MentionRow(mention: Mention, pick: (Mention) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { pick(mention) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(if (mention.kind == "Note") Ion.Notes else Ion.Checklist, null, Modifier.size(18.dp), tint = Blue)
        Text(mention.name, Modifier.weight(1f).padding(start = 12.dp), maxLines = 1)
        Text(mention.kind, Modifier.clip(CircleShape).background(Color(0x14000000)).padding(horizontal = 10.dp, vertical = 3.dp),
            color = Gray, fontSize = 12.sp)
    }
}

/** The see-through suggestion panel shown while typing "@". */
@Composable
fun MentionSuggestions(items: List<Mention>, query: String, pick: (Mention) -> Unit) {
    val matches = items.filter { it.name.contains(query.trim().trimEnd('\u00A0'), ignoreCase = true) }.take(6)
    if (matches.isEmpty() || query.contains('\u00A0')) return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .shadow(12.dp, RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp)).background(Color(0xE6F7F7FA))
            .heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
    ) { matches.forEach { MentionRow(it, pick) } }
}

@Composable
fun MentionSheet(items: List<Mention>, dismiss: () -> Unit, pick: (Mention) -> Unit) {
    var query by remember { mutableStateOf("") }
    GlassSheet(dismiss) {
        Text("Mention", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        SheetField(query, { query = it }, "Search", Ion.Search)
        val matches = items.filter { it.name.contains(query, ignoreCase = true) }.take(30)
        if (matches.isEmpty()) Text("Nothing to mention yet", color = Gray)
        else Group { matches.forEach { MentionRow(it, pick) } }
    }
}

@Composable
fun MentionChips(items: List<Pair<Long, String>>, open: (Long) -> Unit, remove: (Long) -> Unit) {
    if (items.isEmpty()) return
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (id, name) ->
            Row(Modifier.clip(CircleShape).background(Color(0x1A0A7AFF)).padding(start = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Ion.At, null, Modifier.size(14.dp), tint = Blue)
                Text(name, Modifier.clickable { open(id) }.padding(horizontal = 6.dp, vertical = 8.dp),
                    color = Blue, fontSize = 13.sp, maxLines = 1)
                Icon(Ion.Close, "Unmention", Modifier.clickable { remove(id) }.padding(8.dp).size(12.dp), tint = Blue)
            }
        }
    }
}

// ---- tags ----

private val tagColors = listOf(
    Color(0xFFE5484D), Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF0A7AFF), Color(0xFF8B5CF6), Color(0xFFEC4899),
)

fun tagList(tags: String) = tags.split(" ", ",").map { it.trim().trimStart('#') }.filter { it.isNotEmpty() }.distinct()

fun tagColor(tag: String) = tagColors[Math.floorMod(tag.lowercase().hashCode(), tagColors.size)]

/** Header button that filters the page by one tag. */
@Composable
fun TagFilter(store: Store, selected: String?, pick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Ion.Tag, "Filter by tag", tint = selected?.let { tagColor(it) } ?: Gray)
        }
        DropdownMenu(open, { open = false }) {
            val all = store.tasks.flatMap { tagList(it.tags) }.distinct()
            if (all.isEmpty()) DropdownMenuItem(text = { Text("No tags yet") }, onClick = { open = false })
            if (selected != null) DropdownMenuItem(text = { Text("Show all") }, onClick = { pick(null); open = false })
            all.forEach { tag ->
                DropdownMenuItem(text = { Text(tag) }, leadingIcon = { Icon(Ion.Tag, null, tint = tagColor(tag)) },
                    onClick = { pick(tag); open = false })
            }
        }
    }
}

@Composable
fun TagDialog(store: Store, tags: String, change: (String) -> Unit, dismiss: () -> Unit) {
    val chosen = tagList(tags)
    var draft by remember { mutableStateOf("") }
    fun set(list: List<String>) = change(list.joinToString(" "))
    fun add() {
        set((chosen + tagList(draft)).distinct())
        draft = ""
    }
    GlassSheet(dismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tags", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = { add(); dismiss() }) { Text("Done", fontWeight = FontWeight.Bold) }
        }
        SheetField(draft, { draft = it }, "New tag", Ion.Tag) { add() }
        val all = (store.tasks.flatMap { tagList(it.tags) } + chosen).distinct()
        if (all.isNotEmpty()) {
            Group {
                all.forEach { tag ->
                    val on = tag in chosen
                    Row(Modifier.fillMaxWidth().clickable { set(if (on) chosen - tag else chosen + tag) }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ion.Tag, null, Modifier.size(20.dp), tint = tagColor(tag))
                        Text(tag, Modifier.weight(1f).padding(start = 12.dp))
                        if (on) Icon(Ion.Check, "Selected", Modifier.size(18.dp), tint = Blue)
                    }
                }
            }
        }
    }
}
