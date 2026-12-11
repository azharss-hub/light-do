package app.lightdo

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File

/** Read-only access to the files in cache/share, so other apps can receive exports. */
class ShareProvider : ContentProvider() {
    private fun file(uri: Uri) = File(File(context!!.cacheDir, "share"), uri.lastPathSegment!!)

    override fun onCreate() = true

    override fun getType(uri: Uri) = when (uri.lastPathSegment?.substringAfterLast('.')) {
        "pdf" -> "application/pdf"
        "png" -> "image/png"
        else -> "text/plain"
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val target = file(uri)
        return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
            addRow(arrayOf<Any>(target.name, target.length()))
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}

/** [images] uses the same format as notes and tasks. */
data class Document(val title: String, val body: String, val images: String = "")

object Share {
    val formats = listOf("Plain text (.txt)" to "txt", "PDF (.pdf)" to "pdf", "Image (.png)" to "png")

    fun send(context: Context, document: Document, format: String) {
        val folder = File(context.cacheDir, "share").apply { mkdirs() }
        val name = document.title.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().take(40).ifEmpty { "LightDo" }
        val file = File(folder, "$name.$format")
        when (format) {
            "pdf" -> pdf(context, document, file)
            "png" -> png(context, document, file)
            else -> file.writeText(document.title + "\n\n" + document.body)
        }
        val uri = Uri.Builder().scheme("content").authority("app.lightdo.share").appendPath(file.name).build()
        val intent = Intent(Intent.ACTION_SEND)
            .setType(if (format == "pdf") "application/pdf" else if (format == "png") "image/png" else "text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newRawUri(name, uri)
        context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    private fun layout(text: String, size: Float, width: Int, bold: Boolean): StaticLayout {
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            color = Color.BLACK
            isFakeBoldText = bold
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width).setLineSpacing(0f, 1.2f).build()
    }

    private fun bitmaps(context: Context, images: String) = pictures(images).mapNotNull {
        BitmapFactory.decodeFile(Images.file(context, it.file).path)
    }

    private fun png(context: Context, document: Document, file: File) {
        val width = 1080
        val margin = 64
        val inner = width - margin * 2
        val title = layout(document.title, 56f, inner, true)
        val body = layout(document.body, 36f, inner, false)
        val photos = bitmaps(context, document.images)
        val height = margin * 2 + title.height + 32 + body.height + photos.sumOf { it.height * inner / it.width + 32 }
        val bitmap = Bitmap.createBitmap(width, height.coerceAtMost(8000), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.translate(margin.toFloat(), margin.toFloat())
        title.draw(canvas)
        canvas.translate(0f, title.height + 32f)
        body.draw(canvas)
        canvas.translate(0f, body.height + 32f)
        photos.forEach {
            val scaled = it.height * inner / it.width
            canvas.drawBitmap(it, null, Rect(0, 0, inner, scaled), null)
            canvas.translate(0f, scaled + 32f)
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun pdf(context: Context, document: Document, file: File) {
        val inner = 515
        val bottom = 802
        val pdf = PdfDocument()
        var number = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, number).create())
        var y = 40
        fun nextPage() {
            pdf.finishPage(page)
            number++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, number).create())
            y = 40
        }
        listOf(layout(document.title, 22f, inner, true), layout(document.body, 12f, inner, false)).forEach { text ->
            for (line in 0 until text.lineCount) {
                val top = text.getLineTop(line)
                val height = text.getLineBottom(line) - top
                if (y + height > bottom) nextPage()
                page.canvas.save()
                page.canvas.translate(40f, (y - top).toFloat())
                page.canvas.clipRect(0, top, inner, top + height)
                text.draw(page.canvas)
                page.canvas.restore()
                y += height
            }
            y += 12
        }
        bitmaps(context, document.images).forEach {
            val height = minOf(it.height * inner / it.width, bottom - 40)
            val width = it.width * height / it.height
            if (y + height > bottom) nextPage()
            page.canvas.drawBitmap(it, null, Rect(40, y, 40 + width, y + height), null)
            y += height + 12
        }
        pdf.finishPage(page)
        file.outputStream().use { pdf.writeTo(it) }
        pdf.close()
    }
}
