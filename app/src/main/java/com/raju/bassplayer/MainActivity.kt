package com.raju.bassplayer

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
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
import java.util.concurrent.Executors
import android.provider.MediaStore
import androidx.activity.result.IntentSenderRequest

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

class MainActivity : ComponentActivity() {

    private val ui = Handler(Looper.getMainLooper())
    private val artworkExecutor = Executors.newFixedThreadPool(2)

private val artworkCache = object : android.util.LruCache<String, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int {
        return value.byteCount
    }
}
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
    private var homeLiveVisualizer: LiveVisualizerView? = null
    private var nowPlayingVisualizer: LiveVisualizerView? = null
    private var miniDeck: DeckAnimationView? = null
    private var miniDiscContainer: FrameLayout? = null
    private var miniDisplayedUri: String? = null
    private var miniAnimationStyle = 0
    private var miniPlayerCard: LinearLayout? = null
    private var miniGlowAnimator: android.animation.ValueAnimator? = null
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

    private var pendingVisualizerStyle = -1


private val permissionLauncher =
    registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->

        val audioPermission =
            if (Build.VERSION.SDK_INT >= 33) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }

        val granted =
            results[audioPermission] == true ||
            ContextCompat.checkSelfPermission(
                this,
                audioPermission
            ) == PackageManager.PERMISSION_GRANTED

        if (granted) {
            scan()
        } else {
            Toast.makeText(
                this,
                "Music permission is required to scan songs",
                Toast.LENGTH_LONG
            ).show()
        }
    }


private val visualizerPermissionLauncher =
    registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->

        val selectedStyle = pendingVisualizerStyle
        pendingVisualizerStyle = -1

        if (granted && selectedStyle in 0..15) {
            prefs.edit()
                .putInt("live_visualizer_style", selectedStyle)
                .putBoolean("live_visualization_mode", true)
                .apply()

            refreshHomePlayer()
            showVisualization()
        } else {
            Toast.makeText(
                this,
                "Microphone permission is needed for Live Visualizer",
                Toast.LENGTH_LONG
            ).show()
        }
    }
        private val deleteSongLauncher =
    registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            Toast.makeText(
                this,
                "Song deleted successfully",
                Toast.LENGTH_SHORT
            ).show()
            scan()
            refresh()
        }
    }
private var pendingLrcTrack: Track? = null

private val lrcPickerLauncher =
    registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )

                val lyrics = contentResolver
                    .openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }

                val track = pendingLrcTrack

                if (track != null && !lyrics.isNullOrBlank()) {
                    prefs.edit()
                        .putString("lyrics_${track.uri}", lyrics)
                        .apply()

                    Toast.makeText(
                        this,
                        "LRC lyrics saved",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    "Could not read LRC file",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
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
        label("RAJU MUSIC PLAYER", 23f, skin.text, true),
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )

    header.addView(
        button("⚙ SETTINGS") {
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
        nowPlayingVisualizer?.setPlaying(false)
        largeDeck = null
        miniDeck = null
        homeLiveVisualizer = null
        miniDiscContainer = null
        liveVisualizer = null
        artworkExecutor.shutdown()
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
    
private fun scan() {
    val audioPermission =
        if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    if (ContextCompat.checkSelfPermission(
            this,
            audioPermission
        ) != PackageManager.PERMISSION_GRANTED
    ) {
        askPermissions()
        return
    }

    Engine.scan { count ->
        val message = when (count) {
            -2 -> "Music scan is already running"
            -1 -> "Music scan failed. Previous songs were kept"
            else -> "Found $count songs"
        }

        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }
}

private fun requestLiveVisualizer(style: Int) {
    if (ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    ) {
        prefs.edit()
            .putInt("live_visualizer_style", style)
            .putBoolean("live_visualization_mode", true)
            .apply()

        refreshHomePlayer()
        showVisualization()
    } else {
        pendingVisualizerStyle = style

        visualizerPermissionLauncher.launch(
            Manifest.permission.RECORD_AUDIO
        )
    }
}
    private fun askPermissions() {
    val permissions = mutableListOf<String>()

    permissions.add(
        if (Build.VERSION.SDK_INT >= 33)
            Manifest.permission.READ_MEDIA_AUDIO
        else
            Manifest.permission.READ_EXTERNAL_STORAGE
    )

    if (Build.VERSION.SDK_INT >= 33) {
        permissions.add(
            Manifest.permission.POST_NOTIFICATIONS
        )
    }

    val missing = permissions.filter {
        ContextCompat.checkSelfPermission(
            this,
            it
        ) != PackageManager.PERMISSION_GRANTED
    }

    if (missing.isEmpty()) {
        scan()
    } else {
        permissionLauncher.launch(
            missing.toTypedArray()
        )
    }
}
    private fun showSettingsMenu() {
    val sections = listOf(
        Triple("♫  AUDIO & SOUND", "Equalizer, Bass Boost, 3D Virtualizer", 0),
        Triple("◉  VISUALIZATION", "Spectrum, Disc & Cassette Animation", 1),
        Triple("✦  LOOK & FEEL", "Themes, Colors & Player Design", 2),
        Triple("▣  MUSIC LIBRARY", "Songs, Folders & Music Scan", 3),
        Triple("▶  PLAYBACK", "Speed, Gapless & Sleep Timer", 4),
        Triple("♫  AUDIO OUTPUT", "Bluetooth & Headphone Information", 5),
        Triple("☷  PLAYER & CONTROLS", "Playback and Player Settings", 6),
        Triple("⚙  ADVANCED", "Lyrics, Scan Music & About", 7)
    )

    val scroll = ScrollView(this)

    val list = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        setBackgroundColor(skin.bg)
    }

    lateinit var dialog: AlertDialog

    sections.forEach { item ->
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card, 18)
            setPadding(dp(16), dp(15), dp(14), dp(15))
            minimumHeight = dp(78)
            elevation = dp(3).toFloat()
            isClickable = true
            isFocusable = true
        }

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        info.addView(
            label(item.first, 14f, skin.text, true)
        )

        info.addView(
            label(item.second, 11f, skin.text).apply {
                alpha = 0.75f
                setPadding(0, dp(5), 0, 0)
            }
        )

        card.addView(
            info,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        card.addView(
            label("›", 28f, skin.accent, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(8), 0, dp(4), 0)
            }
        )

        card.setOnClickListener {
            dialog.dismiss()

            when (item.third) {
                0 -> {
                    rememberScreen()
                    showTab(3)
                }
                1 -> {
                    rememberScreen()
                    showVisualization()
                }
                2 -> {
                    rememberScreen()
                    showTab(4)
                }
                3 -> {
                    rememberScreen()
                    showLibrary()
                }
                4 -> showPlaybackSettings()
                5 -> showAudioOutputInfo()
                6 -> showPlayerControlsMenu()
                7 -> showAdvancedMenu()
            }
        }

        list.addView(
            card,
            lp(MATCH, WRAP, bottom = 10)
        )
    }

    scroll.addView(list)

    dialog = AlertDialog.Builder(this)
        .setTitle("RAJU CONTROL CENTER")
        .setView(scroll)
        .setNegativeButton("CLOSE", null)
        .create()

    dialog.show()
}


private fun showPlaybackSettings() {
    val options = arrayOf(
        "Playback Speed",
        "Gapless Playback",
        "Sleep Timer"
    )

    AlertDialog.Builder(this)
        .setTitle("PLAYBACK")
        .setItems(options) { _, which ->
            when (which) {
                0 -> showPlaybackControls()
                1 -> showGaplessControls()
                2 -> showSleepTimer()
            }
        }
        .setNegativeButton("BACK") { _, _ ->
            showSettingsMenu()
        }
        .show()
}

private fun showAudioOutputInfo() {
    val scroll = ScrollView(this)

    val list = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(14), dp(14), dp(14))
        setBackgroundColor(skin.bg)
    }

    val cards = listOf(
        "♫  PHONE SPEAKER" to
            "ফোনের নিজস্ব স্পিকারে গান শুনুন।",
        "◉  BLUETOOTH AUDIO" to
            "Bluetooth হেডফোন বা স্পিকার ব্যবহার করতে ফোনের Bluetooth চালু করুন।",
        "♬  WIRED HEADPHONES" to
            "Wired হেডফোন সংযুক্ত করে গান শুনুন।",
        "⚙  ANDROID AUDIO SETTINGS" to
            "অডিও ডিভাইস ও সংযোগ Android-এর Settings থেকে নিয়ন্ত্রণ করুন।"
    )

    cards.forEach { item ->
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(skin.card, 18)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            elevation = dp(3).toFloat()
        }

        card.addView(
            label(item.first, 14f, skin.text, true)
        )

        card.addView(
            label(item.second, 12f, skin.text).apply {
                alpha = 0.8f
                setPadding(0, dp(7), 0, 0)
            }
        )

        list.addView(card, lp(MATCH, WRAP, bottom = 10))
    }

    scroll.addView(list)

    AlertDialog.Builder(this)
        .setTitle("AUDIO OUTPUT")
        .setView(scroll)
        .setPositiveButton("OK", null)
        .show()
}
private fun showPlayerControlsMenu() {
    val options = listOf(
        Triple("◷  PLAYBACK SPEED", "গানের গতি নিয়ন্ত্রণ", 0),
        Triple("♫  GAPLESS PLAYBACK", "গানের মাঝের বিরতি নিয়ন্ত্রণ", 1),
        Triple("◉  SLEEP TIMER", "সময় নির্ধারণ করে গান বন্ধ", 2)
    )

    val scroll = ScrollView(this)

    val list = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        setBackgroundColor(skin.bg)
    }

    lateinit var dialog: AlertDialog

    options.forEach { item ->
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card, 18)
            setPadding(dp(16), dp(18), dp(14), dp(18))
            minimumHeight = dp(76)
            elevation = dp(3).toFloat()
            isClickable = true
            isFocusable = true
        }

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        info.addView(label(item.first, 14f, skin.text, true))

        info.addView(
            label(item.second, 11f, skin.text).apply {
                alpha = 0.75f
                setPadding(0, dp(5), 0, 0)
            }
        )

        card.addView(
            info,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        card.addView(label("›", 28f, skin.accent, true))

        card.setOnClickListener {
            dialog.dismiss()
            when (item.third) {
                0 -> showPlaybackControls()
                1 -> showGaplessControls()
                2 -> showSleepTimer()
            }
        }

        list.addView(card, lp(MATCH, WRAP, bottom = 10))
    }

    scroll.addView(list)

    dialog = AlertDialog.Builder(this)
        .setTitle("PLAYER & CONTROLS")
        .setView(scroll)
        .setNegativeButton("BACK") { _, _ ->
            showSettingsMenu()
        }
        .create()

    dialog.show()
}

