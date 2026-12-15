package com.raju.bassplayer

import android.content.ContentUris
import android.content.Context
import android.content.SharedPreferences
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast

data class Track(val uri: Uri, val title: String, val artist: String, val folder: String)

object Engine {
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var player: MediaPlayer
    private var eq: Equalizer? = null
    private val main = Handler(Looper.getMainLooper())
    private val listeners = ArrayList<() -> Unit>()

    var tracks: List<Track> = emptyList()
        private set

    private var context: List<Track> = emptyList()
    private var queue: List<Track> = emptyList()
    private var pos = -1
    private var errors = 0

    var repeat = 0          // 0 = off, 1 = all, 2 = one
        private set
    var shuffle = false
        private set

    val isPlaying: Boolean
        get() = try { player.isPlaying } catch (e: Exception) { false }

    fun init(c: Context) {
        if (::app.isInitialized) return
        app = c.applicationContext
        prefs = app.getSharedPreferences("bp", Context.MODE_PRIVATE)
        repeat = prefs.getInt("repeat", 0)
        shuffle = prefs.getBoolean("shuffle", false)

        player = MediaPlayer()
        player.setOnPreparedListener {
            errors = 0
            it.start()
            notifyChanged()
        }
        player.setOnCompletionListener { onCompletion() }
        player.setOnErrorListener { _, _, _ ->
            skipOnError()
            true
        }
        setupEq()
    }

    // ---------- Equalizer ----------

    private fun setupEq() {
        try {
            val e = Equalizer(0, player.audioSessionId)
            e.enabled = true
            eq = e
            val preset = prefs.getInt("preset", -1)
            if (preset >= 0 && preset < e.numberOfPresets.toInt()) {
                e.usePreset(preset.toShort())
            } else {
                val r = e.bandLevelRange
                for (b in 0 until e.numberOfBands.toInt()) {
                    val lvl = prefs.getInt("band$b", 0).coerceIn(r[0].toInt(), r[1].toInt())
                    e.setBandLevel(b.toShort(), lvl.toShort())
                }
            }
        } catch (ex: Exception) {
            eq = null
        }
    }

    fun eqBands(): Int = eq?.numberOfBands?.toInt() ?: 0

    fun eqHz(i: Int): Int = (eq?.getCenterFreq(i.toShort()) ?: 0) / 1000

    fun eqLevel(i: Int): Int = eq?.getBandLevel(i.toShort())?.toInt() ?: 0

    fun eqRange(): IntArray {
        val e = eq ?: return intArrayOf(0, 0)
        val r = e.bandLevelRange
        return intArrayOf(r[0].toInt(), r[1].toInt())
    }

    fun eqPresetNames(): List<String> {
        val e = eq ?: return emptyList()
        return (0 until e.numberOfPresets.toInt()).map { e.getPresetName(it.toShort()) }
    }

    fun eqPreset(): Int = prefs.getInt("preset", -1)

    fun setEqBand(i: Int, level: Int) {
        val e = eq ?: return
        val r = eqRange()
        val v = level.coerceIn(r[0], r[1])
        e.setBandLevel(i.toShort(), v.toShort())
        prefs.edit().putInt("band$i", v).putInt("preset", -1).apply()
    }

    fun usePreset(i: Int) {
        val e = eq ?: return
        e.usePreset(i.toShort())
        val ed = prefs.edit().putInt("preset", i)
        for (b in 0 until e.numberOfBands.toInt()) {
            ed.putInt("band$b", e.getBandLevel(b.toShort()).toInt())
        }
        ed.apply()
    }

    fun resetEq() {
        for (b in 0 until eqBands()) setEqBand(b, 0)
    }

    // ---------- Playback ----------

    fun currentTrack(): Track? = queue.getOrNull(pos)

    fun duration(): Int = try {
        if (queue.isEmpty()) 0 else player.duration.coerceAtLeast(0)
    } catch (e: Exception) { 0 }

    fun position(): Int = try { player.currentPosition } catch (e: Exception) { 0 }

    fun playContext(list: List<Track>, start: Int) {
        if (list.isEmpty()) return
        context = list
        errors = 0
        if (shuffle) {
            queue = listOf(list[start]) + list.filterIndexed { i, _ -> i != start }.shuffled()
            pos = 0
        } else {
            queue = list
            pos = start
        }
        load()
    }

    private fun load() {
        val t = currentTrack()
        if (t != null) {
            try {
                player.reset()
                player.setDataSource(app, t.uri)
                player.prepareAsync()
            } catch (e: Exception) {
                skipOnError()
            }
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
            Toast.makeText(app, "Can't play a file, skipping", Toast.LENGTH_SHORT).show()
            next()
        }
    }

    private fun onCompletion() {
        when {
            repeat == 2 -> {
                player.seekTo(0)
                player.start()
            }
            pos + 1 < queue.size -> {
                pos++
                load()
            }
            repeat == 1 -> {
                pos = 0
                load()
            }
            else -> {}
        }
        notifyChanged()
    }

    fun next() {
        if (queue.isEmpty()) return
        pos = if (pos + 1 < queue.size) pos + 1 else 0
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
        load()
    }

    fun toggle() {
        if (queue.isEmpty()) return
        try {
            if (player.isPlaying) player.pause() else player.start()
        } catch (e: Exception) {}
        notifyChanged()
    }

    fun pause() {
        try { if (player.isPlaying) player.pause() } catch (e: Exception) {}
        notifyChanged()
    }

    fun seekTo(ms: Int) {
        try { player.seekTo(ms) } catch (e: Exception) {}
    }

    fun toggleShuffle() {
        shuffle = !shuffle
        prefs.edit().putBoolean("shuffle", shuffle).apply()
        val cur = currentTrack()
        if (cur != null && context.isNotEmpty()) {
            if (shuffle) {
                queue = listOf(cur) + context.filter { it != cur }.shuffled()
                pos = 0
            } else {
                queue = context
                pos = context.indexOf(cur).coerceAtLeast(0)
            }
        }
        notifyChanged()
    }

    fun cycleRepeat() {
        repeat = (repeat + 1) % 3
        prefs.edit().putInt("repeat", repeat).apply()
        notifyChanged()
    }

    // ---------- Favorites ----------

    private fun favKeys(): MutableSet<String> =
        HashSet(prefs.getStringSet("favs", emptySet()) ?: emptySet())

    fun isFav(t: Track?): Boolean = t != null && favKeys().contains(t.uri.toString())

    fun toggleFav(t: Track) {
        val s = favKeys()
        val k = t.uri.toString()
        if (!s.remove(k)) s.add(k)
        prefs.edit().putStringSet("favs", s).apply()
        notifyChanged()
    }

    fun favTracks(): List<Track> {
        val s = favKeys()
        return tracks.filter { s.contains(it.uri.toString()) }
    }

    // ---------- Scanning ----------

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
                )?.use { c ->
                    val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val iData = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                    while (c.moveToNext()) {
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, c.getLong(iId)
                        )
                        val artist = c.getString(iArtist)
                            ?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown artist"
                        val path = c.getString(iData) ?: ""
                        val folder = path.substringBeforeLast('/', "")
                            .substringAfterLast('/')
                            .ifEmpty { "Music" }
                        list.add(Track(uri, c.getString(iTitle) ?: "Track", artist, folder))
                    }
                }
            } catch (e: Exception) {}
            main.post {
                tracks = list
                onDone(list.size)
                notifyChanged()
            }
        }.start()
    }

    // ---------- Listeners ----------

    fun addListener(l: () -> Unit) { listeners.add(l) }

    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    private fun notifyChanged() {
        listeners.toList().forEach { it() }
    }
}
