package app.cursorphone.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import android.R as AndroidR
import app.cursorphone.MainActivity
import java.util.concurrent.atomic.AtomicInteger

/**
 * Держит процесс живым, пока ждём ответ Cloud Agent.
 * Без этого при блокировке экрана опрос API часто обрывается.
 */
class AgentKeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_UPDATE -> {
                val text = intent.getStringExtra(EXTRA_STATUS).orEmpty().ifBlank { "Агент работает…" }
                val manager = getSystemService(NotificationManager::class.java)
                manager.notify(NOTIFICATION_ID, buildNotification(text))
            }
            ACTION_STOP -> stopSelfSafely()
            else -> {
                ensureChannel()
                val text = intent?.getStringExtra(EXTRA_STATUS).orEmpty().ifBlank { "Агент работает…" }
                try {
                    ServiceCompat.startForeground(
                        this,
                        NOTIFICATION_ID,
                        buildNotification(text),
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                        } else {
                            0
                        },
                    )
                } catch (e: Exception) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }
        return START_STICKY
    }

    private fun stopSelfSafely() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Работа агента",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Пока Cursor Phone ждёт ответ в фоне"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(status: String): Notification {
        val launch = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Cursor Phone")
            .setContentText(status)
            .setSmallIcon(AndroidR.drawable.stat_notify_sync)
            .setContentIntent(launch)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "agent_keepalive"
        private const val NOTIFICATION_ID = 42
        private const val ACTION_UPDATE = "app.cursorphone.work.UPDATE"
        private const val ACTION_STOP = "app.cursorphone.work.STOP"
        private const val EXTRA_STATUS = "status"

        private const val LOCK_TAG = "CursorPhone:agent"
        private const val WAKE_LOCK_TIMEOUT_MS = 15 * 60 * 1000L

        private val holders = AtomicInteger(0)
        private var wakeLock: PowerManager.WakeLock? = null
        private var wifiLock: WifiManager.WifiLock? = null

        /**
         * false — сервис не запустился (Android 12+ запрещает старт foreground-сервиса из фона).
         * Тогда release вызывать не нужно.
         */
        fun acquire(context: Context, status: String = "Агент работает…"): Boolean {
            val app = context.applicationContext
            // Каждый вызов продлевает таймаут wake lock: долгий ответ агента не теряет сеть на 15-й минуте.
            acquireLocks(app)
            if (holders.getAndIncrement() > 0) {
                update(app, status)
                return true
            }
            return try {
                val intent = Intent(app, AgentKeepAliveService::class.java)
                    .putExtra(EXTRA_STATUS, status)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    app.startForegroundService(intent)
                } else {
                    app.startService(intent)
                }
                true
            } catch (e: Exception) {
                holders.decrementAndGet()
                releaseLocks()
                false
            }
        }

        fun update(context: Context, status: String) {
            if (holders.get() <= 0) return
            val app = context.applicationContext
            val intent = Intent(app, AgentKeepAliveService::class.java)
                .setAction(ACTION_UPDATE)
                .putExtra(EXTRA_STATUS, status)
            runCatching { app.startService(intent) }
        }

        fun release(context: Context) {
            val app = context.applicationContext
            val left = holders.decrementAndGet()
            if (left <= 0) {
                holders.set(0)
                releaseLocks()
                val intent = Intent(app, AgentKeepAliveService::class.java)
                    .setAction(ACTION_STOP)
                runCatching { app.startService(intent) }
            }
        }

        /**
         * Снижают риск, что в сне экрана Wi‑Fi уйдёт в энергосбережение и запрос к API оборвётся.
         * Гарантии нет: в Doze система всё равно может отключить приложению сеть.
         */
        @Synchronized
        private fun acquireLocks(app: Context) {
            runCatching {
                val power = app.getSystemService(PowerManager::class.java)
                wakeLock = (wakeLock ?: power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, LOCK_TAG))
                    .apply {
                        setReferenceCounted(false)
                        acquire(WAKE_LOCK_TIMEOUT_MS)
                    }
            }
            runCatching {
                val wifi = app.getSystemService(WifiManager::class.java)
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = (wifiLock ?: wifi.createWifiLock(mode, LOCK_TAG))
                    .apply {
                        setReferenceCounted(false)
                        if (!isHeld) acquire()
                    }
            }
        }

        @Synchronized
        private fun releaseLocks() {
            wakeLock?.let { if (it.isHeld) runCatching { it.release() } }
            wifiLock?.let { if (it.isHeld) runCatching { it.release() } }
        }
    }
}