private fun showAdvancedMenu() {
    val options = listOf(
        Triple("♫  LYRICS ON / OFF", "গানের লিরিক্স চালু বা বন্ধ", 0),
        Triple("⟳  SCAN MUSIC", "ফোনের নতুন গান খুঁজে বের করো", 1),
        Triple("✦  ABOUT RAJU", "RAJU MUSIC PLAYER সম্পর্কে", 2)
    )

    val scroll = ScrollView(this)

    val list = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        setBackgroundColor(skin.bg)
    }

    lateinit var dialog: AlertDialog

    options.forEach { item ->
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card, 18)
            setPadding(dp(16), dp(18), dp(14), dp(18))
            minimumHeight = dp(76)
            elevation = dp(3).toFloat()
            isClickable = true
            isFocusable = true
        }

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        info.addView(label(item.first, 14f, skin.text, true))

        info.addView(
            label(item.second, 11f, skin.text).apply {
                alpha = 0.75f
                setPadding(0, dp(5), 0, 0)
            }
        )

        card.addView(
            info,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        card.addView(label("›", 28f, skin.accent, true))

        card.setOnClickListener {
            dialog.dismiss()

            when (item.third) {
                0 -> showLyricsToggle()
                1 -> scan()
                2 -> {
                    AlertDialog.Builder(this)
                        .setTitle("RAJU MUSIC PLAYER")
                        .setMessage("Version 2.0\nCreated by RAJU")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }

        list.addView(card, lp(MATCH, WRAP, bottom = 10))
    }

    scroll.addView(list)

    dialog = AlertDialog.Builder(this)
        .setTitle("ADVANCED SETTINGS")
        .setView(scroll)
        .setNegativeButton("BACK") { _, _ ->
            showSettingsMenu()
        }
        .create()

    dialog.show()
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
        label("MUSIC LIBRARY", 24f, skin.text, true),
        lp(MATCH, WRAP, 0, 6)
    )

    col.addView(
        label("YOUR MUSIC COLLECTION", 12f, skin.text).apply {
            alpha = 0.7f
        },
        lp(MATCH, WRAP, 0, 16)
    )

    fun addLibraryCard(
        title: String,
        subtitle: String,
        action: () -> Unit
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card, 18)
            setPadding(dp(16), dp(16), dp(14), dp(16))
            minimumHeight = dp(76)
            elevation = dp(3).toFloat()
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        info.addView(label(title, 15f, skin.text, true))

        info.addView(
            label(subtitle, 11f, skin.text).apply {
                alpha = 0.75f
                setPadding(0, dp(5), 0, 0)
            }
        )

        card.addView(
            info,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        card.addView(label("›", 28f, skin.accent, true))

        col.addView(card, lp(MATCH, WRAP, bottom = 10))
    }

    addLibraryCard(
        "♫  SONGS",
        "ফোনের সব গান একসাথে",
    ) {
        rememberScreen()
        showingLibrary = false
        showTab(0)
    }

    addLibraryCard(
        "▣  FOLDERS",
        "ফোল্ডার অনুযায়ী গান শুনুন"
    ) {
        rememberScreen()
        showingLibrary = false
        showTab(1)
    }

    addLibraryCard(
        "♥  FAVORITES",
        "আপনার পছন্দের গান"
    ) {
        rememberScreen()
        showingLibrary = false
        showTab(2)
    }

    addLibraryCard(
        "◷  RECENTLY PLAYED",
        "সম্প্রতি শোনা গান"
    ) {
        rememberScreen()
        showRecentlyPlayed()
    }

    addLibraryCard(
        "♫  MY PLAYLISTS",
        "নিজের তৈরি প্লেলিস্ট"
    ) {
        rememberScreen()
        showPlaylists()
    }
addLibraryCard(
    "🎤  ARTISTS & ALBUMS",
    "শিল্পী ও অ্যালবাম অনুযায়ী গান"
) {
    rememberScreen()
    showArtistAlbumBrowser()
}
    addLibraryCard(
        "▣  ALBUM ART GALLERY",
        "কভার ছবি দিয়ে অ্যালবাম দেখুন"
    ) {
        rememberScreen()
        showAlbumArtGallery()
    }
    addLibraryCard(
        "＋  SCAN MUSIC",
        "নতুন গান খুঁজে যোগ করুন"
    ) {
        scan()
    }

    content.addView(
        scroll(col),
        FrameLayout.LayoutParams(MATCH, MATCH)
    )
}
    private fun showArtistAlbumBrowser() {
    val allTracks = Engine.tracks

    if (allTracks.isEmpty()) {
        Toast.makeText(this, "No music found", Toast.LENGTH_SHORT).show()
        return
    }

    val artists = allTracks
        .map { it.artist }
        .distinct()
        .sorted()

    val searchBox = EditText(this).apply {
        hint = "শিল্পীর নাম লিখুন..."
        setSingleLine(true)
        setPadding(dp(16), dp(12), dp(16), dp(12))
    }

    val artistList = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(8), dp(12), dp(8))
    }

    val artistScroll = ScrollView(this).apply {
        addView(artistList)
    }

    val dialogView = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(8), dp(12), dp(8))
        addView(searchBox)
        addView(
            artistScroll,
            LinearLayout.LayoutParams(
                MATCH,
                dp(360)
            )
        )
    }

    val dialog = AlertDialog.Builder(this)
        .setTitle("🎤 ARTISTS")
        .setView(dialogView)
        .setNegativeButton("CLOSE", null)
        .create()

    fun showAlbums(artist: String) {
        val artistTracks = allTracks.filter {
            it.artist == artist
        }

        val albums = artistTracks
            .groupBy { it.album }
            .toList()
            .sortedBy { it.first.lowercase() }

        val albumNames = albums.map {
            "💿  ${it.first}  (${it.second.size} songs)"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(artist)
            .setItems(albumNames) { _, albumIndex ->
                val albumTracks = albums[albumIndex].second

                AlertDialog.Builder(this)
                    .setTitle(albums[albumIndex].first)
                    .setItems(
                        albumTracks.map {
                            "♫  ${it.title}"
                        }.toTypedArray()
                    ) { _, songIndex ->
                        Engine.playContext(albumTracks, songIndex)
                        rememberScreen()
                        openNowPlaying()
                    }
                    .setNegativeButton("CLOSE", null)
                    .show()
            }
            .setNegativeButton("BACK", null)
            .show()
    }

    fun updateArtists(query: String) {
        artistList.removeAllViews()

        val filtered = artists.filter {
            it.contains(query, ignoreCase = true)
        }

        if (filtered.isEmpty()) {
            artistList.addView(
                label("কোনো শিল্পী পাওয়া যায়নি", 14f, skin.sub),
                lp(MATCH, WRAP, 8, 12)
            )
            return
        }

        filtered.forEach { artist ->
            val count = allTracks.count {
                it.artist == artist
            }

            artistList.addView(
                button("🎤  $artist   ($count songs)") {
                    showAlbums(artist)
                },
                lp(MATCH, WRAP, 0, 6)
            )
        }
    }

    updateArtists("")

    searchBox.addTextChangedListener(
        object : android.text.TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?, start: Int,
                count: Int, after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?, start: Int,
                before: Int, count: Int
            ) {
                updateArtists(s?.toString().orEmpty())
            }

            override fun afterTextChanged(
                s: android.text.Editable?
            ) {}
        }
    )

    dialog.show()
}
    private fun showAlbumArtGallery() {
    showingLibrary = true
    showingNowPlaying = false
    content.removeAllViews()

    val albums = Engine.tracks
        .groupBy { Pair(it.artist, it.album) }
        .toList()
        .sortedBy { it.first.second.lowercase() }

    val col = column()

    col.addView(
        label("▣ ALBUM ART GALLERY", 22f, skin.text, true),
        lp(MATCH, WRAP, 0, 6)
    )

    col.addView(
        label("${albums.size} ALBUMS", 12f, skin.sub),
        lp(MATCH, WRAP, 0, 14)
    )

    if (albums.isEmpty()) {
        col.addView(
            label("কোনো অ্যালবাম পাওয়া যায়নি", 15f, skin.sub),
            lp(MATCH, WRAP, 0, 12)
        )
    }

    var albumRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
    }

    albums.forEachIndexed { index, item ->
        val albumTracks = item.second
        val albumName = item.first.second
        val artistName = item.first.first

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(skin.card, 16)
            setPadding(dp(8), dp(8), dp(8), dp(10))
            isClickable = true
            isFocusable = true
        }

        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(skin.bg, 12)
            setImageResource(android.R.drawable.ic_menu_gallery)
        }

        card.addView(
            cover,
            LinearLayout.LayoutParams(MATCH, dp(112))
        )

        albumTracks.firstOrNull()?.let { track ->
            loadArtwork(track, cover) { bitmap ->
                if (bitmap != null) {
                    cover.setImageBitmap(bitmap)
                }
            }
        }

        card.addView(
            label(albumName, 13f, skin.text, true).apply {
                gravity = Gravity.CENTER
                maxLines = 2
            },
            lp(MATCH, WRAP, 0, 8)
        )

        card.addView(
            label(artistName, 11f, skin.sub).apply {
                gravity = Gravity.CENTER
                maxLines = 1
            },
            lp(MATCH, WRAP)
        )

        card.addView(
            label("${albumTracks.size} songs", 10f, skin.accent),
            lp(MATCH, WRAP, 0, 4)
        )

        card.setOnClickListener {
            val songs = albumTracks.map {
                "♫  ${it.title}"
            }.toTypedArray()

            AlertDialog.Builder(this)
                .setTitle(albumName)
                .setItems(songs) { _, songIndex ->
                    Engine.playContext(albumTracks, songIndex)
                    rememberScreen()
                    openNowPlaying()
                }
                .setNegativeButton("CLOSE", null)
                .show()
        }

        albumRow.addView(
            card,
            LinearLayout.LayoutParams(
                0,
                WRAP,
                1f
            ).apply {
                setMargins(dp(4), dp(4), dp(4), dp(8))
            }
        )

        if (index % 2 == 1) {
            col.addView(albumRow, lp(MATCH, WRAP))
            albumRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
        }
    }

    if (albums.size % 2 != 0) {
        albumRow.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )
        col.addView(albumRow, lp(MATCH, WRAP))
    }

    col.addView(
        button("← BACK TO LIBRARY") {
            showLibrary()
        },
        lp(MATCH, WRAP, 12, 8)
    )

    content.addView(
        scroll(col),
        FrameLayout.LayoutParams(MATCH, MATCH)
    )
}
private fun showPlaylists() {
    showingLibrary = true
    showingNowPlaying = false
    content.removeAllViews()

    val col = column()

    col.addView(
        label("MY PLAYLISTS", 22f, skin.text, true),
        lp(MATCH, WRAP, 0, 14)
    )

    col.addView(
        button("＋ CREATE NEW PLAYLIST") {
            val input = EditText(this).apply {
                hint = "Playlist name"
                inputType = InputType.TYPE_CLASS_TEXT
            }

            AlertDialog.Builder(this)
                .setTitle("CREATE PLAYLIST")
                .setView(input)
                .setNegativeButton("CANCEL", null)
                .setPositiveButton("CREATE") { _, _ ->
                    val name = input.text.toString().trim()

                    if (Engine.createPlaylist(name)) {
                        Toast.makeText(
                            this,
                            "Playlist created",
                            Toast.LENGTH_SHORT
                        ).show()
                        showPlaylists()
                    } else {
                        Toast.makeText(
                            this,
                            "Invalid or duplicate name",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                .show()
        },
        lp(MATCH, WRAP, 0, 12)
    )

    Engine.customPlaylistNames().forEach { name ->
        val songs = Engine.playlistTracks(name)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card)
            setPadding(dp(10), dp(8), dp(8), dp(8))
        }

        val nameView = label(
    "$name\n${songs.size} songs",
    14f,
    skin.text,
    true
)

nameView.setOnClickListener {
    showPlaylistSongs(name)
}

row.addView(
    nameView,
    LinearLayout.LayoutParams(0, WRAP, 1f)
)

        row.addView(
            button("▶") {
                if (songs.isNotEmpty()) {
                    Engine.playContext(songs, 0)
                    rememberScreen()
                    openNowPlaying()
                } else {
                    Toast.makeText(
                        this,
                        "Playlist is empty",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
        row.addView(
    button("↗") {
        val shareText = buildString {
            append("Playlist: $name\n\n")
            songs.forEachIndexed { index, track ->
                append("${index + 1}. ${track.title} - ${track.artist}\n")
            }
        }

        val shareIntent = android.content.Intent(
            android.content.Intent.ACTION_SEND
        ).apply {
            type = "text/plain"
            putExtra(
                android.content.Intent.EXTRA_TEXT,
                shareText
            )
        }

        startActivity(
            android.content.Intent.createChooser(
                shareIntent,
                "Share Playlist"
            )
        )
    }
)
row.addView(
    button("✎") {
        val input = EditText(this).apply {
            setText(name)
            inputType = InputType.TYPE_CLASS_TEXT
        }

        AlertDialog.Builder(this)
            .setTitle("RENAME PLAYLIST")
            .setView(input)
            .setNegativeButton("CANCEL", null)
            .setPositiveButton("SAVE") { _, _ ->
                val newName = input.text.toString().trim()

                if (Engine.renamePlaylist(name, newName)) {
                    Toast.makeText(
                        this,
                        "Playlist renamed",
                        Toast.LENGTH_SHORT
                    ).show()
                    showPlaylists()
                } else {
                    Toast.makeText(
                        this,
                        "Invalid or duplicate name",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .show()
    }
)
        row.addView(
            button("✕") {
                AlertDialog.Builder(this)
                    .setTitle("DELETE PLAYLIST?")
                    .setMessage(name)
                    .setNegativeButton("CANCEL", null)
                    .setPositiveButton("DELETE") { _, _ ->
                        Engine.deletePlaylist(name)
                        showPlaylists()
                    }
                    .show()
            }
        )

        col.addView(row, lp(MATCH, WRAP, 0, 8))
    }

    col.addView(
        button("← BACK TO LIBRARY") {
            showLibrary()
        },
        lp(MATCH, WRAP, 12, 8)
    )

    content.addView(
        scroll(col),
        FrameLayout.LayoutParams(MATCH, MATCH)
    )
}
private fun showPlaylistSongs(name: String) {
    showingLibrary = true
    showingNowPlaying = false
    content.removeAllViews()

    val col = column()

    col.addView(
        label(name, 22f, skin.text, true),
        lp(MATCH, WRAP, 0, 14)
    )

    val songs = Engine.playlistTracks(name)

    if (songs.isEmpty()) {
        col.addView(
            label("No songs in this playlist", 15f, skin.text),
            lp(MATCH, WRAP, 0, 12)
        )
    }

    songs.forEachIndexed { index, track ->
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card)
            setPadding(dp(10), dp(8), dp(8), dp(8))
        }

        row.addView(
            label(
                "${track.title}\n${track.artist}",
                14f,
                skin.text,
                true
            ),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        row.addView(
            button("▶") {
                Engine.playContext(songs, index)
                rememberScreen()
                openNowPlaying()
            }
        )
row.addView(
    button("↑") {
        if (index > 0) {
            Engine.reorderPlaylist(name, index, index - 1)
            showPlaylistSongs(name)
        }
    }
)

row.addView(
    button("↓") {
        if (index < songs.lastIndex) {
            Engine.reorderPlaylist(name, index, index + 1)
            showPlaylistSongs(name)
        }
    }
)
        row.addView(
            button("✕") {
                Engine.removeFromPlaylist(name, track)
                showPlaylistSongs(name)
            }
        )

        col.addView(row, lp(MATCH, WRAP, 0, 8))
    }

    col.addView(
        button("← BACK TO PLAYLISTS") {
            showPlaylists()
        },
        lp(MATCH, WRAP, 12, 8)
    )

    content.addView(
        scroll(col),
        FrameLayout.LayoutParams(MATCH, MATCH)
    )
}

private fun showRecentlyPlayed() {
    showingLibrary = true
    showingNowPlaying = false
    content.removeAllViews()

    val col = column()
    val songs = Engine.recentlyPlayedTracks()

    col.setPadding(dp(14), dp(12), dp(14), dp(20))

    col.addView(
        label("◷ RECENTLY PLAYED", 24f, skin.text, true),
        lp(MATCH, WRAP, 0, 5)
    )

    col.addView(
        label("${songs.size} recently played songs", 12f, skin.sub),
        lp(MATCH, WRAP, 0, 14)
    )

    val search = EditText(this).apply {
        hint = "⌕  Search recent songs..."
        textSize = 14f
        setTextColor(skin.text)
        setHintTextColor(skin.sub)
        background = rounded(skin.card, 16)
        setPadding(dp(15), dp(12), dp(15), dp(12))
        setSingleLine(true)
    }

    col.addView(search, lp(MATCH, WRAP, 0, 12))

    col.addView(
        button("▶  PLAY ALL RECENT") {
            if (songs.isNotEmpty()) {
                Engine.playContext(songs, 0)
                rememberScreen()
                openNowPlaying()
            }
        },
        lp(MATCH, WRAP, 0, 10)
    )

    col.addView(
        button("🗑  CLEAR PLAY HISTORY") {
            AlertDialog.Builder(this)
                .setTitle("CLEAR HISTORY?")
                .setMessage("Remove all recently played songs?")
                .setNegativeButton("CANCEL", null)
                .setPositiveButton("CLEAR") { _, _ ->
                    Engine.clearRecentlyPlayed()
                    showRecentlyPlayed()
                }
                .show()
        },
        lp(MATCH, WRAP, 0, 14)
    )

    val songList = column()

    fun updateRecent(query: String) {
        songList.removeAllViews()

        val filtered = songs.filter {
            it.title.contains(query, ignoreCase = true) ||
            it.artist.contains(query, ignoreCase = true) ||
            it.album.contains(query, ignoreCase = true)
        }

        if (filtered.isEmpty()) {
            songList.addView(
                label(
                    if (query.isBlank()) "No recently played songs"
                    else "No matching songs found",
                    14f,
                    skin.sub
                ),
                lp(MATCH, WRAP, 0, 16)
            )
            return
        }

        filtered.forEachIndexed { index, track ->
            songList.addView(
                songRow(track, filtered, index),
                lp(MATCH, WRAP, 0, 8)
            )
        }
    }

    updateRecent("")

    search.addTextChangedListener(
        object : android.text.TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?, start: Int,
                count: Int, after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?, start: Int,
                before: Int, count: Int
            ) {
                updateRecent(s?.toString().orEmpty())
            }

            override fun afterTextChanged(
                s: android.text.Editable?
            ) {}
        }
    )

    col.addView(songList, lp(MATCH, WRAP))

    col.addView(
        button("← BACK TO LIBRARY") {
            showLibrary()
        },
        lp(MATCH, WRAP, 12, 8)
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
        val selectedLiveStyle =
            prefs.getInt("live_visualizer_style", 0).coerceIn(0, 15)

        val liveStyles = listOf(
            "Audio Bars",
            "Circular Bars",
            "Waveform",
            "Dot Matrix",
            "Light Trails",
            "Particles",
            "Triangle Tunnel",
            "3D Cube",
            "Orbit Sphere",
            "Star Burst",
            "Retro Grid",
            "Geometric Mandala",
            "3D Wormhole",
            "Quantum Kaleidoscope",
            "Plasma Vortex",
            "Infinite Fractal"
        )

        val cyan = Color.rgb(0, 220, 255)
        val blue = Color.rgb(20, 100, 255)
        val purple = Color.rgb(145, 55, 255)
        val pink = Color.rgb(255, 35, 205)
        val yellow = Color.rgb(255, 220, 0)
        val dark = Color.rgb(2, 4, 16)

        val col = column()

        // STUDIO SUBTITLE
        col.addView(
            label(
                "LIVE VISUALIZER  •  16 STYLES + DISC & CASSETTE",
                12f,
                cyan,
                true
            ),
            lp(MATCH, WRAP, 0, 12)
        )

        // FOUR COLUMN GRID
        val studioGrid = GridLayout(this).apply {
            columnCount = 4
            alignmentMode = GridLayout.ALIGN_BOUNDS
            useDefaultMargins = false
        }

        // 16 LIVE VISUALIZER CARDS
        liveStyles.forEachIndexed { index, name ->
            val selected = selectedLiveStyle == index

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = rounded(dark, 13).apply {
                    setStroke(
                        dp(if (selected) 2 else 1),
                        if (selected) cyan
                        else if (index % 2 == 0) blue else purple
                    )
                }
                setPadding(dp(3), dp(4), dp(3), dp(4))
                elevation = dp(if (selected) 8 else 3).toFloat()
                isClickable = true
                isFocusable = true
            }

            val preview = VisualizerPreviewView(this).apply {
                setStyle(index)
            }

            card.addView(
                preview,
                LinearLayout.LayoutParams(MATCH, dp(76))
            )

            val title = TextView(this).apply {
                text = "${index + 1}. $name"
                textSize = 9f
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (selected) cyan else Color.WHITE)
                maxLines = 2
                setPadding(dp(1), dp(5), dp(1), dp(3))
            }

            card.addView(
                title,
                LinearLayout.LayoutParams(MATCH, WRAP)
            )

            // NEW BADGE FOR 13-16
            if (index >= 12) {
                val badge = TextView(this).apply {
                    text = "NEW"
                    textSize = 8f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(Color.BLACK)
                    setPadding(dp(5), dp(2), dp(5), dp(2))
                    background = rounded(yellow, 20)
                }

                card.addView(
                    badge,
                    LinearLayout.LayoutParams(
                        WRAP,
                        WRAP
                    ).apply {
                        gravity = Gravity.END
                    }
                )
            }
                            card.setOnClickListener {
                requestLiveVisualizer(index)
            }

            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(112)
                columnSpec = GridLayout.spec(index % 4, 1f)
                rowSpec = GridLayout.spec(index / 4)
                setMargins(dp(3), dp(4), dp(3), dp(5))
            }

            studioGrid.addView(card, params)
        }

        // DISC MODE CARD
        val cover = Engine.currentTrack()?.let { artwork(it) }

        val discCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(dark, 13).apply {
                setStroke(dp(1), purple)
            }
            setPadding(dp(4), dp(5), dp(4), dp(5))
            isClickable = true
            isFocusable = true
        }

        val discPreview = DeckAnimationView(this).apply {
            setStyle(0)
            setArtwork(cover)
            setPlaying(false)
        }

        discCard.addView(
            discPreview,
            LinearLayout.LayoutParams(MATCH, dp(76))
        )

        discCard.addView(
            label("17. Disc Mode", 10f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )

        discCard.setOnClickListener {
            miniAnimationStyle = 0
            prefs.edit()
                .putInt("mini_animation_style", 0)
                .putBoolean("live_visualization_mode", false)
                .apply()
            applyMiniDiscStyle()
            refreshHomePlayer()
            showVisualization()
        }

        studioGrid.addView(
            discCard,
            GridLayout.LayoutParams().apply {
                width = 0
                height = dp(112)
                columnSpec = GridLayout.spec(0, 1f)
                rowSpec = GridLayout.spec(4)
                setMargins(dp(3), dp(4), dp(3), dp(5))
            }
        )

        // CASSETTE MODE CARD
        val cassetteCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(dark, 13).apply {
                setStroke(dp(1), pink)
            }
            setPadding(dp(4), dp(5), dp(4), dp(5))
            isClickable = true
            isFocusable = true
        }

        val cassettePreview = DeckAnimationView(this).apply {
            setStyle(2)
            setArtwork(cover)
            setPlaying(false)
        }

        cassetteCard.addView(
            cassettePreview,
            LinearLayout.LayoutParams(MATCH, dp(76))
        )

        cassetteCard.addView(
            label("18. Cassette", 10f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(MATCH, WRAP)
        )

        cassetteCard.setOnClickListener {
            miniAnimationStyle = 2
            prefs.edit()
                .putInt("mini_animation_style", 2)
                .putBoolean("live_visualization_mode", false)
                .apply()
            applyMiniDiscStyle()
            refreshHomePlayer()
            showVisualization()
        }

        studioGrid.addView(
            cassetteCard,
            GridLayout.LayoutParams().apply {
                width = 0
                height = dp(112)
                columnSpec = GridLayout.spec(1, 1f)
                rowSpec = GridLayout.spec(4)
                setMargins(dp(3), dp(4), dp(3), dp(5))
            }
        )

        // NEON FOOTER / SLOGAN
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(
                Color.rgb(3, 5, 22),
                14
            ).apply {
                setStroke(dp(1), purple)
            }
            setPadding(dp(5), dp(12), dp(5), dp(12))
        }

        footer.addView(
            label(
                "Feel the Music...",
                14f,
                cyan,
                true
            ).apply {
                gravity = Gravity.CENTER
            }
        )

        footer.addView(
            label(
                "See the Magic...",
                13f,
                pink,
                true
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(5), 0, dp(5))
            }
        )

        footer.addView(
            label(
                "〰〰〰 ♫ 〰〰〰",
                15f,
                blue,
                true
            ).apply {
                gravity = Gravity.CENTER
            }
        )

        studioGrid.addView(
            footer,
            GridLayout.LayoutParams().apply {
                width = 0
                height = dp(112)
                columnSpec = GridLayout.spec(2, 2f)
                rowSpec = GridLayout.spec(4)
                setMargins(dp(3), dp(4), dp(3), dp(5))
            }
        )

        col.addView(
            studioGrid,
            LinearLayout.LayoutParams(MATCH, WRAP)
        )

        col.addView(
            label(
                "SELECTED: ${liveStyles[selectedLiveStyle]}",
                11f,
                cyan,
                true
            ),
            lp(MATCH, WRAP, 4, 10)
        )

        col.addView(
            button("OPEN NOW PLAYING") {
                rememberScreen()
                openNowPlaying()
            },
            lp(MATCH, WRAP, 12, 10)
        )

        content.addView(
            scroll(col),
            FrameLayout.LayoutParams(MATCH, MATCH)
        )
    }


    private fun buildPlayer(): View {
                val card = LinearLayout(this).apply {
            miniPlayerCard = this
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = rounded(skin.card, 18).apply {
            setStroke(dp(1), skin.accent)
        }
        setPadding(dp(9), dp(8), dp(9), dp(8))
        minimumHeight = dp(82)
        elevation = dp(8).toFloat()
    }

    val liveMode = prefs.getBoolean("live_visualization_mode", false)

    if (liveMode) {
        miniDeck?.setPlaying(false)
        miniDeck = null
        miniDiscContainer = null

        homeLiveVisualizer = LiveVisualizerView(this).apply {
            setStyle(
                prefs.getInt("live_visualizer_style", 0).coerceIn(0, 15)
            )
            setAudioSessionId(Engine.audioSessionId())
            setPlaying(Engine.isPlaying)
        }

        card.addView(
            homeLiveVisualizer,
            LinearLayout.LayoutParams(dp(62), dp(62))
        )
    } else {
        homeLiveVisualizer?.setPlaying(false)
        homeLiveVisualizer = null

                miniDiscContainer = FrameLayout(this).apply {
            background = rounded(skin.bg, 14).apply {
                setStroke(dp(2), skin.accent)
            }
            clipToOutline = true
            elevation = dp(8).toFloat()
        }

        miniDeck = DeckAnimationView(this).apply {
    setStyle(miniAnimationStyle)
    setArtwork(null)
    setPlaying(Engine.isPlaying)
}

miniDiscContainer?.addView(
    miniDeck,
    FrameLayout.LayoutParams(
        dp(62),
        dp(62),
        Gravity.CENTER
    )
)

card.addView(
    miniDiscContainer,
    LinearLayout.LayoutParams(dp(62), dp(62))
)

Engine.currentTrack()?.let { track ->
    miniDeck?.let { deck ->
        loadArtwork(track, deck) { bitmap ->
            deck.setArtwork(bitmap)
        }
    }
}
}
    val info = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10), 0, dp(4), 0)
    }

        nowTitle = label("Choose a song", 13f, skin.text, true).apply {
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setShadowLayer(8f, 0f, 0f, skin.accent)
    }

    nowArtist = label("RAJU MUSIC PLAYER", 10f, skin.sub).apply {
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setShadowLayer(5f, 0f, 0f, skin.accent)
    }

    info.addView(nowTitle, lp(MATCH, WRAP, 0, 3))
    info.addView(nowArtist, lp(MATCH, WRAP))

    info.setOnClickListener {
        rememberScreen()
        openNowPlaying()
    }

    card.addView(
        info,
        LinearLayout.LayoutParams(0, MATCH, 1f)
    )

    val controls = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

        bShuffle = control("⇄", 12f) {
        Engine.toggleShuffle()
    }.apply {
        setShadowLayer(9f, 0f, 0f, skin.accent)
    }
        val prev = control("⏮", 17f) {
        Engine.prev()
    }.apply {
        setShadowLayer(9f, 0f, 0f, skin.accent)
    }

        bPlay = control(
        if (Engine.isPlaying) "Ⅱ" else "▶",
        20f
    ) {
        Engine.toggle()
        bPlay?.text = if (Engine.isPlaying) "Ⅱ" else "▶"
        miniDeck?.setPlaying(Engine.isPlaying)
        homeLiveVisualizer?.setPlaying(Engine.isPlaying)
    }.apply {
        setShadowLayer(12f, 0f, 0f, skin.accent)
    }

        val next = control("⏭", 17f) {
        Engine.next()
    }.apply {
        setShadowLayer(9f, 0f, 0f, skin.accent)
    }

        bRepeat = control("↻", 12f) {
        Engine.cycleRepeat()
    }.apply {
        setShadowLayer(9f, 0f, 0f, skin.accent)
    }

        bFav = control("♡", 14f) {
        Engine.currentTrack()?.let {
            Engine.toggleFav(it)
        }
    }.apply {
        setShadowLayer(10f, 0f, 0f, Color.rgb(255, 80, 145))
    }

    listOf(
        bShuffle,
        prev,
        bPlay,
        next,
        bRepeat,
        bFav
    ).forEachIndexed { index, view ->
        view.setPadding(dp(2), dp(5), dp(2), dp(5))

        controls.addView(
            view,
            LinearLayout.LayoutParams(
                0,
                dp(48),
                if (index == 2) 1.25f else 0.85f
            )
        )
    }

    card.addView(
        controls,
        LinearLayout.LayoutParams(dp(158), dp(52))
    )

    card.setOnClickListener {
        rememberScreen()
        openNowPlaying()
    }

    return card
 }
        private fun rebuildMiniPlayer() {
    if (!::root.isInitialized) return

    miniPlayerCard?.let {
        root.removeView(it)
    }

    root.addView(
        buildPlayer(),
        lp(MATCH, WRAP, 10)
    )

    refreshHomePlayer()
}
private fun refreshHomePlayer() {
    if (!::root.isInitialized || root.childCount < 3) return

    val track = Engine.currentTrack()

    nowTitle.text = track?.title ?: "Choose a song"
    nowArtist.text = track?.artist ?: "RAJU MUSIC PLAYER"

    bPlay.text = if (Engine.isPlaying) "Ⅱ" else "▶"
    bShuffle.text = "⇄"
    bRepeat.text = when (Engine.repeat) {
        1 -> "↻"
        2 -> "↻¹"
        else -> "↻"
    }
    bFav.text = if (Engine.isFav(track)) "♥" else "♡"

    val trackUri = track?.uri?.toString()

    if (trackUri != miniDisplayedUri) {
        miniDisplayedUri = trackUri

        if (track == null) {
            miniDeck?.setArtwork(null)
        } else {
            miniDeck?.let { deck ->
                loadArtwork(track, deck) { bitmap ->
                    deck.setArtwork(bitmap)
                }
            }
        }
    }
homeLiveVisualizer?.restartCapture()
liveVisualizer?.restartCapture()
nowPlayingVisualizer?.restartCapture()
        miniDeck?.setPlaying(Engine.isPlaying)

homeLiveVisualizer?.apply {
    setAudioSessionId(Engine.audioSessionId())
    setPlaying(Engine.isPlaying)
}

liveVisualizer?.apply {
    setAudioSessionId(Engine.audioSessionId())
    setPlaying(Engine.isPlaying)
}
nowPlayingVisualizer?.apply {
    setAudioSessionId(Engine.audioSessionId())
    setPlaying(Engine.isPlaying)
}
updateMiniGlow()
}

