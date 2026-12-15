
package com.raju.bassplayer

import android.Manifest
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.animation.ObjectAnimator
import android.view.animation.LinearInterpolator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

private const val TAB_SONGS = 0
private const val TAB_FOLDERS = 1
private const val TAB_FAV = 2
private const val TAB_EQ = 3
private const val TAB_THEME = 4

class MainActivity : ComponentActivity() {

    private class RowRef(val track: Track, val title: TextView, val heart: TextView)

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private lateinit var skin: Skin
    private var tab = TAB_SONGS
    private var openFolder: String? = null
    private val tabNames = listOf("Songs", "Folders", "Favorites", "Equalizer", "Theme")

    private lateinit var tabBar: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var nowTitle: TextView
    private lateinit var nowArtist: TextView
    private lateinit var seek: SeekBar
    private lateinit var tPos: TextView
    private lateinit var tDur: TextView
    private lateinit var bShuffle: TextView
    private lateinit var bPrev: TextView
    private lateinit var bPlay: TextView
    private lateinit var bNext: TextView
    private lateinit var bRepeat: TextView
    private lateinit var bFav: TextView

    private var dragging = false
    private var detailDragging = false
    private var detailSeek: SeekBar? = null
    private var detailTitle: TextView? = null
    private var detailArtist: TextView? = null
    private var detailPlay: TextView? = null
    private var detailShuffle: TextView? = null
    private var detailRepeat: TextView? = null
    private var detailFav: TextView? = null
    private var discAnimator: ObjectAnimator? = null

    private val rows = ArrayList<RowRef>()
    private val listener: () -> Unit = { refresh() }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { scan() }

    private val tick = object : Runnable {
        override fun run() {
            if (!dragging) {
                val d = Engine.duration()
                val p = Engine.position()
                seek.max = d.coerceAtLeast(1)
                seek.progress = p.coerceIn(0, d.coerceAtLeast(1))
                tPos.text = fmt(p)
                tDur.text = fmt(d)

                detailSeek?.let { bar ->
                    if (!detailDragging) {
                        bar.max = d.coerceAtLeast(1)
                        bar.progress = p.coerceIn(0, d.coerceAtLeast(1))
                    }
                }
            }
            ui.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Engine.init(this)
        prefs = getSharedPreferences("ui", MODE_PRIVATE)
        skin = SKINS[prefs.getInt("skin", 0).coerceIn(0, SKINS.size - 1)]
        buildUi()
        Engine.addListener(listener)
        askPermissions()
        showTab(TAB_SONGS)
        ui.post(tick)
    }

    override fun onDestroy() {
        Engine.removeListener(listener)
        ui.removeCallbacksAndMessages(null)
        discAnimator?.cancel()
        super.onDestroy()
    }

    override fun onBackPressed() {
        if (detailSeek != null) {
            detailSeek = null
            discAnimator?.cancel()
            discAnimator = null
            showTab(tab)
        } else if (tab == TAB_FOLDERS && openFolder != null) {
            openFolder = null
            showTab(TAB_FOLDERS)
        } else {
            super.onBackPressed()
        }
    }

    private fun audioPerm(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun askPermissions() {
        val need = ArrayList<String>()
        need.add(audioPerm())
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = need.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) scan() else permLauncher.launch(missing.toTypedArray())
    }

    private fun scan() {
        Engine.scan { n ->
            showTab(tab)
            if (n == 0) Toast.makeText(this, "No songs found", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, r: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r).toFloat()
    }

    private fun label(t: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = t
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
        }

    private fun lp(w: Int, h: Int, top: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        }

    private fun fmt(ms: Int): String =
        "${ms / 60000}:${((ms / 1000) % 60).toString().padStart(2, '0')}"

    private fun fmtDb(mb: Int): String = String.format("%+.1f dB", mb / 100f)

    private fun fmtHz(hz: Int): String = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"

    private fun column(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 0, 0, dp(8))
    }

    private fun scroll(v: View): View = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        addView(v)
    }

    private fun button(t: String, onTap: () -> Unit): TextView =
        label(t, 14f, skin.bg, true).apply {
            gravity = Gravity.CENTER
            background = rounded(skin.accent, 14)
            setPadding(0, dp(12), 0, dp(12))
            setOnClickListener { onTap() }
        }

    private fun chip(t: String, on: Boolean, onTap: () -> Unit): TextView =
        label(t, 13f, if (on) skin.bg else skin.text, true).apply {
            gravity = Gravity.CENTER
            background = rounded(if (on) skin.accent else skin.card, 14)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener { onTap() }
        }

