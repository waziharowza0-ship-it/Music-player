package com.raju.bassplayer

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

class MainActivity : ComponentActivity() {

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var skin: Skin
    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var root: LinearLayout
    private lateinit var content: FrameLayout

    private lateinit var nowTitle: TextView
    private lateinit var nowArtist: TextView
    private lateinit var bPlay: TextView
    private lateinit var bShuffle: TextView
    private lateinit var bRepeat: TextView
    private lateinit var bFav: TextView

    private var tab = 0
    private val tabButtons = mutableListOf<TextView>()
    private var folder: String? = null
    private var showingNowPlaying = false
    private var displayedUri: String? = null
    private var showingLibrary = false

    private data class ScreenState(
        val tab: Int,
        val folder: String?,
        val library: Boolean,
        val nowPlaying: Boolean
    )

    private val screenHistory = java.util.ArrayDeque<ScreenState>()
    private var restoringScreen = false

    private fun rememberScreen() {
        if (restoringScreen || !::content.isInitialized) return

        screenHistory.addLast(
            ScreenState(tab, folder, showingLibrary, showingNowPlaying)
        )

        if (screenHistory.size > 40) screenHistory.removeFirst()
    }

    private fun goBackToPreviousScreen(): Boolean {
        if (screenHistory.isEmpty()) return false

        val previous = screenHistory.removeLast()
        restoringScreen = true
        folder = previous.folder

        when {
            previous.nowPlaying -> {
                showingLibrary = false
                showingNowPlaying = false
                openNowPlaying()
            }
            previous.library -> showLibrary()
            else -> showTab(previous.tab)
        }

        restoringScreen = false
        return true
    }

    private var largeDeck: DeckAnimationView? = null
    private var liveVisualizer: LiveVisualizerView? = null
    private var homeLiveVisualizer: LiveVisualizerView? = null
    private var miniDeck: DeckAnimationView? = null
    private var miniDiscContainer: FrameLayout? = null
    private var miniDisplayedUri: String? = null
    private var miniAnimationStyle = 0

    private val miniStyles = listOf(
        "Vinyl Disc", "Mirror CD", "Cassette", "Reel Tape",
        "Neon Disc", "Aurora Disc", "Hologram Disc",
        "Pulse Ring Disc", "Rainbow Disc", "Galaxy Disc",
        "Crystal Disc", "Minimal Disc"
    )

    private var detailSeek: SeekBar? = null
    private var timeCurrent: TextView? = null
    private var timeTotal: TextView? = null
    private var detailPlay: TextView? = null
    private var detailTitle: TextView? = null
    private var detailArtist: TextView? = null
    private var detailFav: TextView? = null
    private var detailShuffle: TextView? = null
    private var detailRepeat: TextView? = null
    private var dragging = false

    private val listener: () -> Unit = { refresh() }