private fun updateMiniGlow() {
    val card = miniPlayerCard ?: return

    if (Engine.isPlaying) {
        if (miniGlowAnimator?.isStarted != true) {
            miniGlowAnimator =
                android.animation.ValueAnimator.ofFloat(6f, 14f).apply {
                    duration = 900
                    repeatCount =
                        android.animation.ValueAnimator.INFINITE
                    repeatMode =
                        android.animation.ValueAnimator.REVERSE

                    addUpdateListener { animation ->
                        val glow = animation.animatedValue as Float
                        card.elevation = dp(glow.toInt()).toFloat()
                    }

                    start()
                }
        }
    } else {
        miniGlowAnimator?.cancel()
        miniGlowAnimator = null
        card.elevation = dp(8).toFloat()
    }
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
    var sortMode = 0

        val hero = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.rgb(10, 22, 48),
                Color.rgb(35, 20, 75),
                Color.rgb(12, 28, 52)
            )
        ).apply {
            cornerRadius = dp(22).toFloat()
            setStroke(dp(1), Color.rgb(75, 105, 210))
        }
        setPadding(dp(18), dp(17), dp(18), dp(17))
        elevation = dp(4).toFloat()
    }

    hero.addView(
        label("RAJU  •  MUSIC EXPERIENCE", 11f, Color.rgb(75, 205, 255), true),
        lp(MATCH, WRAP, 0, 7)
    )

    hero.addView(
        label("YOUR MUSIC", 28f, Color.WHITE, true),
        lp(MATCH, WRAP, 0, 4)
    )

    hero.addView(
        label(
            "${Engine.tracks.size} songs in your library  •  Your sound, your world",
            12f,
            Color.rgb(190, 202, 230)
        ),
        lp(MATCH, WRAP)
    )

    col.addView(hero, lp(MATCH, WRAP, 0, 14))

        val search = EditText(this).apply {
        hint = "  🔍  Search your music..."
        textSize = 14f
        setTextColor(Color.WHITE)
        setHintTextColor(Color.rgb(145, 165, 205))
        isSingleLine = true
        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.rgb(17, 30, 58),
                Color.rgb(28, 25, 58)
            )
        ).apply {
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), Color.rgb(65, 105, 190))
        }
        setPadding(dp(17), dp(15), dp(17), dp(15))
        elevation = dp(3).toFloat()
    }

    col.addView(search, lp(MATCH, WRAP, 0, 14))

        val actions = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    val playAllButton = button("▶  PLAY ALL") {
        if (Engine.tracks.isNotEmpty()) {
            Engine.playContext(Engine.tracks, 0)
            rememberScreen()
            openNowPlaying()
        }
    }.apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.rgb(0, 145, 255),
                Color.rgb(90, 65, 230)
            )
        ).apply {
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), Color.rgb(100, 190, 255))
        }
        setTextColor(Color.WHITE)
        elevation = dp(4).toFloat()
    }

    actions.addView(
        playAllButton,
        LinearLayout.LayoutParams(0, WRAP, 1f).apply {
            marginEnd = dp(6)
        }
    )

    val scanButton = button("⟳  SCAN") {
        scan()
    }.apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.rgb(55, 35, 105),
                Color.rgb(20, 75, 115)
            )
        ).apply {
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), Color.rgb(100, 105, 220))
        }
        setTextColor(Color.WHITE)
        elevation = dp(4).toFloat()
    }

    actions.addView(
        scanButton,
        LinearLayout.LayoutParams(0, WRAP, 1f).apply {
            marginStart = dp(6)
        }
    )

    col.addView(actions, lp(MATCH, WRAP, 0, 16))

        val heading = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.rgb(15, 28, 55),
                Color.rgb(35, 22, 65)
            )
        ).apply {
            cornerRadius = dp(15).toFloat()
            setStroke(dp(1), Color.rgb(65, 95, 175))
        }
        setPadding(dp(14), dp(12), dp(10), dp(12))
        elevation = dp(2).toFloat()
    }

    heading.addView(
        label("♫  ALL TRACKS", 14f, Color.rgb(100, 195, 255), true),
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )

    val songList = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
    }

    fun showSongs(query: String) {
        songList.removeAllViews()

        val filtered = Engine.tracks.filter {
            it.title.contains(query, ignoreCase = true) ||
            it.artist.contains(query, ignoreCase = true) ||
            it.folder.contains(query, ignoreCase = true)
        }

        val sorted = when (sortMode) {
            1 -> filtered.sortedByDescending {
                it.title.lowercase()
            }
            2 -> filtered.sortedBy {
                it.artist.lowercase()
            }
            3 -> filtered.sortedBy {
                it.folder.lowercase()
            }
            else -> filtered.sortedBy {
                it.title.lowercase()
            }
        }

        if (sorted.isEmpty()) {
            songList.addView(
                label(
                    if (query.isBlank()) "No songs found. Scan your music."
                    else "No matching songs found.",
                    13f,
                    skin.sub
                ),
                lp(MATCH, WRAP, 8, 8)
            )
        } else {
            sorted.forEachIndexed { index, track ->
                songList.addView(
                    songRow(track, sorted, index),
                    lp(MATCH, WRAP, 0, 8)
                )
            }
        }
    }

        heading.addView(
        button("↕  SORT") {
            val options = arrayOf(
                "Song name (A–Z)",
                "Song name (Z–A)",
                "Artist name",
                "Folder name"
            )

            AlertDialog.Builder(this)
                .setTitle("Sort songs")
                .setItems(options) { _, which ->
                    sortMode = which
                    showSongs(search.text.toString().trim())
                }
                .show()
        }.apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(
                    Color.rgb(0, 125, 225),
                    Color.rgb(105, 55, 205)
                )
            ).apply {
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), Color.rgb(110, 175, 255))
            }
            setTextColor(Color.WHITE)
            elevation = dp(3).toFloat()
        }
    )

    col.addView(heading, lp(MATCH, WRAP, 0, 10))

    showSongs("")

    search.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(
            s: CharSequence?,
            start: Int,
            count: Int,
            after: Int
        ) {}

        override fun onTextChanged(
            s: CharSequence?,
            start: Int,
            before: Int,
            count: Int
        ) {
            showSongs(s?.toString()?.trim().orEmpty())
        }

        override fun afterTextChanged(s: android.text.Editable?) {}
    })

    col.addView(songList)

    return scroll(col)
}

    private fun foldersView(): View {
        val col = column()

        if (folder == null) {
            val groups = Engine.tracks.groupBy { it.folder }

                        groups.keys.sorted().forEach { name ->
                val folderButton = button(
                    "📁  $name  (${groups[name]?.size ?: 0})"
                ) {
                    rememberScreen()
                    folder = name
                    showTab(1)
                }.apply {
                    background = GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT,
                        intArrayOf(
                            Color.rgb(15, 35, 70),
                            Color.rgb(45, 25, 75)
                        )
                    ).apply {
                        cornerRadius = dp(16).toFloat()
                        setStroke(dp(1), Color.rgb(75, 125, 205))
                    }
                    setTextColor(Color.WHITE)
                    elevation = dp(3).toFloat()
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(16), dp(15), dp(16), dp(15))
                }

                col.addView(
                    folderButton,
                    lp(MATCH, WRAP, 0, 9)
                )
                        }
        } else {
            
            val backButton = button("←  BACK TO FOLDERS") {
                if (!goBackToPreviousScreen()) {
                    folder = null
                    showTab(1)
                }
            }.apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(
                        Color.rgb(15, 35, 70),
                        Color.rgb(45, 25, 75)
                    )
                ).apply {
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), Color.rgb(75, 125, 205))
                }
                setTextColor(Color.WHITE)
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(14), dp(16), dp(14))
                elevation = dp(3).toFloat()
            }

            col.addView(
                backButton,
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
        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.rgb(15, 28, 52),
                Color.rgb(30, 23, 55)
            )
        ).apply {
            cornerRadius = dp(17).toFloat()
            setStroke(dp(1), Color.rgb(55, 75, 135))
        }
        setPadding(dp(11), dp(11), dp(11), dp(11))
        elevation = dp(3).toFloat()
    }

        val cover = ImageView(this).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.rgb(20, 65, 115),
                Color.rgb(75, 35, 125)
            )
        ).apply {
            cornerRadius = dp(13).toFloat()
            setStroke(dp(2), Color.rgb(85, 165, 255))
        }
        clipToOutline = true

        val art = artwork(track)
        if (art != null) {
            setImageBitmap(art)
        } else {
            setImageResource(android.R.drawable.ic_media_play)
            setColorFilter(Color.rgb(100, 195, 255))
        }

        elevation = dp(5).toFloat()
    }

    row.addView(
        cover,
        LinearLayout.LayoutParams(dp(58), dp(58)).apply {
            marginEnd = dp(12)
        }
    )

    val info = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
    }

        info.addView(
        label(track.title, 14f, Color.WHITE, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
    )

    info.addView(
        label(track.artist, 12f, Color.rgb(160, 190, 225)).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        },
        lp(MATCH, WRAP, 0, 4)
    )

    info.addView(
        label("📁  ${track.folder}", 10f, Color.rgb(95, 190, 255), true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
    )

    row.addView(
        info,
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )

            val menuButton = control("⋮", 24f) {
        showSongMenu(track)
    }.apply {
        setTextColor(Color.rgb(110, 195, 255))
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.rgb(25, 45, 85),
                Color.rgb(50, 30, 85)
            )
        ).apply {
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), Color.rgb(75, 115, 195))
        }
        elevation = dp(2).toFloat()
    }

    row.addView(menuButton)

        val favoriteButton = control(
        if (Engine.isFav(track)) "♥" else "♡"
    ) {}

    favoriteButton.setTextColor(
        if (Engine.isFav(track)) {
            Color.rgb(255, 75, 125)
        } else {
            Color.rgb(180, 195, 225)
        }
    )

    favoriteButton.background = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(
            Color.rgb(55, 25, 55),
            Color.rgb(30, 25, 55)
        )
    ).apply {
        cornerRadius = dp(12).toFloat()
        setStroke(dp(1), Color.rgb(135, 65, 125))
    }

    favoriteButton.setOnClickListener {
        Engine.toggleFav(track)
        favoriteButton.text =
            if (Engine.isFav(track)) "♥" else "♡"
        favoriteButton.setTextColor(
            if (Engine.isFav(track)) {
                Color.rgb(255, 75, 125)
            } else {
                Color.rgb(180, 195, 225)
            }
        )
        refresh()
    }

    row.addView(favoriteButton)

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
        "Add / Remove Favorite",
        "Add to Playlist",
        "Genre",
        "Lyrics",
        "Delete Song"
    )

    AlertDialog.Builder(this)
        .setTitle(track.title)
        .setItems(options) { _, which ->

            when (which) {

                0 -> {
                    val totalSeconds = track.duration / 1000
                    val durationText = String.format(
                        "%02d:%02d",
                        totalSeconds / 60,
                        totalSeconds % 60
                    )

                    val sizeMb =
                        track.fileSize / (1024.0 * 1024.0)

                    val bitrate = if (track.duration > 0) {
                        (track.fileSize * 8 / track.duration).toInt()
                    } else {
                        0
                    }

                    AlertDialog.Builder(this)
                        .setTitle("Song Information")
                        .setMessage(
                            "Title: ${track.title}\n" +
                            "Artist: ${track.artist}\n" +
                            "Album: ${track.album}\n" +
                            "Duration: $durationText\n" +
                            "Genre: ${track.genre}\n" +
                            "File Size: %.2f MB\n".format(sizeMb) +
                            "Average Bitrate: $bitrate kbps\n" +
                            "Folder: ${track.folder}"
                        )
                        .setPositiveButton("OK", null)
                        .show()
                }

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
                            .setPositiveButton("OK", null)
                            .show()
                    } else {
                        Toast.makeText(
                            this,
                            "No album art found",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }

                2 -> {
                    Toast.makeText(
                        this,
                        track.artist,
                        Toast.LENGTH_SHORT
                    ).show()
                }

                3 -> {
                    Toast.makeText(
                        this,
                        track.folder,
                        Toast.LENGTH_SHORT
                    ).show()
                }

                4 -> {
                    Engine.toggleFav(track)
                    refresh()
                }

                5 -> {
                    val names = Engine.customPlaylistNames()

                    if (names.isEmpty()) {
                        Toast.makeText(
                            this,
                            "Create a playlist first",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        AlertDialog.Builder(this)
                            .setTitle("ADD TO PLAYLIST")
                            .setItems(names.toTypedArray()) { _, index ->
                                val added = Engine.addToPlaylist(
                                    names[index],
                                    track
                                )

                                Toast.makeText(
                                    this,
                                    if (added) "Added to playlist"
                                    else "Could not add song",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            .show()
                    }
                }

                6 -> {
                    AlertDialog.Builder(this)
                        .setTitle("GENRE")
                        .setMessage(track.genre)
                        .setPositiveButton("OK", null)
                        .show()
                }

                7 -> {
                    showLyricsEditor(track)
                }

                8 -> {
                    AlertDialog.Builder(this)
                        .setTitle("DELETE SONG")
                        .setMessage(
                            "Are you sure you want to delete:\n\n${track.title}?"
                        )
                        .setNegativeButton("CANCEL", null)
                        .setPositiveButton("DELETE") { _, _ ->
                            deleteSong(track)
                        }
                        .show()
                }
            }
        }
        .show()
}
private fun showLyricsEditor(track: Track) {
    val key = "lyrics_${track.uri}"

    val editor = EditText(this).apply {
        setText(prefs.getString(key, "") ?: "")
        hint = "Write or paste song lyrics here..."
        minLines = 6
        maxLines = 14
        gravity = Gravity.TOP
        inputType =
            InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE
        setPadding(dp(14), dp(12), dp(14), dp(12))
    }

    AlertDialog.Builder(this)
        .setTitle("LYRICS - ${track.title}")
        .setView(editor)
        .setNegativeButton("CLOSE", null)
        .setPositiveButton("SAVE") { _, _ ->
            prefs.edit()
                .putString(key, editor.text.toString())
                .apply()

            Toast.makeText(
                this,
                "Lyrics saved",
                Toast.LENGTH_SHORT
            ).show()
        }
        .show()
}

private fun deleteSong(track: Track) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val request = MediaStore.createDeleteRequest(
                contentResolver,
                listOf(track.uri)
            )

            deleteSongLauncher.launch(
                IntentSenderRequest.Builder(
                    request.intentSender
                ).build()
            )
        } else {
            val deleted = contentResolver.delete(
                track.uri,
                null,
                null
            )

            if (deleted > 0) {
                Toast.makeText(
                    this,
                    "Song deleted successfully",
                    Toast.LENGTH_SHORT
                ).show()
                scan()
                refresh()
            } else {
                Toast.makeText(
                    this,
                    "Could not delete this song",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    } catch (e: Exception) {
        Toast.makeText(
            this,
            "Delete failed: ${e.message}",
            Toast.LENGTH_LONG
        ).show()
    }
}
    private fun favoritesView(): View {
    val col = column()
    val favorites = Engine.favTracks()

    col.setPadding(dp(14), dp(12), dp(14), dp(20))

    
    val favoriteHeader = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.rgb(12, 25, 55),
                Color.rgb(48, 22, 72)
            )
        ).apply {
            cornerRadius = dp(20).toFloat()
            setStroke(dp(1), Color.rgb(90, 85, 175))
        }
        setPadding(dp(18), dp(16), dp(18), dp(16))
        elevation = dp(4).toFloat()
    }

    favoriteHeader.addView(
        label("♥ YOUR FAVORITES", 24f, Color.WHITE, true),
        lp(MATCH, WRAP, 0, 7)
    )

    favoriteHeader.addView(
        label(
            "${favorites.size} songs saved",
            13f,
            Color.rgb(175, 205, 245)
        ),
        lp(MATCH, WRAP)
    )

    col.addView(
        favoriteHeader,
        lp(MATCH, WRAP, 0, 14)
    )


        val search = EditText(this).apply {
        hint = "⌕  Search favorite songs..."
        textSize = 14f
        setTextColor(Color.WHITE)
        setHintTextColor(Color.rgb(145, 170, 210))
        isSingleLine = true

        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.rgb(15, 30, 58),
                Color.rgb(38, 25, 65)
            )
        ).apply {
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), Color.rgb(75, 110, 185))
        }

        setPadding(dp(16), dp(14), dp(16), dp(14))
        elevation = dp(2).toFloat()
    }

    col.addView(search, lp(MATCH, WRAP, 0, 12))
    
    val playFavoritesButton = button("▶  PLAY ALL FAVORITES") {
        if (favorites.isNotEmpty()) {
            Engine.playContext(favorites, 0)
            rememberScreen()
            openNowPlaying()
        }
    }.apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.rgb(15, 90, 175),
                Color.rgb(90, 45, 175)
            )
        ).apply {
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), Color.rgb(100, 175, 255))
        }
        setTextColor(Color.WHITE)
        textSize = 14f
        elevation = dp(4).toFloat()
        setPadding(dp(16), dp(14), dp(16), dp(14))
    }

    col.addView(
        playFavoritesButton,
        lp(MATCH, WRAP, 0, 14)
    )


    val songList = column()

    fun updateFavorites(query: String) {
        songList.removeAllViews()

        val filtered = favorites.filter {
            it.title.contains(query, ignoreCase = true) ||
            it.artist.contains(query, ignoreCase = true) ||
            it.album.contains(query, ignoreCase = true)
        }

        if (filtered.isEmpty()) {
            songList.addView(
                label(
                    if (query.isBlank()) "No favorite songs yet"
                    else "No matching songs found",
                    14f,
                    skin.sub
                ),
                lp(MATCH, WRAP, 0, 16)
            )
            return
        }

        filtered.forEachIndexed { index, track ->
            songList.addView(
                songRow(track, filtered, index),
                lp(MATCH, WRAP, 0, 8)
            )
        }
    }

    updateFavorites("")

    search.addTextChangedListener(
        object : android.text.TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?, start: Int,
                count: Int, after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?, start: Int,
                before: Int, count: Int
            ) {
                updateFavorites(s?.toString().orEmpty())
            }

            override fun afterTextChanged(
                s: android.text.Editable?
            ) {}
        }
    )

    col.addView(songList, lp(MATCH, WRAP))

    return scroll(col)
}
    private inner class RotaryKnob(
    private val knobTitle: String,
    private val minValue: Float,
    private val maxValue: Float,
    initialValue: Float,
    private val formatValue: (Float) -> String,
    private val onChanged: (Float) -> Unit
) : View(this@MainActivity) {

    private val paint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG
    )

    private var currentValue = initialValue.coerceIn(
        minValue, maxValue
    )
    private var touchStartY = 0f
