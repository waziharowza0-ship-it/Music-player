
@file:androidx.annotation.OptIn(
    androidx.media3.common.util.UnstableApi::class
)

package com.raju.bassplayer

import android.content.ContentUris
import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Virtualizer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.widget.Toast
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener

data class Track(
    val uri: Uri,
    val title: String,
    val artist: String,
    val folder: String,
    val album: String = "Unknown Album",
    val duration: Long = 0L,
    val genre: String = "Unknown Genre",
    val fileSize: Long = 0L
)

object Engine {

    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var player: ExoPlayer

    private val tenBandEq = TenBandEqualizer()
    private val audioLab = AudioLabProcessor()

    private var bass: BassBoost? = null
    private var virtualizer: Virtualizer? = null

    private var eqEnabled = true
    private var bassEnabled = true
    private var virtualizerEnabled = true

    private var bassStrength = 500
    private var virtualizerStrength = 400

    private var outputAudioSessionId = 0
    private var effectsSessionId = 0

    fun audioSessionId(): Int = outputAudioSessionId

    private val main = Handler(Looper.getMainLooper())
    private val listeners = ArrayList<() -> Unit>()

    private val fadeDuration = 3000L
    private var fadeInStartedAt = 0L
    private var fadeMonitor: Runnable? = null

    private val presetNames = listOf(
        "Flat", "Pop", "Rock", "Jazz", "Classical",
        "Dance", "Bass Boost", "Treble Boost", "Vocal", "Acoustic"
    )

    private val presetValues = listOf(
        floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        floatArrayOf(-1f, 2f, 4f, 4f, 1f, -1f, -1f, 0f, 2f, 2f),
        floatArrayOf(5f, 4f, 2f, -1f, -2f, 1f, 3f, 4f, 5f, 5f),
        floatArrayOf(3f, 2f, 0f, 2f, -1f, -1f, 2f, 3f, 3f, 2f),
        floatArrayOf(3f, 2f, 0f, 1f, 2f, 2f, 0f, 1f, 2f, 3f),
        floatArrayOf(5f, 4f, 1f, 0f, -1f, 2f, 3f, 4f, 4f, 3f),
        floatArrayOf(9f, 8f, 6f, 4f, 2f, 0f, 0f, 0f, 0f, 0f),
        floatArrayOf(-2f, -1f, 0f, 1f, 2f, 3f, 4f, 5f, 6f, 6f),
        floatArrayOf(-2f, -1f, 1f, 3f, 4f, 4f, 2f, 1f, 0f, -1f),
        floatArrayOf(3f, 2f, 0f, -1f, 2f, 3f, 2f, 1f, 2f, 3f)
    )

    var tracks: List<Track> = emptyList()
        private set

    private var context: List<Track> = emptyList()
    private var queue: List<Track> = emptyList()
    private var pos = -1
    private var errors = 0
    private var gaplessEnabled = true

    var repeat = 0
        private set

    var shuffle = false
        private set

    val isPlaying: Boolean
        get() = if (::player.isInitialized) player.isPlaying else false

    fun isGaplessEnabled(): Boolean = gaplessEnabled

    fun toggleGapless() {
        if (!::player.isInitialized) return

        val currentPosition = position().toLong()
        val wasPlaying = player.isPlaying

        gaplessEnabled = !gaplessEnabled

        prefs.edit()
            .putBoolean("gaplessEnabled", gaplessEnabled)
            .apply()

        if (queue.isNotEmpty() && pos in queue.indices) {
            load(currentPosition, wasPlaying)
        }

        notifyChanged()
    }

