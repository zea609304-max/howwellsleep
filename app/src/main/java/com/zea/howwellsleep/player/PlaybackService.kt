package com.zea.howwellsleep.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.zea.howwellsleep.MainActivity
import com.zea.howwellsleep.R
import com.zea.howwellsleep.data.Phase

/** 前台服务：保活 + 通知栏三键 */
class PlaybackService : Service() {

    companion object {
        const val ACTION_TOGGLE = "com.zea.howwellsleep.TOGGLE"
        const val ACTION_SKIP = "com.zea.howwellsleep.SKIP"
        const val ACTION_STOP = "com.zea.howwellsleep.STOP"
        private const val CHANNEL_ID = "playback"
        private const val NOTIF_ID = 1001

        fun start(context: Context) {
            val i = Intent(context, PlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(i)
            } else {
                context.startService(i)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PlaybackService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        Engine.onStateChanged = { updateNotification() }
        startForeground(NOTIF_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> Engine.toggle()
            ACTION_SKIP -> Engine.skipGap()
            ACTION_STOP -> {
                Engine.stop()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        updateNotification()
        return START_NOT_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(CHANNEL_ID, "播放控制", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            ch.enableVibration(false)
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val s = Engine.state.value
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        fun action(action: String, code: Int): PendingIntent = PendingIntent.getService(
            this, code, Intent(this, PlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when (s.phase) {
            Phase.SPEECH -> "${s.packName} · 第 ${s.round}/${s.totalRounds} 轮"
            Phase.BOOKMARK_GAP -> "停顿中 · ${s.bookmarkLabel}"
            Phase.ROUND_GAP -> "间隔 · 纯底噪"
            Phase.FADE -> "渐弱中，即将结束"
            else -> "好眠"
        }
        val text = "底噪：${s.noiseName}" + if (s.phase == Phase.SPEECH && s.durationMs > 0) {
            "  ${fmt(s.positionMs)} / ${fmt(s.durationMs)}"
        } else ""

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .addAction(0, if (s.isPlaying) "暂停" else "继续", action(ACTION_TOGGLE, 1))
            .addAction(0, "跳过间隔", action(ACTION_SKIP, 2))
            .addAction(0, "停止", action(ACTION_STOP, 3))
            .build()
    }

    private fun updateNotification() {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIF_ID, buildNotification())
        }
        if (Engine.state.value.phase == Phase.IDLE) {
            stopSelf()
        }
    }

    private fun fmt(ms: Long): String {
        val total = ms / 1000
        return "%d:%02d".format(total / 60, total % 60)
    }

    override fun onDestroy() {
        Engine.onStateChanged = null
        super.onDestroy()
    }
}
