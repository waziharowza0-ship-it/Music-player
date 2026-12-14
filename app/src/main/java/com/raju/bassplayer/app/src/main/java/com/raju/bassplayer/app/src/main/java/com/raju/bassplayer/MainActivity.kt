package com.raju.bassplayer

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

class Skin(
    val name: String, bgHex: String, cardHex: String, textHex: String,
    subHex: String, accHex: String, val light: Boolean = false
) {
    val bg = Color.parseColor(bgHex)
    val card = Color.parseColor(cardHex)
    val text = Color.parseColor(textHex)
    val sub = Color.parseColor(subHex)
    val accent = Color.parseColor(accHex)
}

val skins = listOf(
    Skin("Ocean", "#14181A", "#1F272A", "#FFFFFF", "#93A09D", "#35C4CF"),
    Skin("Sunset", "#1E1412", "#2D1D19", "#FFF3EC", "#B59A90", "#FF8A4C"),
    Skin("Purple Night", "#15111F", "#211B33", "#F1ECFF", "#9C93B8", "#B388FF"),
    Skin("AMOLED", "#000000", "#141414", "#FFFFFF", "#8A8A8A", "#00E676"),
    Skin("Light", "#F3EFE8", "#FFFFFF", "#1D1B19", "#6F6A62", "#0E7C86", true)
)

object Engine {
    val mp = MediaPlayer()
    var eq: Equalizer? = null
    var bb: BassBoost? = null
    var vz: Virtualizer? = null
    var le: LoudnessEnhancer? = null
    val uris = ArrayList<Uri>()
    val names = ArrayList<String>()
    var idx = -1
    var ready = false
    var listener: (() -> Unit)? = null
    private var app: Context? = null
    lateinit var prefs: SharedPreferences

    fun init(c: Context) {
        if (ready) return
        val a = c.applicationContext
        app = a
        prefs = a.getSharedPreferences("bp", Context.MODE_PRIVATE)
        val sid = mp.audioSessionId
        try { eq = Equalizer(0, sid).also { it.enabled = true } } catch (e: Exception) {}
        try { bb = BassBoost(0, sid).also { it.enabled = true } } catch (e: Exception) {}
        try { vz = Virtualizer(0, sid).also { it.enabled = true } } catch (e: Exception) {}
        try { le = LoudnessEnhancer(sid).also { it.enabled = true } } catch (e: Exception) {}
        try {
            val q = eq
            if (q != null) {
                for (i in 0 until q.numberOfBands.toInt()) {
                    if (prefs.contains("b$i")) q.setBandLevel(i.toShort(), prefs.getInt("b$i", 0).toShort())
                }
            }
            bb?.setStrength(prefs.getInt("bb", 250).toShort())
            vz?.setStrength(prefs.getInt("vz", 0).toShort())
            le?.setTargetGain(prefs.getInt("le", 0))
        } catch (e: Exception) {}
        mp.setOnCompletionListener { next() }
        val saved = prefs.getString("list", "") ?: ""
        for (line in saved.split("\n")) {
            if (line.isBlank()) continue
            val p = line.split("\t")
            uris.add(Uri.parse(p[0]))
            names.add(if (p.size > 1) p[1] else "Track")
        }
        ready = true
    }

    fun playing(): Boolean = try { mp.isPlaying } catch (e: Exception) { false }

    fun setBand(i: Int, level: Int) {
        try { eq?.setBandLevel(i.toShort(), level.toShort()) } catch (e: Exception) {}
        prefs.edit().putInt("b$i", level).apply()
    }
    fun setBass(v: Int) {
        try { bb?.setStrength(v.toShort()) } catch (e: Exception) {}
        prefs.edit().putInt("bb", v).apply()
    }
    fun setSurround(v: Int) {
        try { vz?.setStrength(v.toShort()) } catch (e: Exception) {}
        prefs.edit().putInt("vz", v).apply()
    }
    fun setLoud(v: Int) {
        try { le?.setTargetGain(v) } catch (e: Exception) {}
        prefs.edit().putInt("le", v).apply()
    }