private var touchStartValue = 0f

    private val blue = Color.rgb(0, 190, 255)
    private val purple = Color.rgb(190, 40, 255)

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)

        val cx = width / 2f
        val cy = height * 0.43f
        val radius = dp(43).toFloat()

        val rect = android.graphics.RectF(
            cx - radius,
            cy - radius,
            cx + radius,
            cy + radius
        )

        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = dp(8).toFloat()
        paint.strokeCap = android.graphics.Paint.Cap.ROUND
        paint.color = Color.rgb(40, 45, 70)

        canvas.drawArc(rect, 135f, 270f, false, paint)

        val fraction =
            (currentValue - minValue) / (maxValue - minValue)

        paint.color = blue
        paint.setShadowLayer(dp(9).toFloat(), 0f, 0f, blue)

        canvas.drawArc(
            rect, 135f, 270f * fraction,
            false, paint
        )

        paint.clearShadowLayer()

        paint.style = android.graphics.Paint.Style.FILL
        paint.color = Color.rgb(19, 24, 48)
        canvas.drawCircle(cx, cy, dp(34).toFloat(), paint)

        paint.color = purple
        paint.setShadowLayer(dp(8).toFloat(), 0f, 0f, purple)

        val angle = Math.toRadians(
            (135f + 270f * fraction).toDouble()
        )

        val pointerX = cx + kotlin.math.cos(angle).toFloat() * dp(27)
        val pointerY = cy + kotlin.math.sin(angle).toFloat() * dp(27)

        canvas.drawCircle(
            pointerX, pointerY, dp(5).toFloat(), paint
        )

        paint.clearShadowLayer()

        paint.textAlign = android.graphics.Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.color = skin.text
        paint.textSize = dp(12).toFloat()

        canvas.drawText(
            knobTitle,
            cx,
            height - dp(27).toFloat(),
            paint
        )

        paint.color = blue
        paint.textSize = dp(14).toFloat()

        canvas.drawText(
            formatValue(currentValue),
            cx,
            cy + dp(5).toFloat(),
            paint
        )
    }

    
    override fun onTouchEvent(
        event: android.view.MotionEvent
    ): Boolean {
        when (event.action) {
            android.view.MotionEvent.ACTION_DOWN -> {
                touchStartY = event.y
                touchStartValue = currentValue
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }

            android.view.MotionEvent.ACTION_MOVE -> {
                val range = maxValue - minValue
                val movement = (touchStartY - event.y) /
                    dp(130).toFloat()

                currentValue = (
                    touchStartValue + movement * range
                ).coerceIn(minValue, maxValue)

                onChanged(currentValue)
                invalidate()
                return true
            }

            android.view.MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }

            android.view.MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
private inner class VerticalEqSlider(
    private val band: Int,
    private val minValue: Int,
    private val maxValue: Int,
    private val onChanged: (Int) -> Unit
) : View(this@MainActivity) {

    private val trackPaint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG
    )

    private val glowPaint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG
    )

    private val knobPaint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG
    )

    private val textPaint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG
    )

    private var currentValue = Engine.eqLevel(band)
        .coerceIn(minValue, maxValue)

    private val blue = Color.rgb(0, 190, 255)
    private val purple = Color.rgb(190, 40, 255)

    init {
        isClickable = true
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)

        val cx = width / 2f
        val top = dp(18).toFloat()
        val bottom = height - dp(35).toFloat()
        val usable = bottom - top

        val fraction =
            (currentValue - minValue).toFloat() /
                (maxValue - minValue).toFloat()

        val knobY = bottom - fraction * usable

        trackPaint.color = Color.rgb(55, 60, 85)
        trackPaint.strokeWidth = dp(3).toFloat()
        trackPaint.strokeCap = android.graphics.Paint.Cap.ROUND

        canvas.drawLine(cx, top, cx, bottom, trackPaint)

        glowPaint.color = blue
        glowPaint.strokeWidth = dp(4).toFloat()
        glowPaint.strokeCap = android.graphics.Paint.Cap.ROUND
        glowPaint.setShadowLayer(dp(9).toFloat(), 0f, 0f, blue)

        canvas.drawLine(cx, knobY, cx, bottom, glowPaint)
        glowPaint.clearShadowLayer()

        knobPaint.color = purple
        knobPaint.setShadowLayer(dp(9).toFloat(), 0f, 0f, purple)

        canvas.drawCircle(
            cx,
            knobY,
            dp(11).toFloat(),
            knobPaint
        )

        knobPaint.clearShadowLayer()
        knobPaint.color = Color.WHITE

        canvas.drawCircle(
            cx,
            knobY,
            dp(5).toFloat(),
            knobPaint
        )

        textPaint.color = skin.text
        textPaint.textSize = dp(11).toFloat()
        textPaint.textAlign = android.graphics.Paint.Align.CENTER
        textPaint.typeface = Typeface.DEFAULT_BOLD

        val db = "%.1f".format(currentValue / 100f)

        canvas.drawText(
            db,
            cx,
            height - dp(8).toFloat(),
            textPaint
        )
    }

    
    override fun onTouchEvent(
        event: android.view.MotionEvent
    ): Boolean {
        when (event.action) {
            android.view.MotionEvent.ACTION_DOWN,
            android.view.MotionEvent.ACTION_MOVE -> {
                val top = dp(18).toFloat()
                val bottom = height - dp(35).toFloat()

                val fraction = (
                    (bottom - event.y) / (bottom - top)
                ).coerceIn(0f, 1f)

                currentValue = (
                    minValue + fraction * (maxValue - minValue)
                ).toInt().coerceIn(minValue, maxValue)

                onChanged(currentValue)
                invalidate()
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }

            android.view.MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }

            android.view.MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}


