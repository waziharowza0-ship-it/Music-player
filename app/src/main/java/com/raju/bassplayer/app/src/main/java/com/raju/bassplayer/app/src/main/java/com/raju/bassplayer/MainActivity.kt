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
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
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
