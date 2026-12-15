
package com.raju.bassplayer

import android.content.ContentUris
import android.content.Context
import android.content.SharedPreferences
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.media.audiofx.BassBoost
import android.media.audiofx.Virtualizer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast

data class Track(
    val uri: Uri,
    val title: String,
    val artist: String,
    val folder: String
)

object Engine {
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var player: MediaPlayer

    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virtualizer: Virtualizer? = null

    private var eqEnabled = true
    private var bassEnabled = true
    private var virtualizerEnabled = true
    private var bassStrength = 500
    private var virtualizerStrength = 400

    private val main = Handler(Looper.getMainLooper())
    private val listeners = ArrayList<() -> Unit>()

    var tracks: List<Track> = emptyList()
        private set

    private var context: List<Track> = emptyList()
    private var queue: List<Track> = emptyList()
    private var pos = -1
    private var errors = 0

    var repeat = 0
        private set

    var shuffle = false
        private set

    val isPlaying: Boolean
        get() = try {
            player.isPlaying
        } catch (_: Exception) {
            false
        }

    fun init(c: Context) {
        if (::app.isInitialized) return

        app = c.applicationContext
        prefs = app.getSharedPreferences("bp", Context.MODE_PRIVATE)

        repeat = prefs.getInt("repeat", 0)
        shuffle = prefs.getBoolean("shuffle", false)
        eqEnabled = prefs.getBoolean("eqEnabled", true)
        bassEnabled = prefs.getBoolean("bassEnabled", true)
        virtualizerEnabled = prefs.getBoolean("virtualizerEnabled", true)
        bassStrength = prefs.getInt("bassStrength", 500).coerceIn(0, 1000)
        virtualizerStrength = prefs.getInt("virtualizerStrength", 400).coerceIn(0, 1000)

        player = MediaPlayer()

        player.setOnPreparedListener {
            attachEqualizer()
            it.start()
            notifyChanged()
        }

        player.setOnCompletionListener {
            onCompletion()
        }

        player.setOnErrorListener { _, _, _ ->
            skipOnError()
            true
        }
    }

    // ---------------- AUDIO EFFECTS ----------------

    private fun attachEqualizer() {
        releaseEqualizer()

        try {
            val session = player.audioSessionId

            val effect = Equalizer(0, session)
            eq = effect

            try {
                bass = BassBoost(0, session).apply {
                    setStrength(bassStrength.toShort())
                    enabled = bassEnabled
                }
            } catch (_: Exception) {
                bass = null
            }

            try {
                virtualizer = Virtualizer(0, session).apply {
                    setStrength(virtualizerStrength.toShort())
                    enabled = virtualizerEnabled
                }
            } catch (_: Exception) {
                virtualizer = null
            }

            val savedPreset = prefs.getInt("preset", -1)

            if (savedPreset >= 0 &&
                savedPreset < effect.numberOfPresets.toInt()
            ) {
                effect.usePreset(savedPreset.toShort())
            } else {
                val range = effect.bandLevelRange

                for (b in 0 until effect.numberOfBands.toInt()) {
                    val level = prefs.getInt("band$b", 0)
                        .coerceIn(range[0].toInt(), range[1].toInt())

                    effect.setBandLevel(b.toShort(), level.toShort())
                }
            }

            effect.enabled = eqEnabled
        } catch (_: Exception) {
            releaseEqualizer()
        }
    }

    private fun releaseEqualizer() {
        try {
            eq?.enabled = false
            eq?.release()
        } catch (_: Exception) {}
        eq = null

        try {
            bass?.enabled = false
            bass?.release()
        } catch (_: Exception) {}
        bass = null

        try {
            virtualizer?.enabled = false
            virtualizer?.release()
        } catch (_: Exception) {}
        virtualizer = null
    }

    // Equalizer
    fun eqAvailable(): Boolean = eq != null
    fun isEqEnabled(): Boolean = eqEnabled

    fun toggleEq() {
        eqEnabled = !eqEnabled
        prefs.edit().putBoolean("eqEnabled", eqEnabled).apply()
        try { eq?.enabled = eqEnabled } catch (_: Exception) {}
        notifyChanged()
    }

