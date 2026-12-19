
package com.raju.bassplayer

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.sin

class SplashActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var startupMusic: AudioTrack? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN,
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        )

        window.navigationBarColor = Color.BLACK

        playStartupMusic()

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        val photo = ImageView(this).apply {
            setImageResource(R.drawable.raju)
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0f
            scaleX = 1.12f
            scaleY = 1.12f
        }

        root.addView(
            photo,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val shade = View(this).apply {
            setBackgroundColor(Color.argb(105, 0, 0, 0))
        }

        root.addView(
            shade,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(20, 20, 20, 55)
        }

        val title = TextView(this).apply {
            text = "MUSIC PLAYER"
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            letterSpacing = 0.16f
            setShadowLayer(12f, 0f, 3f, Color.BLACK)
            alpha = 0f
        }

        val credit = TextView(this).apply {
            text = "Created by RAJU"
            textSize = 19f
            setTextColor(Color.rgb(50, 225, 255))
            gravity = Gravity.CENTER
            setPadding(0, 14, 0, 0)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            alpha = 0f
        }

        bottom.addView(title)
        bottom.addView(credit)

        root.addView(
            bottom,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )

        setContentView(root)

        photo.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(1800)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .start()

        title.animate()
            .alpha(1f)
            .setStartDelay(700)
            .setDuration(1000)
            .start()

        credit.animate()
            .alpha(1f)
            .setStartDelay(1300)
            .setDuration(1000)
            .start()

        handler.postDelayed({
            startActivity(Intent(this, MainActivity::class.java))
            overridePendingTransition(
                android.R.anim.fade_in,
                android.R.anim.fade_out
            )
            finish()
        }, 3800)
    }

    private fun playStartupMusic() {
        try {
            val sampleRate = 22050
            val notes = doubleArrayOf(
                523.25, 659.25, 783.99, 659.25,
                587.33, 698.46, 880.00, 783.99,
                659.25, 783.99, 1046.50, 783.99,
                659.25, 587.33, 523.25
            )

            val noteDuration = 0.24
            val gapDuration = 0.025
            val totalDuration =
                notes.size * (noteDuration + gapDuration)

            val samples = (sampleRate * totalDuration).toInt()
            val audioData = ShortArray(samples)

            var position = 0

            for (frequency in notes) {
                val count = (sampleRate * noteDuration).toInt()

                for (i in 0 until count) {
                    if (position >= samples) break

                    val t = i.toDouble() / sampleRate
                    val progress = i.toDouble() / count

                    val attack = (progress / 0.12).coerceIn(0.0, 1.0)
                    val release =
                        ((1.0 - progress) / 0.22).coerceIn(0.0, 1.0)

                    val envelope = attack * release

                    val fundamental =
                        sin(2.0 * PI * frequency * t)

                    val harmonic =
                        0.22 * sin(2.0 * PI * frequency * 2.0 * t)

                    val value =
                        (fundamental + harmonic) *
                        envelope * 6500.0

                    audioData[position++] =
                        value.toInt().coerceIn(-32768, 32767).toShort()
                }

                val gap = (sampleRate * gapDuration).toInt()
                repeat(gap) {
                    if (position < samples) {
                        audioData[position++] = 0
                    }
                }
            }

            val format = AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()

            val track = AudioTrack(
                attributes,
                format,
                audioData.size * 2,
                AudioTrack.MODE_STATIC,
                0
            )

            track.write(audioData, 0, audioData.size)
            track.setVolume(0.35f)
            track.play()

            startupMusic = track

        } catch (_: Exception) {
            startupMusic = null
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)

        try {
            startupMusic?.stop()
            startupMusic?.release()
        } catch (_: Exception) {
        }

        startupMusic = null
        super.onDestroy()
    }
}
