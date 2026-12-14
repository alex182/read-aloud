package dev.readaloud.document

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import dev.readaloud.ocr.OcrEngine
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Turns an image or PDF (from the picker, a share, or "Open with") into text to read. */
class DocumentLoader(private val context: Context, private val ocr: OcrEngine) {
    suspend fun load(uri: Uri, progress: (String) -> Unit): String {
        val type = context.contentResolver.getType(uri) ?: guessType(uri)
        return if (type == "application/pdf") loadPdf(uri, progress) else ocr.recognize(decodeImage(uri)).text
    }

    private fun guessType(uri: Uri) = if (uri.toString().lowercase().endsWith(".pdf")) "application/pdf" else "image/*"

    /** Decodes upright (EXIF is applied), scaled so the long side is at most [MAX_SIDE]. */
    suspend fun decodeImage(uri: Uri): Bitmap = withContext(Dispatchers.IO) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val long = maxOf(info.size.width, info.size.height)
            if (long > MAX_SIDE) {
                val f = MAX_SIDE.toFloat() / long
                decoder.setTargetSize((info.size.width * f).toInt(), (info.size.height * f).toInt())
            }
        }
    }

    /**
     * Each page's own text when the PDF has a text layer (Android 15+ can extract it); otherwise
     * the page is rendered and read with OCR. Pages are announced as "Page 2." in the text.
     */
    private suspend fun loadPdf(uri: Uri, progress: (String) -> Unit): String = withContext(Dispatchers.IO) {
        val fd: ParcelFileDescriptor =
            context.contentResolver.openFileDescriptor(uri, "r") ?: error("cannot open $uri")
        fd.use {
            PdfRenderer(fd).use { pdf ->
                val count = minOf(pdf.pageCount, MAX_PAGES)
                val pages = mutableListOf<String>()
                for (i in 0 until count) {
                    coroutineContext.ensureActive()
                    if (count > 1) withContext(Dispatchers.Main) { progress("Page ${i + 1} of $count") }
                    val text = pdf.openPage(i).use { page -> pageText(page) ?: ocrPage(page) }
                    if (text.isNotBlank()) pages += if (count > 1) "Page ${i + 1}.\n\n$text" else text
                }
                if (pdf.pageCount >
                    MAX_PAGES
                ) {
                    pages += "This file has ${pdf.pageCount} pages. Only the first $MAX_PAGES were read."
                }
                pages.joinToString("\n\n")
            }
        }
    }

    private fun pageText(page: PdfRenderer.Page): String? {
        if (Build.VERSION.SDK_INT < 35) return null
        return try {
            page.textContents
                .joinToString("\n") { it.text }
                .trim()
                .takeIf { it.count(Char::isLetterOrDigit) >= 20 }
        } catch (t: Throwable) {
            Log.w(TAG, "no text layer", t)
            null
        }
    }

    private suspend fun ocrPage(page: PdfRenderer.Page): String {
        // About 200 dpi: points are 1/72 inch.
        val scale = 200f / 72f
        val bmp = Bitmap.createBitmap(
            (page.width * scale).toInt(),
            (page.height * scale).toInt(),
            Bitmap.Config.ARGB_8888
        )
        bmp.eraseColor(Color.WHITE)
        page.render(
            bmp,
            null,
            android.graphics.Matrix().apply {
                setScale(scale, scale)
            },
            PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
        )
        return try {
            ocr.recognize(bmp).text
        } finally {
            bmp.recycle()
        }
    }

    companion object {
        const val TAG = "ReadAloud.Doc"
        const val MAX_SIDE = 3000
        const val MAX_PAGES = 30
    }
}
