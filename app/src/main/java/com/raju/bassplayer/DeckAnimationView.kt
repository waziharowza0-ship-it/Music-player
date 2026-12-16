
package com.raju.bassplayer

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator

class DeckAnimationView(context: Context) : View(context) {

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val artworkPaint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private var angle = 0f
    private var style = 0
    private var playing = false
    private var animator: ValueAnimator? = null
    private var artwork: Bitmap? = null

    private val cyan = Color.rgb(40, 220, 255)
    private val pink = Color.rgb(255, 55, 210)
    private val silver = Color.rgb(190, 205, 220)

    fun setStyle(value: Int) {
        style = value.coerceIn(0, 4)
        invalidate()
    }

    fun setArtwork(bitmap: Bitmap?) {
        artwork = bitmap
        invalidate()
    }

    fun setPlaying(value: Boolean) {
        if (playing == value) return
        playing = value
        if (playing) startAnimation() else stopAnimation()
    }

    private fun startAnimation() {
        if (animator?.isRunning == true) return

        animator = ValueAnimator.ofFloat(angle, angle + 360f).apply {
            duration = 7000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                angle = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopAnimation() {
        animator?.cancel()
        animator = null
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val size = minOf(width, height).toFloat()
        if (size <= 0f) return

        val cx = width / 2f
        val cy = height / 2f
        val radius = size * 0.46f

        canvas.save()
        canvas.translate(cx, cy)

        when (style) {
            0 -> drawVinyl(canvas, radius)
            1 -> drawCd(canvas, radius)
            2 -> drawCassette(canvas, radius)
            3 -> drawReelTape(canvas, radius)
            else -> drawNeon(canvas, radius)
        }

        drawCenterArtwork(canvas, radius)
        canvas.restore()
    }

    private fun drawCenterArtwork(c: Canvas, r: Float) {
        val centerRadius = r * 0.255f

        val rect = RectF(
            -centerRadius,
            -centerRadius,
            centerRadius,
            centerRadius
        )

        val path = Path().apply {
            addCircle(0f, 0f, centerRadius, Path.Direction.CW)
        }

        c.save()
        c.clipPath(path)

        val image = artwork

        if (image != null && !image.isRecycled) {
            c.drawBitmap(image, null, rect, artworkPaint)
        } else {
            val colors = intArrayOf(
                Color.rgb(0, 210, 255),
                Color.rgb(115, 40, 220),
                Color.rgb(255, 45, 140)
            )

            val shader = android.graphics.LinearGradient(
                -centerRadius,
                -centerRadius,
                centerRadius,
                centerRadius,
                colors,
                null,
                android.graphics.Shader.TileMode.CLAMP
            )

            artworkPaint.shader = shader
            c.drawCircle(0f, 0f, centerRadius, artworkPaint)
            artworkPaint.shader = null

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = centerRadius * 0.43f
                textAlign = Paint.Align.CENTER
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setShadowLayer(5f, 0f, 2f, Color.BLACK)
            }

            c.drawText(
                "RAJU",
                0f,
                centerRadius * 0.12f,
                titlePaint
            )

            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = centerRadius * 0.19f
                textAlign = Paint.Align.CENTER
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                letterSpacing = 0.16f
            }

            c.drawText(
                "MUSIC",
                0f,
                centerRadius * 0.48f,
                subPaint
            )
        }

        c.restore()

        p.style = Paint.Style.STROKE
        p.color = Color.WHITE
        p.strokeWidth = r * 0.025f
        p.shader = null
        c.drawCircle(0f, 0f, centerRadius, p)

        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        c.drawCircle(0f, 0f, r * 0.025f, p)
    }

    private fun fill(color: Int) {
        p.style = Paint.Style.FILL
        p.color = color
        p.strokeWidth = 1f
        p.shader = null
    }

    private fun stroke(color: Int, width: Float) {
        p.style = Paint.Style.STROKE
        p.color = color
        p.strokeWidth = width
        p.shader = null
    }

    private fun drawVinyl(c: Canvas, r: Float) {
        fill(Color.rgb(15, 17, 22))
        c.drawCircle(0f, 0f, r, p)

        for (i in 1..12) {
            stroke(Color.rgb(55, 60, 68), r * 0.008f)
            c.drawCircle(0f, 0f, r * (0.40f + i * 0.043f), p)
        }

        fill(Color.rgb(25, 90, 120))
        c.drawCircle(0f, 0f, r * 0.38f, p)

        fill(Color.rgb(35, 190, 220))
        c.drawCircle(0f, 0f, r * 0.23f, p)

        fill(Color.WHITE)
        c.drawCircle(0f, 0f, r * 0.045f, p)

        stroke(silver, r * 0.018f)
        c.drawCircle(0f, 0f, r * 0.98f, p)
    }

    private fun drawCd(c: Canvas, r: Float) {
        fill(Color.rgb(170, 185, 205))
        c.drawCircle(0f, 0f, r, p)

        for (i in 1..9) {
            stroke(if (i % 2 == 0) cyan else Color.WHITE, r * 0.012f)
            c.drawCircle(0f, 0f, r * (0.36f + i * 0.065f), p)
        }

        fill(Color.rgb(40, 50, 65))
        c.drawCircle(0f, 0f, r * 0.28f, p)

        fill(Color.rgb(220, 230, 240))
        c.drawCircle(0f, 0f, r * 0.12f, p)

        fill(Color.rgb(25, 30, 40))
        c.drawCircle(0f, 0f, r * 0.045f, p)

        stroke(Color.WHITE, r * 0.025f)
        c.drawCircle(0f, 0f, r * 0.98f, p)
    }

