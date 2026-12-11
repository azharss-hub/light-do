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
import java.io.File
import kotlin.math.roundToInt

/** Stored as "file|width percent|corner radius", one per line. */
data class Picture(val file: String, val width: Int = 100, val corner: Int = 16) {
    fun encode() = "$file|$width|$corner"
}

fun pictures(value: String): List<Picture> = value.split("\n").filter { it.isNotBlank() }.map {
    val parts = it.split("|")
    Picture(parts[0], parts.getOrNull(1)?.toIntOrNull() ?: 100, parts.getOrNull(2)?.toIntOrNull() ?: 16)
}

fun addPicture(value: String, file: String) = (pictures(value) + Picture(file)).joinToString("\n") { it.encode() }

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

/** Shows the pictures of a note or task; tap one to change its size, corners or remove it. */
@Composable
fun Pictures(value: String, change: (String) -> Unit) {
    val context = LocalContext.current
    val list = pictures(value)
    var editing by remember { mutableStateOf(-1) }
    fun replace(items: List<Picture>) = change(items.joinToString("\n") { it.encode() })

    list.forEachIndexed { i, picture ->
        val bitmap = remember(picture.file) {
            BitmapFactory.decodeFile(Images.file(context, picture.file).path)?.asImageBitmap()
        }
        if (bitmap != null) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                Image(
                    bitmap, "Picture",
                    Modifier.fillMaxWidth(picture.width / 100f).clip(RoundedCornerShape(picture.corner.dp))
                        .clickable { editing = i },
                    contentScale = ContentScale.FillWidth,
                )
            }
        }
    }

    val current = list.getOrNull(editing)
    if (current != null) {
        fun update(picture: Picture) = replace(list.toMutableList().also { it[editing] = picture })
        AlertDialog(
            onDismissRequest = { editing = -1 },
            title = { Text("Picture") },
            text = {
                Column {
                    Text("Size ${current.width}%")
                    Slider(current.width.toFloat(), { update(current.copy(width = it.roundToInt())) }, valueRange = 30f..100f)
                    Text("Edges")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Square" to 0, "Rounded" to 16, "Soft" to 48).forEach { (label, corner) ->
                            FilterChip(current.corner == corner, { update(current.copy(corner = corner)) }, { Text(label) })
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { editing = -1 }) { Text("Done") } },
            dismissButton = {
                TextButton(onClick = {
                    val rest = list.toMutableList().also { it.removeAt(editing) }
                    editing = -1
                    replace(rest)
                }) { Text("Remove", color = Color(0xFFE5484D)) }
            },
        )
    }
}

// ---- mentions ----

fun linkIds(links: String) = links.split(",").mapNotNull { it.toLongOrNull() }

@Composable
fun MentionDialog(title: String, items: List<Pair<Long, String>>, dismiss: () -> Unit, pick: (Long) -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                if (items.isEmpty()) Text("Nothing to mention yet", color = Gray)
                items.forEach { (id, name) ->
                    Text(name, Modifier.fillMaxWidth().clickable { pick(id) }.padding(vertical = 14.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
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
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Tags", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                (store.tasks.flatMap { tagList(it.tags) } + chosen).distinct().forEach { tag ->
                    val on = tag in chosen
                    Row(Modifier.fillMaxWidth().clickable { set(if (on) chosen - tag else chosen + tag) }
                        .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ion.Tag, null, Modifier.size(20.dp), tint = tagColor(tag))
                        Text(tag, Modifier.weight(1f).padding(start = 12.dp))
                        if (on) Icon(Ion.Check, "Selected", Modifier.size(18.dp), tint = Blue)
                    }
                }
                OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("New tag") },
                    trailingIcon = { IconButton(onClick = { add() }) { Icon(Ion.Add, "Add tag", Modifier.size(20.dp)) } })
            }
        },
        confirmButton = { TextButton(onClick = { add(); dismiss() }) { Text("Done") } },
    )
}
