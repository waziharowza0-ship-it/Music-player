package com.raju.bassplayer

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

class PlayerService : Service() {

    private val listener: () -> Unit = { update() }
    private var closed = false

    companion object {
        private const val CHANNEL = "playback"
        private const val NOTIF_ID = 1
        const val ACTION_PREV = "com.raju.bassplayer.PREV"
        const val ACTION_TOGGLE = "com.raju.bassplayer.TOGGLE"
        const val ACTION_NEXT = "com.raju.bassplayer.NEXT"
        const val ACTION_CLOSE = "com.raju.bassplayer.CLOSE"

        fun start(c: Context) {
            ContextCompat.startForegroundService(c, Intent(c, PlayerService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Engine.init(this)
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName("Playback")
                .build()
        )
        Engine.addListener(listener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PREV -> Engine.prev()
            ACTION_TOGGLE -> Engine.toggle()
            ACTION_NEXT -> Engine.next()
            ACTION_CLOSE -> {
                closed = true
                Engine.pause()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        update()
        return START_STICKY
    }

    override fun onDestroy() {
        Engine.removeListener(listener)
        super.onDestroy()
    }

    private fun update() {
        if (closed) return
        val t = Engine.currentTrack()
        val playing = Engine.isPlaying

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(t?.title ?: "Bass Player")
            .setContentText(t?.artist ?: "Ready")
            .setContentIntent(openApp)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(android.R.drawable.ic_media_previous, "Prev", action(ACTION_PREV))
            .addAction(
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "Pause" else "Play",
                action(ACTION_TOGGLE)
            )
            .addAction(android.R.drawable.ic_media_next, "Next", action(ACTION_NEXT))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close", action(ACTION_CLOSE))
            .build()

        ServiceCompat.startForeground(
            this, NOTIF_ID, notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )
    }

    private fun action(a: String): PendingIntent = PendingIntent.getService(
        this,
        a.hashCode(),
        Intent(this, PlayerService::class.java).setAction(a),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}