private inner class ParametricGraphView(
    private val onBandSelected: (Int) -> Unit
) : View(this@MainActivity) {

    private val paint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG
    )

    private val blue = Color.rgb(0, 190, 255)
    private val purple = Color.rgb(190, 40, 255)

    var selectedBand = 0

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)

        val left = dp(25).toFloat()
        val right = width - dp(12).toFloat()
        val top = dp(12).toFloat()
        val bottom = height - dp(24).toFloat()

        val graphWidth = right - left
        val graphHeight = bottom - top

        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = dp(1).toFloat()
        paint.color = Color.rgb(30, 45, 85)

        for (i in 0..8) {
            val x = left + graphWidth * i / 8f
            canvas.drawLine(x, top, x, bottom, paint)
        }

        for (i in 0..4) {
            val y = top + graphHeight * i / 4f
            canvas.drawLine(left, y, right, y, paint)
        }

        val zeroY = top + graphHeight / 2f

        paint.color = Color.rgb(100, 110, 145)
        canvas.drawLine(left, zeroY, right, zeroY, paint)

        val points = mutableListOf<android.graphics.PointF>()

        for (i in 0 until Engine.eqBands()) {
            val x = left + graphWidth * (i / 9f)
            val gain = Engine.eqLevel(i) / 1200f
            val y = zeroY - gain * graphHeight * 0.42f

            points.add(android.graphics.PointF(x, y))
        }

        val path = android.graphics.Path()

        points.forEachIndexed { index, point ->
            if (index == 0) {
                path.moveTo(point.x, point.y)
            } else {
                path.lineTo(point.x, point.y)
            }
        }

        paint.color = blue
        paint.strokeWidth = dp(3).toFloat()
        paint.setShadowLayer(dp(8).toFloat(), 0f, 0f, blue)

        canvas.drawPath(path, paint)
        paint.clearShadowLayer()

        points.forEachIndexed { index, point ->
            paint.style = android.graphics.Paint.Style.FILL
            paint.color = if (index == selectedBand) purple else blue

            paint.setShadowLayer(
                dp(8).toFloat(), 0f, 0f, paint.color
            )

            canvas.drawCircle(
                point.x,
                point.y,
                dp(if (index == selectedBand) 7 else 5).toFloat(),
                paint
            )

            paint.clearShadowLayer()
            paint.color = Color.WHITE

            canvas.drawCircle(
                point.x, point.y, dp(3).toFloat(), paint
            )
        }
    }

    override fun onTouchEvent(
        event: android.view.MotionEvent
    ): Boolean {
        if (
            event.action == android.view.MotionEvent.ACTION_DOWN ||
            event.action == android.view.MotionEvent.ACTION_MOVE
        ) {
            val left = dp(25).toFloat()
            val right = width - dp(12).toFloat()

            val fraction = (
                (event.x - left) / (right - left)
            ).coerceIn(0f, 1f)

            selectedBand = (fraction * 9).toInt()
                .coerceIn(0, 9)

            onBandSelected(selectedBand)
            invalidate()
            return true
        }

        return true
    }
}
    private fun equalizerView(): View {
    val col = column()
    col.setBackgroundColor(Color.rgb(5, 7, 18))
val neonBlue = Color.rgb(0, 190, 255)
val neonPurple = Color.rgb(190, 40, 255)
    col.setPadding(dp(14), dp(12), dp(14), dp(20))

    fun section(title: String, subtitle: String = "") {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
    setColor(Color.rgb(15, 18, 38))
    cornerRadius = dp(16).toFloat()
    setStroke(dp(1), neonPurple)
}
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        card.addView(
            label(title, 17f, neonBlue, true),
            lp(MATCH, WRAP)
        )

        if (subtitle.isNotBlank()) {
            card.addView(
                label(subtitle, 11f, neonPurple),
                lp(MATCH, WRAP, 0, 3)
            )
        }

        col.addView(card, lp(MATCH, WRAP, 0, 10))
    }

    col.addView(
        label("AUDIO CONTROL CENTER", 12f, neonPurple, true),
        lp(MATCH, WRAP, 2, 4)
    )

    col.addView(
        label("Sound & Equalizer", 25f, neonBlue, true),
        lp(MATCH, WRAP, 2, 14)
    )

    section("BASS BOOST", "Deep low-frequency enhancement")

        col.addView(
        button(
            if (Engine.isBassEnabled()) "●  BASS BOOST ON"
            else "○  BASS BOOST OFF"
        ) {
            Engine.toggleBass()
            showTab(3)
        }.apply {
            setTextColor(neonBlue)
            background = GradientDrawable().apply {
                setColor(Color.rgb(15, 18, 38))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), neonBlue)
            }
        },
        lp(MATCH, dp(46), 0, 4)
    )

    col.addView(
        label(
            if (Engine.bassAvailable()) "Bass effect available"
            else "Play music to activate bass effect",
            11f, skin.sub
        ),
        lp(MATCH, WRAP, 4, 2)
    )

    val bassBar = SeekBar(this).apply {
        max = 1000
        progress = Engine.bassValue().coerceIn(0, 1000)
    }

    bassBar.setOnSeekBarChangeListener(
        object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(
                seekBar: SeekBar?,
                progress: Int,
                fromUser: Boolean
            ) {
                if (fromUser) Engine.setBassStrength(progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }
    )

    col.addView(bassBar, lp(MATCH, WRAP, 0, 14))

    section("3D VIRTUALIZER", "Wider stereo sound experience")

        col.addView(
        button(
            if (Engine.isVirtualizerEnabled())
                "●  3D VIRTUALIZER ON"
            else "○  3D VIRTUALIZER OFF"
        ) {
            Engine.toggleVirtualizer()
            showTab(3)
        }.apply {
            setTextColor(neonBlue)
            background = GradientDrawable().apply {
                setColor(Color.rgb(15, 18, 38))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), neonBlue)
            }
        },
        lp(MATCH, dp(46), 0, 4)
    )

    col.addView(
        label(
            if (Engine.virtualizerAvailable())
                "Virtualizer effect available"
            else "Play music to activate 3D effect",
            11f, skin.sub
        ),
        lp(MATCH, WRAP, 4, 2)
    )

    val virtualizerBar = SeekBar(this).apply {
        max = 1000
        progress = Engine.virtualizerValue().coerceIn(0, 1000)
    }

    virtualizerBar.setOnSeekBarChangeListener(
        object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(
                seekBar: SeekBar?,
                progress: Int,
                fromUser: Boolean
            ) {
                if (fromUser) {
                    Engine.setVirtualizerStrength(progress)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }
    )

    col.addView(virtualizerBar, lp(MATCH, WRAP, 0, 14))
    
        section("BASS & TREBLE TONE", "Quick low and high frequency controls")

val toneRange = Engine.eqRange()

fun addToneControl(title: String, band: Int) {
    val valueLabel = label(
        "$title: ${"%.1f".format(Engine.eqLevel(band) / 100f)} dB",
        12f, skin.text, true
    )
    col.addView(valueLabel, lp(MATCH, WRAP, 0, 2))

    val bar = SeekBar(this).apply {
        max = toneRange[1] - toneRange[0]
        progress = (Engine.eqLevel(band) - toneRange[0])
            .coerceIn(0, max)
    }

    bar.setOnSeekBarChangeListener(
        object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(
                seekBar: SeekBar?,
                progress: Int,
                fromUser: Boolean
            ) {
                if (fromUser) {
                    val gain = progress + toneRange[0]
                    Engine.setEqBand(band, gain)
                    valueLabel.text =
                        "$title: ${"%.1f".format(gain / 100f)} dB"
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }
    )

    col.addView(bar, lp(MATCH, WRAP, 0, 8))
}

addToneControl("BASS (31 Hz)", 0)
addToneControl("TREBLE (16 kHz)", 9)
section("AUDIO LAB", "Balance, Stereo Width & Mono Audio")


// FOUR ROTARY AUDIO CONTROLS

val knobRow1 = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
}

val knobRow2 = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
}

