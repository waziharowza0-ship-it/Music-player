package com.raju.bassplayer

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.LayerDrawable
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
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
    private var folder: String? = null
    private var showingNowPlaying = false
    private var displayedUri: String? = null
    private var discAnimator: ObjectAnimator? = null

    private var miniDisc: ImageView? = null
    private var miniDiscContainer: FrameLayout? = null
    private var miniStyleBadge: TextView? = null
    private var miniDiscAnimator: ValueAnimator? = null
    private var miniDisplayedUri: String? = null
    private var miniAnimationStyle = 0

    private val miniStyles = listOf("Vinyl Disc", "CD Disc", "Cassette", "Reel Tape", "Neon Disc")
    private val miniStyleSymbols = listOf("◉", "💿", "▣", "🎞", "✧")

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
        ) {
            scan()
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Engine.init(this)

        prefs = getSharedPreferences("ui", MODE_PRIVATE)
        skin = SKINS[
            prefs.getInt("skin", 0).coerceIn(0, SKINS.size - 1)
        ]
        miniAnimationStyle = prefs.getInt("mini_animation_style", 0).coerceIn(0, 4)

        buildUi()
        Engine.addListener(listener)
        askPermissions()
        showTab(0)
        ui.post(ticker)
    }

    override fun onDestroy() {
        Engine.removeListener(listener)
        ui.removeCallbacksAndMessages(null)
        stopDisc()
        miniDiscAnimator?.cancel()
        miniDiscAnimator = null
        miniDiscContainer = null
        miniStyleBadge = null
        super.onDestroy()
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (showingNowPlaying) {
            closeNowPlaying()
        } else if (folder != null) {
            folder = null
            showTab(1)
        } else {
            super.onBackPressed()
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
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) !=
                PackageManager.PERMISSION_GRANTED
        }

        if (missing.isEmpty()) scan()
        else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun scan() {
        Engine.scan {
            if (!showingNowPlaying) showTab(tab)

            if (it == 0) {
                Toast.makeText(
                    this,
                    "No songs found",
                    Toast.LENGTH_SHORT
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

        root.addView(label("Bass Player", 23f, skin.text, true))

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val names = listOf(
            "Songs", "Folders", "Favorites", "Equalizer", "Theme"
        )

        names.forEachIndexed { index, name ->
            val item = label(name, 11f, skin.sub, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(12), dp(2), dp(12))
                setOnClickListener { showTab(index) }
            }

            tabs.addView(
                item,
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        }

        root.addView(tabs, lp(MATCH, WRAP, 12))

        content = FrameLayout(this)
        root.addView(
            content,
            LinearLayout.LayoutParams(MATCH, 0, 1f)
        )

        root.addView(buildPlayer(), lp(MATCH, WRAP, 10))
        setContentView(root)
    }

    // HOME MINI PLAYER

    private fun buildPlayer(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(skin.card, 18)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        miniDiscContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(76), dp(76)).apply {
                rightMargin = dp(10)
            }
        }

        miniDisc = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(skin.card)
                setStroke(dp(3), skin.accent)
            }
            clipToOutline = true
            contentDescription = "Now playing album artwork"
            setImageResource(android.R.drawable.ic_media_play)
        }

        miniDiscContainer?.addView(
            miniDisc,
            FrameLayout.LayoutParams(MATCH, MATCH)
        )

        miniStyleBadge = label(
            miniStyleSymbols[miniAnimationStyle],
            24f,
            skin.accent,
            true
        ).apply {
            gravity = Gravity.CENTER
            setShadowLayer(dp(3).toFloat(), 0f, 0f, 0xFF000000.toInt())
            isClickable = false
        }

        miniDiscContainer?.addView(
            miniStyleBadge,
            FrameLayout.LayoutParams(MATCH, MATCH)
        )

        card.addView(miniDiscContainer)
        applyMiniDiscStyle()

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        card.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))

        nowTitle = label("Choose a song", 14f, skin.text, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        nowArtist = label("Bass Player", 11f, skin.sub).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        info.addView(nowTitle)
        info.addView(nowArtist)

        info.addView(
            button("OPEN NOW PLAYING") {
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

        val prev = control("⏮", 18f) {
            Engine.prev()
        }

        bPlay = control("▶", 22f) {
            Engine.toggle()
        }

        val next = control("⏭", 18f) {
            Engine.next()
        }

        bRepeat = control("↻", 16f) {
            Engine.cycleRepeat()
        }

        bFav = control("♡", 19f) {
            Engine.currentTrack()?.let {
                Engine.toggleFav(it)
            }
        }

        listOf(
            bShuffle, prev, bPlay, next, bRepeat, bFav
        ).forEach {
            controls.addView(
                it,
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )
        }

        info.addView(controls)

        miniDiscAnimator?.cancel()
        miniDiscAnimator = null
        return card
    }

    private fun showTab(index: Int) {
        tab = index
        if (index != 1) folder = null

        showingNowPlaying = false
        displayedUri = null
        detailSeek = null
        stopDisc()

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
                    openNowPlaying()
                }
            },
            lp(MATCH, WRAP, 0, 10)
        )

        col.addView(
            button("Rescan music") { scan() },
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
                        folder = name
                        showTab(1)
                    },
                    lp(MATCH, WRAP, 0, 8)
                )
            }
                    } else {
            col.addView(
                button("← Back to folders") {
                    folder = null
                    showTab(1)
                },
                lp(MATCH, WRAP, 0, 10)
            )

            val list = Engine.tracks.filter {
                it.folder == folder
            }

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
            openNowPlaying()
        }

        return row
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

    // AUDIO EFFECTS AND EQUALIZER

    private fun equalizerView(): View {
        val col = column()

        col.addView(label("Audio Effects", 22f, skin.text, true))

        col.addView(
            label("Bass Boost", 18f, skin.text, true),
            lp(MATCH, WRAP, 12, 4)
        )

        col.addView(
            button(
                if (Engine.isBassEnabled())
                    "Bass Boost: ON"
                else
                    "Bass Boost: OFF"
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
                else
                    "Play a song to activate Bass Boost",
                12f,
                skin.sub
            )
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

        col.addView(bassBar, lp(MATCH, WRAP, 0, 12))

        col.addView(
            label("3D Virtualizer", 18f, skin.text, true)
        )

        col.addView(
            button(
                if (Engine.isVirtualizerEnabled())
                    "3D Virtualizer: ON"
                else
                    "3D Virtualizer: OFF"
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
                else
                    "Play a song to activate 3D Virtualizer",
                12f,
                skin.sub
            )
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

        col.addView(
            label("Equalizer", 22f, skin.text, true)
        )

        col.addView(
            button(
                if (Engine.isEqEnabled())
                    "Equalizer: ON"
                else
                    "Equalizer: OFF"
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
                    14f,
                    skin.sub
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

            val loadButton = button(name) {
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
            }

            row.addView(
                loadButton,
                LinearLayout.LayoutParams(0, WRAP, 1f)
            )

            if (custom) {
                row.addView(
                    button("✕") {
                        AlertDialog.Builder(this)
                            .setTitle("Delete preset?")
                            .setMessage("Delete \"$cleanName\"?")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Delete") { _, _ ->
                                val deleted =
                                    Engine.deleteEqPreset(cleanName)

                                Toast.makeText(
                                    this,
                                    if (deleted) "Preset deleted"
                                    else "Delete failed",
                                    Toast.LENGTH_SHORT
                                ).show()

                                showTab(3)
                            }
                            .show()
                    },
                    LinearLayout.LayoutParams(
                        dp(58),
                        WRAP
                    ).apply {
                        leftMargin = dp(6)
                    }
                )
            }

            col.addView(row, lp(MATCH, WRAP, 0, 6))
        }

        col.addView(
            label("10 Band Equalizer", 18f, skin.text, true),
            lp(MATCH, WRAP, 12, 8)
        )

        val range = Engine.eqRange()

        for (i in 0 until Engine.eqBands()) {
            col.addView(
                label(
                    "${Engine.eqHz(i)} Hz",
                    13f,
                    skin.text,
                    true
                )
            )

            val bar = SeekBar(this).apply {
                max = (range[1] - range[0]).coerceAtLeast(1)
                progress = (Engine.eqLevel(i) - range[0])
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
                            Engine.setEqBand(i, progress + range[0])
                        }
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                }
            )

            col.addView(bar)
        }

        col.addView(
            button("Reset Equalizer") {
                Engine.resetEq()
                showTab(3)
            },
            lp(MATCH, WRAP, 12)
        )

        return scroll(col)
    }

    // SAVE CUSTOM EQ PRESET

    private fun showSavePresetDialog() {
        val input = EditText(this).apply {
            hint = "Enter preset name"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(
                input,
                LinearLayout.LayoutParams(MATCH, WRAP)
            )
        }

        AlertDialog.Builder(this)
            .setTitle("Save Equalizer Preset")
            .setMessage("Give your EQ setting a name.")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim()

                if (name.isEmpty()) {
                    Toast.makeText(
                        this,
                        "Please enter a preset name",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    val saved = Engine.saveEqPreset(name)

                    Toast.makeText(
                        this,
                        if (saved) "Preset saved successfully"
                        else "Invalid preset name",
                        Toast.LENGTH_SHORT
                    ).show()

                    showTab(3)
                }
            }
            .show()
    }

    private fun themeView(): View {
        val col = column()

        col.addView(
            label("Mini Player Animation", 20f, skin.text, true),
            lp(MATCH, WRAP, 0, 8)
        )

        col.addView(
            button("🎞  Change Animation: ${miniStyles[miniAnimationStyle]}") {
                AlertDialog.Builder(this)
                    .setTitle("Choose Mini Player Animation")
                    .setSingleChoiceItems(
                        miniStyles.toTypedArray(),
                        miniAnimationStyle
                    ) { dialog, which ->
                        miniAnimationStyle = which.coerceIn(0, 4)
                        prefs.edit()
                            .putInt("mini_animation_style", miniAnimationStyle)
                            .apply()
                        applyMiniDiscStyle()
                        dialog.dismiss()
                        showTab(4)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            },
            lp(MATCH, WRAP, 0, 14)
        )

        SKINS.forEachIndexed { index, item ->
            col.addView(
                button(
                    if (skin.name == item.name)
                        "✓  ${item.name}"
                    else item.name
                ) {
                    prefs.edit().putInt("skin", index).apply()
                    skin = item
                    buildUi()
                    showTab(4)
                },
                lp(MATCH, WRAP, 0, 8)
            )
        }

        return scroll(col)
    }

    private fun artwork(track: Track): Bitmap? {
        val retriever = MediaMetadataRetriever()

        return try {
            retriever.setDataSource(this, track.uri)
            val bytes = retriever.embeddedPicture

            if (bytes != null) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else null
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }
        private fun openNowPlaying() {
        if (Engine.currentTrack() == null) {
            Toast.makeText(
                this,
                "Choose a song first",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        showingNowPlaying = true
        displayedUri = Engine.currentTrack()?.uri?.toString()

        stopDisc()
        content.removeAllViews()

        content.addView(
            nowPlayingView(),
            FrameLayout.LayoutParams(MATCH, MATCH)
        )

        refresh()
    }

    private fun nowPlayingView(): View {
        val track = Engine.currentTrack()

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        outer.addView(
            button("‹  BACK TO LIBRARY") {
                closeNowPlaying()
            },
            lp(MATCH, WRAP, 0, 8)
        )

        outer.addView(
            label("NOW PLAYING", 12f, skin.sub, true),
            lp(MATCH, WRAP, 0, 8)
        )

        val disc = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(skin.card)
                setStroke(dp(5), skin.accent)
            }
            clipToOutline = true

            val bitmap = track?.let { artwork(it) }

            if (bitmap != null) {
                setImageBitmap(bitmap)
            } else {
                setImageResource(android.R.drawable.ic_media_play)
            }
        }

        val side = (resources.displayMetrics.widthPixels - dp(100))
            .coerceAtMost(dp(270))

        outer.addView(
            disc,
            LinearLayout.LayoutParams(side, side).apply {
                topMargin = dp(12)
                bottomMargin = dp(12)
            }
        )

        discAnimator = ObjectAnimator.ofFloat(
            disc,
            View.ROTATION,
            0f,
            360f
        ).apply {
            duration = 12000L
            repeatCount = ObjectAnimator.INFINITE
            interpolator = LinearInterpolator()
        }

        detailTitle = label(
            track?.title ?: "Unknown",
            20f,
            skin.text,
            true
        ).apply {
            gravity = Gravity.CENTER
        }

        detailArtist = label(
            track?.artist ?: "",
            14f,
            skin.sub
        ).apply {
            gravity = Gravity.CENTER
        }

        outer.addView(detailTitle!!)
        outer.addView(detailArtist!!, lp(MATCH, WRAP, 4, 8))

        val times = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        timeCurrent = label("0:00", 12f, skin.sub)
        timeTotal = label("0:00", 12f, skin.sub)

        times.addView(
            timeCurrent,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        times.addView(
            timeTotal,
            LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                gravity = Gravity.END
            }
        )

        outer.addView(times)

        val trackHeight = dp(3)

        val seekBackground = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(3).toFloat()
            setColor(0xFF555555.toInt())
            setSize(1, trackHeight)
        }

        val seekProgress = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(3).toFloat()
            setColor(skin.accent)
            setSize(1, trackHeight)
        }

        val seekLayers = LayerDrawable(
            arrayOf(
                seekBackground,
                ClipDrawable(
                    seekProgress,
                    Gravity.START,
                    ClipDrawable.HORIZONTAL
                )
            )
        ).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }

        val seekThumb = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(skin.accent)
            setSize(dp(12), dp(12))
        }

        val seek = SeekBar(this).apply {
            max = Engine.duration().coerceAtLeast(1)
            progress = Engine.position().coerceIn(0, max)
            progressDrawable = seekLayers
            thumb = seekThumb
            splitTrack = false
            minHeight = dp(24)
            maxHeight = dp(24)
            setPadding(dp(2), 0, dp(2), 0)
        }

        detailSeek = seek

        seek.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    bar: SeekBar?,
                    value: Int,
                    fromUser: Boolean
                ) {
                    if (fromUser) {
                        timeCurrent?.text = formatTime(value)
                    }
                }

                override fun onStartTrackingTouch(bar: SeekBar?) {
                    dragging = true
                }

                override fun onStopTrackingTouch(bar: SeekBar?) {
                    Engine.seekTo(bar?.progress ?: 0)
                    dragging = false
                }
            }
        )

        outer.addView(seek, lp(MATCH, dp(30), 0, 8))

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }

        detailShuffle = control("⇄", 22f) {
            Engine.toggleShuffle()
        }

        controls.addView(
            detailShuffle!!,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        controls.addView(
            control("⏮", 27f) { Engine.prev() },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        detailPlay = control("▶", 32f) {
            Engine.toggle()
            refresh()
        }

        controls.addView(
            detailPlay!!,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        controls.addView(
            control("⏭", 27f) { Engine.next() },
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        detailRepeat = control("↻", 22f) {
            Engine.cycleRepeat()
        }

        controls.addView(
            detailRepeat!!,
            LinearLayout.LayoutParams(0, WRAP, 1f)
        )

        outer.addView(controls)

        detailFav = button("♡  Add to Favorites") {
            Engine.currentTrack()?.let {
                Engine.toggleFav(it)
            }
            refresh()
        }

        outer.addView(detailFav!!, lp(MATCH, WRAP, 8))

        return outer
    }

    private fun formatTime(ms: Int): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val minutes = total / 60
        val seconds = total % 60
        return "$minutes:${seconds.toString().padStart(2, '0')}"
    }

    private fun closeNowPlaying() {
        showingNowPlaying = false
        displayedUri = null
        detailSeek = null
        timeCurrent = null
        timeTotal = null
        stopDisc()
        showTab(tab)
    }

    private fun stopDisc() {
        discAnimator?.cancel()
        discAnimator = null
    }

    private fun syncDiscAnimation() {
        val animator = discAnimator ?: return
        if (!showingNowPlaying) return

        if (Engine.isPlaying) {
            if (!animator.isStarted) {
                animator.start()
            } else if (!animator.isRunning) {
                animator.resume()
            }
        } else {
            if (animator.isRunning) animator.pause()
        }
    }

    // HOME DISC ROTATION CONTROL

    private fun syncMiniDiscAnimation() {
        val target = miniDiscContainer ?: return

        if (Engine.isPlaying) {
            if (miniDiscAnimator?.isRunning == true) return

            miniDiscAnimator?.cancel()
            val startRotation = target.rotation

            miniDiscAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
                duration = 12000L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()

                addUpdateListener { animation ->
                    val angle = animation.animatedValue as Float
                    target.rotation = (startRotation + angle) % 360f
                }

                start()
            }
        } else {
            miniDiscAnimator?.cancel()
            miniDiscAnimator = null
        }
    }

    private fun applyMiniDiscStyle() {
        val image = miniDisc ?: return
        val badge = miniStyleBadge ?: return

        val stroke = when (miniAnimationStyle) {
            0 -> 0xFFB0B0B0.toInt()
            1 -> 0xFF55C8FF.toInt()
            2 -> 0xFFFFB74D.toInt()
            3 -> 0xFF66E0B8.toInt()
            else -> 0xFFFF4FE1.toInt()
        }

        image.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL

            setColor(
                when (miniAnimationStyle) {
                    2 -> 0xFF252525.toInt()
                    3 -> 0xFF172B28.toInt()
                    4 -> 0xFF24102D.toInt()
                    else -> skin.card
                }
            )

            setStroke(
                dp(if (miniAnimationStyle == 4) 4 else 3),
                stroke
            )
        }

        badge.text = miniStyleSymbols[miniAnimationStyle]
        badge.setTextColor(stroke)

        badge.textSize =
            if (miniAnimationStyle == 2 || miniAnimationStyle == 3) 28f
            else 24f

        badge.setShadowLayer(
            dp(if (miniAnimationStyle == 4) 7 else 3).toFloat(),
            0f,
            0f,
            stroke
        )

        badge.invalidate()
    }

    private val ticker = object : Runnable {
        override fun run() {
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
            syncMiniDiscAnimation()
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
            miniDiscAnimator?.cancel()
            miniDiscAnimator = null
            miniDiscContainer?.rotation = 0f

            val bitmap = track?.let { artwork(it) }

            if (bitmap != null) {
                miniDisc?.setImageBitmap(bitmap)
            } else {
                miniDisc?.setImageResource(
                    android.R.drawable.ic_media_play
                )
            }

            applyMiniDiscStyle()
        }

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

        bFav.text = if (Engine.isFav(track)) "♥" else "♡"

        if (showingNowPlaying && currentUri != displayedUri) {
            openNowPlaying()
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
        syncMiniDiscAnimation()
    }
}
