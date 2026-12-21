package com.raju.bassplayer

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.media.session.MediaButtonReceiver
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat

class PlayerService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val listener: () -> Unit = { update() }

    private var closed = false
    private lateinit var mediaSession: MediaSessionCompat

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

        mediaSession = MediaSessionCompat(
            this,
            "RAJU_MUSIC_SESSION"
        ).apply {

            setCallback(object : MediaSessionCompat.Callback() {

                override fun onPlay() {
                    if (!Engine.isPlaying) Engine.toggle()
                }

                override fun onPause() {
                    if (Engine.isPlaying) Engine.pause()
                }

                override fun onSkipToNext() {
                    Engine.next()
                }

                override fun onSkipToPrevious() {
                    Engine.prev()
                }
            })

            setFlags(
                MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
            )

            isActive = true
        }

        NotificationManagerCompat.from(this)
            .createNotificationChannel(
                NotificationChannelCompat.Builder(
                    CHANNEL,
                    NotificationManagerCompat.IMPORTANCE_LOW
                ).setName("Music Playback").build()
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

                mediaSession.isActive = false
                mediaSession.release()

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

        mediaSession.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(
                    MediaMetadataCompat.METADATA_KEY_TITLE,
                    track?.title ?: "MUSIC PLAYER"
                )
                .putString(
                    MediaMetadataCompat.METADATA_KEY_ARTIST,
                    track?.artist ?: "Ready to play"
                )
                .putLong(
                    MediaMetadataCompat.METADATA_KEY_DURATION,
                    duration.toLong()
                )
                .build()
        )

        val actions =
            PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS

        mediaSession.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(
                    if (playing)
                        PlaybackStateCompat.STATE_PLAYING
                    else
                        PlaybackStateCompat.STATE_PAUSED,
                    position.toLong(),
                    if (playing) 1f else 0f
                )
                .build()
        )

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

            .setProgress(
                duration,
                position,
                duration <= 0
            )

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

            .setStyle(
                MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )

            .setDeleteIntent(action(ACTION_CLOSE))

        ServiceCompat.startForeground(
            this,
            NOTIF_ID,
            builder.build(),
            android.content.pm.ServiceInfo
                .FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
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

        if (::mediaSession.isInitialized) {
            mediaSession.isActive = false
            mediaSession.release()
        }

        super.onDestroy()
    }
}