val knobParams = LinearLayout.LayoutParams(
    0,
    dp(155),
    1f
).apply {
    setMargins(dp(4), dp(4), dp(4), dp(4))
}

knobRow1.addView(
    RotaryKnob(
        "BALANCE",
        -1f,
        1f,
        Engine.audioBalance(),
        { value ->
            when {
                value < -0.02f -> "LEFT"
                value > 0.02f -> "RIGHT"
                else -> "CENTER"
            }
        }
    ) { value ->
        Engine.setAudioBalance(value)
    },
    knobParams
)

knobRow1.addView(
    RotaryKnob(
        "STEREO",
        0f,
        2f,
        Engine.stereoWidth(),
        { value -> "${(value * 100).toInt()}%" }
    ) { value ->
        Engine.setStereoWidth(value)
    },
    knobParams
)

knobRow2.addView(
    RotaryKnob(
        "TEMPO",
        0.5f,
        2f,
        Engine.playbackSpeed(),
        { value -> "%.1fx".format(value) }
    ) { value ->
        Engine.setPlaybackSpeed(value)
    },
    knobParams
)

knobRow2.addView(
    RotaryKnob(
        "VOLUME",
        0f,
        1f,
        Engine.masterVolume(),
        { value -> "${(value * 100).toInt()}%" }
    ) { value ->
        Engine.setMasterVolume(value)
    },
    knobParams
)

col.addView(knobRow1, lp(MATCH, WRAP, 0, 2))
col.addView(knobRow2, lp(MATCH, WRAP, 0, 8))


// MONO AUDIO
val monoSwitch = Switch(this).apply {
    text = "MONO AUDIO"
    setTextColor(skin.text)
    textSize = 14f
    isChecked = Engine.isMonoAudio()

    setOnCheckedChangeListener { _, checked ->
        Engine.setMonoAudio(checked)
    }
}
col.addView(monoSwitch, lp(MATCH, WRAP, 0, 14))
    section("10-BAND EQUALIZER", "Fine tune your music sound")

        col.addView(
        button(
            if (Engine.isEqEnabled())
                "●  EQUALIZER ENABLED"
            else "○  EQUALIZER DISABLED"
        ) {
            Engine.toggleEq()
            showTab(3)
        }.apply {
            setTextColor(neonBlue)
            background = GradientDrawable().apply {
                setColor(Color.rgb(15, 18, 38))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), neonBlue)
            }
        },
        lp(MATCH, dp(46), 0, 8)
    )

    if (!Engine.eqAvailable() || Engine.eqBands() == 0) {
        col.addView(
            label(
                "Play a song to activate the equalizer.",
                13f, skin.sub
            ),
            lp(MATCH, WRAP, 4, 8)
        )
        return scroll(col)
    }

    col.addView(
        button("＋  SAVE MY EQ PRESET") {
            showSavePresetDialog()
        },
        lp(MATCH, dp(46), 0, 12)
    )

    section("SOUND PRESETS", "Choose your preferred sound profile")

    val presetNames = Engine.eqPresetNames()

    presetNames.forEachIndexed { index, name ->
        val custom = name.startsWith("★ ")
        val cleanName = if (custom) {
            name.removePrefix("★ ")
        } else {
            name
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card, 12)
            setPadding(dp(8), dp(3), dp(5), dp(3))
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
            }.apply {
                setTextColor(neonBlue)
                background = GradientDrawable().apply {
                    setColor(Color.rgb(15, 18, 38))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), neonPurple)
                }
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
                        }
                        .show()
                }
            )
        }

        col.addView(row, lp(MATCH, WRAP, 0, 4))
    }

        section("10-BAND NEON EQUALIZER", "Drag each glowing control to adjust sound")

    val range = Engine.eqRange()

    val frequencies = listOf(
        "31", "62", "125", "250", "500",
        "1K", "2K", "4K", "8K", "16K"
    )

    val eqScroll = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        background = rounded(Color.rgb(8, 10, 25), 16)
        setPadding(dp(5), dp(12), dp(5), dp(8))
    }

    val eqRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    for (i in 0 until Engine.eqBands()) {
        val bandColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(2), 0, dp(2), 0)
        }

        bandColumn.addView(
            label(
                "%.1f".format(Engine.eqLevel(i) / 100f),
                10f,
                neonBlue,
                true
            ).apply {
                gravity = Gravity.CENTER
            },
            lp(dp(38), WRAP, 0, 4)
        )

        val slider = VerticalEqSlider(
            i,
            range[0],
            range[1]
        ) { value ->
            Engine.setEqBand(i, value)
        }

        bandColumn.addView(
            slider,
            lp(dp(38), dp(205))
        )

        bandColumn.addView(
            label(
                frequencies.getOrElse(i) { "${Engine.eqHz(i)}" },
                10f,
                skin.text,
                true
            ).apply {
                gravity = Gravity.CENTER
            },
            lp(dp(38), WRAP, 5, 0)
        )

        eqRow.addView(
            bandColumn,
            lp(dp(42), WRAP)
        )
    }

    eqScroll.addView(eqRow)

    col.addView(
        eqScroll,
        lp(MATCH, dp(260), 0, 14)
    )
    var selectedParametricBand = 0