    fun scanAll(c: Context): Int {
        var added = 0
        val have = uris.toHashSet()
        val proj = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE)
        try {
            c.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj,
                MediaStore.Audio.Media.IS_MUSIC + "!=0 AND " + MediaStore.Audio.Media.DURATION + ">30000",
                null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC"
            )?.use { cur ->
                val idc = cur.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val tc = cur.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                while (cur.moveToNext()) {
                    val u = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cur.getLong(idc)
                    )
                    if (have.contains(u)) continue
                    uris.add(u)
                    names.add(cur.getString(tc) ?: "Track")
                    added++
                }
            }
        } catch (e: Exception) {}
        if (added > 0) saveList()
        return added
    }

    fun saveList() {
        val s = uris.indices.joinToString("\n") {
            uris[it].toString() + "\t" + names[it].replace('\n', ' ').replace('\t', ' ')
        }
        prefs.edit().putString("list", s).apply()
    }

    fun play(i: Int) {
        val a = app ?: return
        if (i !in uris.indices) return
        idx = i
        try {
            mp.reset()
            mp.setWakeMode(a, PowerManager.PARTIAL_WAKE_LOCK)
            mp.setDataSource(a, uris[i])
            mp.prepare()
            mp.start()
        } catch (e: Exception) {
            Toast.makeText(a, "Couldn't play this song", Toast.LENGTH_SHORT).show()
        }
        changed()
    }

    fun toggle() {
        if (idx < 0) return
        try { if (playing()) mp.pause() else mp.start() } catch (e: Exception) {}
        changed()
    }

    fun next() { if (uris.isNotEmpty()) play((idx + 1) % uris.size) }

    fun prev() {
        if (uris.isEmpty()) return
        val pos = try { mp.currentPosition } catch (e: Exception) { 0 }
        if (idx >= 0 && pos > 3000) { mp.seekTo(0) } else play((idx - 1 + uris.size) % uris.size)
    }

    fun remove(i: Int) {
        if (i !in uris.indices) return
        if (i == idx) { try { mp.reset() } catch (e: Exception) {}; idx = -1 } else if (i < idx) idx--
        uris.removeAt(i)
        names.removeAt(i)
        saveList()
        changed()
    }

    fun changed() {
        listener?.invoke()
        val a = app ?: return
        val s = PlayerService.inst
        if (s != null) s.update() else if (idx >= 0) PlayerService.start(a)
    }
}

class PlayerService : Service() {
    companion object {
        var inst: PlayerService? = null
        fun start(c: Context) {
            val i = Intent(c, PlayerService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
            } catch (e: Exception) {}
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        inst = this
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int {
        when (i?.action) {
            "PREV" -> Engine.prev()
            "TOGGLE" -> Engine.toggle()
            "NEXT" -> Engine.next()
            "CLOSE" -> {
                try { Engine.mp.pause() } catch (e: Exception) {}
                Engine.listener?.invoke()
                stopForeground(true)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        update()
        return START_STICKY
    }

    override fun onDestroy() {
        inst = null
        super.onDestroy()
    }

    private fun act(icon: Int, title: String, a: String): Notification.Action {
        val pi = PendingIntent.getService(
            this, a.hashCode(), Intent(this, PlayerService::class.java).setAction(a),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Action.Builder(Icon.createWithResource(this, icon), title, pi).build()
    }

    fun update() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel("bp", "Playback", NotificationManager.IMPORTANCE_LOW))
            }
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "bp") else Notification.Builder(this)
            val playing = Engine.playing()
            val open = PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            b.setSmallIcon(android.R.drawable.ic_media_play)
            b.setContentTitle(Engine.names.getOrNull(Engine.idx) ?: "Bass Player")
            b.setContentText("Bass Player  •  Created by RAJU")
            b.setContentIntent(open)
            b.addAction(act(android.R.drawable.ic_media_previous, "Prev", "PREV"))
            b.addAction(act(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, "Play", "TOGGLE"))
            b.addAction(act(android.R.drawable.ic_media_next, "Next", "NEXT"))
            b.addAction(act(android.R.drawable.ic_menu_close_clear_cancel, "Close", "CLOSE"))
            b.setStyle(Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2))
            val n = b.build()
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(1, n)
            }
        } catch (e: Exception) {}
    }
}

