package com.raju.bassplayer

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin

class DeckAnimationView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private var angle = 0f
    private var style = 0
    private var playing = false
    private var animator: ValueAnimator? = null
    private var artwork: Bitmap? = null

    private val cyan = Color.rgb(35, 220, 255)
    private val pink = Color.rgb(255, 55, 210)
    private val purple = Color.rgb(145, 65, 255)
    private val silver = Color.rgb(190, 205, 220)

    fun setStyle(value: Int) {
        style = value.coerceIn(0, 11)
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

        val radius = size * 0.46f
        canvas.save()
        canvas.translate(width / 2f, height / 2f)

        when (style) {
            2 -> {
                drawCassette(canvas, radius)
                drawCenterArtwork(canvas, radius)
            }
            3 -> {
                drawReelTape(canvas, radius)
                drawCenterArtwork(canvas, radius)
            }
            else -> {
                drawFullArtworkDisc(canvas, radius)
                drawDiscFinish(canvas, radius)
            }
        }
        canvas.restore()
    }

    private fun drawFullArtworkDisc(c: Canvas, r: Float) {
        val path = Path().apply { addCircle(0f, 0f, r, Path.Direction.CW) }
        c.save()
        c.clipPath(path)
        c.rotate(angle)

        val image = artwork
        if (image != null && !image.isRecycled) {
            val side = minOf(image.width, image.height)
            val left = (image.width - side) / 2
            val top = (image.height - side) / 2
            c.drawBitmap(
                image,
                Rect(left, top, left + side, top + side),
                RectF(-r, -r, r, r),
                imagePaint
            )
        } else {
            imagePaint.shader = LinearGradient(
                -r, -r, r, r,
                intArrayOf(
                    Color.rgb(5, 15, 45),
                    Color.rgb(20, 80, 150),
                    Color.rgb(115, 25, 170),
                    Color.rgb(10, 15, 35)
                ), null, Shader.TileMode.CLAMP
            )
            c.drawCircle(0f, 0f, r, imagePaint)
            imagePaint.shader = null

            paint.color = Color.WHITE
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = r * 0.28f
            paint.typeface = Typeface.DEFAULT_BOLD
            c.drawText("RAJU", 0f, r * 0.10f, paint)

            paint.textSize = r * 0.10f
            c.drawText("MUSIC PLAYER", 0f, r * 0.27f, paint)
        }
        c.restore()
    }

    private fun drawDiscFinish(c: Canvas, r: Float) {
        when (style) {
            0 -> {
                for (i in 1..15) {
                    paint.style = Paint.Style.STROKE
                    paint.color = Color.argb(65, 225, 235, 255)
                    paint.strokeWidth = r * 0.006f
                    c.drawCircle(0f, 0f, r * (0.35f + i * 0.041f), paint)
                }
            }

            1 -> {
                for (i in 1..10) {
                    paint.style = Paint.Style.STROKE
                    paint.color = if (i % 2 == 0)
                        Color.argb(125, 80, 220, 255)
                    else Color.argb(100, 255, 255, 255)
                    paint.strokeWidth = r * 0.012f
                    c.drawCircle(0f, 0f, r * (0.35f + i * 0.061f), paint)
                }
            }

            4 -> {
                for (i in 0..5) {
                    paint.style = Paint.Style.STROKE
                    paint.color = if (i % 2 == 0) cyan else pink
                    paint.strokeWidth = r * 0.018f
                    paint.setShadowLayer(r * 0.09f, 0f, 0f, paint.color)
                    c.drawCircle(0f, 0f, r * (0.45f + i * 0.095f), paint)
                    paint.clearShadowLayer()
                }
            }

            5 -> {
                for (i in 0..9) {
                    paint.style = Paint.Style.STROKE
                    paint.color = Color.argb(90 + i * 12, 70, 220, 190)
                    paint.strokeWidth = r * 0.012f
                    c.drawCircle(0f, 0f, r * (0.30f + i * 0.065f), paint)
                }
            }

            6 -> {
                for (i in 0..7) {
                    paint.style = Paint.Style.STROKE
                    paint.color = if (i % 2 == 0) cyan else purple
                    paint.strokeWidth = r * 0.012f
                    val rr = r * (0.55f + i * 0.045f)
                    c.drawArc(
                        RectF(-rr, -rr, rr, rr),
                        angle + i * 25f, 235f, false, paint
                    )
                }
            }

            7 -> {
                for (i in 0..5) {
                    paint.style = Paint.Style.STROKE
                    paint.color = Color.argb(170, 40, 210, 255)
                    paint.strokeWidth = r * 0.025f
                    c.drawCircle(0f, 0f, r * (0.40f + i * 0.105f), paint)
                }
            }

            8 -> {
                val colors = intArrayOf(
                    Color.RED, Color.YELLOW, Color.GREEN,
                    cyan, Color.BLUE, pink
                )
                for (i in colors.indices) {
                    paint.style = Paint.Style.STROKE
                    paint.color = colors[i]
                    paint.strokeWidth = r * 0.025f
                    val bounds = RectF(-r * 0.92f, -r * 0.92f, r * 0.92f, r * 0.92f)
                    c.drawArc(bounds, i * 60f + angle, 42f, false, paint)
                }
            }

            9 -> {
                for (i in 0..24) {
                    val a = Math.toRadians((i * 137.5f + angle).toDouble())
                    val rr = r * (0.25f + (i % 7) * 0.095f)
                    paint.style = Paint.Style.FILL
                    paint.color = if (i % 2 == 0) Color.WHITE else cyan
                    c.drawCircle(
                        cos(a).toFloat() * rr,
                        sin(a).toFloat() * rr,
                        r * 0.012f, paint
                    )
                }
            }

            10 -> {
                for (i in 0..11) {
                    paint.style = Paint.Style.STROKE
                    paint.color = Color.argb(130, 180, 230, 255)
                    paint.strokeWidth = r * 0.012f
                    val y = r * (0.8f - i * 0.12f)
                    c.drawLine(-r * 0.8f, -y, r * 0.8f, y, paint)
                }
            }

            11 -> {
                paint.style = Paint.Style.STROKE
                paint.color = silver
                paint.strokeWidth = r * 0.012f
                c.drawCircle(0f, 0f, r * 0.82f, paint)
                c.drawCircle(0f, 0f, r * 0.58f, paint)
            }
        }

        paint.style = Paint.Style.STROKE
        paint.color = silver
        paint.strokeWidth = r * 0.018f
        paint.setShadowLayer(r * 0.04f, 0f, 0f, cyan)
        c.drawCircle(0f, 0f, r * 0.99f, paint)
        paint.clearShadowLayer()
        paint.style = Paint.Style.FILL
    }

    private fun drawCenterArtwork(c: Canvas, r: Float) {
        val cr = r * 0.255f
        val rect = RectF(-cr, -cr, cr, cr)
        c.save()
        c.clipPath(Path().apply { addCircle(0f, 0f, cr, Path.Direction.CW) })

        val image = artwork
        if (image != null && !image.isRecycled) {
            c.drawBitmap(image, null, rect, imagePaint)
        } else {
            imagePaint.shader = LinearGradient(
                -cr, -cr, cr, cr,
                intArrayOf(cyan, purple, pink), null, Shader.TileMode.CLAMP
            )
            c.drawCircle(0f, 0f, cr, imagePaint)
            imagePaint.shader = null
            paint.color = Color.WHITE
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = cr * 0.42f
            paint.typeface = Typeface.DEFAULT_BOLD
            c.drawText("RAJU", 0f, cr * 0.12f, paint)
        }
        c.restore()

        paint.style = Paint.Style.STROKE
        paint.color = Color.WHITE
        paint.strokeWidth = r * 0.025f
        c.drawCircle(0f, 0f, cr, paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        c.drawCircle(0f, 0f, r * 0.025f, paint)
    }

    private fun drawCassette(c: Canvas, r: Float) {
        val rect = RectF(-r, -r * 0.68f, r, r * 0.68f)
        fill(Color.rgb(28, 34, 45))
        c.drawRoundRect(rect, r * 0.10f, r * 0.10f, paint)
        stroke(silver, r * 0.035f)
        c.drawRoundRect(rect, r * 0.10f, r * 0.10f, paint)
        fill(Color.rgb(8, 12, 20))
        c.drawRoundRect(
            RectF(-r * 0.78f, -r * 0.38f, r * 0.78f, r * 0.38f),
            r * 0.06f, r * 0.06f, paint
        )
        drawReel(c, -r * 0.43f, 0f, r * 0.22f, angle)
        drawReel(c, r * 0.43f, 0f, r * 0.22f, -angle)
        stroke(Color.rgb(235, 175, 65), r * 0.035f)
        val tape = Path().apply {
            moveTo(-r * 0.29f, r * 0.14f)
            lineTo(-r * 0.18f, r * 0.28f)
            lineTo(0f, r * 0.31f)
            lineTo(r * 0.18f, r * 0.28f)
            lineTo(r * 0.29f, r * 0.14f)
        }
        c.drawPath(tape, paint)
    }

    private fun drawReelTape(c: Canvas, r: Float) {
        fill(Color.rgb(20, 28, 36))
        c.drawRoundRect(
            RectF(-r, -r * 0.72f, r, r * 0.72f),
            r * 0.08f, r * 0.08f, paint
        )
        stroke(silver, r * 0.025f)
        c.drawRoundRect(
            RectF(-r, -r * 0.72f, r, r * 0.72f),
            r * 0.08f, r * 0.08f, paint
        )
        drawReel(c, -r * 0.43f, -r * 0.05f, r * 0.29f, angle)
        drawReel(c, r * 0.43f, -r * 0.05f, r * 0.29f, -angle)

        val tape = Path().apply {
            moveTo(-r * 0.20f, r * 0.15f)
            cubicTo(-r * 0.12f, r * 0.48f, r * 0.12f, r * 0.48f, r * 0.20f, r * 0.15f)
        }
        stroke(Color.rgb(235, 180, 70), r * 0.025f)
        c.drawPath(tape, paint)
    }

    private fun drawReel(c: Canvas, x: Float, y: Float, r: Float, rotation: Float) {
        c.save()
        c.translate(x, y)
        c.rotate(rotation)
        fill(Color.rgb(8, 12, 18))
        c.drawCircle(0f, 0f, r, paint)
        stroke(silver, r * 0.09f)
        c.drawCircle(0f, 0f, r * 0.83f, paint)
        fill(Color.rgb(65, 85, 105))
        c.drawCircle(0f, 0f, r * 0.56f, paint)
        for (i in 0..5) {
            c.save()
            c.rotate(i * 60f)
            fill(silver)
            c.drawRoundRect(
                RectF(-r * 0.08f, -r * 0.48f, r * 0.08f, -r * 0.10f),
                r * 0.04f, r * 0.04f, paint
            )
            c.restore()
        }
        fill(Color.rgb(20, 25, 35))
        c.drawCircle(0f, 0f, r * 0.16f, paint)
        c.restore()
    }

    private fun fill(color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        paint.strokeWidth = 1f
        paint.shader = null
        paint.clearShadowLayer()
    }

    private fun stroke(color: Int, width: Float) {
        paint.style = Paint.Style.STROKE
        paint.color = color
        paint.strokeWidth = width
        paint.shader = null
        paint.clearShadowLayer()
    }
}