val parametricInfo = label(
    "SELECTED BAND: 1  •  ${Engine.eqHz(0)} Hz",
    13f,
    neonBlue,
    true
)

val parametricGraph = ParametricGraphView { band ->
    selectedParametricBand = band
    parametricInfo.text =
        "SELECTED BAND: ${band + 1}  •  ${Engine.eqHz(band)} Hz"
}

parametricGraph.selectedBand = selectedParametricBand

col.addView(
    parametricGraph,
    lp(MATCH, dp(190), 0, 8)
)

col.addView(
    parametricInfo,
    lp(MATCH, WRAP, 0, 10)
)
        section("PARAMETRIC EQ", "Customize frequency and Q factor for each band")

for (i in 0 until Engine.eqBands()) {

        val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.rgb(15, 18, 38))
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), neonPurple)
        }
        setPadding(dp(12), dp(9), dp(12), dp(9))
    }

    val title = label(
        "${Engine.eqHz(i)} Hz  •  Q ${"%.1f".format(Engine.eqQ(i))}",
        13f,
        neonBlue,
        true
    )

    card.addView(title, lp(MATCH, WRAP))

    card.addView(
        label("FREQUENCY", 10f, neonPurple, true),
        lp(MATCH, WRAP, 0, 5)
    )

    val frequencyBar = SeekBar(this).apply {
        max = 19980
        progress = (Engine.eqHz(i) - 20).coerceIn(0, max)
    }

    frequencyBar.setOnSeekBarChangeListener(
        object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(
                seekBar: SeekBar?,
                progress: Int,
                fromUser: Boolean
            ) {
                if (fromUser) {
                    val hz = progress + 20
                    Engine.setEqFrequency(i, hz)
                    title.text =
                        "$hz Hz  •  Q ${"%.1f".format(Engine.eqQ(i))}"
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }
    )

    card.addView(frequencyBar, lp(MATCH, WRAP))

    card.addView(
        label("Q FACTOR", 10f, neonPurple, true),
        lp(MATCH, WRAP, 0, 5)
    )

    val qBar = SeekBar(this).apply {
        max = 99
        progress = ((Engine.eqQ(i) - 0.1f) * 10f)
            .toInt().coerceIn(0, 99)
    }

    qBar.setOnSeekBarChangeListener(
        object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(
                seekBar: SeekBar?,
                progress: Int,
                fromUser: Boolean
            ) {
                if (fromUser) {
                    val q = 0.1f + progress / 10f
                    Engine.setEqQ(i, q)
                    title.text =
                        "${Engine.eqHz(i)} Hz  •  Q ${"%.1f".format(q)}"
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }
    )

    card.addView(qBar, lp(MATCH, WRAP))

    col.addView(card, lp(MATCH, WRAP, 0, 6))
}
        col.addView(
        button("↺  RESET EQUALIZER") {
            Engine.resetEq()
            showTab(3)
        }.apply {
            setTextColor(neonBlue)
            background = GradientDrawable().apply {
                setColor(Color.rgb(15, 18, 38))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), neonBlue)
            }
        },
        lp(MATCH, dp(48), 0, 14)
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
    col.setPadding(dp(14), dp(12), dp(14), dp(16))

    col.addView(
        label("LOOK & FEEL", 24f, skin.text, true),
        lp(MATCH, WRAP, 0, 4)
    )

    col.addView(
        label("Choose your player style", 13f, skin.sub),
        lp(MATCH, WRAP, 0, 16)
    )

    val selectedIndex = prefs.getInt("skin", 0)

    SKINS.forEachIndexed { index, item ->
        val selected = index == selectedIndex

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(item.card, 18)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
            isFocusable = true
        }

        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        heading.addView(
            label(item.name, 17f, item.accent, true),
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        heading.addView(
            label(
                if (selected) "✓ SELECTED" else "PREVIEW",
                11f,
                item.accent,
                true
            )
        )

        card.addView(heading, lp(MATCH, WRAP))

        val preview = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(4))
        }

        listOf(item.bg, item.card, item.accent, item.text).forEach { color ->
            val swatch = View(this).apply {
                background = rounded(color, 10)
            }
            preview.addView(
                swatch,
                LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                    marginEnd = dp(7)
                }
            )
        }

        card.addView(preview, lp(MATCH, WRAP))

        card.addView(
            label(
                if (selected) "Currently active theme" else "Tap to apply this theme",
                12f,
                item.sub
            ),
            lp(MATCH, WRAP, 0, 4)
        )

        card.setOnClickListener {
            skin = item
            prefs.edit().putInt("skin", index).apply()
            root.setBackgroundColor(skin.bg)
            applyMiniDiscStyle()
            showTab(4)
        }

        col.addView(card, lp(MATCH, WRAP, 0, 10))
    }

    return scroll(col)
}


    private fun applyMiniDiscStyle() {
        refreshHomePlayer()
        if (showingNowPlaying) {
            Engine.currentTrack()?.let { openNowPlaying() }
        }
    }

private fun artwork(track: Track): Bitmap? {
    return null
}

private fun loadArtwork(
    track: Track,
    target: View,
    apply: (Bitmap?) -> Unit
) {
    val key = track.uri.toString()
    target.tag = key

    val cached = artworkCache.get(key)
    if (cached != null) {
        apply(cached)
        return
    }

    artworkExecutor.execute {
        var bitmap: Bitmap? = null

        try {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(this, track.uri)
                val bytes = retriever.embeddedPicture

                if (bytes != null) {
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = 2
                    }
                    bitmap = BitmapFactory.decodeByteArray(
                        bytes, 0, bytes.size, options
                    )
                }
            } finally {
                retriever.release()
            }
        } catch (_: Exception) {
            bitmap = null
        }

        bitmap?.let { artworkCache.put(key, it) }

        ui.post {
            if (!isDestroyed && target.tag == key) {
                apply(bitmap)
            }
        }
    }
}
    
    private fun openNowPlaying() {
        val track = Engine.currentTrack() ?: return
        nowPlayingVisualizer?.setPlaying(false)
nowPlayingVisualizer = null
        largeDeck?.setPlaying(false)
        largeDeck = null
        showingLibrary = false
        showingNowPlaying = true
        displayedUri = track.uri.toString()
        content.removeAllViews()
        content.addView(nowPlayingView(track), lp(MATCH, MATCH))
        syncDiscAnimation()
    }

    
private fun nowPlayingView(track: Track): View {
    val neonBlue = Color.rgb(0, 190, 255)
    val neonPurple = Color.rgb(190, 40, 255)
    val dark = Color.rgb(5, 7, 18)
    val panel = Color.rgb(15, 18, 38)
    val white = Color.WHITE

    val root = column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(16), dp(10), dp(16), dp(18))
        setBackgroundColor(dark)
    }

    fun neonCard(): GradientDrawable {
        return GradientDrawable().apply {
            setColor(panel)
            cornerRadius = dp(20).toFloat()
            setStroke(dp(1), neonPurple)
        }
    }

    val header = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    header.addView(
        label("RAJU  •  NOW PLAYING", 16f, neonBlue, true),
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )

    header.addView(
        control("⌄", 27f) { closeNowPlaying() },
        lp(dp(48), dp(48))
    )

    root.addView(header, lp(MATCH, dp(52)))

        val coverPanel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER

        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.rgb(0, 100, 210),
                Color.rgb(125, 35, 210)
            )
        ).apply {
            cornerRadius = dp(20).toFloat()
            setStroke(dp(2), neonBlue)
        }

        elevation = dp(12).toFloat()
        setPadding(dp(12), dp(12), dp(12), dp(12))
    }

    val albumCover = ImageView(this).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = rounded(dark, 18)
                clipToOutline = true
        setImageResource(android.R.drawable.ic_menu_gallery)
    }

    coverPanel.addView(
        albumCover,
        lp(MATCH, dp(225))
    )

    root.addView(
        coverPanel,
        lp(MATCH, WRAP, 8, 16)
    )

    loadArtwork(track, albumCover) { bitmap ->
        if (bitmap != null) {
            albumCover.setImageBitmap(bitmap)
        }
    }

nowPlayingVisualizer = LiveVisualizerView(this).apply {
    setStyle(
        prefs.getInt("live_visualizer_style", 0)
            .coerceIn(0, 15)
    )
    setAudioSessionId(Engine.audioSessionId())
    setPlaying(Engine.isPlaying)
    background = rounded(Color.rgb(2, 4, 16), 14)
}

root.addView(
    nowPlayingVisualizer,
    lp(MATCH, dp(190), 10, 4)
)

    root.addView(
                label(track.title, 21f, white, true).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            setShadowLayer(14f, 0f, 0f, neonBlue)
        },
        lp(MATCH, WRAP, 8, 8)
    )

    root.addView(
        label(track.artist, 14f, neonBlue).apply {
            gravity = Gravity.CENTER
            maxLines = 1
                        setShadowLayer(9f, 0f, 0f, neonBlue)
        },
        lp(MATCH, WRAP, 4, 12)
    )
    lateinit var favoriteButton: TextView

    fun updateFavoriteButton() {
        val saved = Engine.isFav(track)
        favoriteButton.text =
            if (saved) "♥  ADDED TO FAVORITES"
            else "♡  ADD TO FAVORITES"

        favoriteButton.setTextColor(
            if (saved) Color.rgb(255, 80, 145) else white
        )

        favoriteButton.background = GradientDrawable().apply {
            setColor(panel)
            cornerRadius = dp(14).toFloat()
            setStroke(
                dp(1),
                if (saved) Color.rgb(255, 80, 145) else neonPurple
            )
        }
                    favoriteButton.setShadowLayer(
                if (saved) 16f else 0f,
                0f,
                0f,
                Color.rgb(255, 80, 145)
            )
    }

    favoriteButton = control(
        if (Engine.isFav(track)) "♥  ADDED TO FAVORITES"
        else "♡  ADD TO FAVORITES",
        13f
    ) {
        Engine.toggleFav(track)
        updateFavoriteButton()
    }

    updateFavoriteButton()

    root.addView(
        favoriteButton,
        lp(MATCH, dp(48), 4, 12)
    )
    val seek = SeekBar(this).apply {
        max = maxOf(1, Engine.duration())
        progress = Engine.position().coerceIn(0, max)
        progressTintList =
            android.content.res.ColorStateList.valueOf(neonPurple)
        thumbTintList =
            android.content.res.ColorStateList.valueOf(neonBlue)
                    setLayerType(View.LAYER_TYPE_SOFTWARE, null)
    }

    detailSeek = seek

    seek.setOnSeekBarChangeListener(
        object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(
                s: SeekBar?,
                progress: Int,
                fromUser: Boolean
            ) {
                if (fromUser) Engine.seekTo(progress)
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        }
    )

    root.addView(seek, lp(MATCH, WRAP, 8, 2))

    val times = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

        timeCurrent = label(
        formatTime(Engine.position()), 13f, neonBlue, true
    ).apply {
        typeface = android.graphics.Typeface.MONOSPACE
                    setShadowLayer(8f, 0f, 0f, neonBlue)
    }

    timeTotal = label(
        formatTime(Engine.duration()), 13f, neonPurple, true
    ).apply {
        typeface = android.graphics.Typeface.MONOSPACE
                setShadowLayer(8f, 0f, 0f, Color.rgb(170, 80, 255))
    }

    times.addView(
        timeCurrent,
        LinearLayout.LayoutParams(0, WRAP, 1f)
    )

    times.addView(timeTotal, lp(WRAP, WRAP))

    root.addView(times, lp(MATCH, WRAP, 2, 12))

    val controls = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        background = neonCard()
        setPadding(dp(4), dp(5), dp(4), dp(5))
    }

        fun updateModeButton(
        button: TextView,
        enabled: Boolean,
        activeColor: Int
    ) {
        button.setTextColor(if (enabled) activeColor else white)
        button.background = GradientDrawable().apply {
            setColor(panel)
            cornerRadius = dp(14).toFloat()
            setStroke(
                dp(1),
                if (enabled) activeColor else Color.DKGRAY
            )
        }
    }

    lateinit var shuffleButton: TextView
    shuffleButton = control("⇄", 21f) {
        Engine.toggleShuffle()
        updateModeButton(
            shuffleButton,
            Engine.shuffle,
            neonBlue
        )
    }
    updateModeButton(shuffleButton, Engine.shuffle, neonBlue)

    controls.addView(shuffleButton, lp(dp(48), dp(58)))

    controls.addView(
        control("⏮", 25f) {
            Engine.prev()
        },
        lp(dp(52), dp(58))
    )

    detailPlay = control(
        if (Engine.isPlaying) "Ⅱ" else "▶", 30f
    ) {
        Engine.toggle()
        detailPlay?.text =
            if (Engine.isPlaying) "Ⅱ" else "▶"
        largeDeck?.setPlaying(Engine.isPlaying)
        nowPlayingVisualizer?.setPlaying(Engine.isPlaying)
        refreshHomePlayer()
    }

    detailPlay?.apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.rgb(25, 15, 65))
            setStroke(dp(3), neonBlue)
        }
        setTextColor(white)
        elevation = dp(8).toFloat()
    }

    controls.addView(
        detailPlay,
        lp(dp(72), dp(72))
    )

    controls.addView(
        control("⏭", 25f) {
            Engine.next()
        },
        lp(dp(52), dp(58))
    )

    lateinit var repeatButton: TextView
    repeatButton = control("↻", 21f) {
        Engine.cycleRepeat()
        updateModeButton(
            repeatButton,
            Engine.repeat != 0,
            neonPurple
        )
    }
    updateModeButton(
        repeatButton,
        Engine.repeat != 0,
        neonPurple
    )

    controls.addView(repeatButton, lp(dp(48), dp(58)))

    root.addView(
        controls,
        lp(MATCH, WRAP, 8, 14)
    )

    val actions = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = neonCard()
        setPadding(dp(10), dp(10), dp(10), dp(10))
    }

        actions.addView(
        button("☷  PLAYBACK QUEUE") {
            showPlaybackQueue()
        }.apply {
            setTextColor(neonBlue)
            background = GradientDrawable().apply {
                setColor(panel)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), neonBlue)
            }
        },
        lp(MATCH, dp(48), 3, 6)
    )

        actions.addView(
        button("♫  VIEW LYRICS") {
            if (prefs.getBoolean("lyrics_enabled", true)) {
                showLyrics(track)
            } else {
                Toast.makeText(
                    this,
                    "Lyrics is OFF",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }.apply {
            setTextColor(neonPurple)
            background = GradientDrawable().apply {
                setColor(panel)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), neonPurple)
            }
        },
        lp(MATCH, dp(48), 3, 6)
    )

        actions.addView(
        button("⌄  CLOSE PLAYER") {
            closeNowPlaying()
        }.apply {
            setTextColor(neonBlue)
            background = GradientDrawable().apply {
                setColor(panel)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), neonBlue)
            }
        },
        lp(MATCH, dp(48), 3, 3)
    )

    root.addView(
        actions,
        lp(MATCH, WRAP, 4, 12)
    )

    return scroll(root)
}

