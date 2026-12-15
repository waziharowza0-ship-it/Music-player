package com.raju.bassplayer

import android.Manifest
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import android.content.pm.PackageManager

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

class MainActivity : ComponentActivity() {

    private class RowRef(val track: Track, val title: TextView, val heart: TextView)

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private lateinit var skin: Skin
    private var tab = 0
    private val tabNames = listOf("Songs", "Favorites", "Equalizer", "Theme")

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
        showTab(0)
        ui.post(tick)
    }

    override fun onDestroy() {
        Engine.removeListener(listener)
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---------- Permissions and scanning ----------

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
            if (tab == 0 || tab == 1) showTab(tab)
            if (n == 0) Toast.makeText(this, "No songs found", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- Helpers ----------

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

    // ---------- Layout ----------

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(skin.bg)
            setPadding(dp(14), dp(16), dp(14), dp(12))
        }

        root.addView(label("Bass Player", 22f, skin.text, true))

        tabBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabNames.forEachIndexed { i, name ->
            val t = label(name, 13f, skin.sub, true).apply {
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
            LinearLayout.LayoutParams(MATCH, 0, 1f).apply { topMargin = dp(10) }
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
        tDur = label("0:00", 11f, skin.sub).apply { gravity = Gravity.END }
        val times = LinearLayout(this).apply {
            addView(tPos, LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(tDur)
        }

        bShuffle = ctl("⇄", 18f) { Engine.toggleShuffle() }
        bPrev = ctl("⏮", 20f) { Engine.prev() }
        bPlay = ctl("▶", 26f) { Engine.toggle() }
        bNext = ctl("⏭", 20f) { Engine.next() }
        bRepeat = ctl("🔁", 18f) { Engine.cycleRepeat() }
        bFav = ctl("♡", 22f) { Engine.currentTrack()?.let { Engine.toggleFav(it) } }

        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        listOf(bShuffle, bPrev, bPlay, bNext, bRepeat, bFav).forEach {
            controls.addView(it, LinearLayout.LayoutParams(0, WRAP, 1f))
        }

        card.addView(nowTitle)
        card.addView(nowArtist)
        card.addView(seek, lp(MATCH, WRAP, 6, 0))
        card.addView(times)
        card.addView(controls, lp(MATCH, WRAP, 4, 0))
        return card
    }

    // ---------- Tabs ----------

    private fun showTab(i: Int) {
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
            0 -> songsView()
            1 -> favoritesView()
            2 -> equalizerView()
            else -> themeView()
        }
        content.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        refresh()
    }

    private fun songsView(): View {
        val col = column()
        if (Engine.tracks.isEmpty()) {
            col.addView(label("No songs found yet. Allow music access, then tap Rescan.", 13f, skin.sub))
        } else {
            col.addView(button("▶  Play all") { Engine.playContext(Engine.tracks, 0) }, lp(MATCH, WRAP, 0, 10))
        }
        col.addView(button("Rescan music") { scan() }, lp(MATCH, WRAP, 0, 10))
        Engine.tracks.forEachIndexed { i, t ->
            col.addView(songRow(t, Engine.tracks, i), lp(MATCH, WRAP, 0, 8))
        }
        return scroll(col)
    }

    private fun favoritesView(): View {
        val col = column()
        val favs = Engine.favTracks()
        if (favs.isEmpty()) {
            col.addView(label("No favorites yet. Tap ♡ next to a song to add it.", 13f, skin.sub))
        } else {
            col.addView(button("▶  Play all") { Engine.playContext(favs, 0) }, lp(MATCH, WRAP, 0, 10))
        }
        favs.forEachIndexed { i, t ->
            col.addView(songRow(t, favs, i), lp(MATCH, WRAP, 0, 8))
        }
        return scroll(col)
    }

    private fun songRow(t: Track, list: List<Track>, index: Int): View {
        val title = label(t.title, 15f, skin.text).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val artist = label(t.artist, 12f, skin.sub).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val heart = label(if (Engine.isFav(t)) "♥" else "♡", 20f, skin.accent).apply {
            setPadding(dp(12), 0, dp(8), 0)
            setOnClickListener {
                Engine.toggleFav(t)
                if (tab == 1) showTab(1)
            }
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(artist)
        }
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card, 14)
            setPadding(dp(12), dp(10), dp(4), dp(10))
            addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(heart)
            setOnClickListener { Engine.playContext(list, index) }
        }
        rows.add(RowRef(t, title, heart))
        return row
    }

    private fun equalizerView(): View {
        val col = column()
        if (Engine.eqBands() == 0) {
            col.addView(label("Equalizer is not supported on this phone.", 14f, skin.sub))
            return scroll(col)
        }

        col.addView(label("Presets", 13f, skin.sub), lp(MATCH, WRAP, 0, 6))
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        Engine.eqPresetNames().forEachIndexed { i, name ->
            val on = Engine.eqPreset() == i
            chips.addView(
                chip(name, on) {
                    Engine.usePreset(i)
                    showTab(2)
                },
                LinearLayout.LayoutParams(WRAP, WRAP).apply { setMargins(dp(4), 0, dp(4), 0) }
            )
        }
        col.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(chips)
            },
            lp(MATCH, WRAP, 0, 12)
        )

        val range = Engine.eqRange()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(skin.card, 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        for (i in 0 until Engine.eqBands()) {
            val level = Engine.eqLevel(i)
            val valueText = label(fmtDb(level), 12f, skin.sub)
            val head = LinearLayout(this).apply {
                addView(label(fmtHz(Engine.eqHz(i)), 13f, skin.text), LinearLayout.LayoutParams(0, WRAP, 1f))
                addView(valueText)
            }
            val bar = SeekBar(this).apply {
                max = range[1] - range[0]
                progress = level - range[0]
                progressTintList = ColorStateList.valueOf(skin.accent)
                thumbTintList = ColorStateList.valueOf(skin.accent)
                progressBackgroundTintList = ColorStateList.valueOf(skin.sub)
            }
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val v = p + range[0]
                        Engine.setEqBand(i, v)
                        valueText.text = fmtDb(v)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
            card.addView(head, lp(MATCH, WRAP, 8, 0))
            card.addView(bar, lp(MATCH, WRAP, 0, 4))
        }
        col.addView(card)
        col.addView(button("Reset to flat") {
            Engine.resetEq()
            showTab(2)
        }, lp(MATCH, WRAP, 12, 0))
        return scroll(col)
    }

    private fun themeView(): View {
        val col = column()
        col.addView(label("Choose a look", 13f, skin.sub), lp(MATCH, WRAP, 0, 8))
        SKINS.forEachIndexed { i, s ->
            col.addView(
                chip(s.name, s === skin) {
                    prefs.edit().putInt("skin", i).apply()
                    recreate()
                },
                lp(MATCH, WRAP, 0, 8)
            )
        }
        return scroll(col)
    }

    // ---------- Refresh ----------

    private fun refresh() {
        if (!::nowTitle.isInitialized) return
        val cur = Engine.currentTrack()
        nowTitle.text = cur?.title ?: "Choose a song"
        nowArtist.text = cur?.artist ?: "Bass Player"
        bPlay.text = if (Engine.isPlaying) "⏸" else "▶"
        bShuffle.setTextColor(if (Engine.shuffle) skin.accent else skin.sub)
        bRepeat.text = if (Engine.repeat == 2) "🔂" else "🔁"
        bRepeat.setTextColor(if (Engine.repeat == 0) skin.sub else skin.accent)
        val fav = Engine.isFav(cur)
        bFav.text = if (fav) "♥" else "♡"
        bFav.setTextColor(if (fav) skin.accent else skin.sub)
        for (r in rows) {
            r.heart.text = if (Engine.isFav(r.track)) "♥" else "♡"
            r.title.setTextColor(if (r.track == cur) skin.accent else skin.text)
        }
    }
}
