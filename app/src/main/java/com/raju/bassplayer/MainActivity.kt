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
            ScreenState(
                tab = tab,
                folder = folder,
                library = showingLibrary,
                nowPlaying = showingNowPlaying
            )
        )

        if (screenHistory.size > 40) {
            screenHistory.removeFirst()
        }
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
    private var miniDeck: DeckAnimationView? = null
    private var miniDiscContainer: FrameLayout? = null
    private var miniDisplayedUri: String? = null
    private var miniAnimationStyle = 0

    private val miniStyles = listOf(
        "Vinyl Disc",
        "Mirror CD",
        "Cassette",
        "Reel Tape",
        "Neon Disc",
        "Aurora Disc",
        "Hologram Disc",
        "Pulse Ring Disc",
        "Rainbow Disc",
        "Galaxy Disc",
        "Crystal Disc",
        "Minimal Disc"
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
        largeDeck = null
        miniDeck = null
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

        root.addView(buildPlayer(), lp(MATCH, WRAP, 10))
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

    // VISUALIZATION STUDIO

    private fun showVisualization() {
    showingLibrary = false
    showingNowPlaying = false
    liveVisualizer = null
    content.removeAllViews()

    val liveMode = prefs.getBoolean("live_visualization_mode", false)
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
        prefs.edit().putBoolean("live_visualization_mode", false).apply()
        showVisualization()
    }

    val liveButton = button("LIVE VISUALIZER") {
        prefs.edit().putBoolean("live_visualization_mode", true).apply()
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
            setAudioSessionId(Engine.audioSessionId())
            setPlaying(Engine.isPlaying)
        }

        col.addView(
            liveVisualizer,
            LinearLayout.LayoutParams(MATCH, dp(300)).apply {
                bottomMargin = dp(16)
            }
        )

        col.addView(
            label(
                "Live visualization follows the music beat",
                12f,
                skin.sub
            ),
            lp(MATCH, WRAP, 0, 12)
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
                    name,
                    13f,
                    if (selected) skin.accent else skin.text,
                    true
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
                prefs.edit().putInt("mini_animation_style", index).apply()
                applyMiniDiscStyle()
                showVisualization()
                Toast.makeText(this, "$name applied", Toast.LENGTH_SHORT).show()
            }

            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = WRAP
                columnSpec = GridLayout.spec(index % 2, 1f)
                rowSpec = GridLayout.spec(index / 2)
private fun showVisualization() {
    showingLibrary = false
    showingNowPlaying = false
    liveVisualizer = null
    content.removeAllViews()

    val liveMode = prefs.getBoolean("live_visualization_mode", false)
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
        prefs.edit().putBoolean("live_visualization_mode", false).apply()
        showVisualization()
    }

    val liveButton = button("LIVE VISUALIZER") {
        prefs.edit().putBoolean("live_visualization_mode", true).apply()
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
            setAudioSessionId(Engine.audioSessionId())
            setPlaying(Engine.isPlaying)
        }

        col.addView(
            liveVisualizer,
            LinearLayout.LayoutParams(MATCH, dp(300)).apply {
                bottomMargin = dp(16)
            }
        )

        col.addView(
            label(
                "Live visualization follows the music beat",
                12f,
                skin.sub
            ),
            lp(MATCH, WRAP, 0, 12)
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
                    name,
                    13f,
                    if (selected) skin.accent else skin.text,
                    true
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
                prefs.edit().putInt("mini_animation_style", index).apply()
                applyMiniDiscStyle()
                showVisualization()
                Toast.makeText(this, "$name applied", Toast.LENGTH_SHORT).show()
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

    private fun buildPlayer(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card, 18)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        miniDiscContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                dp(76), dp(76)
            ).apply { rightMargin = dp(10) }
        }

        miniDeck = DeckAnimationView(this).apply {
            setStyle(miniAnimationStyle)
            setArtwork(Engine.currentTrack()?.let { artwork(it) })
            setPlaying(Engine.isPlaying)
        }

        miniDiscContainer?.addView(
            miniDeck,
            FrameLayout.LayoutParams(MATCH, MATCH)
        )

        card.addView(miniDiscContainer)

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        card.addView(
            info,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        nowTitle = label(
            "Choose a song", 14f, skin.text, true
        ).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        nowArtist = label(
            "MUSIC PLAYER", 11f, skin.sub
        ).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        info.addView(nowTitle)
        info.addView(nowArtist)

        info.addView(
            button("OPEN NOW PLAYING") {
                rememberScreen()
                openNowPlaying()
            },
            lp(MATCH, WRAP, 6, 4)
        )

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }

        bShuffle = control("⇄", 16f) {
            Engine.toggleShuffle()
        }

        val prev = control("⏮", 18f) { Engine.prev() }
        bPlay = control("▶", 22f) { Engine.toggle() }
        val next = control("⏭", 18f) { Engine.next() }

        bRepeat = control("↻", 16f) {
            Engine.cycleRepeat()
        }

        bFav = control("♡", 19f) {
            Engine.currentTrack()?.let { Engine.toggleFav(it) }
        }

        listOf(bShuffle, prev, bPlay, next, bRepeat, bFav).forEach {
            controls.addView(
                it,
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        }

        info.addView(controls)
        return card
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
                    button(
                        "📁  $name  (${groups[name]?.size ?: 0})"
                    ) {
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
            control(
                if (Engine.isFav(track)) "♥" else "♡"
            ) { Engine.toggleFav(track) }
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

        col.addView(
            label("Audio Effects", 22f, skin.text, true)
        )

        col.addView(
            label("Bass Boost", 18f, skin.text, true),
            lp(MATCH, WRAP, 12, 4)
        )

        col.addView(
            button(
                if (Engine.isBassEnabled())
                    "Bass Boost: ON" else "Bass Boost: OFF"
            ) {
                Engine.toggleBass()
                showTab(3)
            },
            lp(MATCH, WRAP, 0, 4)
        )

        col.addView(
            label(
                if (Engine.bassAvailable())
                    "Bass effect active"
                else "Play a song to activate Bass Boost",
                12f, skin.sub
            )
        )

        val bassBar = SeekBar(this).apply {
            max = 1000
            progress = Engine.bassValue().coerceIn(0, 1000)
        }

        bassBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?, progress: Int, fromUser: Boolean
                ) {
                    if (fromUser) Engine.setBassStrength(progress)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            }
        )

        col.addView(bassBar, lp(MATCH, WRAP, 0, 12))

        col.addView(
            label("3D Virtualizer", 18f, skin.text, true)
        )

        col.addView(
            button(
                if (Engine.isVirtualizerEnabled())
                    "3D Virtualizer: ON"
                else "3D Virtualizer: OFF"
            ) {
                Engine.toggleVirtualizer()
                showTab(3)
            },
            lp(MATCH, WRAP, 0, 4)
        )

        col.addView(
            label(
                if (Engine.virtualizerAvailable())
                    "3D effect active"
                else "Play a song to activate 3D Virtualizer",
                12f, skin.sub
            )
        )

        val virtualizerBar = SeekBar(this).apply {
            max = 1000
            progress = Engine.virtualizerValue().coerceIn(0, 1000)
        }

        virtualizerBar.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?, progress: Int, fromUser: Boolean
                ) {
                    if (fromUser) {
                        Engine.setVirtualizerStrength(progress)
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            }
        )

        col.addView(
            virtualizerBar,
            lp(MATCH, WRAP, 0, 14)
        )

        col.addView(
            label("Equalizer", 22f, skin.text, true)
        )

        col.addView(
            button(
                if (Engine.isEqEnabled())
                    "Equalizer: ON" else "Equalizer: OFF"
            ) {
                Engine.toggleEq()
                showTab(3)
            },
            lp(MATCH, WRAP, 0, 12)
        )

        if (!Engine.eqAvailable() || Engine.eqBands() == 0) {
            col.addView(
                label(
                    "Play a song to activate the equalizer.",
                    14f, skin.sub
                )
            )
            return scroll(col)
        }

        col.addView(
            button("＋  SAVE MY EQ PRESET") {
                showSavePresetDialog()
            },
            lp(MATCH, WRAP, 0, 12)
        )

        col.addView(
            label("Presets", 17f, skin.text, true),
            lp(MATCH, WRAP, 0, 8)
        )

        val presetNames = Engine.eqPresetNames()

        presetNames.forEachIndexed { index, name ->
            val custom = name.startsWith("★ ")
            val cleanName = if (custom) {
                name.removePrefix("★ ")
            } else name

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            row.addView(
                button(name) {
                    if (custom) {
                        val loaded = Engine.loadEqPreset(cleanName)
                        Toast.makeText(
                            this,
                            if (loaded) "Preset loaded"
                            else "Preset not found",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Engine.usePreset(index)
                    }

                    showTab(3)
                },
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )

            if (custom) {
                row.addView(
                    button("✕") {
                        AlertDialog.Builder(this)
                            .setTitle("Delete preset?")
                            .setMessage(cleanName)
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Delete") { _, _ ->
                                Engine.deleteEqPreset(cleanName)
                                showTab(3)
                            }.show()
                    }
                )
            }

            col.addView(row, lp(MATCH, WRAP, 0, 6))
        }

        col.addView(
            label("10-Band Equalizer", 20f, skin.text, true),
            lp(MATCH, WRAP, 16, 8)
        )

        val range = Engine.eqRange()

        for (i in 0 until Engine.eqBands()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            row.addView(
                label("${Engine.eqHz(i)} Hz", 12f, skin.sub),
                LinearLayout.LayoutParams(dp(65), WRAP)
            )

            val seek = SeekBar(this).apply {
                max = range[1] - range[0]
                progress = (Engine.eqLevel(i) - range[0])
                    .coerceIn(0, max)
            }

            seek.setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?, progress: Int, fromUser: Boolean
                    ) {
                        if (fromUser) {
                            Engine.setEqBand(i, progress + range[0])
                        }
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                }
            )

            row.addView(
                seek,
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )

            col.addView(row, lp(MATCH, WRAP, 0, 5))
        }

        col.addView(
            button("RESET EQ") {
                Engine.resetEq()
                showTab(3)
            },
            lp(MATCH, WRAP, 12, 10)
        )

        return scroll(col)
    }

    private fun showSavePresetDialog() {
        val input = EditText(this).apply {
            hint = "Preset name"
            inputType = InputType.TYPE_CLASS_TEXT
        }

        AlertDialog.Builder(this)
            .setTitle("Save EQ Preset")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim()

                if (name.isNotEmpty()) {
                    val saved = Engine.saveEqPreset(name)

                    Toast.makeText(
                        this,
                        if (saved) "Preset saved"
                        else "Invalid preset name",
                        Toast.LENGTH_SHORT
                    ).show()

                    showTab(3)
                }
            }.show()
    }

    private fun themeView(): View {
        val col = column()

        col.addView(
            label("Appearance", 22f, skin.text, true),
            lp(MATCH, WRAP, 0, 12)
        )

        col.addView(
            label("Choose your player theme", 14f, skin.sub),
            lp(MATCH, WRAP, 0, 8)
        )

        SKINS.forEachIndexed { index, item ->
            col.addView(
                button(item.name) {
                    skin = item
                    prefs.edit().putInt("skin", index).apply()
                    buildUi()
                    showTab(4)
                },
                lp(MATCH, WRAP, 0, 8)
            )
        }

        col.addView(
            label("Disc / Deck Animation", 20f, skin.text, true),
            lp(MATCH, WRAP, 18, 10)
        )

        miniStyles.forEachIndexed { index, name ->
            col.addView(
                button(
                    if (miniAnimationStyle == index)
                        "✓  $name" else name
                ) {
                    miniAnimationStyle = index
                    prefs.edit()
                        .putInt("mini_animation_style", index)
                        .apply()
                    applyMiniDiscStyle()
                    showTab(4)
                },
                lp(MATCH, WRAP, 0, 8)
            )
        }

        return scroll(col)
    }

    private fun applyMiniDiscStyle() {
        miniDeck?.setStyle(miniAnimationStyle)
        largeDeck?.setStyle(miniAnimationStyle)
    }

    private fun artwork(track: Track): Bitmap? {
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(this, track.uri)
            val bytes = retriever.embeddedPicture
            retriever.release()

            if (bytes != null) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun openNowPlaying() {
        val track = Engine.currentTrack() ?: return

        showingLibrary = false
        showingNowPlaying = true
        displayedUri = track.uri.toString()
        detailSeek = null

        content.removeAllViews()

        content.addView(
            nowPlayingView(track),
            FrameLayout.LayoutParams(MATCH, MATCH)
        )

        syncDiscAnimation()
        refresh()
    }

    private fun nowPlayingView(track: Track): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(10), dp(10), dp(10), dp(12))
        }

        detailTitle = label(
            track.title, 20f, skin.text, true
        ).apply {
            gravity = Gravity.CENTER
            maxLines = 2
        }

        detailArtist = label(
            track.artist, 14f, skin.sub
        ).apply {
            gravity = Gravity.CENTER
        }

        col.addView(detailTitle, lp(MATCH, WRAP, 8, 4))
        col.addView(detailArtist, lp(MATCH, WRAP, 0, 8))

        largeDeck = DeckAnimationView(this).apply {
            setStyle(miniAnimationStyle)
            setArtwork(artwork(track))
            setPlaying(Engine.isPlaying)
        }

        col.addView(
            largeDeck,
            LinearLayout.LayoutParams(dp(270), dp(270)).apply {
                gravity = Gravity.CENTER
                topMargin = dp(8)
                bottomMargin = dp(12)
            }
        )

        detailSeek = SeekBar(this).apply {
            max = Engine.duration().coerceAtLeast(1)
            progress = Engine.position().coerceIn(0, max)
        }

        detailSeek?.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: SeekBar?, progress: Int, fromUser: Boolean
                ) {
                    if (fromUser) timeCurrent?.text = formatTime(progress)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                    dragging = true
                }

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    dragging = false
                    seekBar?.let { Engine.seekTo(it.progress) }
                }
            }
        )

        col.addView(detailSeek, lp(MATCH, WRAP, 4, 0))

        val times = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        timeCurrent = label("0:00", 12f, skin.sub)
        timeTotal = label(
            formatTime(Engine.duration()), 12f, skin.sub
        )

        times.addView(
            timeCurrent,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )
        times.addView(timeTotal)
        col.addView(times)

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }

        detailShuffle = control("⇄", 22f) {
            Engine.toggleShuffle()
        }

        val previous = control("⏮", 28f) { Engine.prev() }

        detailPlay = control(
            if (Engine.isPlaying) "Ⅱ" else "▶", 36f
        ) { Engine.toggle() }

        val next = control("⏭", 28f) { Engine.next() }

        detailRepeat = control("↻", 22f) {
            Engine.cycleRepeat()
        }

        listOf(
            detailShuffle, previous, detailPlay, next, detailRepeat
        ).forEach {
            controls.addView(
                it,
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        }

        col.addView(controls, lp(MATCH, WRAP, 12, 4))

        detailFav = button(
            if (Engine.isFav(track))
                "♥  Added to Favorites"
            else "♡  Add to Favorites"
        ) {
            Engine.currentTrack()?.let { Engine.toggleFav(it) }
            refresh()
        }

        col.addView(detailFav, lp(MATCH, WRAP, 8, 0))

        return scroll(col)
    }

    private fun formatTime(ms: Int): String {
        val total = (ms / 1000).coerceAtLeast(0)
        return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
    }

    private fun closeNowPlaying() {
        showingNowPlaying = false
        displayedUri = null
        detailSeek = null
        timeCurrent = null
        timeTotal = null
        largeDeck = null
        showTab(tab)
    }

    private fun syncDiscAnimation() {
        val playing = Engine.isPlaying
        largeDeck?.setPlaying(playing)
        miniDeck?.setPlaying(playing)
    }

    private val ticker = object : Runnable {
    override fun run() {
        liveVisualizer?.setAudioSessionId(Engine.audioSessionId())
        liveVisualizer?.setPlaying(Engine.isPlaying)

        if (showingNowPlaying) {
            val seek = detailSeek

                if (seek != null && !dragging) {
                    val duration = Engine.duration().coerceAtLeast(1)
                    val position = Engine.position().coerceIn(0, duration)

                    seek.max = duration
                    seek.progress = position
                    timeCurrent?.text = formatTime(position)
                    timeTotal?.text = formatTime(duration)
                }
            }

            syncDiscAnimation()
            refresh()
            ui.postDelayed(this, 400)
        }
    }

    private fun refresh() {
        if (!::nowTitle.isInitialized) return

        val track = Engine.currentTrack()
        val currentUri = track?.uri?.toString()

        if (currentUri != miniDisplayedUri) {
            miniDisplayedUri = currentUri
            val cover = track?.let { artwork(it) }
            miniDeck?.setArtwork(cover)
            largeDeck?.setArtwork(cover)
        }

        nowTitle.text = track?.title ?: "Choose a song"
        nowArtist.text = track?.artist ?: "MUSIC PLAYER"
        bPlay.text = if (Engine.isPlaying) "Ⅱ" else "▶"

        bShuffle.setTextColor(
            if (Engine.shuffle) skin.accent else skin.text
        )

        bRepeat.text = when (Engine.repeat) {
            1 -> "🔁"
            2 -> "🔂"
            else -> "↻"
        }

        bFav.text = if (Engine.isFav(track)) "♥" else "♡"

        if (showingNowPlaying && currentUri != displayedUri) {
            if (track != null) openNowPlaying()
            else closeNowPlaying()
            return
        }

        detailTitle?.text = track?.title ?: "Choose a song"
        detailArtist?.text = track?.artist ?: ""

        detailPlay?.text = if (Engine.isPlaying) "Ⅱ" else "▶"

        detailFav?.text = if (Engine.isFav(track)) {
            "♥  Added to Favorites"
        } else {
            "♡  Add to Favorites"
        }

        detailShuffle?.setTextColor(
            if (Engine.shuffle) skin.accent else skin.text
        )

        detailRepeat?.text = when (Engine.repeat) {
            1 -> "🔁"
            2 -> "🔂"
            else -> "↻"
        }

        syncDiscAnimation()
    }
}