    private fun drawCassette(c: Canvas, r: Float) {
        val rect = RectF(-r, -r * 0.68f, r, r * 0.68f)

        fill(Color.rgb(28, 34, 45))
        c.drawRoundRect(rect, r * 0.10f, r * 0.10f, p)

        stroke(Color.rgb(110, 130, 150), r * 0.035f)
        c.drawRoundRect(rect, r * 0.10f, r * 0.10f, p)

        val reelR = r * 0.22f
        val left = -r * 0.43f
        val right = r * 0.43f

        fill(Color.rgb(8, 12, 20))
        c.drawRoundRect(
            RectF(-r * 0.78f, -r * 0.38f, r * 0.78f, r * 0.38f),
            r * 0.06f, r * 0.06f, p
        )

        drawReel(c, left, 0f, reelR, angle)
        drawReel(c, right, 0f, reelR, -angle)

        val tape = Path().apply {
            moveTo(left + reelR * 0.65f, reelR * 0.65f)
            lineTo(-r * 0.18f, r * 0.28f)
            lineTo(0f, r * 0.31f)
            lineTo(r * 0.18f, r * 0.28f)
            lineTo(right - reelR * 0.65f, reelR * 0.65f)
        }

        stroke(Color.rgb(235, 175, 65), r * 0.035f)
        c.drawPath(tape, p)

        fill(Color.rgb(80, 95, 115))
        c.drawRoundRect(
            RectF(-r * 0.30f, r * 0.42f, r * 0.30f, r * 0.55f),
            r * 0.03f, r * 0.03f, p
        )

        fill(Color.WHITE)
        c.drawCircle(-r * 0.75f, -r * 0.50f, r * 0.035f, p)
        c.drawCircle(r * 0.75f, -r * 0.50f, r * 0.035f, p)
    }

    private fun drawReelTape(c: Canvas, r: Float) {
        fill(Color.rgb(20, 28, 36))
        c.drawRoundRect(
            RectF(-r, -r * 0.72f, r, r * 0.72f),
            r * 0.08f, r * 0.08f, p
        )

        stroke(Color.rgb(110, 135, 155), r * 0.025f)
        c.drawRoundRect(
            RectF(-r, -r * 0.72f, r, r * 0.72f),
            r * 0.08f, r * 0.08f, p
        )

        val reelR = r * 0.29f
        drawReel(c, -r * 0.43f, -r * 0.05f, reelR, angle)
        drawReel(c, r * 0.43f, -r * 0.05f, reelR, -angle)

        val tape = Path().apply {
            moveTo(-r * 0.20f, r * 0.15f)
            cubicTo(
                -r * 0.12f, r * 0.48f,
                r * 0.12f, r * 0.48f,
                r * 0.20f, r * 0.15f
            )
        }

        stroke(Color.rgb(235, 180, 70), r * 0.025f)
        c.drawPath(tape, p)

        fill(Color.rgb(90, 110, 130))
        c.drawCircle(0f, r * 0.47f, r * 0.09f, p)
    }

    private fun drawReel(
        c: Canvas,
        x: Float,
        y: Float,
        r: Float,
        rotation: Float
    ) {
        c.save()
        c.translate(x, y)
        c.rotate(rotation)

        fill(Color.rgb(8, 12, 18))
        c.drawCircle(0f, 0f, r, p)

        stroke(Color.rgb(190, 205, 220), r * 0.09f)
        c.drawCircle(0f, 0f, r * 0.83f, p)

        fill(Color.rgb(65, 85, 105))
        c.drawCircle(0f, 0f, r * 0.56f, p)

        for (i in 0..5) {
            c.save()
            c.rotate(i * 60f)
            fill(Color.rgb(180, 195, 210))
            c.drawRoundRect(
                RectF(-r * 0.08f, -r * 0.48f, r * 0.08f, -r * 0.10f),
                r * 0.04f, r * 0.04f, p
            )
            c.restore()
        }

        fill(Color.rgb(20, 25, 35))
        c.drawCircle(0f, 0f, r * 0.16f, p)
        c.restore()
    }

    private fun drawNeon(c: Canvas, r: Float) {
        fill(Color.rgb(15, 10, 30))
        c.drawCircle(0f, 0f, r, p)

        for (i in 0..5) {
            stroke(
                if (i % 2 == 0) pink else cyan,
                r * 0.025f
            )
            c.drawCircle(0f, 0f, r * (0.38f + i * 0.105f), p)
        }

        stroke(Color.WHITE, r * 0.018f)
        c.drawCircle(0f, 0f, r * 0.30f, p)

        c.save()
        c.rotate(angle)

        for (i in 0..7) {
            c.save()
            c.rotate(i * 45f)
            stroke(if (i % 2 == 0) cyan else pink, r * 0.025f)
            c.drawLine(0f, -r * 0.34f, 0f, -r * 0.82f, p)
            c.restore()
        }

        c.restore()

        fill(Color.rgb(30, 20, 50))
        c.drawCircle(0f, 0f, r * 0.22f, p)

        fill(Color.WHITE)
        c.drawCircle(0f, 0f, r * 0.07f, p)
    }
}