    private val permissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { scan() }

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density).toInt()

    private fun lp(
        w: Int,
        h: Int,
        top: Int = 0,
        bottom: Int = 0
    ) = LinearLayout.LayoutParams(w, h).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
    }

    private fun rounded(color: Int, radius: Int = 14) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun label(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(null, Typeface.BOLD)
    }

    private fun button(
        value: String,
        action: () -> Unit
    ) = label(value, 14f, skin.bg, true).apply {
        gravity = Gravity.CENTER
        background = rounded(skin.accent)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        setOnClickListener { action() }
    }

    private fun control(
        value: String,
        size: Float = 22f,
        action: () -> Unit
    ) = label(value, size, skin.text, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(10), dp(8), dp(10))
        setOnClickListener { action() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Engine.init(this)
        prefs = getSharedPreferences("ui", MODE_PRIVATE)

        skin = SKINS[
            prefs.getInt("skin", 0).coerceIn(0, SKINS.size - 1)
        ]

        miniAnimationStyle = prefs.getInt(
            "mini_animation_style", 0
        ).coerceIn(0, 11)

        buildUi()
        Engine.addListener(listener)
        askPermissions()
        showTab(0)
        ui.post(ticker)
    }

    override fun onDestroy() {
        Engine.removeListener(listener)
        ui.removeCallbacksAndMessages(null)

        largeDeck?.setPlaying(false)
        miniDeck?.setPlaying(false)
        homeLiveVisualizer?.setPlaying(false)
        liveVisualizer?.setPlaying(false)

        largeDeck = null
        miniDeck = null
        homeLiveVisualizer = null
        liveVisualizer = null
        miniDiscContainer = null

        super.onDestroy()
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        when {
            goBackToPreviousScreen() -> Unit

            folder != null && !showingLibrary && !showingNowPlaying -> {
                folder = null
                showTab(1)
            }

            showingNowPlaying -> closeNowPlaying()

            showingLibrary -> {
                showingLibrary = false
                showTab(0)
            }

            tab != 0 -> {
                showTab(0)
                screenHistory.clear()
            }

            else -> super.onBackPressed()
        }
    }

    private fun askPermissions() {
        val permissions = mutableListOf<String>()

        permissions.add(
            if (Build.VERSION.SDK_INT >= 33)
                Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE
        )

        permissions.add(Manifest.permission.RECORD_AUDIO)

        if (Build.VERSION.SDK_INT >= 33) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) !=
                PackageManager.PERMISSION_GRANTED
        }

        if (missing.isEmpty()) {
            scan()
        } else {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun scan() {
        Engine.scan {
            if (!showingNowPlaying) {
                if (showingLibrary) showLibrary()
                else showTab(tab)
            }

            if (it == 0) {
                Toast.makeText(
                    this, "No songs found", Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(skin.bg)
            setPadding(dp(14), dp(16), dp(14), dp(12))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(
            label("MUSIC PLAYER", 23f, skin.text, true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        header.addView(
            button("☷ CONTROL CENTER") {
                showSettingsMenu()
            }
        )

        root.addView(header, lp(MATCH, WRAP, 0, 12))

        content = FrameLayout(this)
        root.addView(
            content,
            LinearLayout.LayoutParams(MATCH, 0, 1f)
        )

        root.addView(buildPlayer(), lp(MATCH, WRAP, 6))
        setContentView(root)
    }

    private fun showSettingsMenu() {
        val popup = PopupMenu(this, root.getChildAt(0))

        listOf(
            "Music Library",
            "Scan Music",
            "Visualization & Disc Animation",
            "Audio & Equalizer",
            "Look & Feel / Theme",
            "Playback Controls",
            "Audio Output",
            "About"
        ).forEach { popup.menu.add(it) }

        popup.setOnMenuItemClickListener {
            when (it.title.toString()) {
                "Music Library" -> {
                    rememberScreen()
                    showLibrary()
                }

                "Scan Music" -> scan()

                "Visualization & Disc Animation" -> {
                    rememberScreen()
                    showVisualization()
                }

                "Audio & Equalizer" -> {
                    rememberScreen()
                    showTab(3)
                }

                "Look & Feel / Theme" -> {
                    rememberScreen()
                    showTab(4)
                }

                "Playback Controls" -> {
                    rememberScreen()
                    openNowPlaying()
                }

                "Audio Output" -> AlertDialog.Builder(this)
                    .setTitle("Audio Output")
                    .setMessage(
                        "Audio output is managed by Android. " +
                            "Connect Bluetooth or wired audio using phone settings."
                    )
                    .setPositiveButton("OK", null).show()

                "About" -> AlertDialog.Builder(this)
                    .setTitle("MUSIC PLAYER")
                    .setMessage("Version 2.0\nCreated by RAJU")
                    .setPositiveButton("OK", null).show()
            }
            true
        }

        popup.show()
    }

    private fun showLibrary() {
        showingLibrary = true
        showingNowPlaying = false
        folder = null

        largeDeck?.setPlaying(false)
        largeDeck = null
        content.removeAllViews()

        val col = column()

        col.addView(
            label("MUSIC LIBRARY", 22f, skin.text, true),
            lp(MATCH, WRAP, 0, 14)
        )

        val choices = listOf(
            "♫  SONGS" to 0,
            "▣  FOLDERS" to 1,
            "♥  FAVORITES" to 2
        )

        choices.forEach { (name, index) ->
            col.addView(
                button(name) {
                    rememberScreen()
                    showingLibrary = false
                    showTab(index)
                },
                lp(MATCH, WRAP, 0, 10)
            )
        }

        col.addView(
            button("＋  SCAN MUSIC") { scan() },
            lp(MATCH, WRAP, 0, 10)
        )

        content.addView(
            scroll(col),
            FrameLayout.LayoutParams(MATCH, MATCH)
        )
    }
        private fun showVisualization() {
        showingLibrary = false
        showingNowPlaying = false
        liveVisualizer?.setPlaying(false)
        liveVisualizer = null
        content.removeAllViews()

        val liveMode = prefs.getBoolean("live_visualization_mode", false)
        val selectedLiveStyle = prefs.getInt("live_visualizer_style", 0)
            .coerceIn(0, 11)

        val liveStyles = listOf(
            "Circular Spectrum", "Equalizer Bars", "Mirror Spectrum",
            "Waveform", "Radial Energy", "Neon Rings",
            "Particle Orbit", "Spectrum Glow", "Dual Wave",
            "Laser Lines", "Star Burst", "Pulse Rings"
        )

        val col = column()

        col.addView(
            label("VISUALIZATION STUDIO", 22f, skin.text, true),
            lp(MATCH, WRAP, 0, 8)
        )

        col.addView(
            label("Choose your visualization mode", 13f, skin.sub),
            lp(MATCH, WRAP, 0, 14)
        )

        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val discButton = button("DISC & CASSETTE") {
            prefs.edit()
                .putBoolean("live_visualization_mode", false)
                .apply()
            refreshHomePlayer()
            showVisualization()
        }

        val liveButton = button("LIVE VISUALIZER") {
            prefs.edit()
                .putBoolean("live_visualization_mode", true)
                .apply()
            refreshHomePlayer()
            showVisualization()
        }

        listOf(discButton, liveButton).forEachIndexed { index, item ->
            item.background = rounded(
                if ((index == 1) == liveMode) skin.accent else skin.card,
                12
            )
            item.setTextColor(
                if ((index == 1) == liveMode) skin.bg else skin.text
            )
            modeRow.addView(
                item,
                LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    setMargins(dp(4), 0, dp(4), dp(12))
                }
            )
        }

        col.addView(modeRow)

        if (liveMode) {
            col.addView(
                label("LIVE AUDIO REACTIVE", 16f, skin.accent, true),
                lp(MATCH, WRAP, 8, 8)
            )

            liveVisualizer = LiveVisualizerView(this).apply {
                setStyle(selectedLiveStyle)
                setAudioSessionId(Engine.audioSessionId())
                setPlaying(Engine.isPlaying)
            }

            col.addView(
                liveVisualizer,
                LinearLayout.LayoutParams(MATCH, dp(270)).apply {
                    bottomMargin = dp(14)
                }
            )

            col.addView(
                label("CHOOSE LIVE VISUALIZATION", 15f, skin.accent, true),
                lp(MATCH, WRAP, 8, 10)
            )

            val styleGrid = GridLayout(this).apply {
                columnCount = 3
                alignmentMode = GridLayout.ALIGN_BOUNDS
                useDefaultMargins = false
            }

            liveStyles.forEachIndexed { index, name ->
                val selected = selectedLiveStyle == index

                val card = TextView(this).apply {
                    text = (if (selected) "✓ " else "") + name
                    textSize = 11f
                    setTextColor(if (selected) skin.bg else skin.text)
                    gravity = Gravity.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    background = rounded(
                        if (selected) skin.accent else skin.card, 12
                    )
                    setPadding(dp(5), dp(12), dp(5), dp(12))
                    isClickable = true
                    isFocusable = true

                    setOnClickListener {
                        prefs.edit()
                            .putInt("live_visualizer_style", index)
                            .apply()
                        refreshHomePlayer()
                        showVisualization()
                    }
                }

                val params = GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(58)
                    columnSpec = GridLayout.spec(index % 3, 1f)
                    rowSpec = GridLayout.spec(index / 3)
                    setMargins(dp(3), dp(3), dp(3), dp(5))
                }

                styleGrid.addView(card, params)
            }

            col.addView(styleGrid, LinearLayout.LayoutParams(MATCH, WRAP))

            col.addView(
                label(
                    "Selected: ${liveStyles[selectedLiveStyle]}",
                    12f, skin.sub
                ),
                lp(MATCH, WRAP, 8, 12)
            )
        } else {
            col.addView(
                label("DISC & CASSETTE ANIMATIONS", 16f, skin.accent, true),
                lp(MATCH, WRAP, 8, 10)
            )

            val grid = GridLayout(this).apply {
                columnCount = 2
                alignmentMode = GridLayout.ALIGN_BOUNDS
                useDefaultMargins = false
            }

            val cover = Engine.currentTrack()?.let { artwork(it) }

            miniStyles.forEachIndexed { index, name ->
                val selected = miniAnimationStyle == index

                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = rounded(skin.card, 16)
                    setPadding(dp(8), dp(12), dp(8), dp(12))
                    isClickable = true
                    isFocusable = true
                }

                val preview = DeckAnimationView(this).apply {
                    setStyle(index)
                    setArtwork(cover)
                    setPlaying(false)
                }

                card.addView(
                    preview,
                    LinearLayout.LayoutParams(dp(112), dp(112)).apply {
                        gravity = Gravity.CENTER
                        bottomMargin = dp(8)
                    }
                )

                card.addView(
                    label(
                        name, 13f,
                        if (selected) skin.accent else skin.text, true
                    ).apply {
                        gravity = Gravity.CENTER
                        maxLines = 2
                    },
                    LinearLayout.LayoutParams(MATCH, WRAP)
                )

                card.addView(
                    label(
                        if (selected) "✓ SELECTED" else "TAP TO APPLY",
                        10f,
                        if (selected) skin.accent else skin.sub,
                        true
                    ).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(5), 0, 0)
                    }
                )

                card.setOnClickListener {
                    miniAnimationStyle = index
                    prefs.edit()
                        .putInt("mini_animation_style", index)
                        .apply()
                    applyMiniDiscStyle()
                    refreshHomePlayer()
                    showVisualization()
                    Toast.makeText(
                        this, "$name applied", Toast.LENGTH_SHORT
                    ).show()
                }

                val params = GridLayout.LayoutParams().apply {
                    width = 0
                    height = WRAP
                    columnSpec = GridLayout.spec(index % 2, 1f)
                    rowSpec = GridLayout.spec(index / 2)
                    setMargins(dp(4), dp(4), dp(4), dp(8))
                }

                grid.addView(card, params)
            }

            col.addView(grid, LinearLayout.LayoutParams(MATCH, WRAP))
        }

        col.addView(
            button("OPEN NOW PLAYING") {
                rememberScreen()
                openNowPlaying()
            },
            lp(MATCH, WRAP, 14, 8)
        )

        content.addView(
            scroll(col),
            FrameLayout.LayoutParams(MATCH, MATCH)
        )
    }

    // COMPACT HOME PLAYER

    private fun buildPlayer(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card, 16)
            setPadding(dp(7), dp(5), dp(7), dp(5))
        }

        val liveMode = prefs.getBoolean("live_visualization_mode", false)

        if (liveMode) {
            miniDeck?.setPlaying(false)
            miniDeck = null
            miniDiscContainer = null

            homeLiveVisualizer = LiveVisualizerView(this).apply {
                setStyle(
                    prefs.getInt("live_visualizer_style", 0).coerceIn(0, 11)
                )
                setAudioSessionId(Engine.audioSessionId())
                setPlaying(Engine.isPlaying)
            }

            card.addView(
                homeLiveVisualizer,
                LinearLayout.LayoutParams(dp(64), dp(64))
            )
        } else {
            homeLiveVisualizer?.setPlaying(false)
            homeLiveVisualizer = null

            miniDiscContainer = FrameLayout(this)

            miniDeck = DeckAnimationView(this).apply {
                setStyle(miniAnimationStyle)
                setArtwork(Engine.currentTrack()?.let { artwork(it) })
                setPlaying(Engine.isPlaying)
            }

            miniDiscContainer?.addView(
                miniDeck,
                FrameLayout.LayoutParams(
                    dp(58), dp(58), Gravity.CENTER
                )
            )

            card.addView(
                miniDiscContainer,
                LinearLayout.LayoutParams(dp(64), dp(64))
            )
        }

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        nowTitle = label(
            "Choose a song", 13f, skin.text, true
        ).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        nowArtist = label(
            "MUSIC PLAYER", 10f, skin.sub
        ).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        info.addView(nowTitle)
        info.addView(nowArtist)

        info.setOnClickListener {
            rememberScreen()
            openNowPlaying()
        }

        card.addView(
            info,
            LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                setMargins(dp(5), 0, dp(3), 0)
            }
        )

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        bShuffle = control("⇄", 14f) { Engine.toggleShuffle() }
        val prev = control("⏮", 16f) { Engine.prev() }
        bPlay = control("▶", 20f) { Engine.toggle() }
        val next = control("⏭", 16f) { Engine.next() }
        bRepeat = control("↻", 14f) { Engine.cycleRepeat() }

        listOf(bShuffle, prev, bPlay, next, bRepeat).forEach {
            it.setPadding(dp(3), dp(8), dp(3), dp(8))
            controls.addView(
                it,
                LinearLayout.LayoutParams(WRAP, WRAP)
            )
        }

        card.addView(controls)

        return card
    }

    private fun refreshHomePlayer() {
        if (!::root.isInitialized || root.childCount < 3) return

        miniDeck?.setPlaying(false)
        homeLiveVisualizer?.setPlaying(false)
        liveVisualizer?.setPlaying(false)

        miniDeck = null
        homeLiveVisualizer = null
        miniDiscContainer = null

        root.removeViewAt(2)
        root.addView(buildPlayer(), lp(MATCH, WRAP, 6))
    }

    private fun showTab(index: Int) {
        tab = index
        showingLibrary = false
        showingNowPlaying = false
        displayedUri = null
        detailSeek = null

        largeDeck?.setPlaying(false)
        largeDeck = null

        content.removeAllViews()

        val view = when (index) {
            0 -> songsView()
            1 -> foldersView()
            2 -> favoritesView()
            3 -> equalizerView()
            else -> themeView()
        }

        content.addView(
            view,
            FrameLayout.LayoutParams(MATCH, MATCH)
        )

        refreshHomePlayer()
        refresh()
    }

    private fun scroll(view: View): View =
        ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(view)
        }

    private fun column() =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(10))
        }

    private fun songsView(): View {
        val col = column()

        col.addView(
            button("▶  Play all songs") {
                if (Engine.tracks.isNotEmpty()) {
                    Engine.playContext(Engine.tracks, 0)
                    rememberScreen()
                    openNowPlaying()
                }
            },
            lp(MATCH, WRAP, 0, 10)
        )

        col.addView(
            button("♫  SCAN MUSIC") { scan() },
            lp(MATCH, WRAP, 0, 10)
        )

        Engine.tracks.forEachIndexed { i, track ->
            col.addView(
                songRow(track, Engine.tracks, i),
                lp(MATCH, WRAP, 0, 8)
            )
        }

        return scroll(col)
    }

    private fun foldersView(): View {
        val col = column()

        if (folder == null) {
            val groups = Engine.tracks.groupBy { it.folder }

            groups.keys.sorted().forEach { name ->
                col.addView(
                    button("📁  $name  (${groups[name]?.size ?: 0})") {
                        rememberScreen()
                        folder = name
                        showTab(1)
                    },
                    lp(MATCH, WRAP, 0, 8)
                )
            }
        } else {
            col.addView(
                button("← Back to folders") {
                    if (!goBackToPreviousScreen()) {
                        folder = null
                        showTab(1)
                    }
                },
                lp(MATCH, WRAP, 0, 10)
            )

            val list = Engine.tracks.filter { it.folder == folder }

            list.forEachIndexed { i, track ->
                col.addView(
                    songRow(track, list, i),
                    lp(MATCH, WRAP, 0, 8)
                )
            }
        }

        return scroll(col)
    }

    private fun songRow(
        track: Track,
        list: List<Track>,
        index: Int
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        info.addView(label(track.title, 14f, skin.text, true))
        info.addView(label(track.artist, 12f, skin.sub))

        row.addView(
            info,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        row.addView(
            control(if (Engine.isFav(track)) "♥" else "♡") {
                Engine.toggleFav(track)
            }
        )

        row.setOnClickListener {
            Engine.playContext(list, index)
            rememberScreen()
            openNowPlaying()
        }

        row.setOnLongClickListener {
            showSongMenu(track)
            true
        }

        return row
    }

    private fun showSongMenu(track: Track) {
        val options = arrayOf(
            "Song Information",
            "Album Art",
            "Artist",
            "Folder",
            "Add / Remove Favorite"
        )

        AlertDialog.Builder(this)
            .setTitle(track.title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> AlertDialog.Builder(this)
                        .setTitle("Song Information")
                        .setMessage(
                            "Title: ${track.title}\n" +
                                "Artist: ${track.artist}\n" +
                                "Folder: ${track.folder}"
                        )
                        .setPositiveButton("OK", null).show()

                    1 -> {
                        val image = artwork(track)
                        if (image != null) {
                            val iv = ImageView(this).apply {
                                setImageBitmap(image)
                                adjustViewBounds = true
                            }

                            AlertDialog.Builder(this)
                                .setTitle("Album Art")
                                .setView(iv)
                                .setPositiveButton("Close", null)
                                .show()
                        } else {
                            Toast.makeText(
                                this, "No album art found",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }

                    2 -> Toast.makeText(
                        this, track.artist, Toast.LENGTH_SHORT
                    ).show()

                    3 -> Toast.makeText(
                        this, track.folder, Toast.LENGTH_SHORT
                    ).show()

                    4 -> {
                        Engine.toggleFav(track)
                        refresh()
                    }
                }
            }.show()
    }

    private fun favoritesView(): View {
        val col = column()
        val favorites = Engine.favTracks()

        col.addView(
            label("Your Favorites", 20f, skin.text, true),
            lp(MATCH, WRAP, 0, 12)
        )

        favorites.forEachIndexed { i, track ->
            col.addView(
                songRow(track, favorites, i),
                lp(MATCH, WRAP, 0, 8)
            )
        }

        return scroll(col)
    }
    
    private fun equalizerView(): View {
        val col = column()
        col.addView(label("EQUALIZER", 22f, skin.text, true), lp(MATCH, WRAP, 0, 8))
        col.addView(label("Sound tuning", 13f, skin.sub), lp(MATCH, WRAP, 0, 12))

        val bands = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")
        bands.forEachIndexed { index, name ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(12, 8, 12, 8)
                background = rounded(skin.panel, 14)
            }
            row.addView(label(name, 14f, skin.text, true), lp(MATCH, WRAP))
            val seek = SeekBar(this).apply {
                max = 100
                progress = 50
                progressTintList = android.content.res.ColorStateList.valueOf(skin.accent)
                thumbTintList = android.content.res.ColorStateList.valueOf(skin.accent)
            }
            row.addView(seek, lp(MATCH, WRAP))
            col.addView(row, lp(MATCH, WRAP, 0, 5))
        }

        val presets = listOf("Normal", "Bass", "Treble", "Rock", "Pop", "Classical")
        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        presets.forEach { preset ->
            val b = button(preset)
            b.setOnClickListener {
                Toast.makeText(this, "$preset preset selected", Toast.LENGTH_SHORT).show()
            }
            presetRow.addView(b, LinearLayout.LayoutParams(WRAP, WRAP).apply {
                setMargins(3, 5, 3, 5)
            })
        }
        col.addView(presetRow, lp(MATCH, WRAP, 0, 10))
        return scroll(col)
    }

    private fun settingsView(): View {
        val col = column()
        col.addView(label("SETTINGS", 22f, skin.text, true), lp(MATCH, WRAP, 0, 12))

        val options = listOf(
            "Theme" to "Choose player appearance",
            "Visualization" to "DISC, CASSETTE and LIVE styles",
            "Equalizer" to "Adjust sound frequencies",
            "About" to "MUSIC PLAYER"
        )

        options.forEach { item ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16, 14, 16, 14)
                background = rounded(skin.panel, 14)
                isClickable = true
                isFocusable = true
            }
            card.addView(label(item.first, 16f, skin.text, true), lp(MATCH, WRAP))
            card.addView(label(item.second, 12f, skin.sub), lp(MATCH, WRAP, 0, 4))
            card.setOnClickListener {
                when (item.first) {
                    "Theme" -> showThemeChooser()
                    "Visualization" -> showVisualization()
                    "Equalizer" -> showTab(3)
                    "About" -> AlertDialog.Builder(this)
                        .setTitle("MUSIC PLAYER")
                        .setMessage("Created by Raju")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
            col.addView(card, lp(MATCH, WRAP, 0, 6))
        }
        return scroll(col)
    }

    private fun showThemeChooser() {
        val names = SKINS.map { it.name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Choose Theme")
            .setItems(names) { _, which ->
                skin = SKINS[which]
                showTab(currentTab)
            }
            .show()
    }

    private fun nowPlayingView(track: Track): View {
        val col = column()
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(18, 18, 18, 18)

        col.addView(label("NOW PLAYING", 18f, skin.text, true), lp(MATCH, WRAP, 0, 16))

        val art = FrameLayout(this).apply {
            background = rounded(skin.panel, 20)
        }
        val disc = DeckAnimationView(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(220), dp(220), Gravity.CENTER)
        }
        art.addView(disc)
        col.addView(art, lp(MATCH, 250, 0, 18))

        col.addView(label(track.title, 20f, skin.text, true), lp(MATCH, WRAP, 0, 5))
        col.addView(label(track.artist, 13f, skin.sub), lp(MATCH, WRAP, 0, 14))

        val seek = SeekBar(this).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(skin.accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(skin.accent)
        }
        col.addView(seek, lp(MATCH, WRAP, 0, 4))

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }
        listOf("⏮", "▶", "⏭").forEach { symbol ->
            val b = button(symbol)
            controls.addView(b, lp(64, 54, 5))
            b.setOnClickListener {
                when (symbol) {
                    "▶" -> {
                        if (Engine.isPlaying()) Engine.pause() else Engine.resume()
                    }
                    "⏮" -> playPrevious()
                    "⏭" -> playNext()
                }
            }
        }
        col.addView(controls, lp(MATCH, WRAP, 0, 14))
        return scroll(col)
    }

    private fun formatTime(ms: Int): String {
        val total = (ms / 1000).coerceAtLeast(0)
        return String.format(
            java.util.Locale.getDefault(),
            "%d:%02d",
            total / 60,
            total % 60
        )
    }

    private fun closeNowPlaying() {
        showingNowPlaying = false
        showTab(currentTab)
    }

    private fun syncDiscAnimation() {
        if (::homeLiveVisualizer.isInitialized) {
            homeLiveVisualizer.setPlaying(Engine.isPlaying())
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (showingNowPlaying) {
                val seek = detailSeek
                if (seek != null && Engine.duration() > 0) {
                    seek.progress =
                        (Engine.currentPosition().toFloat() /
                            Engine.duration() * 1000).toInt()
                }
            }

            if (showingLibrary.not() && showingNowPlaying.not()) {
                syncDiscAnimation()
            }

            ui.postDelayed(this, 500)
        }
    }

    private fun refreshHomePlayer() {
        if (content.childCount > 2) {
            content.removeViewAt(2)
        }
        content.addView(buildPlayer(), lp(MATCH, WRAP, 6))
    }

}