    fun eqBands(): Int = try {
        eq?.numberOfBands?.toInt() ?: 0
    } catch (_: Exception) { 0 }

    fun eqHz(i: Int): Int = try {
        (eq?.getCenterFreq(i.toShort()) ?: 0) / 1000
    } catch (_: Exception) { 0 }

    fun eqLevel(i: Int): Int = try {
        eq?.getBandLevel(i.toShort())?.toInt() ?: 0
    } catch (_: Exception) { 0 }

    fun eqRange(): IntArray {
    return try {
        val r = eq?.bandLevelRange
            ?: return intArrayOf(0, 0)

        intArrayOf(r[0].toInt(), r[1].toInt())
    } catch (_: Exception) {
        intArrayOf(0, 0)
    }
}

    fun eqPresetNames(): List<String> {
    return try {
        val e = eq ?: return emptyList()

        (0 until e.numberOfPresets.toInt()).map {
            e.getPresetName(it.toShort())
        }
    } catch (_: Exception) {
        emptyList()
    }
}

    fun eqPreset(): Int = prefs.getInt("preset", -1)

    fun setEqBand(i: Int, level: Int) {
        try {
            val e = eq ?: return
            if (i !in 0 until e.numberOfBands.toInt()) return

            val range = e.bandLevelRange
            val value = level.coerceIn(
                range[0].toInt(),
                range[1].toInt()
            )

            e.setBandLevel(i.toShort(), value.toShort())

            prefs.edit()
                .putInt("band$i", value)
                .putInt("preset", -1)
                .apply()
        } catch (_: Exception) {}
    }

    fun usePreset(i: Int) {
        try {
            val e = eq ?: return
            if (i !in 0 until e.numberOfPresets.toInt()) return

            e.usePreset(i.toShort())

            val edit = prefs.edit().putInt("preset", i)

            for (b in 0 until e.numberOfBands.toInt()) {
                edit.putInt(
                    "band$b",
                    e.getBandLevel(b.toShort()).toInt()
                )
            }
            edit.apply()
        } catch (_: Exception) {}
    }

    fun resetEq() {
        for (b in 0 until eqBands()) setEqBand(b, 0)
    }

    // Bass Boost
    fun bassAvailable(): Boolean = bass != null
    fun bassValue(): Int = bassStrength
    fun isBassEnabled(): Boolean = bassEnabled

    fun setBassStrength(value: Int) {
        bassStrength = value.coerceIn(0, 1000)
        prefs.edit().putInt("bassStrength", bassStrength).apply()
        try { bass?.setStrength(bassStrength.toShort()) } catch (_: Exception) {}
    }

    fun toggleBass() {
        bassEnabled = !bassEnabled
        prefs.edit().putBoolean("bassEnabled", bassEnabled).apply()
        try { bass?.enabled = bassEnabled } catch (_: Exception) {}
    }

    // Virtualizer
    fun virtualizerAvailable(): Boolean = virtualizer != null
    fun virtualizerValue(): Int = virtualizerStrength
    fun isVirtualizerEnabled(): Boolean = virtualizerEnabled

    fun setVirtualizerStrength(value: Int) {
        virtualizerStrength = value.coerceIn(0, 1000)
        prefs.edit().putInt("virtualizerStrength", virtualizerStrength).apply()
        try {
            virtualizer?.setStrength(virtualizerStrength.toShort())
        } catch (_: Exception) {}
    }

    fun toggleVirtualizer() {
        virtualizerEnabled = !virtualizerEnabled
        prefs.edit().putBoolean("virtualizerEnabled", virtualizerEnabled).apply()
        try { virtualizer?.enabled = virtualizerEnabled } catch (_: Exception) {}
    }

    // ---------------- PLAYBACK ----------------

    fun currentTrack(): Track? = queue.getOrNull(pos)

    fun duration(): Int = try {
        if (queue.isEmpty()) 0 else player.duration.coerceAtLeast(0)
    } catch (_: Exception) { 0 }

    fun position(): Int = try {
        player.currentPosition.coerceAtLeast(0)
    } catch (_: Exception) { 0 }

