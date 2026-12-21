package app.cursorphone.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AttachmentCodec {
    private val allowed = setOf(
        "image/png",
        "image/jpeg",
        "image/jpg",
        "image/gif",
        "image/webp",
    )

    fun normalizeMime(raw: String?): String? {
        val mime = raw?.lowercase()?.trim().orEmpty()
        return when {
            mime in allowed -> if (mime == "image/jpg") "image/jpeg" else mime
            mime.startsWith("image/") -> null
            else -> null
        }
    }

    /**
     * Провайдеры часто отдают null или application/octet-stream.
     * Тогда смотрим расширение имени, затем первые байты файла. Вызывать не на главном потоке.
     */
    fun detectImageMime(context: Context, uri: Uri, rawMime: String?, name: String?): String? {
        normalizeMime(rawMime)?.let { return it }
        val raw = rawMime?.lowercase()?.trim().orEmpty()
        if (raw.isNotEmpty() && raw != "application/octet-stream") return null
        val ext = name?.substringAfterLast('.', "")?.lowercase().orEmpty()
        if (ext.isNotEmpty()) {
            normalizeMime(MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext))?.let { return it }
        }
        val head = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(12)
                var read = 0
                while (read < buf.size) {
                    val n = stream.read(buf, read, buf.size - read)
                    if (n < 0) break
                    read += n
                }
                buf.copyOf(read)
            }
        }.getOrNull() ?: return null
        return sniffImageMime(head)
    }

    private fun sniffImageMime(b: ByteArray): String? {
        fun at(i: Int) = if (i < b.size) b[i].toInt() and 0xFF else -1
        return when {
            at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47 -> "image/png"
            at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF -> "image/jpeg"
            at(0) == 'G'.code && at(1) == 'I'.code && at(2) == 'F'.code && at(3) == '8'.code -> "image/gif"
            b.size >= 12 && String(b, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(b, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
            else -> null
        }
    }

    suspend fun toPromptImages(
        context: Context,
        attachments: List<PendingAttachment>,
    ): List<PromptImage> = withContext(Dispatchers.IO) {
        attachments.take(5).mapNotNull { item ->
            val declared = item.mimeType.lowercase().trim()
            if (normalizeMime(declared) == null && declared.isNotEmpty() &&
                declared != "application/octet-stream"
            ) {
                return@mapNotNull null
            }
            val bytes = context.contentResolver.openInputStream(Uri.parse(item.uri))
                ?.use { it.readBytes() }
                ?: return@mapNotNull null
            if (bytes.isEmpty() || bytes.size > 15 * 1024 * 1024) return@mapNotNull null
            val mime = normalizeMime(item.mimeType) ?: sniffImageMime(bytes) ?: return@mapNotNull null
            PromptImage(
                data = Base64.encodeToString(bytes, Base64.NO_WRAP),
                mimeType = mime,
            )
        }
    }
}