private fun showPlaybackQueue() {
    val tracks = Engine.queueTracks()
    val current = Engine.queuePosition()

    if (tracks.isEmpty()) {
        Toast.makeText(
            this,
            "Queue is empty",
            Toast.LENGTH_SHORT
        ).show()
        return
    }

    val items = tracks.mapIndexed { index, track ->
        val marker = if (index == current) "▶ " else ""
        "$marker${index + 1}. ${track.title}\n   ${track.artist}"
    }.toTypedArray()

    AlertDialog.Builder(this)
        .setTitle("PLAYBACK QUEUE (${tracks.size})")
        .setItems(items) { _, which ->
            Engine.playQueueItem(which)
            openNowPlaying()
        }
        .setNegativeButton("CLOSE", null)
        .show() 
}
    private var sleepTimerTask: Runnable? = null
private fun showLyricsToggle() {
    val enabled = prefs.getBoolean("lyrics_enabled", true)

    AlertDialog.Builder(this)
        .setTitle("LYRICS")
        .setMessage(
            if (enabled) "Lyrics বর্তমানে চালু আছে।"
            else "Lyrics বর্তমানে বন্ধ আছে।"
        )
        .setPositiveButton(
            if (enabled) "TURN OFF" else "TURN ON"
        ) { _, _ ->
            prefs.edit()
                .putBoolean("lyrics_enabled", !enabled)
                .apply()

            Toast.makeText(
                this,
                if (enabled) "Lyrics OFF" else "Lyrics ON",
                Toast.LENGTH_SHORT
            ).show()
        }
        .setNegativeButton("CLOSE", null)
        .show()
}

private fun showLyrics(track: Track) {
    val loading = ProgressBar(this)

    val dialog = AlertDialog.Builder(this)
        .setTitle("♪ LYRICS")
        .setView(loading)
        .setNegativeButton("CLOSE", null)
        .create()

    dialog.show()

    LyricsHelper.fetch(
        track.title,
        track.artist,
        Engine.duration()
    ) { result ->

        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread

            if (result == null) {
                dialog.dismiss()

                AlertDialog.Builder(this)
                    .setTitle("LYRICS NOT FOUND")
                    .setMessage(
                        "এই গানের Lyrics পাওয়া যায়নি।\n" +
                        "ইন্টারনেট সংযোগ পরীক্ষা করুন।"
                    )
                    .setPositiveButton("বাংলা Lyrics খুঁজুন") { _, _ ->
    val query = "${track.title} ${track.artist} বাংলা lyrics"
    val url = "https://www.google.com/search?q=" + Uri.encode(query)

    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
        Toast.makeText(this, "Browser পাওয়া যায়নি", Toast.LENGTH_SHORT).show()
    }
}
.setNegativeButton("বন্ধ", null)
                    .show()

                return@runOnUiThread
            }

            
            val lyricsText = TextView(this).apply {
                text = result.lyrics
                textSize = 18f
                setTextColor(Color.rgb(0, 190, 255))
                setPadding(dp(20), dp(20), dp(20), dp(20))
                setLineSpacing(dp(8).toFloat(), 1.1f)
                setTextIsSelectable(true)
                setBackgroundColor(Color.rgb(5, 7, 18))
            }

            val scrollView = ScrollView(this).apply {
                setBackgroundColor(Color.rgb(5, 7, 18))
                addView(lyricsText)
                isFillViewport = true
            }
            dialog.setView(scrollView)
            dialog.setTitle(
                if (result.synced) "♪ SYNCED LYRICS"
                else "♪ LYRICS"
            )

            dialog.window?.setLayout(
                (resources.displayMetrics.widthPixels * 0.90f).toInt(),
                (resources.displayMetrics.heightPixels * 0.75f).toInt()
            )
        }
    }
}
private fun showSleepTimer() {
        val input = EditText(this).apply {
        hint = "Minutes (e.g. 30)"
        inputType = InputType.TYPE_CLASS_NUMBER
        setTextColor(Color.rgb(0, 190, 255))
        setHintTextColor(Color.rgb(190, 40, 255))
        setPadding(dp(16), dp(12), dp(16), dp(12))
        background = GradientDrawable().apply {
            setColor(Color.rgb(15, 18, 38))
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), Color.rgb(190, 40, 255))
        }
    }

       val dialog = AlertDialog.Builder(this)
        .setTitle("SLEEP TIMER")
        .setMessage("গান কত মিনিট পর বন্ধ হবে?")
        .setView(input)
        .setPositiveButton("START") { _, _ ->
            val minutes = input.text.toString().toIntOrNull()

            if (minutes == null || minutes !in 1..1440) {
                Toast.makeText(
                    this, "১ থেকে ১৪৪০ মিনিট দিন",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                sleepTimerTask?.let { ui.removeCallbacks(it) }

                val task = Runnable {
                    Engine.pause()
                    sleepTimerTask = null
                    Toast.makeText(
                        this, "Sleep Timer: Music stopped",
                        Toast.LENGTH_LONG
                    ).show()
                }

                sleepTimerTask = task
                ui.postDelayed(task, minutes * 60 * 1000L)

                Toast.makeText(
                    this, "Timer started: $minutes minutes",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        .setNegativeButton("CANCEL", null)
        .setNeutralButton("STOP TIMER") { _, _ ->
            sleepTimerTask?.let { ui.removeCallbacks(it) }
            sleepTimerTask = null
            Toast.makeText(
                this, "Sleep Timer cancelled",
                Toast.LENGTH_SHORT
            ).show()
        }
        .create()

    dialog.setOnShowListener {
        dialog.window?.setBackgroundDrawable(
            GradientDrawable().apply {
                setColor(Color.rgb(5, 7, 18))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.rgb(190, 40, 255))
            }
        )
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            ?.setTextColor(Color.rgb(0, 190, 255))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
            ?.setTextColor(Color.rgb(190, 40, 255))
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            ?.setTextColor(Color.rgb(0, 190, 255))
    }
    dialog.show()
    
}
private fun showGaplessControls() {
    val enabled = Engine.isGaplessEnabled()

        val dialog = AlertDialog.Builder(this)
        .setTitle("GAPLESS PLAYBACK")
        .setMessage(
            if (enabled)
                "Gapless Playback বর্তমানে চালু আছে।"
            else
                "Gapless Playback বর্তমানে বন্ধ আছে।"
        )
        .setPositiveButton(
            if (enabled) "TURN OFF" else "TURN ON"
        ) { _, _ ->
            Engine.toggleGapless()

            Toast.makeText(
                this,
                if (Engine.isGaplessEnabled())
                    "Gapless Playback ON"
                else
                    "Gapless Playback OFF",
                Toast.LENGTH_SHORT
            ).show()
        }
        .setNegativeButton("CLOSE", null)
        .create()

    dialog.setOnShowListener {
        dialog.window?.setBackgroundDrawable(
            GradientDrawable().apply {
                setColor(Color.rgb(5, 7, 18))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.rgb(190, 40, 255))
            }
        )
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            ?.setTextColor(Color.rgb(0, 190, 255))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
            ?.setTextColor(Color.rgb(190, 40, 255))
    }
    dialog.show()
}
private fun showPlaybackControls() {
    val speeds = arrayOf(
        "0.5x",
        "0.75x",
        "1.0x (Normal)",
        "1.25x",
        "1.5x",
        "1.75x",
        "2.0x"
    )

    val values = floatArrayOf(
        0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f
    )

    val current = Engine.playbackSpeed()
    val selected = values.indices.minByOrNull {
        kotlin.math.abs(values[it] - current)
    } ?: 2

        val dialog = AlertDialog.Builder(this)
        .setTitle("PLAYBACK SPEED")
        .setSingleChoiceItems(speeds, selected) { dialog, which ->
            Engine.setPlaybackSpeed(values[which])
            Toast.makeText(
                this,
                "Playback speed: ${speeds[which]}",
                Toast.LENGTH_SHORT
            ).show()
            dialog.dismiss()
        }
        .setNegativeButton("CLOSE", null)
        .create()

    dialog.setOnShowListener {
        dialog.window?.setBackgroundDrawable(
            GradientDrawable().apply {
                setColor(Color.rgb(5, 7, 18))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.rgb(190, 40, 255))
            }
        )
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
            ?.setTextColor(Color.rgb(0, 190, 255))
    }
    dialog.show()
}
    private fun formatTime(ms: Int): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val minutes = total / 60
        val seconds = total % 60
        return "%d:%02d".format(minutes, seconds)
    }

    private fun closeNowPlaying() {
        nowPlayingVisualizer?.setPlaying(false)
nowPlayingVisualizer = null
        largeDeck?.setPlaying(false)
        largeDeck = null
        if (!goBackToPreviousScreen()) {
            showingNowPlaying = false
            showTab(tab)
        }
    }

    private fun syncDiscAnimation() {
        miniDeck?.invalidate()
        liveVisualizer?.invalidate()
        homeLiveVisualizer?.invalidate()
        nowPlayingVisualizer?.invalidate()
    }


    private val ticker = object : Runnable {
        override fun run() {
            if (showingNowPlaying) {
                val seek = detailSeek

                if (seek != null) {
                    val duration = maxOf(1, Engine.duration())
                    seek.max = duration
                    seek.progress = Engine.position().coerceIn(0, duration)
                }

                timeCurrent?.text = formatTime(Engine.position())
                timeTotal?.text = formatTime(Engine.duration())

                detailPlay?.text =
                    if (Engine.isPlaying) "⏸" else "▶"
                largeDeck?.setPlaying(Engine.isPlaying)
                nowPlayingVisualizer?.apply {
    setAudioSessionId(Engine.audioSessionId())
    setPlaying(Engine.isPlaying)
}
            }

            // প্রতি ৫০০ মিলিসেকেন্ডে প্লেয়ার নতুন করে তৈরি করা যাবে না।
            ui.postDelayed(this, 500)
        }
    }

    private fun refresh() {
    refreshHomePlayer()

    if (showingNowPlaying) {
        val track = Engine.currentTrack()

        if (track != null && displayedUri != track.uri.toString()) {
            openNowPlaying()
            nowPlayingVisualizer?.restartCapture()
        } else {
            detailPlay?.text =
    if (Engine.isPlaying) "Ⅱ" else "▶"

largeDeck?.setPlaying(Engine.isPlaying)

nowPlayingVisualizer?.apply {
    setAudioSessionId(Engine.audioSessionId())
    setPlaying(Engine.isPlaying)
}
        }
    }
}
    }