    fun init(c: Context) {
        if (::app.isInitialized) return

        app = c.applicationContext
        prefs = app.getSharedPreferences("bp", Context.MODE_PRIVATE)

        repeat = prefs.getInt("repeat", 0)
        shuffle = prefs.getBoolean("shuffle", false)
        gaplessEnabled = prefs.getBoolean("gaplessEnabled", true)

        eqEnabled = prefs.getBoolean("eqEnabled", true)
        bassEnabled = prefs.getBoolean("bassEnabled", true)
        virtualizerEnabled = prefs.getBoolean("virtualizerEnabled", true)

        bassStrength = prefs.getInt("bassStrength", 500).coerceIn(0, 1000)
        virtualizerStrength =
            prefs.getInt("virtualizerStrength", 400).coerceIn(0, 1000)

        loadSavedEq()

        audioLab.setBalance(prefs.getFloat("audioBalance", 0f))
        audioLab.setStereoWidth(prefs.getFloat("stereoWidth", 1f))
        audioLab.setMono(prefs.getBoolean("monoAudio", false))

        RajuRenderersFactory.onSessionIdChanged = { sessionId ->
            outputAudioSessionId = sessionId

            main.post {
                attachEffects(sessionId)
                notifyChanged()
            }
        }

        player = ExoPlayer.Builder(
            app,
            RajuRenderersFactory(app, tenBandEq, audioLab)
        )
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.DEFAULT,
                true
            )
            .build()

        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioSessionIdChanged(
                eventTime: AnalyticsListener.EventTime,
                audioSessionId: Int
            ) {
                outputAudioSessionId = audioSessionId

                android.util.Log.d(
                    "RAJU_AUDIO",
                    "Audio Session ID = $audioSessionId"
                )

                attachEffects(audioSessionId)
                notifyChanged()
            }
        })

        player.addListener(object : Player.Listener {

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    onCompletion()
                }
                notifyChanged()
            }

            override fun onPlayerError(error: PlaybackException) {
                skipOnError()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && !gaplessEnabled) {
                    startFadeMonitor()
                } else {
                    fadeMonitor?.let { main.removeCallbacks(it) }
                    fadeMonitor = null
                }
                notifyChanged()
            }

            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int
            ) {
                if (gaplessEnabled) {
                    val index = player.currentMediaItemIndex
                    if (index in queue.indices) {
                        pos = index
                        notifyChanged()
                    }
                }
            }
        })
    }

    // FADE MONITOR

    private fun startFadeMonitor() {
        if (gaplessEnabled) return
        if (fadeMonitor != null) return

        val task = object : Runnable {
            override fun run() {
                if (!::player.isInitialized || !player.isPlaying) {
                    fadeMonitor = null
                    return
                }

                if (gaplessEnabled) {
                    player.volume = 1f
                    fadeMonitor = null
                    return
                }

                try {
                    val duration = player.duration
                    val position = player.currentPosition

                    if (fadeInStartedAt > 0L) {
                        val elapsed =
                            SystemClock.elapsedRealtime() - fadeInStartedAt

                        val progress =
                            (elapsed.toFloat() / fadeDuration)
                                .coerceIn(0f, 1f)

                        player.volume = progress

                        if (progress >= 1f) {
                            player.volume = 1f
                            fadeInStartedAt = 0L
                        }
                    } else if (
                        duration > 0 &&
                        repeat != 2 &&
                        (pos + 1 < queue.size || repeat == 1)
                    ) {
                        val remaining = duration - position

                        if (remaining <= fadeDuration) {
                            player.volume =
                                (remaining.toFloat() / fadeDuration)
                                    .coerceIn(0f, 1f)
                        }
                    }
                } catch (_: Exception) {
                }

                main.postDelayed(this, 100L)
            }
        }

        fadeMonitor = task
        main.post(task)
    }

    // EQUALIZER

    private fun loadSavedEq() {
        val values = FloatArray(10) { index ->
            prefs.getFloat("softwareEq$index", 0f)
        }

        tenBandEq.setAllGains(values)

        for (i in 0 until 10) {
            val frequency = prefs.getInt(
                "eqFrequency$i",
                TenBandEqualizer.FREQUENCIES[i]
            )

            val q = prefs.getFloat("eqQ$i", 1f)

            tenBandEq.setBandFrequency(i, frequency)
            tenBandEq.setBandQ(i, q)
        }
    }

    // AUDIO LAB CONTROLS

    fun audioBalance(): Float = audioLab.getBalance()

    fun setAudioBalance(value: Float) {
        val v = value.coerceIn(-1f, 1f)
        audioLab.setBalance(v)
        prefs.edit().putFloat("audioBalance", v).apply()
        notifyChanged()
    }

    fun masterVolume(): Float {
        return try {
            player.volume
        } catch (_: Exception) {
            1f
        }
    }

    fun setMasterVolume(value: Float) {
        val v = value.coerceIn(0f, 1f)

        try {
            player.volume = v
            prefs.edit().putFloat("masterVolume", v).apply()
            notifyChanged()
        } catch (_: Exception) {
        }
    }

    fun stereoWidth(): Float = audioLab.getStereoWidth()

    fun setStereoWidth(value: Float) {
        val v = value.coerceIn(0f, 2f)
        audioLab.setStereoWidth(v)
        prefs.edit().putFloat("stereoWidth", v).apply()
        notifyChanged()
    }

    fun isMonoAudio(): Boolean = audioLab.isMono()

    fun setMonoAudio(enabled: Boolean) {
        audioLab.setMono(enabled)
        prefs.edit().putBoolean("monoAudio", enabled).apply()
        notifyChanged()
    }

    fun eqAvailable(): Boolean = true

    fun isEqEnabled(): Boolean = eqEnabled

    fun toggleEq() {
        eqEnabled = !eqEnabled
        prefs.edit().putBoolean("eqEnabled", eqEnabled).apply()
        notifyChanged()
    }

    fun eqBands(): Int = 10

    fun eqHz(i: Int): Int = tenBandEq.getBandFrequency(i)

    fun eqQ(i: Int): Float = tenBandEq.getBandQ(i)

    fun setEqFrequency(i: Int, hz: Int) {
        if (i !in 0..9) return

        val value = hz.coerceIn(20, 20000)
        tenBandEq.setBandFrequency(i, value)

        prefs.edit()
            .putInt("eqFrequency$i", value)
            .apply()

        notifyChanged()
    }

    fun setEqQ(i: Int, q: Float) {
        if (i !in 0..9) return

        val value = q.coerceIn(0.1f, 10f)
        tenBandEq.setBandQ(i, value)

        prefs.edit()
            .putFloat("eqQ$i", value)
            .apply()

        notifyChanged()
    }

    fun eqLevel(i: Int): Int =
        (tenBandEq.getBandGain(i) * 100).toInt()

    fun eqRange(): IntArray = intArrayOf(-1200, 1200)

    fun eqPresetNames(): List<String> {
        val saved = getSavedEqPresets().keys.sorted()
        return presetNames + saved.map { "★ $it" }
    }

    fun eqPreset(): Int = prefs.getInt("preset", -1)

    fun setEqBand(i: Int, level: Int) {
        if (i !in 0..9) return

        val gain = (level / 100f).coerceIn(-12f, 12f)
        tenBandEq.setBandGain(i, gain)

        prefs.edit()
            .putFloat("softwareEq$i", gain)
            .putInt("preset", -1)
            .apply()

        notifyChanged()
    }

    fun usePreset(i: Int) {
        if (i !in presetValues.indices) return

        val values = presetValues[i]
        tenBandEq.setAllGains(values)

        val edit = prefs.edit().putInt("preset", i)

        for (band in 0 until 10) {
            edit.putFloat("softwareEq$band", values[band])
        }

        edit.apply()
        notifyChanged()
    }

    fun resetEq() {
        tenBandEq.resetEqualizer()

        val edit = prefs.edit().putInt("preset", 0)

        for (i in 0 until 10) {
            edit.putFloat("softwareEq$i", 0f)
            edit.putInt(
                "eqFrequency$i",
                TenBandEqualizer.FREQUENCIES[i]
            )
            edit.putFloat("eqQ$i", 1f)
        }

        edit.apply()
        notifyChanged()
    }

    // CUSTOM PRESETS

    fun getSavedEqPresets(): Map<String, FloatArray> {
        val result = LinkedHashMap<String, FloatArray>()

        val names = prefs.getStringSet("customEqPresetNames", emptySet())
            ?: emptySet()

        names.sorted().forEach { name ->
            val values = FloatArray(10) { index ->
                prefs.getFloat("customEq_${name}_$index", 0f)
            }
            result[name] = values
        }

        return result
    }

    fun saveEqPreset(name: String): Boolean {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || cleanName.length > 30) return false

        val names = HashSet(
            prefs.getStringSet("customEqPresetNames", emptySet())
                ?: emptySet()
        )

        names.add(cleanName)

        val edit = prefs.edit()
            .putStringSet("customEqPresetNames", names)

        for (i in 0 until 10) {
            edit.putFloat(
                "customEq_${cleanName}_$i",
                tenBandEq.getBandGain(i)
            )
        }

        edit.apply()
        notifyChanged()
        return true
    }

    fun loadEqPreset(name: String): Boolean {
        val values = getSavedEqPresets()[name] ?: return false

        tenBandEq.setAllGains(values)

        val edit = prefs.edit().putInt("preset", -1)

        for (i in 0 until 10) {
            edit.putFloat("softwareEq$i", values[i])
        }

        edit.apply()
        notifyChanged()
        return true
    }

    fun deleteEqPreset(name: String): Boolean {
        val names = HashSet(
            prefs.getStringSet("customEqPresetNames", emptySet())
                ?: emptySet()
        )

        if (!names.remove(name)) return false

        val edit = prefs.edit()
            .putStringSet("customEqPresetNames", names)

        for (i in 0 until 10) {
            edit.remove("customEq_${name}_$i")
        }

        edit.apply()
        notifyChanged()
        return true
    }

    // BASS BOOST AND VIRTUALIZER

    private fun attachEffects(sessionId: Int) {
        if (sessionId <= 0 || sessionId == effectsSessionId) return

        releaseEffects()

        effectsSessionId = sessionId

        try {
            bass = BassBoost(0, sessionId).apply {
                setStrength(bassStrength.toShort())
                enabled = bassEnabled
            }
        } catch (_: Exception) {
            bass = null
        }

        try {
            virtualizer = Virtualizer(0, sessionId).apply {
                setStrength(virtualizerStrength.toShort())
                enabled = virtualizerEnabled
            }
        } catch (_: Exception) {
            virtualizer = null
        }
    }

    private fun releaseEffects() {
        try {
            bass?.enabled = false
            bass?.release()
        } catch (_: Exception) {
        }

        bass = null

        try {
            virtualizer?.enabled = false
            virtualizer?.release()
        } catch (_: Exception) {
        }

        virtualizer = null
        effectsSessionId = 0
    }

    fun bassAvailable(): Boolean = bass != null

    fun bassValue(): Int = bassStrength

    fun isBassEnabled(): Boolean = bassEnabled

    fun setBassStrength(value: Int) {
        bassStrength = value.coerceIn(0, 1000)
        prefs.edit().putInt("bassStrength", bassStrength).apply()

        try {
            bass?.setStrength(bassStrength.toShort())
        } catch (_: Exception) {
        }

        notifyChanged()
    }

    fun toggleBass() {
        bassEnabled = !bassEnabled
        prefs.edit().putBoolean("bassEnabled", bassEnabled).apply()

        try {
            bass?.enabled = bassEnabled
        } catch (_: Exception) {
        }

        notifyChanged()
    }

    // 3D VIRTUALIZER

    fun virtualizerAvailable(): Boolean = virtualizer != null

    fun virtualizerValue(): Int = virtualizerStrength

    fun isVirtualizerEnabled(): Boolean = virtualizerEnabled

    fun setVirtualizerStrength(value: Int) {
        virtualizerStrength = value.coerceIn(0, 1000)

        prefs.edit()
            .putInt("virtualizerStrength", virtualizerStrength)
            .apply()

        try {
            virtualizer?.setStrength(virtualizerStrength.toShort())
        } catch (_: Exception) {
        }

        notifyChanged()
    }

    fun toggleVirtualizer() {
        virtualizerEnabled = !virtualizerEnabled

        prefs.edit()
            .putBoolean("virtualizerEnabled", virtualizerEnabled)
            .apply()

        try {
            virtualizer?.enabled = virtualizerEnabled
        } catch (_: Exception) {
        }

        notifyChanged()
    }

    // PLAYBACK

    fun currentTrack(): Track? = queue.getOrNull(pos)

    fun queueTracks(): List<Track> = queue.toList()

    fun queuePosition(): Int = pos

    fun playQueueItem(index: Int) {
        if (index !in queue.indices) return

        pos = index
        errors = 0
        load()
    }

    fun duration(): Int = try {
        if (!::player.isInitialized || player.duration < 0) 0
        else player.duration.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    } catch (_: Exception) {
        0
    }

    fun position(): Int = try {
        if (!::player.isInitialized) 0
        else player.currentPosition.coerceAtLeast(0)
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    } catch (_: Exception) {
        0
    }

    fun playContext(list: List<Track>, start: Int) {
        if (list.isEmpty() || start !in list.indices) return

        context = list

        val recent = try {
            org.json.JSONArray(
                prefs.getString("recentlyPlayed", "[]")
            )
        } catch (_: Exception) {
            org.json.JSONArray()
        }

        val recentList = mutableListOf<String>()
        recentList.add(list[start].uri.toString())

        for (i in 0 until recent.length()) {
            val uri = recent.optString(i)
            if (uri != list[start].uri.toString()) {
                recentList.add(uri)
            }
        }

        val updated = org.json.JSONArray()

        recentList.take(50).forEach {
            updated.put(it)
        }

        prefs.edit()
            .putString("recentlyPlayed", updated.toString())
            .apply()

        errors = 0

        if (shuffle) {
            queue = listOf(list[start]) +
                list.filterIndexed { index, _ -> index != start }.shuffled()
            pos = 0
        } else {
            queue = list
            pos = start
        }

        load()
    }

    private fun load(
        startPositionMs: Long = 0L,
        autoplay: Boolean = true
    ) {
        if (queue.isEmpty() || pos !in queue.indices) return

        try {
            fadeMonitor?.let { main.removeCallbacks(it) }
            fadeMonitor = null
            fadeInStartedAt = 0L

            if (gaplessEnabled) {
                player.volume = 1f

                val items = queue.map {
                    MediaItem.fromUri(it.uri)
                }

                player.setMediaItems(items, pos, startPositionMs)
            } else {
                player.volume = if (autoplay) 0f else 1f

                player.setMediaItem(
                    MediaItem.fromUri(queue[pos].uri),
                    startPositionMs
                )

                if (autoplay) {
                    fadeInStartedAt = SystemClock.elapsedRealtime()
                }
            }

            player.repeatMode = when (repeat) {
                1 -> Player.REPEAT_MODE_ALL
                2 -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }

            player.playWhenReady = autoplay
            player.prepare()

            if (autoplay && !gaplessEnabled) {
                startFadeMonitor()
            }
        } catch (_: Exception) {
            skipOnError()
        }

        PlayerService.start(app)
        notifyChanged()
    }

    private fun skipOnError() {
        errors++

        if (errors > queue.size) {
            notifyChanged()
            return
        }

        main.post {
            Toast.makeText(
                app,
                "Can't play this file. Skipping...",
                Toast.LENGTH_SHORT
            ).show()

            next()
        }
    }

    private fun onCompletion() {
        if (!gaplessEnabled) {
            when {
                repeat == 2 -> {
                    player.seekTo(0)
                    player.play()
                }

                pos + 1 < queue.size -> {
                    pos++
                    errors = 0
                    load()
                }

                repeat == 1 -> {
                    pos = 0
                    errors = 0
                    load()
                }
            }
        }

        notifyChanged()
    }

    fun next() {
        if (queue.isEmpty()) return

        pos = if (pos + 1 < queue.size) pos + 1 else 0
        errors = 0
        load()
    }

    fun prev() {
        if (queue.isEmpty()) return

        if (position() > 3000) {
            seekTo(0)
            notifyChanged()
            return
        }

        pos = if (pos > 0) pos - 1 else queue.size - 1
        errors = 0
        load()
    }

    fun toggle() {
        if (queue.isEmpty()) return

        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }

        notifyChanged()
    }

    fun pause() {
        try {
            player.pause()
        } catch (_: Exception) {
        }

        notifyChanged()
    }

    // PLAYBACK SPEED

    fun playbackSpeed(): Float {
        return try {
            player.playbackParameters.speed
        } catch (_: Exception) {
            1f
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val value = speed.coerceIn(0.5f, 2f)

        try {
            player.playbackParameters =
                PlaybackParameters(value, 1f)

            prefs.edit()
                .putFloat("playbackSpeed", value)
                .apply()

            notifyChanged()
        } catch (_: Exception) {
        }
    }

    fun seekTo(ms: Int) {
        try {
            player.seekTo(ms.coerceAtLeast(0).toLong())
        } catch (_: Exception) {
        }
    }

    fun toggleShuffle() {
        if (queue.isEmpty()) {
            shuffle = !shuffle
            prefs.edit().putBoolean("shuffle", shuffle).apply()
            notifyChanged()
            return
        }

        val current = currentTrack()
        val currentPosition = position().toLong()
        val wasPlaying = player.isPlaying

        shuffle = !shuffle
        prefs.edit().putBoolean("shuffle", shuffle).apply()

        if (current != null && context.isNotEmpty()) {
            if (shuffle) {
                queue = listOf(current) +
                    context.filter { it != current }.shuffled()
                pos = 0
            } else {
                queue = context
                pos = context.indexOf(current).coerceAtLeast(0)
            }

            load(currentPosition, wasPlaying)
        }

        notifyChanged()
    }

    fun cycleRepeat() {
        repeat = (repeat + 1) % 3
        prefs.edit().putInt("repeat", repeat).apply()

        if (::player.isInitialized) {
            player.repeatMode = when (repeat) {
                1 -> Player.REPEAT_MODE_ALL
                2 -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }

        notifyChanged()
    }

    // FAVORITES

    private fun favKeys(): MutableSet<String> =
        HashSet(prefs.getStringSet("favs", emptySet()) ?: emptySet())

    fun isFav(t: Track?): Boolean =
        t != null && favKeys().contains(t.uri.toString())

    fun toggleFav(t: Track) {
        val set = favKeys()
        val key = t.uri.toString()

        if (!set.remove(key)) set.add(key)

        prefs.edit().putStringSet("favs", set).apply()
        notifyChanged()
    }

    fun favTracks(): List<Track> {
        val saved = favKeys()
        return tracks.filter { saved.contains(it.uri.toString()) }
    }

    // FAST MUSIC SCAN

    @Volatile
    private var scanRunning = false

    fun scan(onDone: (Int) -> Unit) {
        synchronized(this) {
            if (scanRunning) {
                main.post { onDone(-2) }
                return
            }
            scanRunning = true
        }

        Thread {
            val list = ArrayList<Track>()
            var scanSucceeded = false

            try {
                val projection = arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.DATA,
                    MediaStore.Audio.Media.SIZE
                )

                val selection =
                    "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND " +
                    "${MediaStore.Audio.Media.DURATION} > 30000"

                val cursor = app.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    null,
                    "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
                ) ?: throw IllegalStateException(
                    "Music scan returned null cursor"
                )

                cursor.use {
                    val idIndex = it.getColumnIndexOrThrow(
                        MediaStore.Audio.Media._ID
                    )
                    val titleIndex = it.getColumnIndexOrThrow(
                        MediaStore.Audio.Media.TITLE
                    )
                    val artistIndex = it.getColumnIndexOrThrow(
                        MediaStore.Audio.Media.ARTIST
                    )
                    val albumIndex = it.getColumnIndexOrThrow(
                        MediaStore.Audio.Media.ALBUM
                    )
                    val durationIndex = it.getColumnIndexOrThrow(
                        MediaStore.Audio.Media.DURATION
                    )
                    val dataIndex = it.getColumnIndexOrThrow(
                        MediaStore.Audio.Media.DATA
                    )
                    val sizeIndex = it.getColumnIndexOrThrow(
                        MediaStore.Audio.Media.SIZE
                    )

                    while (it.moveToNext()) {
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            it.getLong(idIndex)
                        )

                        val title = it.getString(titleIndex)
                            ?.takeIf { value -> value.isNotBlank() }
                            ?: "Track"

                        val artist = it.getString(artistIndex)
                            ?.takeIf {
                                it.isNotBlank() && it != "<unknown>"
                            }
                            ?: "Unknown artist"

                        val album = it.getString(albumIndex)
                            ?.takeIf {
                                it.isNotBlank() && it != "<unknown>"
                            }
                            ?: "Unknown Album"

                        val path = it.getString(dataIndex) ?: ""

                        val folder = path.substringBeforeLast('/', "")
                            .substringAfterLast('/')
                            .ifEmpty { "Music" }

                        list.add(
                            Track(
                                uri = uri,
                                title = title,
                                artist = artist,
                                folder = folder,
                                album = album,
                                duration = it.getLong(durationIndex),
                                genre = "Unknown Genre",
                                fileSize = it.getLong(sizeIndex)
                            )
                        )
                    }
                }

                scanSucceeded = true

            } catch (e: Exception) {
                android.util.Log.e(
                    "RAJU_SCAN",
                    "Music scan failed",
                    e
                )
            }

            main.post {
                scanRunning = false

                if (scanSucceeded) {
                    tracks = list
                    notifyChanged()
                    onDone(list.size)
                } else {
                    onDone(-1)
                }
            }
        }.start()
    }

    // CUSTOM PLAYLISTS

    private fun playlistNames(): MutableSet<String> {
        return HashSet(
            prefs.getStringSet("customPlaylistNames", emptySet())
                ?: emptySet()
        )
    }

    fun customPlaylistNames(): List<String> {
        return playlistNames().sorted()
    }

    fun createPlaylist(name: String): Boolean {
        val cleanName = name.trim()

        if (cleanName.isEmpty() || cleanName.length > 40) {
            return false
        }

        val names = playlistNames()

        if (names.contains(cleanName)) return false

        names.add(cleanName)

        prefs.edit()
            .putStringSet("customPlaylistNames", names)
            .putStringSet("customPlaylist_$cleanName", emptySet())
            .apply()

        notifyChanged()
        return true
    }

    fun addToPlaylist(name: String, track: Track): Boolean {
        if (!playlistNames().contains(name)) return false

        val songs = HashSet(
            prefs.getStringSet("customPlaylist_$name", emptySet())
                ?: emptySet()
        )

        songs.add(track.uri.toString())

        prefs.edit()
            .putStringSet("customPlaylist_$name", songs)
            .apply()

        notifyChanged()
        return true
    }

    fun playlistTracks(name: String): List<Track> {
        val songs = prefs.getStringSet(
            "customPlaylist_$name", emptySet()
        ) ?: emptySet()

        val available = tracks.filter {
            songs.contains(it.uri.toString())
        }

        val savedOrder = prefs.getString(
            "customPlaylistOrder_$name", null
        ) ?: return available

        return try {
            val json = org.json.JSONArray(savedOrder)

            val remaining = available.associateBy {
                it.uri.toString()
            }.toMutableMap()

            val ordered = mutableListOf<Track>()

            for (i in 0 until json.length()) {
                val uri = json.getString(i)
                remaining.remove(uri)?.let {
                    ordered.add(it)
                }
            }

            ordered.addAll(remaining.values)
            ordered
        } catch (_: Exception) {
            available
        }
    }

    fun removeFromPlaylist(name: String, track: Track) {
        val songs = HashSet(
            prefs.getStringSet("customPlaylist_$name", emptySet())
                ?: emptySet()
        )

        songs.remove(track.uri.toString())

        prefs.edit()
            .putStringSet("customPlaylist_$name", songs)
            .apply()

        notifyChanged()
    }

    fun renamePlaylist(oldName: String, newName: String): Boolean {
        val cleanName = newName.trim()
        val names = playlistNames()

        if (cleanName.isEmpty() || cleanName.length > 40) return false
        if (names.contains(cleanName)) return false
        if (!names.contains(oldName)) return false

        val songs = prefs.getStringSet(
            "customPlaylist_$oldName", emptySet()
        ) ?: emptySet()

        val order = prefs.getString(
            "customPlaylistOrder_$oldName", null
        )

        names.remove(oldName)
        names.add(cleanName)

        val edit = prefs.edit()
            .putStringSet("customPlaylistNames", names)
            .putStringSet("customPlaylist_$cleanName", songs)
            .remove("customPlaylist_$oldName")

        if (order != null) {
            edit.putString("customPlaylistOrder_$cleanName", order)
        }

        edit.remove("customPlaylistOrder_$oldName")
        edit.apply()

        notifyChanged()
        return true
    }

    fun deletePlaylist(name: String) {
        val names = playlistNames()
        names.remove(name)

        prefs.edit()
            .putStringSet("customPlaylistNames", names)
            .remove("customPlaylist_$name")
            .remove("customPlaylistOrder_$name")
            .apply()

        notifyChanged()
    }

    fun reorderPlaylist(
        name: String,
        fromIndex: Int,
        toIndex: Int
    ) {
        val songs = playlistTracks(name).toMutableList()

        if (fromIndex !in songs.indices ||
            toIndex !in songs.indices
        ) return

        val moved = songs.removeAt(fromIndex)
        songs.add(toIndex, moved)

        val orderedUris = org.json.JSONArray()

        songs.forEach {
            orderedUris.put(it.uri.toString())
        }

        prefs.edit()
            .putString(
                "customPlaylistOrder_$name",
                orderedUris.toString()
            )
            .apply()

        notifyChanged()
    }

    fun recentlyPlayedTracks(): List<Track> {
        val recent = try {
            org.json.JSONArray(
                prefs.getString("recentlyPlayed", "[]")
            )
        } catch (_: Exception) {
            org.json.JSONArray()
        }

        val result = mutableListOf<Track>()

        for (i in 0 until recent.length()) {
            val uri = recent.optString(i)

            tracks.find { it.uri.toString() == uri }?.let {
                result.add(it)
            }
        }

        return result
    }

    fun clearRecentlyPlayed() {
        prefs.edit()
            .remove("recentlyPlayed")
            .apply()

        notifyChanged()
    }

    // LISTENERS

    fun addListener(l: () -> Unit) {
        if (!listeners.contains(l)) listeners.add(l)
    }

    fun removeListener(l: () -> Unit) {
        listeners.remove(l)
    }

    private fun notifyChanged() {
        listeners.toList().forEach {
            try {
                it()
            } catch (_: Exception) {
            }
        }
    }
}
