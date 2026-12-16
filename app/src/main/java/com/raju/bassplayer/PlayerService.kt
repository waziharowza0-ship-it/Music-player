package com.raju.bassplayer

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

class PlayerService : Service() {

    private val handler = Handler(Looper.getMainLooper())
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
            ContextCompat.startForegroundService(
                c,
                Intent(c, PlayerService::class.java)
            )
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()

        Engine.init(this)

        NotificationManagerCompat.from(this)
            .createNotificationChannel(
                NotificationChannelCompat.Builder(
                    CHANNEL,
                    NotificationManagerCompat.IMPORTANCE_LOW
                )
                    .setName("Music Playback")
                    .build()
            )

        Engine.addListener(listener)
        handler.post(ticker)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        when (intent?.action) {
            ACTION_PREV -> Engine.prev()
            ACTION_TOGGLE -> Engine.toggle()
            ACTION_NEXT -> Engine.next()

            ACTION_CLOSE -> {
                closed = true
                Engine.pause()
                handler.removeCallbacksAndMessages(null)

                ServiceCompat.stopForeground(
                    this,
                    ServiceCompat.STOP_FOREGROUND_REMOVE
                )

                stopSelf()
                return START_NOT_STICKY
            }
        }

        update()
        return START_STICKY
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!closed) {
                update()
                handler.postDelayed(this, 1000)
            }
        }
    }

    private fun update() {
        if (closed) return

        val track = Engine.currentTrack()
        val playing = Engine.isPlaying
        val duration = Engine.duration().coerceAtLeast(0)
        val position = Engine.position().coerceIn(0, duration)

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or
                PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(track?.title ?: "MUSIC PLAYER")
            .setContentText(track?.artist ?: "Ready to play")
            .setContentIntent(openApp)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

            // Playback progress indicator
            .setProgress(
                duration.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                position.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                duration <= 0
            )

            // Icon-only playback controls
            .addAction(
                android.R.drawable.ic_media_previous,
                "Previous",
                action(ACTION_PREV)
            )
            .addAction(
                if (playing)
                    android.R.drawable.ic_media_pause
                else
                    android.R.drawable.ic_media_play,
                if (playing) "Pause" else "Play",
                action(ACTION_TOGGLE)
            )
            .addAction(
                android.R.drawable.ic_media_next,
                "Next",
                action(ACTION_NEXT)
            )
            .setDeleteIntent(action(ACTION_CLOSE))

        val notification = builder.build()

        ServiceCompat.startForeground(
            this,
            NOTIF_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )
    }

    private fun action(action: String): PendingIntent {
        return PendingIntent.getService(
            this,
            action.hashCode(),
            Intent(this, PlayerService::class.java)
                .setAction(action),
            PendingIntent.FLAG_IMMUTABLE or
                PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    override fun onDestroy() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        Engine.removeListener(listener)
        super.onDestroy()
    }
}
