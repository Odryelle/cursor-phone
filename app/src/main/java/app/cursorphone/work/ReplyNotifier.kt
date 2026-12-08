package app.cursorphone.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.R as AndroidR
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.cursorphone.MainActivity

class ReplyNotifier(context: Context) {
    private val app = context.applicationContext

    fun notifyReply(chatId: String, title: String, preview: String) {
        ensureChannel()
        val launch = PendingIntent.getActivity(
            app,
            chatId.hashCode(),
            Intent(app, MainActivity::class.java)
                .putExtra(EXTRA_CHAT_ID, chatId)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(AndroidR.drawable.stat_notify_chat)
            .setContentTitle(title.ifBlank { "Cursor Phone" })
            .setContentText(preview.take(120).ifBlank { "Новый ответ агента" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview.take(500)))
            .setContentIntent(launch)
            .setAutoCancel(true)
            .setNumber(1)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()
        runCatching {
            NotificationManagerCompat.from(app).notify(chatId.hashCode() and 0x7fffffff, notification)
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = app.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Ответы агента",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Когда агент ответил, а приложение в фоне"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "agent_replies"
        const val EXTRA_CHAT_ID = "chat_id"
    }
}
