package com.raju.bassplayer

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.media.MediaPlayer
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {
    private val mp = MediaPlayer()
    private lateinit var eq: Equalizer
    private lateinit var bb: BassBoost
    private lateinit var vz: Virtualizer
    private lateinit var le: LoudnessEnhancer
    private val uris = ArrayList<Uri>()
    private val names = ArrayList<String>()
    private var idx = -1
    private val h = Handler(Looper.getMainLooper())
    private lateinit var title: TextView
    private lateinit var seek: SeekBar
    private lateinit var playBtn: Button
    private lateinit var listBox: LinearLayout
    private val bandBars = ArrayList<SeekBar>()
    private var minL = 0
    private var maxL = 0
    private val bg = Color.parseColor("#14181A")
    private val accent = Color.parseColor("#35C4CF")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val sid = mp.audioSessionId
        eq = Equalizer(0, sid); eq.enabled = true
        bb = BassBoost(0, sid); bb.enabled = true
        vz = Virtualizer(0, sid); vz.enabled = true
        le = LoudnessEnhancer(sid); le.enabled = true
        minL = eq.bandLevelRange[0].toInt()
        maxL = eq.bandLevelRange[1].toInt()
        mp.setOnCompletionListener { next() }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(24))
        }
        col.addView(text("Bass Player", 26, true))
        col.addView(text("Created by RAJU", 14, false).apply { setTextColor(Color.parseColor("#FF8A4C")) })

        title = text("কোনো গান বাছাই করা হয়নি", 17, true)
        title.setPadding(0, dp(20), 0, dp(8))
        col.addView(title)

        seek = SeekBar(this)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) { if (user && idx >= 0) mp.seekTo(p) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        col.addView(seek)

        val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
        playBtn = btn("▶") { toggle() }
        row.addView(btn("⏮") { prev() }); row.addView(playBtn); row.addView(btn("⏭") { next() })
        row.addView(btn("গান যোগ") { pick() })
        col.addView(row)

        col.addView(text("Equalizer", 18, true).apply { setPadding(0, dp(20), 0, dp(4)) })
        val pr = LinearLayout(this)
        pr.addView(btn("Flat") { preset(0) }); pr.addView(btn("Bass") { preset(1) })
        pr.addView(btn("Rock") { preset(2) }); pr.addView(btn("Vocal") { preset(3) })
        col.addView(pr)

        for (i in 0 until eq.numberOfBands) {
            val band = i.toShort()
            val hz = eq.getCenterFreq(band) / 1000
            val label = if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz"
            col.addView(text(label, 13, false))
            val s = SeekBar(this)
            s.max = maxL - minL
            s.progress = eq.getBandLevel(band) - minL
            s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, user: Boolean) {
                    if (user) eq.setBandLevel(band, (p + minL).toShort())
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
            bandBars.add(s); col.addView(s)
        }

        col.addView(slider("Bass boost", 1000, 0) { bb.setStrength(it.toShort()) })
        col.addView(slider("Surround (3D)", 1000, 0) { vz.setStrength(it.toShort()) })
        col.addView(slider("Loudness", 1500, 0) { le.setTargetGain(it) })

        col.addView(text("প্লেলিস্ট", 18, true).apply { setPadding(0, dp(20), 0, dp(4)) })
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listBox)

        val scroll = ScrollView(this).apply { setBackgroundColor(bg); addView(col) }
        val splash = TextView(this).apply {
            text = "Bass Player\n\nCreated by RAJU"
            setTextColor(Color.WHITE); textSize = 26f; gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD); setBackgroundColor(bg)
        }
        val root = FrameLayout(this)
        root.addView(scroll, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        root.addView(splash, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setContentView(root)
        h.postDelayed({ splash.animate().alpha(0f).setDuration(500).withEndAction { splash.visibility = View.GONE } }, 2000)
        tick()
    }

    private fun text(t: String, size: Int, bold: Boolean) = TextView(this).apply {
        text = t; textSize = size.toFloat(); setTextColor(Color.WHITE)
        if (bold) setTypeface(null, Typeface.BOLD)
    }

    private fun btn(t: String, f: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; setOnClickListener { f() }
    }

    private fun slider(label: String, max: Int, init: Int, f: (Int) -> Unit): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, 0) }
        box.addView(text(label, 14, false))
        val s = SeekBar(this).apply { this.max = max; progress = init }
        s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, user: Boolean) { if (user) f(p) }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        box.addView(s); return box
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
            eq.setBandLevel(i.toShort(), level.toShort())
            bandBars[i].progress = level - minL
        }
        if (kind == 1) bb.setStrength(700.toShort())
    }

    private fun pick() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(i, 1)
    }

    override fun onActivityResult(rc: Int, res: Int, d: Intent?) {
        super.onActivityResult(rc, res, d)
        if (rc != 1 || res != RESULT_OK || d == null) return
        val added = ArrayList<Uri>()
        val cd = d.clipData
        if (cd != null) for (i in 0 until cd.itemCount) added.add(cd.getItemAt(i).uri)
        else d.data?.let { added.add(it) }
        val first = uris.size
        for (u in added) { uris.add(u); names.add(nameOf(u)) }
        renderList()
        if (idx < 0 && uris.size > first) play(first)
    }

    private fun nameOf(u: Uri): String {
        contentResolver.query(u, null, null, null, null)?.use {
            if (it.moveToFirst()) {
                val c = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c >= 0) return it.getString(c).substringBeforeLast('.')
            }
        }
        return "Track"
    }

    private fun renderList() {
        listBox.removeAllViews()
        for (i in names.indices) {
            val t = text(names[i], 15, i == idx)
            t.setPadding(0, dp(10), 0, dp(10))
            if (i == idx) t.setTextColor(accent)
            t.setOnClickListener { play(i) }
            listBox.addView(t)
        }
    }

    private fun play(i: Int) {
        if (i !in uris.indices) return
        idx = i
        try {
            mp.reset(); mp.setDataSource(this, uris[i]); mp.prepare(); mp.start()
            title.text = names[i]; playBtn.text = "⏸"; renderList()
        } catch (e: Exception) { Toast.makeText(this, "গানটি চালানো যায়নি", Toast.LENGTH_SHORT).show() }
    }

    private fun toggle() {
        if (idx < 0) { pick(); return }
        if (mp.isPlaying) { mp.pause(); playBtn.text = "▶" } else { mp.start(); playBtn.text = "⏸" }
    }

    private fun next() { if (uris.isNotEmpty()) play((idx + 1) % uris.size) }
    private fun prev() {
        if (uris.isEmpty()) return
        if (idx >= 0 && mp.currentPosition > 3000) mp.seekTo(0) else play((idx - 1 + uris.size) % uris.size)
    }

    private fun tick() {
        if (idx >= 0) { seek.max = mp.duration; seek.progress = mp.currentPosition }
        h.postDelayed({ tick() }, 500)
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        mp.release(); eq.release(); bb.release(); vz.release(); le.release()
        super.onDestroy()
    }
}