    private fun ctl(glyph: String, size: Float, onTap: () -> Unit): TextView =
        label(glyph, size, skin.text, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(10))
            setOnClickListener { onTap() }
        }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(skin.bg)
            setPadding(dp(14), dp(16), dp(14), dp(12))
        }

        root.addView(label("Bass Player", 22f, skin.text, true))

        tabBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabNames.forEachIndexed { i, name ->
            val t = label(name, 12f, skin.sub, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener { showTab(i) }
            }
            tabBar.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        }

        root.addView(tabBar, lp(MATCH, WRAP, 12, 0))

        content = FrameLayout(this)
        root.addView(
            content,
            LinearLayout.LayoutParams(MATCH, 0, 1f).apply {
                topMargin = dp(10)
            }
        )

        root.addView(buildPlayer(), lp(MATCH, WRAP, 10, 0))
        setContentView(root)
    }

    private fun buildPlayer(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(skin.card, 18)
            setPadding(dp(14), dp(12), dp(14), dp(10))
        }

        nowTitle = label("Choose a song", 16f, skin.text, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        nowArtist = label("Bass Player", 12f, skin.sub).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        seek = SeekBar(this).apply {
            progressTintList = ColorStateList.valueOf(skin.accent)
            thumbTintList = ColorStateList.valueOf(skin.accent)
            progressBackgroundTintList = ColorStateList.valueOf(skin.sub)
        }

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) tPos.text = fmt(p)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) { dragging = true }
            override fun onStopTrackingTouch(sb: SeekBar?) {
                Engine.seekTo(sb?.progress ?: 0)
                dragging = false
            }
        })

        tPos = label("0:00", 11f, skin.sub)
        tDur = label("0:00", 11f, skin.sub).apply {
            gravity = Gravity.END
        }

        val times = LinearLayout(this).apply {
            addView(tPos, LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(tDur)
        }

        bShuffle = ctl("⇄", 18f) { Engine.toggleShuffle() }
        bPrev = ctl("⏮", 20f) { Engine.prev() }
        bPlay = ctl("▶", 26f) { Engine.toggle() }
        bNext = ctl("⏭", 20f) { Engine.next() }
        bRepeat = ctl("🔁", 18f) { Engine.cycleRepeat() }
        bFav = ctl("♡", 22f) {
            Engine.currentTrack()?.let { Engine.toggleFav(it) }
        }

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
        }

        listOf(bShuffle, bPrev, bPlay, bNext, bRepeat, bFav).forEach {
            controls.addView(it, LinearLayout.LayoutParams(0, WRAP, 1f))
        }

        card.addView(nowTitle)
        card.addView(nowArtist)
        card.addView(seek, lp(MATCH, WRAP, 6, 0))
        card.addView(times)
        card.addView(controls, lp(MATCH, WRAP, 4, 0))

        card.setOnClickListener { openNowPlaying() }
        nowTitle.setOnClickListener { openNowPlaying() }
        nowArtist.setOnClickListener { openNowPlaying() }

        return card
    }

    private fun showTab(i: Int) {
        detailSeek = null
        discAnimator?.cancel()
        discAnimator = null
        detailTitle = null
        detailArtist = null
        detailPlay = null
        detailShuffle = null
        detailRepeat = null
        detailFav = null

        if (i != tab) openFolder = null
        tab = i

        for (k in 0 until tabBar.childCount) {
            val t = tabBar.getChildAt(k) as TextView
            val on = k == i
            t.setTextColor(if (on) skin.bg else skin.sub)
            t.background = if (on) rounded(skin.accent, 14) else null
        }

        content.removeAllViews()
        rows.clear()

        val v = when (i) {
            TAB_SONGS -> songsView()
            TAB_FOLDERS -> foldersView()
            TAB_FAV -> favoritesView()
            TAB_EQ -> equalizerView()
            else -> themeView()
        }

        content.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        refresh()
    }

    private fun openNowPlaying() {
        val track = Engine.currentTrack()
        if (track == null) {
            Toast.makeText(this, "Choose a song first", Toast.LENGTH_SHORT).show()
            return
        }

        discAnimator?.cancel()
        content.removeAllViews()
        rows.clear()
        content.addView(nowPlayingView(), FrameLayout.LayoutParams(MATCH, MATCH))
        refresh()
    }

    private fun embeddedArtwork(track: Track): android.graphics.Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, track.uri)
            val bytes = retriever.embeddedPicture
            if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size) else null
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun nowPlayingView(): View {
        val track = Engine.currentTrack()

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = rounded(skin.bg, 20)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        val back = label("‹   BACK TO LIBRARY", 13f, skin.accent, true).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(8), 0, dp(8))
            setOnClickListener {
                detailSeek = null
                discAnimator?.cancel()
                discAnimator = null
                showTab(tab)
            }
        }

        outer.addView(back, lp(MATCH, WRAP, 0, 4))

        outer.addView(label("NOW PLAYING", 11f, skin.sub, true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.18f
        }, lp(MATCH, WRAP, 0, 10))

        val disc = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(skin.card)
                setStroke(dp(5), skin.accent)
            }
            clipToOutline = true
            elevation = dp(8).toFloat()
        }

        val art = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(skin.card)
            }
            clipToOutline = true

            val bitmap = track?.let { embeddedArtwork(it) }
            if (bitmap != null) setImageBitmap(bitmap)
        }

        disc.addView(art, FrameLayout.LayoutParams(MATCH, MATCH))

        if (art.drawable == null) {
            disc.addView(
                label("♫", 76f, skin.accent, true).apply {
                    gravity = Gravity.CENTER
                },
                FrameLayout.LayoutParams(MATCH, MATCH)
            )
        }

        val side = (resources.displayMetrics.widthPixels - dp(100))
            .coerceAtMost(dp(270))

        outer.addView(
            disc,
            LinearLayout.LayoutParams(side, side).apply {
                topMargin = dp(8)
                bottomMargin = dp(22)
            }
        )

        discAnimator = ObjectAnimator.ofFloat(
            disc,
            View.ROTATION,
            0f,
            360f
        ).apply {
            duration = 16000L
            repeatCount = ObjectAnimator.INFINITE
            interpolator = LinearInterpolator()
            if (Engine.isPlaying) start()
        }

        detailTitle = label(
            track?.title ?: "Choose a song",
            20f,
            skin.text,
            true
        ).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        detailArtist = label(
            track?.artist ?: "Bass Player",
            14f,
            skin.sub
        ).apply {
            gravity = Gravity.CENTER
            maxLines = 1
        }

        outer.addView(detailTitle, lp(MATCH, WRAP, 0, 4))
        outer.addView(detailArtist, lp(MATCH, WRAP, 0, 12))

        val progress = SeekBar(this).apply {
            progressTintList = ColorStateList.valueOf(skin.accent)
            thumbTintList = ColorStateList.valueOf(skin.accent)
            max = Engine.duration().coerceAtLeast(1)
            progress = Engine.position().coerceIn(0, max)
        }

        detailSeek = progress

        progress.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    sb: SeekBar?,
                    p: Int,
                    fromUser: Boolean
                ) {
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {
                    detailDragging = true
                }

                override fun onStopTrackingTouch(sb: SeekBar?) {
                    Engine.seekTo(sb?.progress ?: 0)
                    detailDragging = false
                }
            }
        )

        outer.addView(progress, lp(MATCH, WRAP, 0, 12))

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            weightSum = 5f
        }

        detailShuffle = ctl("⇄", 20f) {
            Engine.toggleShuffle()
        }

        val prev = ctl("⏮", 27f) {
            Engine.prev()
        }

        detailPlay = ctl("▶", 36f) {
            Engine.toggle()
        }

        val next = ctl("⏭", 27f) {
            Engine.next()
        }

        detailRepeat = ctl("↻", 20f) {
            Engine.cycleRepeat()
        }

        listOf(
            detailShuffle!!,
            prev,
            detailPlay!!,
            next,
            detailRepeat!!
        ).forEach {
            controls.addView(it, LinearLayout.LayoutParams(0, WRAP, 1f))
        }

        outer.addView(controls, lp(MATCH, WRAP, 0, 4))

        detailFav = label(
            "♡  Add to Favorites",
            14f,
            skin.accent,
            true
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(12), dp(12), dp(12))

            setOnClickListener {
                Engine.currentTrack()?.let { Engine.toggleFav(it) }
                refresh()
            }
        }

        outer.addView(detailFav, lp(MATCH, WRAP, 4, 0))

        return outer
    }

    private fun songsView(): View {
        val col = column()

        if (Engine.tracks.isEmpty()) {
            col.addView(
                label(
                    "No songs found yet. Allow music access, then tap Rescan.",
                    13f,
                    skin.sub
                )
            )
        } else {
            col.addView(
                button("▶  Play all") {
                    Engine.playContext(Engine.tracks, 0)
                },
                lp(MATCH, WRAP, 0, 10)
            )
        }

        col.addView(
            button("Rescan music") { scan() },
            lp(MATCH, WRAP, 0, 10)
        )

        Engine.tracks.forEachIndexed { i, t ->
            col.addView(
                songRow(t, Engine.tracks, i),
                lp(MATCH, WRAP, 0, 8)
            )
        }

        return scroll(col)
    }

    private fun foldersView(): View {
        val col = column()
        val open = openFolder

        if (open == null) {
            val groups = Engine.tracks.groupBy { it.folder }

            if (groups.isEmpty()) {
                col.addView(
                    label(
                        "No folders yet. Allow music access, then tap Rescan in Songs.",
                        13f,
                        skin.sub
                    )
                )
            }

            groups.keys.sortedBy { it.lowercase() }.forEach { name ->
                col.addView(
                    folderRow(name, groups[name]?.size ?: 0),
                    lp(MATCH, WRAP, 0, 8)
                )
            }
        } else {
            val list = Engine.tracks.filter { it.folder == open }

            col.addView(
                label("←  Back to folders", 14f, skin.accent, true).apply {
                    setPadding(0, dp(4), 0, dp(10))
                    setOnClickListener {
                        openFolder = null
                        showTab(TAB_FOLDERS)
                    }
                }
            )

            col.addView(
                label("📁  $open", 16f, skin.text, true),
                lp(MATCH, WRAP, 0, 8)
            )

            if (list.isNotEmpty()) {
                col.addView(
                    button("▶  Play all") {
                        Engine.playContext(list, 0)
                    },
                    lp(MATCH, WRAP, 0, 10)
                )
            }

            list.forEachIndexed { i, t ->
                col.addView(
                    songRow(t, list, i),
                    lp(MATCH, WRAP, 0, 8)
                )
            }
        }

        return scroll(col)
    }

    private fun folderRow(name: String, count: Int): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card, 14)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        info.addView(label("📁  $name", 15f, skin.text, true))
        info.addView(label("$count songs", 12f, skin.sub))

        row.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(label("›", 24f, skin.accent, true))

        row.setOnClickListener {
            openFolder = name
            showTab(TAB_FOLDERS)
        }

        return row
    }

    private fun songRow(
        track: Track,
        list: List<Track>,
        index: Int
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card, 14)
            setPadding(dp(12), dp(10), dp(10), dp(10))
        }

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val title = label(track.title, 14f, skin.text, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        val artist = label(track.artist, 12f, skin.sub).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        info.addView(title)
        info.addView(artist)

        val heart = label(
            if (Engine.isFav(track)) "♥" else "♡",
            23f,
            skin.accent,
            true
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(6), dp(6))

            setOnClickListener {
                Engine.toggleFav(track)
                refresh()
            }
        }

        row.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(heart)

        rows.add(RowRef(track, title, heart))

        row.setOnClickListener {
            Engine.playContext(list, index)
            refresh()
        }

        return row
    }

    private fun favoritesView(): View {
        val col = column()
        val favs = Engine.favTracks()

        col.addView(
            label("Your Favorites", 18f, skin.text, true),
            lp(MATCH, WRAP, 0, 12)
        )

        if (favs.isEmpty()) {
            col.addView(
                label(
                    "No favorite songs yet. Tap ♡ beside a song to add it.",
                    13f,
                    skin.sub
                )
            )
        } else {
            col.addView(
                button("▶  Play favorites") {
                    Engine.playContext(favs, 0)
                },
                lp(MATCH, WRAP, 0, 12)
            )

            favs.forEachIndexed { i, track ->
                col.addView(
                    songRow(track, favs, i),
                    lp(MATCH, WRAP, 0, 8)
                )
            }
        }

        return scroll(col)
    }

    private fun equalizerView(): View {
        val col = column()

        col.addView(
            label("Equalizer", 20f, skin.text, true),
            lp(MATCH, WRAP, 0, 8)
        )

        val presets = Engine.eqPresetNames()

        if (Engine.eqBands() == 0) {
            col.addView(
                label(
                    "Equalizer is not available on this device.",
                    13f,
                    skin.sub
                )
            )
            return scroll(col)
        }

        col.addView(
            label("Presets", 14f, skin.sub, true),
            lp(MATCH, WRAP, 0, 8)
        )

        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val presetScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(presetRow)
        }

        presets.forEachIndexed { index, name ->
            presetRow.addView(
                chip(name, Engine.eqPreset() == index) {
                    Engine.usePreset(index)
                    showTab(TAB_EQ)
                },
                LinearLayout.LayoutParams(WRAP, WRAP).apply {
                    rightMargin = dp(8)
                }
            )
        }

        col.addView(presetScroll, lp(MATCH, WRAP, 0, 14))

        val range = Engine.eqRange()

        for (i in 0 until Engine.eqBands()) {
            val hz = Engine.eqHz(i)

            col.addView(
                label(fmtHz(hz), 13f, skin.text, true),
                lp(MATCH, WRAP, 6, 0)
            )

            val value = label(
                fmtDb(Engine.eqLevel(i)),
                11f,
                skin.sub
            )

            val seekBar = SeekBar(this).apply {
                max = (range[1] - range[0]).coerceAtLeast(1)
                progress = Engine.eqLevel(i) - range[0]
                progressTintList = ColorStateList.valueOf(skin.accent)
                thumbTintList = ColorStateList.valueOf(skin.accent)
            }

            seekBar.setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        sb: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        val level = progress + range[0]
                        value.text = fmtDb(level)
                        if (fromUser) Engine.setEqBand(i, level)
                    }

                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                }
            )

            col.addView(value)
            col.addView(seekBar, lp(MATCH, WRAP, 0, 4))
        }

        col.addView(
            button("Reset Equalizer") {
                Engine.resetEq()
                showTab(TAB_EQ)
            },
            lp(MATCH, WRAP, 14, 8)
        )

        return scroll(col)
    }

    private fun themeView(): View {
        val col = column()

        col.addView(
            label("Choose Theme", 20f, skin.text, true),
            lp(MATCH, WRAP, 0, 14)
        )

        SKINS.forEachIndexed { index, item ->
            val selected = skin.name == item.name

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(item.card, 14)
                setPadding(dp(14), dp(14), dp(14), dp(14))
            }

            val name = label(item.name, 15f, item.text, true)
            row.addView(name, LinearLayout.LayoutParams(0, WRAP, 1f))

            row.addView(
                label(if (selected) "✓" else "○", 20f, item.accent, true)
            )

            row.setOnClickListener {
                prefs.edit().putInt("skin", index).apply()
                skin = item
                buildUi()
                showTab(TAB_THEME)
            }

            col.addView(row, lp(MATCH, WRAP, 0, 10))
        }

        return scroll(col)
    }

    private fun refresh() {
        if (!::nowTitle.isInitialized) return

        val track = Engine.currentTrack()

        nowTitle.text = track?.title ?: "Choose a song"
        nowArtist.text = track?.artist ?: "Bass Player"

        bPlay.text = if (Engine.isPlaying) "Ⅱ" else "▶"

        bShuffle.setTextColor(
            if (Engine.shuffle) skin.accent else skin.text
        )

        bRepeat.text = when (Engine.repeat) {
            1 -> "🔁"
            2 -> "🔂"
            else -> "↻"
        }

        bRepeat.setTextColor(
            if (Engine.repeat == 0) skin.text else skin.accent
        )

        bFav.text = if (Engine.isFav(track)) "♥" else "♡"

        detailTitle?.text = track?.title ?: "Choose a song"
        detailArtist?.text = track?.artist ?: "Bass Player"
        detailPlay?.text = if (Engine.isPlaying) "Ⅱ" else "▶"

        detailShuffle?.setTextColor(
            if (Engine.shuffle) skin.accent else skin.text
        )

        detailRepeat?.text = when (Engine.repeat) {
            1 -> "🔁"
            2 -> "🔂"
            else -> "↻"
        }

        detailRepeat?.setTextColor(
            if (Engine.repeat == 0) skin.text else skin.accent
        )

        detailFav?.text = if (Engine.isFav(track)) {
            "♥  Added to Favorites"
        } else {
            "♡  Add to Favorites"
        }

        if (detailSeek != null) {
            if (Engine.isPlaying && discAnimator?.isRunning != true) {
                discAnimator?.start()
            }

            if (!Engine.isPlaying && discAnimator?.isRunning == true) {
                discAnimator?.pause()
            }
        }

        rows.forEach { item ->
            item.heart.text =
                if (Engine.isFav(item.track)) "♥" else "♡"
        }
    }
}
