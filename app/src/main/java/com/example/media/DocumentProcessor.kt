package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.example.ai.AttachmentPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

object DocumentProcessor {
    private const val MAX_INLINE_PDF_BYTES = 15 * 1024 * 1024 // 15 MB safety limit
    private const val MAX_IMAGE_DIM = 1280

    suspend fun loadAttachment(context: Context, uri: Uri): Result<AttachmentPayload> =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val mimeType = resolver.getType(uri) ?: "application/octet-stream"
                val fileName = resolveFileName(context, uri)
                val lowerName = fileName.lowercase()

                when {
                    mimeType.startsWith("image/") || lowerName.endsWith(".png") ||
                        lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") || lowerName.endsWith(".webp") -> {
                        val bitmap = decodeScaledBitmap(context, uri, MAX_IMAGE_DIM)
                            ?: return@withContext Result.failure(IllegalArgumentException("Could not decode selected image."))
                        Result.success(
                            AttachmentPayload(
                                fileName = fileName,
                                mimeType = mimeType,
                                attachmentType = "IMAGE",
                                bitmap = bitmap
                            )
                        )
                    }

                    mimeType == "application/pdf" || lowerName.endsWith(".pdf") -> {
                        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: return@withContext Result.failure(IllegalArgumentException("Unable to read PDF file."))
                        if (bytes.size > MAX_INLINE_PDF_BYTES) {
                            return@withContext Result.failure(
                                IllegalArgumentException("PDF exceeds 15 MB inline limit (${bytes.size / (1024 * 1024)} MB).")
                            )
                        }
                        Result.success(
                            AttachmentPayload(
                                fileName = fileName,
                                mimeType = "application/pdf",
                                attachmentType = "PDF",
                                rawBytes = bytes
                            )
                        )
                    }

                    mimeType.contains("wordprocessingml") || lowerName.endsWith(".docx") -> {
                        val extracted = extractDocxText(context, uri)
                        if (extracted.isBlank()) {
                            return@withContext Result.failure(IllegalArgumentException("No readable text found inside DOCX."))
                        }
                        Result.success(
                            AttachmentPayload(
                                fileName = fileName,
                                mimeType = mimeType,
                                attachmentType = "DOCX",
                                extractedText = extracted
                            )
                        )
                    }

                    else -> {
                        val text = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: return@withContext Result.failure(IllegalArgumentException("Unable to read text document."))
                        if (text.isBlank()) {
                            return@withContext Result.failure(IllegalArgumentException("Selected text file is empty."))
                        }
                        Result.success(
                            AttachmentPayload(
                                fileName = fileName,
                                mimeType = "text/plain",
                                attachmentType = "TXT",
                                extractedText = text
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int = MAX_IMAGE_DIM): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun extractDocxText(context: Context, uri: Uri): String {
        val sb = StringBuilder()
        context.contentResolver.openInputStream(uri)?.use { stream ->
            ZipInputStream(stream).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == "word/document.xml") {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(4096)
                        var len = zip.read(buf)
                        while (len > 0) {
                            out.write(buf, 0, len)
                            len = zip.read(buf)
                        }
                        val xml = out.toString(Charsets.UTF_8.name())
                        val cleaned = xml
                            .replace(Regex("</w:p>"), "\n")
                            .replace(Regex("</w:tr>"), "\n")
                            .replace(Regex("<[^>]+>"), "")
                            .replace("&amp;", "&")
                            .replace("&lt;", "<")
                            .replace("&gt;", ">")
                            .replace("&quot;", "\"")
                            .replace("&apos;", "'")
                            .replace(Regex("\\n{3,}"), "\n\n")
                            .trim()
                        sb.append(cleaned)
                        break
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        return sb.toString()
    }

    private fun resolveFileName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "attachment"
    }
}
