package com.raju.bassplayer

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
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
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.media.audiofx.Visualizer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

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
    Skin("Light", "#F3EFE8", "#FFFFFF", "#1D1B19", "#6F6A62", "#0E7C86", true),
    Skin("Rose", "#1F1218", "#2E1B25", "#FFEFF5", "#B898A6", "#FF6FA5"),
    Skin("Forest", "#0F1A14", "#17271E", "#EAF7EE", "#8DA897", "#5FD38A"),
    Skin("Midnight", "#0B1020", "#141B33", "#EAF0FF", "#8A96B8", "#5B8CFF"),
    Skin("Gold", "#0E0C08", "#1C1810", "#FFF6E0", "#A89B7A", "#FFC53D"),
    Skin("Crimson", "#170B0B", "#261212", "#FFEDED", "#B49494", "#FF4D4D"),
    Skin("Mint", "#ECF7F2", "#FFFFFF", "#12231B", "#5E7A6C", "#1FA97A", true),
    Skin("Rose Light", "#FBEFF3", "#FFFFFF", "#2A1620", "#8A6676", "#D6336C", true)
)

class VizView(ctx: Context) : View(ctx) {
    private val n = 32
    private val lv = FloatArray(n)
    @Volatile private var wave: ByteArray? = null
    private var mode = 1
    private var color = Color.WHITE
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    private val path = Path()
    private var shader: LinearGradient? = null
    private var shW = 0
    private var shH = 0
    private val den = ctx.resources.displayMetrics.density

    fun setStyle(m: Int, c: Int) {
        mode = m
        color = c
        shader = null
        invalidate()
    }

    fun setFft(f: ByteArray) {
        if (mode == 0 || mode == 3) return
        val bins = f.size / 2
        val maxBin = minOf(bins - 1, 200)
        if (maxBin < 4) return
        for (b in 0 until n) {
            val t0 = b.toFloat() / n
            val t1 = (b + 1).toFloat() / n
            val s = 1 + (t0 * t0 * maxBin).toInt()
            var e = 1 + (t1 * t1 * maxBin).toInt()
            if (e <= s) e = s + 1
            if (e > bins) e = bins
            var sum = 0f
            var cnt = 0
            for (k in s until e) {
                val re = f[2 * k].toFloat()
                val im = f[2 * k + 1].toFloat()
                sum += Math.sqrt((re * re + im * im).toDouble()).toFloat()
                cnt++
            }
            if (cnt == 0) continue
            val m = sum / cnt
            var v = (Math.log10(1.0 + m) / 2.2).toFloat().coerceIn(0f, 1f)
            v = (v * (1f + 0.5f * t0)).coerceAtMost(1f)
            if (v > lv[b]) lv[b] = v
        }
        postInvalidate()
    }

    fun setWave(w: ByteArray) {
        if (mode != 3) return
        wave = w.copyOf()
        postInvalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (mode == 0) {
            paint.shader = null
            paint.style = Paint.Style.FILL
            paint.color = (color and 0x00FFFFFF) or 0x44000000
            c.drawRect(0f, h / 2f - den, w, h / 2f + den, paint)
            hint.color = (color and 0x00FFFFFF) or 0x66000000
            hint.textSize = 11f * den
            hint.textAlign = Paint.Align.CENTER
            c.drawText("Visualizer off - tap to change", w / 2f, h / 2f - 8f * den, hint)
            return
        }
        if (mode == 3) {
            drawWave(c, w, h)
            return
        }
        val slot = w / n
        val bw = slot * 0.68f
        val minH = 3f * den
        var alive = false
        paint.style = Paint.Style.FILL
        if (mode == 1) {
            if (shader == null || shW != width || shH != height) {
                shader = LinearGradient(
                    0f, h, 0f, 0f,
                    (color and 0x00FFFFFF) or 0x55000000, color, Shader.TileMode.CLAMP
                )
                shW = width
                shH = height
            }
            paint.shader = shader
        } else {
            paint.shader = null
            paint.color = color
        }
        val rows = 8
        val cell = h / rows
        val dotR = minOf(slot, cell) * 0.32f
        for (b in 0 until n) {
            val v = lv[b]
            if (v > 0.02f) alive = true
            val x = b * slot + (slot - bw) / 2f
            when (mode) {
                1 -> {
                    val top = h - maxOf(v * h, minH)
                    rf.set(x, top, x + bw, h)
                    c.drawRoundRect(rf, bw / 2f, bw / 2f, paint)
                }
                2 -> {
                    val half = maxOf(v * h / 2f, minH / 2f)
                    rf.set(x, h / 2f - half, x + bw, h / 2f + half)
                    c.drawRoundRect(rf, bw / 2f, bw / 2f, paint)
                }
                else -> {
                    val cnt = maxOf(1, (v * rows + 0.5f).toInt())
                    for (j in 0 until cnt) {
                        c.drawCircle(b * slot + slot / 2f, h - cell * (j + 0.5f), dotR, paint)
                    }
                }
            }
        }
        if (alive) {
            for (b in 0 until n) lv[b] *= 0.9f
            postInvalidateOnAnimation()
        }
    }

    private fun drawWave(c: Canvas, w: Float, h: Float) {
        paint.shader = null
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f * den
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        path.reset()
        val wv = wave
        val pts = 64
        if (wv == null || wv.size < 2) {
            path.moveTo(0f, h / 2f)
            path.lineTo(w, h / 2f)
        } else {
            for (i in 0 until pts) {
                val idx = i * (wv.size - 1) / (pts - 1)
                val v = ((wv[idx].toInt() and 0xFF) - 128) / 128f
                val y = h / 2f - v * h / 2f * 0.9f
                val x = i * w / (pts - 1)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
        }
        c.drawPath(path, paint)
        paint.style = Paint.Style.FILL
    }
}

class EqBandsView(ctx: Context) : View(ctx) {
    private var labels: Array<String> = arrayOf()
    private var gains = FloatArray(0)
    private var accent = Color.WHITE
    private var textCol = Color.GRAY
    private val maxDb = 12f
    var onChange: ((Int, Float) -> Unit)? = null
    var onEnd: (() -> Unit)? = null
    var onTip: ((Int, Float) -> Unit)? = null
    private val den = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()
    private var lastBand = -1
    private var lastGain = 0f
    private var active = -1

    fun setup(l: Array<String>, g: FloatArray, acc: Int, txt: Int) {
        labels = l
        gains = g
        accent = acc
        textCol = txt
        invalidate()
    }

    private fun al(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)