    fun playContext(list: List<Track>, start: Int) {
        if (list.isEmpty() || start !in list.indices) return

        context = list
        errors = 0

        if (shuffle) {
            queue = listOf(list[start]) +
                list.filterIndexed { i, _ -> i != start }.shuffled()
            pos = 0
        } else {
            queue = list
            pos = start
        }
        load()
    }

    private fun load() {
        val track = currentTrack() ?: return

        try {
            player.reset()
            player.setDataSource(app, track.uri)
            player.prepareAsync()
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
        when {
            repeat == 2 -> {
                try {
                    player.seekTo(0)
                    player.start()
                } catch (_: Exception) {}
            }
            pos + 1 < queue.size -> {
                pos++
                load()
            }
            repeat == 1 -> {
                pos = 0
                load()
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

        try {
            if (player.isPlaying) player.pause()
            else player.start()
        } catch (_: Exception) {}
        notifyChanged()
    }

    fun pause() {
        try {
            if (player.isPlaying) player.pause()
        } catch (_: Exception) {}
        notifyChanged()
    }

    fun seekTo(ms: Int) {
        try {
            player.seekTo(ms.coerceIn(0, duration()))
        } catch (_: Exception) {}
    }

    fun toggleShuffle() {
        shuffle = !shuffle
        prefs.edit().putBoolean("shuffle", shuffle).apply()

        val current = currentTrack()

        if (current != null && context.isNotEmpty()) {
            if (shuffle) {
                queue = listOf(current) +
                    context.filter { it != current }.shuffled()
                pos = 0
            } else {
                queue = context
                pos = context.indexOf(current).coerceAtLeast(0)
            }
        }
        notifyChanged()
    }

    fun cycleRepeat() {
        repeat = (repeat + 1) % 3
        prefs.edit().putInt("repeat", repeat).apply()
        notifyChanged()
    }

    // ---------------- FAVORITES ----------------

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

    // ---------------- SCANNING ----------------

    fun scan(onDone: (Int) -> Unit) {
        Thread {
            val list = ArrayList<Track>()

            try {
                app.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(
                        MediaStore.Audio.Media._ID,
                        MediaStore.Audio.Media.TITLE,
                        MediaStore.Audio.Media.ARTIST,
                        MediaStore.Audio.Media.DATA
                    ),
                    MediaStore.Audio.Media.IS_MUSIC + "!=0 AND " +
                        MediaStore.Audio.Media.DURATION + ">30000",
                    null,
                    MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC"
                )?.use { cursor ->

                    val idIndex = cursor.getColumnIndexOrThrow(
                        MediaStore.Audio.Media._ID
                    )
                    val titleIndex = cursor.getColumnIndexOrThrow(
                        MediaStore.Audio.Media.TITLE
                    )
                    val artistIndex = cursor.getColumnIndexOrThrow(
                        MediaStore.Audio.Media.ARTIST
                    )
                    val dataIndex = cursor.getColumnIndexOrThrow(
                        MediaStore.Audio.Media.DATA
                    )

                    while (cursor.moveToNext()) {
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            cursor.getLong(idIndex)
                        )

                        val artist = cursor.getString(artistIndex)
                            ?.takeIf {
                                it.isNotBlank() && it != "<unknown>"
                            } ?: "Unknown artist"

                        val path = cursor.getString(dataIndex) ?: ""
                        val folder = path.substringBeforeLast('/', "")
                            .substringAfterLast('/')
                            .ifEmpty { "Music" }

                        list.add(
                            Track(
                                uri,
                                cursor.getString(titleIndex) ?: "Track",
                                artist,
                                folder
                            )
                        )
                    }
                }
            } catch (_: Exception) {}

            main.post {
                tracks = list
                onDone(list.size)
                notifyChanged()
            }
        }.start()
    }

    // ---------------- LISTENERS ----------------

    fun addListener(l: () -> Unit) {
        if (!listeners.contains(l)) listeners.add(l)
    }

    fun removeListener(l: () -> Unit) {
        listeners.remove(l)
    }

    private fun notifyChanged() {
        listeners.toList().forEach {
            try { it() } catch (_: Exception) {}
        }
    }
}
