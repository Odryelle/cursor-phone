package app.cursorphone.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ChatMessage(
    val id: String,
    val role: String,
    val text: String,
    val runId: String? = null,
    val pending: Boolean = false,
    val queued: Boolean = false,
    /** Сообщение пользователя не дошло до API — в чате кнопка «Повторить». */
    val failed: Boolean = false,
    val imageUris: List<String> = emptyList(),
    val downloads: List<ArtifactLink> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
)

class ChatStore(context: Context) {
    private val prefs = context.getSharedPreferences("cursor_phone_chats", Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun getMessages(chatId: String): List<ChatMessage> {
        val raw = prefs.getString(key(chatId), null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<ChatMessage>>(raw)
        }.getOrDefault(emptyList())
    }

    fun saveMessages(chatId: String, messages: List<ChatMessage>) {
        prefs.edit().putString(key(chatId), json.encodeToString(messages)).apply()
    }

    fun append(chatId: String, message: ChatMessage) {
        val next = getMessages(chatId) + message
        saveMessages(chatId, next)
    }

    fun replace(chatId: String, messageId: String, updated: ChatMessage) {
        val next = getMessages(chatId).map { if (it.id == messageId) updated else it }
        saveMessages(chatId, next)
    }

    fun remove(chatId: String, messageId: String) {
        saveMessages(chatId, getMessages(chatId).filterNot { it.id == messageId })
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun key(chatId: String) = "chat_$chatId"
}
