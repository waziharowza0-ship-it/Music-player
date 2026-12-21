
package com.raju.bassplayer

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.media.MediaPlayer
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

class SplashActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private var startupMusic: MediaPlayer? = null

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
        }, 8500)
    }

    private fun playStartupMusic() {
        try {
            startupMusic = MediaPlayer.create(
                this,
                R.raw.startup_music
            )

            startupMusic?.apply {
                isLooping = false
                setVolume(0.85f, 0.85f)
                start()
            }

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
