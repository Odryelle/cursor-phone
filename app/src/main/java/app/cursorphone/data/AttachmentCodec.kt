package app.cursorphone.data

import android.content.Context
import android.net.Uri
import android.util.Base64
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

    suspend fun toPromptImages(
        context: Context,
        attachments: List<PendingAttachment>,
    ): List<PromptImage> = withContext(Dispatchers.IO) {
        attachments.take(5).mapNotNull { item ->
            val mime = normalizeMime(item.mimeType) ?: return@mapNotNull null
            val bytes = context.contentResolver.openInputStream(Uri.parse(item.uri))
                ?.use { it.readBytes() }
                ?: return@mapNotNull null
            if (bytes.isEmpty() || bytes.size > 15 * 1024 * 1024) return@mapNotNull null
            PromptImage(
                data = Base64.encodeToString(bytes, Base64.NO_WRAP),
                mimeType = mime,
            )
        }
    }
}