class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var skin: Skin
    private lateinit var root: FrameLayout
    private lateinit var content: FrameLayout
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private lateinit var seek: SeekBar
    private lateinit var tCur: TextView
    private lateinit var tDur: TextView
    private lateinit var playBtn: TextView
    private lateinit var disc: TextView
    private var spin: ObjectAnimator? = null
    private val tabViews = ArrayList<TextView>()
    private val songTexts = ArrayList<TextView>()
    private val bandBars = ArrayList<SeekBar>()
    private var bassBar: SeekBar? = null
    private var curTab = 0
    private var splashDone = false
    private var minL = 0
    private var maxL = 0
    private var artIdx = -2

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rect(color: Int, r: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(r).toFloat()
        return g
    }

    private fun oval(color: Int): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(color)
        return g
    }

    private fun tv(t: String, size: Int, color: Int, bold: Boolean): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = size.toFloat()
        v.setTextColor(color)
        if (bold) v.setTypeface(null, Typeface.BOLD)
        return v
    }

    private fun lp(w: Int, hh: Int, top: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(w, hh)
        p.topMargin = dp(top)
        p.bottomMargin = dp(bottom)
        return p
    }

    private fun pressable(v: View, f: () -> Unit) {
        v.setOnTouchListener { view, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            }
            false
        }
        v.setOnClickListener { f() }
    }

    private fun tint(s: SeekBar) {
        s.progressTintList = ColorStateList.valueOf(skin.accent)
        s.thumbTintList = ColorStateList.valueOf(skin.accent)
        s.progressBackgroundTintList = ColorStateList.valueOf(skin.sub)
    }

    private fun onSeek(s: SeekBar, f: (Int, Boolean) -> Unit) {
        s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) { f(p, u) }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    private fun roundBtn(label: String, size: Int, fill: Int, txt: Int, f: () -> Unit): TextView {
        val t = tv(label, 20, txt, true)
        t.gravity = Gravity.CENTER
        t.background = oval(fill)
        val p = LinearLayout.LayoutParams(dp(size), dp(size))
        p.setMargins(dp(10), 0, dp(10), 0)
        t.layoutParams = p
        pressable(t, f)
        return t
    }

    private fun fmt(ms: Int): String = "${ms / 60000}:${((ms / 1000) % 60).toString().padStart(2, '0')}"

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Engine.init(this)
        val q = Engine.eq
        if (q != null) {
            minL = q.bandLevelRange[0].toInt()
            maxL = q.bandLevelRange[1].toInt()
        }
        val need = ArrayList<String>()
        if (!hasAudioPerm()) need.add(audioPerm())
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
        ) need.add("android.permission.POST_NOTIFICATIONS")
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 2)
        skin = skins[Engine.prefs.getInt("skin", 0).coerceIn(0, skins.size - 1)]
        buildUi()
        Engine.listener = { runOnUiThread { sync() } }
        sync()
        tick()
        if (hasAudioPerm()) scanAndRefresh()
    }

    private fun showPhotoSplash() {
        val layer = FrameLayout(this)
        layer.setBackgroundColor(Color.BLACK)
        val img = android.widget.ImageView(this)
        img.setImageResource(R.drawable.raju)
        img.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        img.alpha = 0f
        img.scaleX = 1.15f
        img.scaleY = 1.15f
        layer.addView(img, FrameLayout.LayoutParams(MATCH, MATCH))
        val shade = View(this)
        shade.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x00000000, 0xCC000000.toInt())
        )
        layer.addView(shade, FrameLayout.LayoutParams(MATCH, MATCH))
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        val t1 = tv("Bass Player", 30, Color.WHITE, true)
        val t2 = tv("Created by RAJU", 17, skin.accent, true)
        t1.alpha = 0f
        t2.alpha = 0f
        t1.translationY = dp(40).toFloat()
        t2.translationY = dp(40).toFloat()
        box.addView(t1)
        box.addView(t2)
        val bp = FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM)
        bp.bottomMargin = dp(70)
        layer.addView(box, bp)
        root.addView(layer, FrameLayout.LayoutParams(MATCH, MATCH))
        img.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(1600).start()
        t1.animate().alpha(1f).translationY(0f).setStartDelay(700).setDuration(700).start()
        t2.animate().alpha(1f).translationY(0f).setStartDelay(1000).setDuration(700).start()
        h.postDelayed({
            layer.animate().alpha(0f).setDuration(600).withEndAction { root.removeView(layer) }.start()
        }, 3200)
    }

    private fun buildUi() {
        window.statusBarColor = skin.bg
        window.navigationBarColor = skin.bg
        window.decorView.systemUiVisibility = if (skin.light) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR else 0
        root = FrameLayout(this)
        root.setBackgroundColor(skin.bg)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(14), dp(12), dp(14), dp(8))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.VERTICAL
        head.setPadding(dp(4), dp(6), 0, dp(10))
        head.addView(tv("Bass Player", 24, skin.text, true))
        head.addView(tv("Created by RAJU", 13, skin.accent, false))
        col.addView(head)

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = rect(skin.card, 22)
        card.setPadding(dp(16), dp(16), dp(16), dp(12))

        val top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        disc = tv("♪", 26, skin.bg, true)
        disc.gravity = Gravity.CENTER
        disc.background = oval(skin.accent)
        artIdx = -2
        top.addView(disc, LinearLayout.LayoutParams(dp(64), dp(64)))
        val sp = ObjectAnimator.ofFloat(disc, "rotation", 0f, 360f)
        sp.setDuration(7000)
        sp.repeatCount = ValueAnimator.INFINITE
        sp.interpolator = LinearInterpolator()
        spin = sp
        val info = LinearLayout(this)
        info.orientation = LinearLayout.VERTICAL
        info.setPadding(dp(14), 0, 0, 0)
        title = tv("", 16, skin.text, true)
        title.maxLines = 2
        title.ellipsize = TextUtils.TruncateAt.END
        sub = tv("", 12, skin.sub, false)
        info.addView(title)
        info.addView(sub)
        top.addView(info, LinearLayout.LayoutParams(0, WRAP, 1f))
        card.addView(top)

        seek = SeekBar(this)
        tint(seek)
        onSeek(seek) { p, u -> if (u && Engine.idx >= 0) { try { Engine.mp.seekTo(p) } catch (e: Exception) {} } }
        card.addView(seek, lp(MATCH, WRAP, 10, 0))

        val times = LinearLayout(this)
        tCur = tv("0:00", 12, skin.sub, false)
        tDur = tv("0:00", 12, skin.sub, false)
        times.addView(tCur, LinearLayout.LayoutParams(0, WRAP, 1f))
        times.addView(tDur)
        card.addView(times)

        val ctr = LinearLayout(this)
        ctr.gravity = Gravity.CENTER
        ctr.setPadding(0, dp(8), 0, 0)
        ctr.addView(roundBtn("⏮\uFE0E", 52, skin.bg, skin.text) { Engine.prev() })
        playBtn = roundBtn("▶\uFE0E", 68, skin.accent, skin.bg) {
            if (Engine.idx < 0) show(0) else Engine.toggle()
        }
        ctr.addView(playBtn)
        ctr.addView(roundBtn("⏭\uFE0E", 52, skin.bg, skin.text) { Engine.next() })
        card.addView(ctr)
        col.addView(card)

        content = FrameLayout(this)
        col.addView(content, lp(MATCH, 0, 10, 0).also { it.weight = 1f })

        val bar = LinearLayout(this)
        bar.background = rect(skin.card, 20)
        bar.setPadding(dp(4), dp(4), dp(4), dp(4))
        tabViews.clear()
        val labels = listOf("🎵  Songs", "🎚  Equalizer", "🎨  Skin")
        labels.forEachIndexed { i, l ->
            val t = tv(l, 14, skin.sub, false)
            t.gravity = Gravity.CENTER
            t.setPadding(0, dp(12), 0, dp(12))
            pressable(t) { show(i) }
            tabViews.add(t)
            bar.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        col.addView(bar, lp(MATCH, WRAP, 10, 0))

        root.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(root)
        show(curTab)

        if (!splashDone) {
            splashDone = true
            showPhotoSplash()
        }
    }

    private fun show(tab: Int) {
        curTab = tab
        content.removeAllViews()
        val v = when (tab) {
            0 -> songsView()
            1 -> eqView()
            else -> skinView()
        }
        content.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        v.alpha = 0f
        v.translationY = dp(20).toFloat()
        v.animate().alpha(1f).translationY(0f).setDuration(260).start()
        tabViews.forEachIndexed { i, t ->
            val on = i == tab
            t.setTextColor(if (on) skin.bg else skin.sub)
            t.background = if (on) rect(skin.accent, 16) else null
            t.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
        sync()
    }

    private fun column(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(0, 0, 0, dp(8))
        return c
    }

    private fun scroll(inner: LinearLayout): ScrollView {
        val s = ScrollView(this)
        s.isVerticalScrollBarEnabled = false
        s.addView(inner)
        return s
    }

    private fun cardBox(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = rect(skin.card, 18)
        c.setPadding(dp(16), dp(12), dp(16), dp(14))
        return c
    }

    private fun songsView(): View {
        songTexts.clear()
        val c = column()
        val add = tv("＋  Add songs", 15, skin.bg, true)
        add.gravity = Gravity.CENTER
        add.background = rect(skin.accent, 16)
        add.setPadding(0, dp(14), 0, dp(14))
        pressable(add) { pick() }
        c.addView(add, lp(MATCH, WRAP, 0, 10))
        if (Engine.names.isEmpty()) {
            c.addView(tv("No songs yet. Tap the button above to pick songs.", 13, skin.sub, false))
        }
        Engine.names.forEachIndexed { i, n ->
            val row = LinearLayout(this)
            row.gravity = Gravity.CENTER_VERTICAL
            row.background = rect(skin.card, 14)
            row.setPadding(dp(14), dp(2), dp(4), dp(2))
            val t = tv(n, 14, skin.text, false)
            t.maxLines = 1
            t.ellipsize = TextUtils.TruncateAt.END
            t.setPadding(0, dp(12), 0, dp(12))
            songTexts.add(t)
            row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
            val x = tv("✕", 15, skin.sub, false)
            x.setPadding(dp(14), dp(10), dp(14), dp(10))
            x.setOnClickListener { Engine.remove(i); show(0) }
            row.addView(x)
            pressable(row) { Engine.play(i) }
            row.alpha = 0f
            row.animate().alpha(1f).setStartDelay((i * 25).coerceAtMost(400).toLong()).setDuration(250).start()
            c.addView(row, lp(MATCH, WRAP, 0, 8))
        }
        return scroll(c)
    }

    private fun eqView(): View {
        val c = column()
        val pr = LinearLayout(this)
        listOf("Flat", "Bass", "Rock", "Vocal").forEachIndexed { i, n ->
            val b = tv(n, 14, skin.text, true)
            b.gravity = Gravity.CENTER
            b.background = rect(skin.card, 14)
            b.setPadding(0, dp(12), 0, dp(12))
            pressable(b) { preset(i) }
            val p = LinearLayout.LayoutParams(0, WRAP, 1f)
            p.setMargins(dp(3), 0, dp(3), 0)
            pr.addView(b, p)
        }
        c.addView(pr, lp(MATCH, WRAP, 0, 10))

        val q = Engine.eq
        val bands = cardBox()
        bands.addView(tv("Equalizer", 16, skin.text, true))
        bandBars.clear()
        if (q != null) {
            for (i in 0 until q.numberOfBands.toInt()) {
                val bi = i.toShort()
                val hz = q.getCenterFreq(bi) / 1000
                val label = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"
                val rowTop = LinearLayout(this)
                val l = tv(label, 13, skin.text, false)
                val db = tv("", 12, skin.sub, false)
                rowTop.addView(l, LinearLayout.LayoutParams(0, WRAP, 1f))
                rowTop.addView(db)
                val s = SeekBar(this)
                tint(s)
                s.max = maxL - minL
                s.progress = q.getBandLevel(bi) - minL
                db.text = "${(s.progress + minL) / 100} dB"
                onSeek(s) { p, u ->
                    db.text = "${(p + minL) / 100} dB"
                    if (u) Engine.setBand(i, p + minL)
                }
                bandBars.add(s)
                bands.addView(rowTop, lp(MATCH, WRAP, 10, 0))
                bands.addView(s)
            }
        } else {
            bands.addView(tv("Equalizer is not supported on this phone", 13, skin.sub, false))
        }
        c.addView(bands, lp(MATCH, WRAP, 0, 10))

        val fx = cardBox()
        fx.addView(tv("Effects", 16, skin.text, true))
        bassBar = fx(fx, "Bass boost", 1000, Engine.prefs.getInt("bb", 250)) { Engine.setBass(it) }
        fx(fx, "Surround (3D)", 1000, Engine.prefs.getInt("vz", 0)) { Engine.setSurround(it) }
        fx(fx, "Loudness", 1000, Engine.prefs.getInt("le", 0)) { Engine.setLoud(it) }
        c.addView(fx)
        return scroll(c)
    }

    private fun fx(parent: LinearLayout, label: String, max: Int, init: Int, f: (Int) -> Unit): SeekBar {
        val head = LinearLayout(this)
        val v = tv("${init * 100 / max}%", 12, skin.sub, false)
        head.addView(tv(label, 14, skin.text, false), LinearLayout.LayoutParams(0, WRAP, 1f))
        head.addView(v)
        val s = SeekBar(this)
        tint(s)
        s.max = max
        s.progress = init
        onSeek(s) { p, u ->
            v.text = "${p * 100 / max}%"
            if (u) f(p)
        }
        parent.addView(head, lp(MATCH, WRAP, 10, 0))
        parent.addView(s)
        return s
    }

    private fun preset(kind: Int) {
        val n = bandBars.size
        for (i in 0 until n) {
            val t = if (n > 1) i.toFloat() / (n - 1) else 0f
            val f = when (kind) {
                1 -> if (t < 0.5f) 0.8f - t * 1.2f else 0f
                2 -> if (t < 0.3f || t > 0.7f) 0.5f else -0.2f
                3 -> if (t in 0.3f..0.8f) 0.5f else -0.2f
                else -> 0f
            }
            val level = (f * maxL).toInt().coerceIn(minL, maxL)
            Engine.setBand(i, level)
            bandBars[i].progress = level - minL
        }
        if (kind == 1) {
            Engine.setBass(700)
            bassBar?.progress = 700
        }
    }

    private fun skinView(): View {
        val c = column()
        skins.forEachIndexed { i, s ->
            val row = LinearLayout(this)
            row.gravity = Gravity.CENTER_VERTICAL
            row.background = rect(skin.card, 16)
            row.setPadding(dp(14), dp(14), dp(14), dp(14))
            val dot = View(this)
            dot.background = oval(s.accent)
            row.addView(dot, LinearLayout.LayoutParams(dp(26), dp(26)))
            val nm = tv(s.name, 15, skin.text, s === skin)
            nm.setPadding(dp(14), 0, 0, 0)
            row.addView(nm, LinearLayout.LayoutParams(0, WRAP, 1f))
            row.addView(tv(if (s === skin) "✓" else "", 18, skin.accent, true))
            pressable(row) {
                Engine.prefs.edit().putInt("skin", i).apply()
                skin = s
                buildUi()
                root.alpha = 0f
                root.animate().alpha(1f).setDuration(350).start()
                sync()
            }
            c.addView(row, lp(MATCH, WRAP, 0, 8))
        }
        return scroll(c)
    }

    private fun updateArt() {
        val i = Engine.idx
        if (i == artIdx) return
        artIdx = i
        disc.text = "♪"
        disc.background = oval(skin.accent)
        if (i !in Engine.uris.indices) return
        val u = Engine.uris[i]
        Thread {
            var bmp: Bitmap? = null
            try {
                val r = MediaMetadataRetriever()
                r.setDataSource(this, u)
                val data = r.embeddedPicture
                r.release()
                if (data != null) {
                    val o = BitmapFactory.Options()
                    o.inJustDecodeBounds = true
                    BitmapFactory.decodeByteArray(data, 0, data.size, o)
                    var s = 1
                    while (o.outWidth / (s * 2) >= 300) s *= 2
                    val o2 = BitmapFactory.Options()
                    o2.inSampleSize = s
                    bmp = BitmapFactory.decodeByteArray(data, 0, data.size, o2)
                }
            } catch (e: Exception) {}
            val b = bmp
            if (b != null) {
                runOnUiThread {
                    if (artIdx == i) {
                        val d = RoundedBitmapDrawableFactory.create(resources, b)
                        d.isCircular = true
                        disc.text = ""
                        disc.background = d
                    }
                }
            }
        }.start()
    }

    private fun sync() {
        val i = Engine.idx
        val playing = Engine.playing()
        title.text = if (i in Engine.names.indices) Engine.names[i] else "No song selected"
        sub.text = if (playing) "Playing" else if (i >= 0) "Paused" else "Add songs from the Songs tab"
        playBtn.text = if (playing) "❚❚" else "▶\uFE0E"
        updateArt()
        val s = spin
        if (s != null) {
            if (playing) {
                if (!s.isStarted) s.start() else if (s.isPaused) s.resume()
            } else if (s.isRunning) s.pause()
        }
        songTexts.forEachIndexed { k, t ->
            val on = k == i
            t.setTextColor(if (on) skin.accent else skin.text)
            t.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun tick() {
        if (Engine.idx >= 0) {
            try {
                val d = Engine.mp.duration
                val p = Engine.mp.currentPosition
                if (d > 0) {
                    seek.max = d
                    seek.progress = p
                    tCur.text = fmt(p)
                    tDur.text = fmt(d)
                }
            } catch (e: Exception) {}
        }
        h.postDelayed({ tick() }, 500)
    }

    private fun audioPerm() =
        if (Build.VERSION.SDK_INT >= 33) "android.permission.READ_MEDIA_AUDIO"
        else "android.permission.READ_EXTERNAL_STORAGE"

    private fun hasAudioPerm() =
        checkSelfPermission(audioPerm()) == PackageManager.PERMISSION_GRANTED

    private fun scanAndRefresh() {
        val n = Engine.scanAll(this)
        if (n > 0) {
            Toast.makeText(this, "$n songs found", Toast.LENGTH_SHORT).show()
            show(curTab)
        }
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (hasAudioPerm()) scanAndRefresh()
    }

    private fun pick() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "audio/*"
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        startActivityForResult(i, 1)
    }

    override fun onActivityResult(rc: Int, res: Int, d: Intent?) {
        super.onActivityResult(rc, res, d)
        if (rc != 1 || res != RESULT_OK || d == null) return
        val added = ArrayList<Uri>()
        val cd = d.clipData
        if (cd != null) {
            for (k in 0 until cd.itemCount) added.add(cd.getItemAt(k).uri)
        } else {
            d.data?.let { added.add(it) }
        }
        val first = Engine.uris.size
        for (u in added) {
            try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) {}
            if (Engine.uris.contains(u)) continue
            Engine.uris.add(u)
            Engine.names.add(nameOf(u))
        }
        Engine.saveList()
        if (Engine.idx < 0 && Engine.uris.size > first) Engine.play(first)
        show(0)
    }

    private fun nameOf(u: Uri): String {
        try {
            contentResolver.query(u, null, null, null, null)?.use {
                if (it.moveToFirst()) {
                    val c = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (c >= 0) return it.getString(c).substringBeforeLast('.')
                }
            }
        } catch (e: Exception) {}
        return "Track"
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        Engine.listener = null
        super.onDestroy()
    }
}