    override fun onDraw(c: Canvas) {
        val n = gains.size
        if (n == 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val left = 30f * den
        val right = w - 4f * den
        val top = 8f * den
        val bottom = h - 22f * den
        if (right <= left || bottom <= top) return
        val mid = (top + bottom) / 2f
        val slot = (right - left) / n
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = den
        for (k in -2..2) {
            val y = mid - k * (bottom - top) / 4f
            p.color = al(textCol, if (k == 0) 0x80 else 0x30)
            c.drawLine(left, y, right, y, p)
        }
        p.style = Paint.Style.FILL
        p.textSize = 9f * den
        p.textAlign = Paint.Align.RIGHT
        p.color = al(textCol, 0xE0)
        c.drawText("+12", left - 4f * den, top + 3f * den, p)
        c.drawText("0", left - 4f * den, mid + 3f * den, p)
        c.drawText("-12", left - 4f * den, bottom + 3f * den, p)
        val bw = minOf(slot * 0.55f, 11f * den)
        val knob = maxOf(bw * 0.8f, 4f * den)
        p.textAlign = Paint.Align.CENTER
        for (i in 0 until n) {
            val cx = left + slot * (i + 0.5f)
            p.color = al(textCol, 0x28)
            rf.set(cx - bw / 2f, top, cx + bw / 2f, bottom)
            c.drawRoundRect(rf, bw / 2f, bw / 2f, p)
            val y = mid - gains[i] / maxDb * (bottom - top) / 2f
            p.color = if (i == active) accent else al(accent, 0xC0)
            if (y < mid) rf.set(cx - bw / 2f, y, cx + bw / 2f, mid) else rf.set(cx - bw / 2f, mid, cx + bw / 2f, y)
            c.drawRoundRect(rf, bw / 2f, bw / 2f, p)
            p.color = accent
            c.drawCircle(cx, y, knob, p)
            if (n <= 12 || i % 3 == 0) {
                p.color = al(textCol, 0xE0)
                p.textSize = (if (n <= 12) 10f else 9f) * den
                c.drawText(labels.getOrElse(i) { "" }, cx, h - 6f * den, p)
            }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (gains.isEmpty()) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastBand = -1
                touch(e.x, e.y)
            }
            MotionEvent.ACTION_MOVE -> touch(e.x, e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                active = -1
                lastBand = -1
                invalidate()
                onEnd?.invoke()
            }
        }
        return true
    }

    private fun touch(x: Float, y: Float) {
        val n = gains.size
        val left = 30f * den
        val right = width - 4f * den
        val top = 8f * den
        val bottom = height - 22f * den
        if (right <= left || bottom <= top) return
        val slot = (right - left) / n
        val b = ((x - left) / slot).toInt().coerceIn(0, n - 1)
        var g = maxDb - (y - top) / (bottom - top) * 2f * maxDb
        g = (Math.round(g * 2f) / 2f).coerceIn(-maxDb, maxDb)
        if (Math.abs(g) < 0.5f) g = 0f
        active = b
        if (lastBand >= 0 && lastBand != b) {
            val step = if (b > lastBand) 1 else -1
            var k = lastBand + step
            while (k != b + step) {
                val t = (k - lastBand).toFloat() / (b - lastBand)
                val gi = lastGain + (g - lastGain) * t
                setBand(k, Math.round(gi * 2f) / 2f)
                k += step
            }
        } else {
            setBand(b, g)
        }
        lastBand = b
        lastGain = g
        onTip?.invoke(b, g)
        invalidate()
    }

    private fun setBand(i: Int, g: Float) {
        gains[i] = g
        onChange?.invoke(i, g)
    }
}

object Engine {
    var mp = MediaPlayer()
    var other = MediaPlayer()
    var sid = 0
    var eq: Equalizer? = null
    var bb: BassBoost? = null
    var vz: Virtualizer? = null
    var le: LoudnessEnhancer? = null
    var rv: PresetReverb? = null
    var dp: DynamicsProcessing? = null
    val uris = ArrayList<Uri>()
    val names = ArrayList<String>()
    val folders = ArrayList<String>()
    val playlists = LinkedHashMap<String, ArrayList<String>>()
    val lyrics = HashMap<String, String>()
    var queue: List<Int>? = null
    var idx = -1
    var ready = false
    var listener: (() -> Unit)? = null
    private var app: Context? = null
    lateinit var prefs: SharedPreferences

