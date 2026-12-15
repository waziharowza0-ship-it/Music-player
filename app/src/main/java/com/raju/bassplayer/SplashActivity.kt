
package com.raju.bassplayer

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class SplashActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.rgb(8, 12, 22)
        window.navigationBarColor = Color.rgb(8, 12, 22)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 30, 28, 30)
            setBackgroundColor(Color.rgb(8, 12, 22))
        }

        val photo = ImageView(this).apply {
            setImageResource(R.drawable.raju)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            alpha = 0f
            scaleX = 0.75f
            scaleY = 0.75f
        }

        layout.addView(photo, LinearLayout.LayoutParams(240, 240))

        val title = TextView(this).apply {
            text = "RAJU MUSIC PLAYER"
            textSize = 25f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 8)
            letterSpacing = 0.08f
        }

        layout.addView(title)

        val credit = TextView(this).apply {
            text = "Created by RAJU"
            textSize = 17f
            setTextColor(Color.rgb(65, 220, 240))
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 0)
        }

        layout.addView(credit)
        setContentView(layout)

        photo.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(1100)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .start()

        title.alpha = 0f
        title.animate().alpha(1f).setStartDelay(500).setDuration(900).start()

        credit.alpha = 0f
        credit.animate().alpha(1f).setStartDelay(900).setDuration(900).start()

        handler.postDelayed({
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }, 3000)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