    val F10 = floatArrayOf(31.5f, 63f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val L10 = arrayOf("31", "63", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    val F31 = floatArrayOf(
        20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f,
        200f, 250f, 315f, 400f, 500f, 630f, 800f, 1000f, 1250f, 1600f,
        2000f, 2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f, 20000f
    )
    val L31 = arrayOf(
        "20", "25", "31", "40", "50", "63", "80", "100", "125", "160",
        "200", "250", "315", "400", "500", "630", "800", "1k", "1.2k", "1.6k",
        "2k", "2.5k", "3.1k", "4k", "5k", "6.3k", "8k", "10k", "12k", "16k", "20k"
    )
    val g10 = FloatArray(10)
    val g31 = FloatArray(31)
    var eqMode = 0
    var toneBass = 0
    var toneTreble = 0
    val RV_NAMES = arrayOf("Small room", "Medium room", "Large room", "Medium hall", "Large hall", "Plate")
    val RV_PRESETS = shortArrayOf(
        PresetReverb.PRESET_SMALLROOM, PresetReverb.PRESET_MEDIUMROOM, PresetReverb.PRESET_LARGEROOM,
        PresetReverb.PRESET_MEDIUMHALL, PresetReverb.PRESET_LARGEHALL, PresetReverb.PRESET_PLATE
    )
    var rvType = 3
    var rvAmt = 0

    private val hand = Handler(Looper.getMainLooper())
    private var fading = false
    private var fadeStart = 0L
    private var fadeDur = 1000
    private var nextIdx = -1
    private var nextReady = false
    private var gaplessSet = false
    private var prepToken = 0

    private val mon = object : Runnable {
        override fun run() {
            try { monitor() } catch (e: Exception) {}
            hand.postDelayed(this, 250)
        }
    }

    private val fadeStep = object : Runnable {
        override fun run() {
            if (!fading) return
            val t = ((SystemClock.uptimeMillis() - fadeStart).toFloat() / fadeDur).coerceIn(0f, 1f)
            val vin = Math.sqrt(t.toDouble()).toFloat()
            val vout = Math.sqrt((1f - t).toDouble()).toFloat()
            try { mp.setVolume(vin, vin) } catch (e: Exception) {}
            try { other.setVolume(vout, vout) } catch (e: Exception) {}
            if (t >= 1f) finishFade() else hand.postDelayed(this, 40)
        }
    }

    fun init(c: Context) {
        if (ready) return
        val a = c.applicationContext
        app = a
        prefs = a.getSharedPreferences("bp", Context.MODE_PRIVATE)
        sid = mp.audioSessionId
        try { other.setAudioSessionId(sid) } catch (e: Exception) {}
        try { eq = Equalizer(0, sid).also { it.enabled = true } } catch (e: Exception) {}
        try { bb = BassBoost(0, sid).also { it.enabled = true } } catch (e: Exception) {}
        try { vz = Virtualizer(0, sid).also { it.enabled = true } } catch (e: Exception) {}
        try { le = LoudnessEnhancer(sid).also { it.enabled = true } } catch (e: Exception) {}
        try { rv = PresetReverb(0, 0) } catch (e: Exception) {}
        try {
            bb?.setStrength(prefs.getInt("bb", 250).toShort())
            vz?.setStrength(prefs.getInt("vz", 0).toShort())
            le?.setTargetGain(prefs.getInt("le", 0))
        } catch (e: Exception) {}
        eqMode = prefs.getInt("eqm", if (Build.VERSION.SDK_INT >= 28) 1 else 0)
        loadGains("g10", g10)
        loadGains("g31", g31)
        toneBass = prefs.getInt("tb", 0)
        toneTreble = prefs.getInt("tt", 0)
        rvType = prefs.getInt("rvt", 3).coerceIn(0, 5)
        rvAmt = prefs.getInt("rva", 0).coerceIn(0, 100)
        rebuildEq()
        setReverb(rvType, rvAmt)
        mp.setOnCompletionListener { onComplete(it) }
        other.setOnCompletionListener { onComplete(it) }
        val saved = prefs.getString("list", "") ?: ""
        for (line in saved.split("\n")) {
            if (line.isBlank()) continue
            val p = line.split("\t")
            uris.add(Uri.parse(p[0]))
            names.add(if (p.size > 1) p[1] else "Track")
            folders.add(if (p.size > 2) p[2] else "Added")
        }
        val pl = prefs.getString("pl", "") ?: ""
        for (line in pl.split("\n")) {
            if (line.isBlank()) continue
            val p = line.split("\t")
            val l = ArrayList<String>()
            for (k in 1 until p.size) if (p[k].isNotBlank()) l.add(p[k])
            playlists[p[0]] = l
        }
        val ly = prefs.getString("lyr", "") ?: ""
        for (line in ly.split("\n")) {
            if (line.isBlank()) continue
            val p = line.split("\t")
            if (p.size >= 2) lyrics[p[0]] = p[1]
        }
        ready = true
        hand.postDelayed(mon, 500)
    }

    fun playing(): Boolean = try { mp.isPlaying } catch (e: Exception) { false }

    private fun xfMs(): Int = prefs.getInt("xf", 0) * 1000

    fun setCrossfade(s: Int) {
        prefs.edit().putInt("xf", s).apply()
        if (fading) return
        if (s > 0 && gaplessSet) {
            try { mp.setNextMediaPlayer(null) } catch (e: Exception) {}
            gaplessSet = false
        } else if (s == 0 && nextReady && !gaplessSet) {
            try { mp.setNextMediaPlayer(other); gaplessSet = true } catch (e: Exception) {}
        }
    }

    private fun bindSession(p: MediaPlayer) {
        try { if (p.audioSessionId != sid) p.audioSessionId = sid } catch (e: Exception) {}
    }

    // ---------- Equalizer (basic / 10 band / 31 band) ----------

    private fun ln(x: Float): Float = Math.log(x.toDouble()).toFloat()

    private fun loadGains(key: String, arr: FloatArray) {
        val s = prefs.getString(key, "") ?: ""
        if (s.isEmpty()) return
        val p = s.split(",")
        for (i in arr.indices) {
            if (i < p.size) arr[i] = p[i].toFloatOrNull() ?: 0f
        }
    }

    private fun saveGains(key: String, arr: FloatArray) {
        prefs.edit().putString(key, arr.joinToString(",")).apply()
    }

    fun saveGainsNow() {
        saveGains("g10", g10)
        saveGains("g31", g31)
    }

    fun freqs(): FloatArray = if (eqMode == 2) F31 else F10

    fun gains(): FloatArray = if (eqMode == 2) g31 else g10

    fun activeMode(): Int = if (dp != null) eqMode else 0

    private fun toneAt(f: Float): Float {
        val b = if (f <= 100f) 1f else if (f >= 1000f) 0f else 1f - ln(f / 100f) / ln(10f)
        val t = if (f <= 1500f) 0f else if (f >= 10000f) 1f else ln(f / 1500f) / ln(10000f / 1500f)
        return toneBass * b + toneTreble * t
    }

    private fun releaseDp() {
        try { dp?.release() } catch (e: Throwable) {}
        dp = null
    }

    @androidx.annotation.RequiresApi(28)
    private fun buildDp() {
        val n = freqs().size
        val cfg = try {
            DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                true, n, false, 0, false, 0, true
            ).build()
        } catch (e: Exception) {
            DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                true, n, false, 0, false, 0, false
            ).build()
        }
        val d = DynamicsProcessing(0, sid, cfg)
        try {
            d.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f))
        } catch (e: Exception) {}
        d.enabled = true
        dp = d
    }

    @androidx.annotation.RequiresApi(28)
    private fun applyDpBand(i: Int) {
        val d = dp ?: return
        val f = freqs()
        val g = gains()
        if (i !in f.indices) return
        val cut = if (i < f.size - 1) Math.sqrt((f[i] * f[i + 1]).toDouble()).toFloat() else 20000f
        val gain = (g[i] + toneAt(f[i])).coerceIn(-15f, 15f)
        try {
            d.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, cut, gain))
        } catch (e: Exception) {}
    }

    @androidx.annotation.RequiresApi(28)
    private fun applyDpAll() {
        val f = freqs()
        for (i in f.indices) applyDpBand(i)
    }

    private fun applyBasic() {
        val q = eq ?: return
        try {
            val r = q.bandLevelRange
            val lo = r[0].toInt()
            val hi = r[1].toInt()
            for (i in 0 until q.numberOfBands.toInt()) {
                val base = prefs.getInt("b$i", 0)
                val hz = q.getCenterFreq(i.toShort()) / 1000f
                val lvl = (base + toneAt(hz) * 100f).toInt().coerceIn(lo, hi)
                q.setBandLevel(i.toShort(), lvl.toShort())
            }
        } catch (e: Exception) {}
    }

    fun applyEq() {
        if (dp != null && Build.VERSION.SDK_INT >= 28) applyDpAll() else applyBasic()
    }

    fun applyEqBand(i: Int) {
        if (dp != null && Build.VERSION.SDK_INT >= 28) applyDpBand(i)
    }

    fun rebuildEq() {
        releaseDp()
        var ok = false
        if (eqMode != 0 && Build.VERSION.SDK_INT >= 28) {
            ok = try { buildDp(); true } catch (e: Throwable) { releaseDp(); false }
        }
        if (!ok) eqMode = 0
        try { eq?.enabled = !ok } catch (e: Exception) {}
        applyEq()
    }

    fun setEqMode(m: Int): Boolean {
        if (m != 0 && Build.VERSION.SDK_INT < 28) return false
        eqMode = m
        prefs.edit().putInt("eqm", m).apply()
        rebuildEq()
        if (m != 0 && dp == null) {
            prefs.edit().putInt("eqm", 0).apply()
            return false
        }
        return true
    }

    fun setGain(i: Int, db: Float) {
        val g = gains()
        if (i !in g.indices) return
        g[i] = db
        applyEqBand(i)
    }

    fun resetGains() {
        gains().fill(0f)
        applyEq()
        saveGainsNow()
    }

    fun setTone(bass: Int, treble: Int) {
        toneBass = bass
        toneTreble = treble
        prefs.edit().putInt("tb", bass).putInt("tt", treble).apply()
        applyEq()
    }

    private fun fall(x: Float, a: Float, b: Float): Float =
        if (x <= a) 1f else if (x >= b) 0f else (b - x) / (b - a)

    private fun rise(x: Float, a: Float, b: Float): Float = 1f - fall(x, a, b)

    private fun presetDb(kind: Int, f: Float): Float {
        val lf = ln(f) / ln(10f)
        return when (kind) {
            1 -> 7f * fall(lf, 2.0f, 2.8f)
            2 -> 4f * fall(lf, 1.9f, 2.5f) - 2.5f * (rise(lf, 2.4f, 2.8f) * fall(lf, 3.1f, 3.5f)) +
                4.5f * rise(lf, 3.5f, 3.95f)
            3 -> -3f * fall(lf, 1.8f, 2.3f) + 4f * (rise(lf, 2.7f, 3.1f) * fall(lf, 3.6f, 4.0f)) -
                1.5f * rise(lf, 3.9f, 4.2f)
            4 -> 6f * rise(lf, 3.4f, 3.95f)
            else -> 0f
        }
    }

    fun applyPreset(kind: Int) {
        if (activeMode() != 0) {
            val f = freqs()
            val g = gains()
            for (i in f.indices) {
                g[i] = (Math.round(presetDb(kind, f[i]) * 2f) / 2f).coerceIn(-12f, 12f)
            }
            applyEq()
            saveGainsNow()
        } else {
            val q = eq
            if (q != null) {
                try {
                    val r = q.bandLevelRange
                    for (i in 0 until q.numberOfBands.toInt()) {
                        val hz = q.getCenterFreq(i.toShort()) / 1000f
                        val lvl = (presetDb(kind, hz) * 100f).toInt().coerceIn(r[0].toInt(), r[1].toInt())
                        prefs.edit().putInt("b$i", lvl).apply()
                    }
                } catch (e: Exception) {}
                applyBasic()
            }
        }
        if (kind == 1) setBass(700)
    }

    fun setBand(i: Int, level: Int) {
        prefs.edit().putInt("b$i", level).apply()
        val q = eq ?: return
        try {
            val r = q.bandLevelRange
            val hz = q.getCenterFreq(i.toShort()) / 1000f
            val lvl = (level + toneAt(hz) * 100f).toInt().coerceIn(r[0].toInt(), r[1].toInt())
            q.setBandLevel(i.toShort(), lvl.toShort())
        } catch (e: Exception) {}
    }

    // ---------- Reverb ----------

    private fun attachReverb(p: MediaPlayer) {
        val r = rv ?: return
        try {
            p.attachAuxEffect(r.id)
            p.setAuxEffectSendLevel(rvAmt / 100f)
        } catch (e: Exception) {}
    }

    fun setReverb(type: Int, amt: Int) {
        rvType = type.coerceIn(0, 5)
        rvAmt = amt.coerceIn(0, 100)
        prefs.edit().putInt("rvt", rvType).putInt("rva", rvAmt).apply()
        val r = rv ?: return
        try { r.preset = RV_PRESETS[rvType] } catch (e: Exception) {}
        try { r.enabled = rvAmt > 0 } catch (e: Exception) {}
        try { mp.setAuxEffectSendLevel(rvAmt / 100f) } catch (e: Exception) {}
        try { other.setAuxEffectSendLevel(rvAmt / 100f) } catch (e: Exception) {}
    }

    // ---------- Other effects ----------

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

    fun lyricFor(gi: Int): String? {
        if (gi !in uris.indices) return null
        return lyrics[uris[gi].toString()]
    }

    fun setLyric(gi: Int, lyricUri: String) {
        if (gi !in uris.indices) return
        lyrics[uris[gi].toString()] = lyricUri
        val s = lyrics.entries.joinToString("\n") { it.key + "\t" + it.value }
        prefs.edit().putString("lyr", s).apply()
    }

    fun scanAll(c: Context): Int {
        var added = 0
        var dirty = false
        val pos = HashMap<Uri, Int>()
        uris.forEachIndexed { i, u -> pos[u] = i }
        val proj = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DATA
        )
        try {
            c.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj,
                MediaStore.Audio.Media.IS_MUSIC + "!=0 AND " + MediaStore.Audio.Media.DURATION + ">30000",
                null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC"
            )?.use { cur ->
                val idc = cur.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val tc = cur.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val dc = cur.getColumnIndex(MediaStore.Audio.Media.DATA)
                while (cur.moveToNext()) {
                    val u = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cur.getLong(idc)
                    )
                    var f = "Music"
                    if (dc >= 0) {
                        val path = cur.getString(dc)
                        if (path != null) {
                            val parent = path.substringBeforeLast('/', "")
                            f = parent.substringAfterLast('/').ifEmpty { "Music" }
                        }
                    }
                    val ex = pos[u]
                    if (ex != null) {
                        if (folders[ex] != f) { folders[ex] = f; dirty = true }
                        continue
                    }
                    uris.add(u)
                    names.add(cur.getString(tc) ?: "Track")
                    folders.add(f)
                    added++
                }
            }
        } catch (e: Exception) {}
        if (added > 0 || dirty) saveList()
        return added
    }

    fun saveList() {
        val s = uris.indices.joinToString("\n") {
            uris[it].toString() + "\t" + names[it].replace('\n', ' ').replace('\t', ' ') +
                "\t" + folders[it].replace('\n', ' ').replace('\t', ' ')
        }
        prefs.edit().putString("list", s).apply()
    }

    fun savePlaylists() {
        val s = playlists.entries.joinToString("\n") { e -> e.key + "\t" + e.value.joinToString("\t") }
        prefs.edit().putString("pl", s).apply()
    }

    fun createPlaylist(n: String) {
        if (!playlists.containsKey(n)) {
            playlists[n] = ArrayList()
            savePlaylists()
        }
    }

    fun addToPlaylist(n: String, gi: Int) {
        val l = playlists[n] ?: return
        if (gi !in uris.indices) return
        val u = uris[gi].toString()
        if (!l.contains(u)) {
            l.add(u)
            savePlaylists()
        }
    }

    fun removeFromPlaylist(n: String, gi: Int) {
        val l = playlists[n] ?: return
        if (gi !in uris.indices) return
        l.remove(uris[gi].toString())
        savePlaylists()
    }

    fun deletePlaylist(n: String) {
        playlists.remove(n)
        savePlaylists()
    }

    fun playlistIdx(n: String): List<Int> {
        val l = playlists[n] ?: return emptyList()
        val m = HashMap<String, Int>()
        uris.forEachIndexed { i, u -> m[u.toString()] = i }
        return l.mapNotNull { m[it] }
    }

    fun playIn(q: List<Int>?, i: Int) {
        queue = q
        play(i)
    }

    private fun peekNext(): Int {
        if (uris.isEmpty() || idx < 0) return -1
        val q = queue
        return if (q != null && q.isNotEmpty()) q[(q.indexOf(idx) + 1) % q.size]
        else (idx + 1) % uris.size
    }

    private fun unlinkNext() {
        if (gaplessSet) {
            try { mp.setNextMediaPlayer(null) } catch (e: Exception) {}
            gaplessSet = false
        }
    }

    private fun prepareNext() {
        val a = app ?: return
        unlinkNext()
        nextReady = false
        val tk = ++prepToken
        val n = peekNext()
        nextIdx = n
        try { other.reset() } catch (e: Exception) {}
        if (n < 0 || n !in uris.indices) return
        try {
            bindSession(other)
            other.setVolume(1f, 1f)
            other.setWakeMode(a, PowerManager.PARTIAL_WAKE_LOCK)
            other.setDataSource(a, uris[n])
            attachReverb(other)
            other.setOnPreparedListener {
                if (tk == prepToken && !fading) {
                    nextReady = true
                    if (xfMs() == 0) {
                        try { mp.setNextMediaPlayer(other); gaplessSet = true } catch (e: Exception) {}
                    }
                }
            }
            other.prepareAsync()
        } catch (e: Exception) {}
    }

    private fun monitor() {
        val xf = xfMs()
        if (xf <= 0 || fading || idx < 0 || !nextReady || !playing()) return
        val d = mp.duration
        val p = mp.currentPosition
        if (d <= 0) return
        val len = minOf(xf, d / 3)
        val remain = d - p
        if (remain <= len) startFade(maxOf(remain, 600))
    }

    private fun startFade(dur: Int) {
        unlinkNext()
        val newP = other
        val old = mp
        try {
            newP.setVolume(0f, 0f)
            newP.start()
        } catch (e: Exception) {
            return
        }
        fading = true
        mp = newP
        other = old
        idx = nextIdx
        nextReady = false
        fadeStart = SystemClock.uptimeMillis()
        fadeDur = dur
        changed()
        hand.post(fadeStep)
    }

    private fun finishFade() {
        hand.removeCallbacks(fadeStep)
        fading = false
        try { other.reset() } catch (e: Exception) {}
        try { mp.setVolume(1f, 1f) } catch (e: Exception) {}
        try { other.setVolume(1f, 1f) } catch (e: Exception) {}
        prepareNext()
    }

    private fun cancelFade() {
        hand.removeCallbacks(fadeStep)
        if (fading) {
            fading = false
            try { other.reset() } catch (e: Exception) {}
        }
        try { mp.setVolume(1f, 1f) } catch (e: Exception) {}
        try { other.setVolume(1f, 1f) } catch (e: Exception) {}
    }

    private fun onComplete(p: MediaPlayer) {
        if (p !== mp || fading) return
        if (gaplessSet && nextReady) {
            val old = mp
            mp = other
            other = old
            idx = nextIdx
            gaplessSet = false
            nextReady = false
            try { old.reset() } catch (e: Exception) {}
            changed()
            prepareNext()
        } else {
            next()
        }
    }

    fun pauseAll() {
        try { mp.pause() } catch (e: Exception) {}
        if (fading) {
            try { other.pause() } catch (e: Exception) {}
        }
    }

    fun play(i: Int) {
        val a = app ?: return
        if (i !in uris.indices) return
        cancelFade()
        prepToken++
        nextReady = false
        unlinkNext()
        idx = i
        try {
            mp.reset()
            bindSession(mp)
            mp.setWakeMode(a, PowerManager.PARTIAL_WAKE_LOCK)
            mp.setDataSource(a, uris[i])
            attachReverb(mp)
            mp.prepare()
            mp.start()
        } catch (e: Exception) {
            Toast.makeText(a, "Couldn't play this song", Toast.LENGTH_SHORT).show()
        }
        changed()
        prepareNext()
    }

    fun toggle() {
        if (idx < 0) return
        try {
            if (playing()) {
                mp.pause()
                if (fading) other.pause()
            } else {
                mp.start()
                if (fading) other.start()
            }
        } catch (e: Exception) {}
        changed()
    }

    fun next() {
        if (uris.isEmpty()) return
        val q = queue
        if (q != null && q.isNotEmpty()) {
            val p = q.indexOf(idx)
            play(q[(p + 1) % q.size])
        } else {
            play((idx + 1) % uris.size)
        }
    }

    fun prev() {
        if (uris.isEmpty()) return
        val pos = try { mp.currentPosition } catch (e: Exception) { 0 }
        if (idx >= 0 && pos > 3000) {
            mp.seekTo(0)
            return
        }
        val q = queue
        if (q != null && q.isNotEmpty()) {
            val p = q.indexOf(idx)
            val np = if (p <= 0) q.size - 1 else p - 1
            play(q[np])
        } else {
            play((idx - 1 + uris.size) % uris.size)
        }
    }

    fun remove(i: Int) {
        if (i !in uris.indices) return
        cancelFade()
        unlinkNext()
        if (i == idx) { try { mp.reset() } catch (e: Exception) {}; idx = -1 } else if (i < idx) idx--
        uris.removeAt(i)
        names.removeAt(i)
        folders.removeAt(i)
        queue = null
        saveList()
        if (idx >= 0) {
            prepareNext()
        } else {
            prepToken++
            nextReady = false
            try { other.reset() } catch (e: Exception) {}
        }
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
                Engine.pauseAll()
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
    private lateinit var vizView: VizView
    private var spin: ObjectAnimator? = null
    private val tabViews = ArrayList<TextView>()
    private val songTexts = ArrayList<TextView>()
    private val songIdx = ArrayList<Int>()
    private var curTab = 0
    private var splashDone = false
    private var minL = 0
    private var maxL = 0
    private var artIdx = -2
    private var openFolder: String? = null
    private var openList: String? = null
    private val lyricViews = ArrayList<TextView>()
    private val lyricTimes = ArrayList<Int>()
    private var lyricScroll: ScrollView? = null
    private var lyricCur = -2
    private var lyricShown = -2
    private var curLyric: String? = null
    private var lyricStatus = 0
    private var lyricFetchIdx = -2
    private var viz: Visualizer? = null
    private var vizSid = -1
    private var askedMic = false
    private val vizNames = listOf("Off", "Bars", "Mirror", "Wave", "Dots")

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

    override fun onResume() {
        super.onResume()
        startViz()
    }

    override fun onPause() {
        stopViz()
        super.onPause()
    }

    private fun startViz() {
        if (Engine.prefs.getInt("viz", 1) == 0) {
            stopViz()
            return
        }
        val perm = "android.permission.RECORD_AUDIO"
        if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
            if (!askedMic && Engine.idx >= 0) {
                askedMic = true
                requestPermissions(arrayOf(perm), 3)
            }
            return
        }
        if (viz != null && vizSid == Engine.sid) return
        stopViz()
        try {
            val v = Visualizer(Engine.sid)
            v.captureSize = Visualizer.getCaptureSizeRange()[1]
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray?, samplingRate: Int) {
                    if (waveform != null) vizView.setWave(waveform)
                }
                override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft != null) vizView.setFft(fft)
                }
            }, Visualizer.getMaxCaptureRate() / 2, true, true)
            v.enabled = true
            viz = v
            vizSid = Engine.sid
        } catch (e: Exception) {
            viz = null
            vizSid = -1
        }
    }

    private fun stopViz() {
        try { viz?.enabled = false } catch (e: Exception) {}
        try { viz?.release() } catch (e: Exception) {}
        viz = null
        vizSid = -1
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

        vizView = VizView(this)
        vizView.setStyle(Engine.prefs.getInt("viz", 1), skin.accent)
        vizView.setOnClickListener {
            val m = (Engine.prefs.getInt("viz", 1) + 1) % vizNames.size
            Engine.prefs.edit().putInt("viz", m).apply()
            vizView.setStyle(m, skin.accent)
            Toast.makeText(this, "Visualizer: " + vizNames[m], Toast.LENGTH_SHORT).show()
            if (m == 0) stopViz() else startViz()
        }
        card.addView(vizView, lp(MATCH, dp(56), 10, 0))

        seek = SeekBar(this)
        tint(seek)
        onSeek(seek) { p, u -> if (u && Engine.idx >= 0) { try { Engine.mp.seekTo(p) } catch (e: Exception) {} } }
        card.addView(seek, lp(MATCH, WRAP, 6, 0))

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
        val labels = listOf("Songs", "Folders", "Lists", "EQ", "Lyrics", "Skin")
        labels.forEachIndexed { i, l ->
            val t = tv(l, 10, skin.sub, false)
            t.gravity = Gravity.CENTER
            t.setPadding(0, dp(12), 0, dp(12))
            pressable(t) {
                if (i == 1) openFolder = null
                if (i == 2) openList = null
                show(i)
            }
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
        songTexts.clear()
        songIdx.clear()
        content.removeAllViews()
        val v = when (tab) {
            0 -> songsView()
            1 -> foldersView()
            2 -> playlistsView()
            3 -> eqView()
            4 -> lyricsView()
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

    private fun bigButton(label: String, f: () -> Unit): TextView {
        val b = tv(label, 15, skin.bg, true)
        b.gravity = Gravity.CENTER
        b.background = rect(skin.accent, 16)
        b.setPadding(0, dp(14), 0, dp(14))
        pressable(b, f)
        return b
    }

    private fun backRow(label: String, f: () -> Unit): TextView {
        val b = tv("←  $label", 15, skin.accent, true)
        b.setPadding(dp(4), dp(8), dp(4), dp(12))
        pressable(b, f)
        return b
    }

    private fun infoRow(label: String, count: Int, f: () -> Unit, extra: Pair<String, () -> Unit>? = null): LinearLayout {
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER_VERTICAL
        row.background = rect(skin.card, 14)
        row.setPadding(dp(14), dp(2), dp(4), dp(2))
        val t = tv(label, 15, skin.text, true)
        t.maxLines = 1
        t.ellipsize = TextUtils.TruncateAt.END
        t.setPadding(0, dp(14), 0, dp(14))
        row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(tv("$count", 13, skin.sub, false))
        if (extra != null) {
            val x = tv(extra.first, 16, skin.sub, false)
            x.setPadding(dp(12), dp(10), dp(12), dp(10))
            x.setOnClickListener { extra.second() }
            row.addView(x)
        } else {
            row.addView(View(this), LinearLayout.LayoutParams(dp(12), 1))
        }
        pressable(row, f)
        return row
    }

    private fun songRow(c: LinearLayout, gi: Int, q: List<Int>?, n: Int, vararg acts: Pair<String, () -> Unit>) {
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER_VERTICAL
        row.background = rect(skin.card, 14)
        row.setPadding(dp(14), dp(2), dp(4), dp(2))
        val t = tv(Engine.names[gi], 14, skin.text, false)
        t.maxLines = 1
        t.ellipsize = TextUtils.TruncateAt.END
        t.setPadding(0, dp(12), 0, dp(12))
        songTexts.add(t)
        songIdx.add(gi)
        row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        for (a in acts) {
            val x = tv(a.first, 16, skin.sub, false)
            x.setPadding(dp(12), dp(10), dp(12), dp(10))
            x.setOnClickListener { a.second() }
            row.addView(x)
        }
        pressable(row) { Engine.playIn(q, gi) }
        row.alpha = 0f
        row.animate().alpha(1f).setStartDelay((n * 25).coerceAtMost(400).toLong()).setDuration(250).start()
        c.addView(row, lp(MATCH, WRAP, 0, 8))
    }

    private fun songsView(): View {
        val c = column()
        c.addView(bigButton("＋  Add songs") { pick() }, lp(MATCH, WRAP, 0, 10))
        if (Engine.names.isEmpty()) {
            c.addView(tv("No songs yet. Tap the button above to pick songs.", 13, skin.sub, false))
        }
        for (i in Engine.names.indices) {
            songRow(
                c, i, null, i,
                Pair("＋") { addToPlaylist(i) },
                Pair("✕") { Engine.remove(i); show(0) }
            )
        }
        return scroll(c)
    }

    private fun foldersView(): View {
        val c = column()
        val open = openFolder
        if (open == null) {
            val groups = LinkedHashMap<String, ArrayList<Int>>()
            Engine.folders.forEachIndexed { i, f -> groups.getOrPut(f) { ArrayList() }.add(i) }
            if (groups.isEmpty()) {
                c.addView(tv("No folders yet. Allow music access to scan your phone.", 13, skin.sub, false))
            }
            for (e in groups.entries.sortedBy { it.key.lowercase() }) {
                val name = e.key
                c.addView(infoRow("📁  $name", e.value.size, { openFolder = name; show(1) }), lp(MATCH, WRAP, 0, 8))
            }
        } else {
            val list = ArrayList<Int>()
            Engine.folders.forEachIndexed { i, f -> if (f == open) list.add(i) }
            c.addView(backRow(open) { openFolder = null; show(1) })
            if (list.isNotEmpty()) {
                c.addView(bigButton("▶  Play all") { Engine.playIn(list, list[0]) }, lp(MATCH, WRAP, 0, 10))
            }
            list.forEachIndexed { n, gi ->
                songRow(c, gi, list, n, Pair("＋") { addToPlaylist(gi) })
            }
        }
        return scroll(c)
    }

    private fun playlistsView(): View {
        val c = column()
        val open = openList
        if (open == null) {
            c.addView(bigButton("＋  New playlist") { newPlaylist(-1) }, lp(MATCH, WRAP, 0, 10))
            if (Engine.playlists.isEmpty()) {
                c.addView(tv("No playlists yet. Create one, then tap ＋ next to any song to add it.", 13, skin.sub, false))
            }
            for (name in Engine.playlists.keys.toList()) {
                c.addView(
                    infoRow(
                        "🎶  $name", Engine.playlistIdx(name).size,
                        { openList = name; show(2) },
                        Pair("✕") { confirmDelete(name) }
                    ),
                    lp(MATCH, WRAP, 0, 8)
                )
            }
        } else {
            val list = Engine.playlistIdx(open)
            c.addView(backRow(open) { openList = null; show(2) })
            if (list.isNotEmpty()) {
                c.addView(bigButton("▶  Play all") { Engine.playIn(list, list[0]) }, lp(MATCH, WRAP, 0, 10))
            } else {
                c.addView(tv("This playlist is empty. Tap ＋ next to a song in Songs or Folders.", 13, skin.sub, false))
            }
            list.forEachIndexed { n, gi ->
                songRow(c, gi, list, n, Pair("✕") { Engine.removeFromPlaylist(open, gi); show(2) })
            }
        }
        return scroll(c)
    }

    private fun addToPlaylist(gi: Int) {
        val names = ArrayList(Engine.playlists.keys)
        val items = ArrayList<String>()
        items.addAll(names)
        items.add("＋  New playlist")
        AlertDialog.Builder(this)
            .setTitle("Add to playlist")
            .setItems(items.toTypedArray()) { _, w ->
                if (w < names.size) {
                    Engine.addToPlaylist(names[w], gi)
                    Toast.makeText(this, "Added to ${names[w]}", Toast.LENGTH_SHORT).show()
                } else {
                    newPlaylist(gi)
                }
            }
            .show()
    }

    private fun newPlaylist(addIdx: Int) {
        val et = EditText(this)
        et.hint = "Playlist name"
        et.setSingleLine()
        AlertDialog.Builder(this)
            .setTitle("New playlist")
            .setView(et)
            .setPositiveButton("Create") { _, _ ->
                val n = et.text.toString().trim().replace('\t', ' ').replace('\n', ' ')
                if (n.isNotEmpty()) {
                    Engine.createPlaylist(n)
                    if (addIdx >= 0) Engine.addToPlaylist(n, addIdx)
                    Toast.makeText(this, "Playlist \"$n\" ready", Toast.LENGTH_SHORT).show()
                    show(curTab)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmDelete(name: String) {
        AlertDialog.Builder(this)
            .setTitle("Delete playlist?")
            .setMessage(name)
            .setPositiveButton("Delete") { _, _ ->
                Engine.deletePlaylist(name)
                show(2)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun parseLrc(text: String): List<Pair<Int, String>> {
        val re = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?]")
        val out = ArrayList<Pair<Int, String>>()
        for (line in text.lines()) {
            val ms = re.findAll(line).toList()
            if (ms.isEmpty()) continue
            val txt = line.substring(ms.last().range.last + 1).trim()
            for (m in ms) {
                val mm = m.groupValues[1].toInt()
                val ss = m.groupValues[2].toInt()
                val fr = m.groupValues[3]
                val frMs = if (fr.isEmpty()) 0 else fr.padEnd(3, '0').take(3).toInt()
                out.add(Pair((mm * 60 + ss) * 1000 + frMs, txt))
            }
        }
        out.sortBy { it.first }
        return out
    }

    private fun httpGet(url: String): String? {
        var c: HttpURLConnection? = null
        return try {
            c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "BassPlayer/1.0 (Android)")
            if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null
        } catch (e: Exception) {
            null
        } finally {
            try { c?.disconnect() } catch (e: Exception) {}
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun cleanTitle(s: String): String =
        s.replace(Regex("\\(.*?\\)|\\[.*?]"), " ")
            .replace(Regex("_+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun jStr(o: JSONObject, k: String): String = if (o.isNull(k)) "" else o.optString(k, "")

    private fun pickLyric(o: JSONObject): String? {
        val s = jStr(o, "syncedLyrics")
        if (s.isNotBlank()) return s
        val p = jStr(o, "plainLyrics")
        return if (p.isNotBlank()) p else null
    }

    private fun onlineLyrics(title: String, artist: String, durSec: Int): String? {
        val base = "https://lrclib.net/api/"
        if (artist.isNotBlank()) {
            var u = base + "get?track_name=" + enc(title) + "&artist_name=" + enc(artist)
            if (durSec > 0) u += "&duration=$durSec"
            val r = httpGet(u)
            if (r != null) {
                try {
                    val x = pickLyric(JSONObject(r))
                    if (x != null) return x
                } catch (e: Exception) {}
            }
        }
        val q = if (artist.isNotBlank()) "$title $artist" else title
        val r2 = httpGet(base + "search?q=" + enc(q)) ?: return null
        try {
            val arr = JSONArray(r2)
            var plain: String? = null
            for (k in 0 until arr.length()) {
                val o = arr.getJSONObject(k)
                val s = jStr(o, "syncedLyrics")
                if (s.isNotBlank()) return s
                if (plain == null) plain = pickLyric(o)
            }
            return plain
        } catch (e: Exception) {
            return null
        }
    }

    private fun readUri(s: String): String? = try {
        contentResolver.openInputStream(Uri.parse(s))?.bufferedReader()?.use { it.readText() }
    } catch (e: Exception) {
        null
    }

    private fun fetchLyrics(gi: Int) {
        lyricFetchIdx = gi
        lyricStatus = 0
        curLyric = null
        if (gi !in Engine.uris.indices) {
            lyricStatus = 2
            return
        }
        val u = Engine.uris[gi]
        val fallbackName = Engine.names[gi]
        val manual = Engine.lyricFor(gi)
        Thread {
            var text: String? = null
            try {
                if (manual != null) text = readUri(manual)
                if (text.isNullOrBlank()) {
                    val f = File(filesDir, "lyr_" + u.toString().hashCode() + ".txt")
                    if (f.exists()) {
                        text = f.readText()
                    } else {
                        var t = fallbackName
                        var a = ""
                        var d = 0
                        try {
                            val r = MediaMetadataRetriever()
                            r.setDataSource(this, u)
                            val mt = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                            val ma = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                            val md = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            r.release()
                            if (!mt.isNullOrBlank()) t = mt
                            if (!ma.isNullOrBlank() && ma != "<unknown>") a = ma
                            d = (md?.toLongOrNull() ?: 0L).toInt() / 1000
                        } catch (e: Exception) {}
                        text = onlineLyrics(cleanTitle(t), cleanTitle(a), d)
                        if (!text.isNullOrBlank()) {
                            try { f.writeText(text) } catch (e: Exception) {}
                        }
                    }
                }
            } catch (e: Exception) {}
            val result = text
            runOnUiThread {
                if (lyricFetchIdx == gi) {
                    curLyric = if (result.isNullOrBlank()) null else result
                    lyricStatus = if (curLyric == null) 2 else 1
                    if (curTab == 4) show(4)
                }
            }
        }.start()
    }

    private fun lyricsView(): View {
        val c = column()
        lyricViews.clear()
        lyricTimes.clear()
        lyricCur = -2
        val gi = Engine.idx
        lyricShown = gi
        if (gi < 0) {
            c.addView(tv("Play a song to see its lyrics.", 13, skin.sub, false))
        } else if (lyricStatus == 0) {
            val t = tv("Searching lyrics...", 14, skin.sub, false)
            t.gravity = Gravity.CENTER
            t.setPadding(0, dp(40), 0, dp(20))
            c.addView(t, lp(MATCH, WRAP))
        } else {
            val text = curLyric
            if (text.isNullOrBlank()) {
                val t = tv("No lyrics", 18, skin.sub, true)
                t.gravity = Gravity.CENTER
                t.setPadding(0, dp(40), 0, dp(20))
                c.addView(t, lp(MATCH, WRAP))
            } else {
                val lines = parseLrc(text)
                if (lines.isNotEmpty()) {
                    for (l in lines) {
                        val t = tv(l.second.ifEmpty { "♪" }, 18, skin.sub, false)
                        t.gravity = Gravity.CENTER
                        t.setPadding(0, dp(8), 0, dp(8))
                        lyricViews.add(t)
                        lyricTimes.add(l.first)
                        c.addView(t, lp(MATCH, WRAP))
                    }
                } else {
                    c.addView(tv(text.trim(), 15, skin.text, false))
                }
            }
        }
        if (gi >= 0 && lyricStatus != 0) {
            val m = tv("Load a lyrics file manually", 13, skin.accent, false)
            m.gravity = Gravity.CENTER
            m.setPadding(0, dp(14), 0, dp(14))
            pressable(m) { pickLyrics() }
            c.addView(m, lp(MATCH, WRAP, 16, 0))
        }
        val s = scroll(c)
        lyricScroll = s
        return s
    }

    private fun pickLyrics() {
        if (Engine.idx < 0) {
            Toast.makeText(this, "Play a song first", Toast.LENGTH_SHORT).show()
            return
        }
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        startActivityForResult(i, 2)
    }

    private fun xfLabel(s: Int): String = if (s == 0) "Off" else "$s s"

    private fun dbInt(d: Int): String = (if (d > 0) "+" else "") + d + " dB"

    private fun dbLabel(g: Float): String {
        val whole = g == Math.floor(g.toDouble()).toFloat()
        return (if (g > 0f) "+" else "") + (if (whole) g.toInt().toString() else g.toString()) + " dB"
    }

    private fun hzLabel(f: Float): String {
        val v = if (f >= 1000f) f / 1000f else f
        val whole = v == Math.floor(v.toDouble()).toFloat()
        return (if (whole) v.toInt().toString() else v.toString()) + (if (f >= 1000f) " kHz" else " Hz")
    }

    private fun chipRow(labels: List<String>, selected: Int, onPick: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(this)
        labels.forEachIndexed { i, n ->
            val on = i == selected
            val b = tv(n, 13, if (on) skin.bg else skin.text, true)
            b.gravity = Gravity.CENTER
            b.background = rect(if (on) skin.accent else skin.card, 14)
            b.setPadding(0, dp(12), 0, dp(12))
            pressable(b) { onPick(i) }
            val p = LinearLayout.LayoutParams(0, WRAP, 1f)
            p.setMargins(dp(3), 0, dp(3), 0)
            row.addView(b, p)
        }
        return row
    }

    private fun toneSlider(parent: LinearLayout, label: String, init: Int, f: (Int) -> Unit) {
        val head = LinearLayout(this)
        val v = tv(dbInt(init), 12, skin.sub, false)
        head.addView(tv(label, 14, skin.text, false), LinearLayout.LayoutParams(0, WRAP, 1f))
        head.addView(v)
        val s = SeekBar(this)
        tint(s)
        s.max = 20
        s.progress = init + 10
        onSeek(s) { p, u ->
            v.text = dbInt(p - 10)
            if (u) f(p - 10)
        }
        parent.addView(head, lp(MATCH, WRAP, 10, 0))
        parent.addView(s)
    }

    private fun eqView(): View {
        val c = column()
        val mode = Engine.activeMode()

        c.addView(
            chipRow(listOf("Basic", "10 band", "31 band"), mode) { m ->
                if (!Engine.setEqMode(m)) {
                    Toast.makeText(this, "Advanced EQ needs Android 9+ and phone support", Toast.LENGTH_LONG).show()
                }
                show(3)
            },
            lp(MATCH, WRAP, 0, 10)
        )
        c.addView(
            chipRow(listOf("Flat", "Bass", "Rock", "Vocal", "Treble"), -1) { k ->
                Engine.applyPreset(k)
                show(3)
            },
            lp(MATCH, WRAP, 0, 10)
        )

        val bands = cardBox()
        if (mode != 0) {
            val nb = if (mode == 2) 31 else 10
            val head = LinearLayout(this)
            head.gravity = Gravity.CENTER_VERTICAL
            head.addView(tv("Equalizer  •  $nb bands", 16, skin.text, true), LinearLayout.LayoutParams(0, WRAP, 1f))
            val reset = tv("Reset", 13, skin.accent, true)
            reset.setPadding(dp(10), dp(6), dp(4), dp(6))
            head.addView(reset)
            bands.addView(head)
            val tip = tv("Drag the bars. Slide a finger across to shape the curve.", 12, skin.sub, false)
            bands.addView(tip, lp(MATCH, WRAP, 2, 8))
            val fr = Engine.freqs()
            val ev = EqBandsView(this)
            ev.setup(if (mode == 2) Engine.L31 else Engine.L10, Engine.gains(), skin.accent, skin.sub)
            ev.onChange = { i, g -> Engine.setGain(i, g) }
            ev.onEnd = { Engine.saveGainsNow() }
            ev.onTip = { i, g -> tip.text = hzLabel(fr[i]) + "   " + dbLabel(g) }
            reset.setOnClickListener {
                Engine.resetGains()
                show(3)
            }
            bands.addView(ev, lp(MATCH, dp(240), 0, 0))
        } else {
            bands.addView(tv("Equalizer  •  basic (built-in)", 16, skin.text, true))
            val q = Engine.eq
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
                    s.progress = (Engine.prefs.getInt("b$i", 0) - minL).coerceIn(0, maxL - minL)
                    db.text = "${(s.progress + minL) / 100} dB"
                    onSeek(s) { p, u ->
                        db.text = "${(p + minL) / 100} dB"
                        if (u) Engine.setBand(i, p + minL)
                    }
                    bands.addView(rowTop, lp(MATCH, WRAP, 10, 0))
                    bands.addView(s)
                }
            } else {
                bands.addView(tv("Equalizer is not supported on this phone", 13, skin.sub, false))
            }
        }
        c.addView(bands, lp(MATCH, WRAP, 0, 10))

        val tone = cardBox()
        tone.addView(tv("Tone", 16, skin.text, true))
        toneSlider(tone, "Bass", Engine.toneBass) { Engine.setTone(it, Engine.toneTreble) }
        toneSlider(tone, "Treble", Engine.toneTreble) { Engine.setTone(Engine.toneBass, it) }
        c.addView(tone, lp(MATCH, WRAP, 0, 10))

        val rvc = cardBox()
        rvc.addView(tv("Reverb", 16, skin.text, true))
        if (Engine.rv == null) {
            rvc.addView(tv("Reverb isn't supported on this phone", 12, skin.sub, false), lp(MATCH, WRAP, 6, 0))
        } else {
            val typeRow = tv("Type:  " + Engine.RV_NAMES[Engine.rvType] + "  ▾", 14, skin.accent, true)
            typeRow.setPadding(0, dp(10), 0, dp(6))
            pressable(typeRow) {
                AlertDialog.Builder(this)
                    .setTitle("Reverb type")
                    .setItems(Engine.RV_NAMES) { _, w ->
                        Engine.setReverb(w, Engine.rvAmt)
                        show(3)
                    }
                    .show()
            }
            rvc.addView(typeRow)
            fx(rvc, "Amount", 100, Engine.rvAmt) { Engine.setReverb(Engine.rvType, it) }
        }
        c.addView(rvc, lp(MATCH, WRAP, 0, 10))

        val pb = cardBox()
        pb.addView(tv("Playback", 16, skin.text, true))
        val xhead = LinearLayout(this)
        val xv = tv(xfLabel(Engine.prefs.getInt("xf", 0)), 12, skin.sub, false)
        xhead.addView(tv("Crossfade", 14, skin.text, false), LinearLayout.LayoutParams(0, WRAP, 1f))
        xhead.addView(xv)
        val xs = SeekBar(this)
        tint(xs)
        xs.max = 12
        xs.progress = Engine.prefs.getInt("xf", 0)
        onSeek(xs) { p, u ->
            xv.text = xfLabel(p)
            if (u) Engine.setCrossfade(p)
        }
        pb.addView(xhead, lp(MATCH, WRAP, 10, 0))
        pb.addView(xs)
        pb.addView(
            tv("Gapless playback is always on. Crossfade blends the end of a song into the next one.", 12, skin.sub, false),
            lp(MATCH, WRAP, 6, 0)
        )
        c.addView(pb, lp(MATCH, WRAP, 0, 10))

        val fxc = cardBox()
        fxc.addView(tv("Effects", 16, skin.text, true))
        fx(fxc, "Bass boost", 1000, Engine.prefs.getInt("bb", 250)) { Engine.setBass(it) }
        fx(fxc, "Stereo enhance (3D)", 1000, Engine.prefs.getInt("vz", 0)) { Engine.setSurround(it) }
        fx(fxc, "Loudness", 1000, Engine.prefs.getInt("le", 0)) { Engine.setLoud(it) }
        fxc.addView(tv("Stereo enhance works best with headphones.", 12, skin.sub, false), lp(MATCH, WRAP, 8, 0))
        c.addView(fxc)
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

    private fun skinView(): View {
        val c = column()
        c.addView(
            tv("Tip: tap the visualizer in the player to change its style.", 12, skin.sub, false),
            lp(MATCH, WRAP, 0, 10)
        )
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
            val on = songIdx[k] == i
            t.setTextColor(if (on) skin.accent else skin.text)
            t.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
        if (i != lyricFetchIdx) {
            if (i >= 0) {
                fetchLyrics(i)
            } else {
                lyricFetchIdx = i
                curLyric = null
                lyricStatus = 2
            }
        }
        if (curTab == 4 && lyricShown != i) show(4)
        if (i >= 0) startViz()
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
                if (curTab == 4 && lyricTimes.isNotEmpty()) {
                    var cur = -1
                    for (k in lyricTimes.indices) {
                        if (lyricTimes[k] <= p) cur = k else break
                    }
                    if (cur != lyricCur) {
                        lyricCur = cur
                        lyricViews.forEachIndexed { k, t ->
                            val on = k == cur
                            t.setTextColor(if (on) skin.accent else skin.sub)
                            t.setTypeface(null, if (on) Typeface.BOLD else Typeface.NORMAL)
                            t.textSize = if (on) 21f else 18f
                        }
                        if (cur >= 0) {
                            val v = lyricViews[cur]
                            lyricScroll?.smoothScrollTo(0, (v.top - dp(120)).coerceAtLeast(0))
                        }
                    }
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
        }
        show(curTab)
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (rc == 3) {
            if (r.isNotEmpty() && r[0] == PackageManager.PERMISSION_GRANTED) {
                startViz()
            } else {
                Toast.makeText(
                    this,
                    "Visualizer needs the microphone permission (nothing is recorded)",
                    Toast.LENGTH_LONG
                ).show()
            }
            return
        }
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
        if (res != RESULT_OK || d == null) return
        if (rc == 2) {
            val u = d.data ?: return
            try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) {}
            Engine.setLyric(Engine.idx, u.toString())
            fetchLyrics(Engine.idx)
            show(4)
            return
        }
        if (rc != 1) return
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
            Engine.folders.add("Added")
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
        stopViz()
        h.removeCallbacksAndMessages(null)
        Engine.listener = null
        super.onDestroy()
    }
}
