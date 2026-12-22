
package com.raju.bassplayer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class VisualizerPreviewView(context: Context) : View(context) {

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var style = 0
    private var phase = 0f

    private val cyan = Color.rgb(0, 220, 255)
    private val blue = Color.rgb(20, 90, 255)
    private val purple = Color.rgb(170, 45, 255)
    private val pink = Color.rgb(255, 35, 190)
    private val white = Color.WHITE
    private val yellow = Color.rgb(255, 220, 0)

    fun setStyle(value: Int) {
        style = value.coerceIn(0, 15)
        invalidate()
    }

    private fun line(
        c: Canvas, x1: Float, y1: Float,
        x2: Float, y2: Float,
        color: Int, width: Float = 2f
    ) {
        p.color = color
        p.style = Paint.Style.STROKE
        p.strokeWidth = width
        p.strokeCap = Paint.Cap.ROUND
        p.setShadowLayer(7f, 0f, 0f, color)
        c.drawLine(x1, y1, x2, y2, p)
        p.clearShadowLayer()
    }

    private fun circle(
        c: Canvas, x: Float, y: Float,
        r: Float, color: Int, width: Float = 2f
    ) {
        p.color = color
        p.style = Paint.Style.STROKE
        p.strokeWidth = width
        p.setShadowLayer(9f, 0f, 0f, color)
        c.drawCircle(x, y, r, p)
        p.clearShadowLayer()
    }

    private fun fillCircle(
        c: Canvas, x: Float, y: Float,
        r: Float, color: Int
    ) {
        p.color = color
        p.style = Paint.Style.FILL
        p.setShadowLayer(10f, 0f, 0f, color)
        c.drawCircle(x, y, r, p)
        p.clearShadowLayer()
    }

    private fun polygon(
        c: Canvas, cx: Float, cy: Float,
        radius: Float, sides: Int, color: Int,
        rotation: Float = 0f
    ) {
        val path = Path()
        for (i in 0 until sides) {
            val a = (i * 360f / sides + rotation) *
                PI.toFloat() / 180f
            val x = cx + cos(a) * radius
            val y = cy + sin(a) * radius
            if (i == 0) path.moveTo(x, y)
            else path.lineTo(x, y)
        }
        path.close()
        p.color = color
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.2f
        p.setShadowLayer(8f, 0f, 0f, color)
        c.drawPath(path, p)
        p.clearShadowLayer()
    }

    private fun drawBackground(c: Canvas) {
        c.drawColor(Color.rgb(2, 3, 15))
        p.color = Color.rgb(15, 25, 55)
        p.strokeWidth = 0.6f
        p.style = Paint.Style.STROKE
        p.clearShadowLayer()

        var x = 0f
        while (x < width) {
            c.drawLine(x, 0f, x, height.toFloat(), p)
            x += width / 10f
        }

        var y = 0f
        while (y < height) {
            c.drawLine(0f, y, width.toFloat(), y, p)
            y += height / 8f
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        drawBackground(canvas)

        val save = canvas.save()
        val side = minOf(width, height).toFloat()
        canvas.translate(width / 2f, height / 2f)
        canvas.scale(side / 220f, side / 220f)

        val c = canvas
        val cx = 0f
        val cy = 0f
        val r = 78f

        when (style) {

            // 1. Audio Bars
            0 -> {
                for (i in 0 until 30) {
                    val h = 12f + (sin(i * 0.55f + phase) + 1f) * 38f
                    val x = -100f + i * 6.8f
                    val color = Color.HSVToColor(
                        floatArrayOf(i * 12f, 1f, 1f)
                    )
                    line(c, x, 75f, x, 75f - h, color, 4f)
                }
            }

            // 2. Circular Bars
            1 -> {
                for (i in 0 until 64) {
                    val a = i * 360f / 64f * PI.toFloat() / 180f
                    val h = 12f + (sin(i * 0.4f + phase) + 1f) * 15f
                    val color = if (i % 2 == 0) cyan else pink
                    line(
                        c,
                        cos(a) * 52f, sin(a) * 52f,
                        cos(a) * (52f + h), sin(a) * (52f + h),
                        color, 3f
                    )
                }
                circle(c, cx, cy, 43f, purple, 2f)
            }

            // 3. Waveform
            2 -> {
                for (wave in 0..2) {
                    val path = Path()
                    for (i in 0..100) {
                        val x = -105f + i * 2.1f
                        val y = sin(i * 0.25f + phase + wave) *
                            (10f + wave * 9f)
                        if (i == 0) path.moveTo(x, y)
                        else path.lineTo(x, y)
                    }
                    p.color = listOf(cyan, purple, pink)[wave]
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 2.5f
                    p.setShadowLayer(9f, 0f, 0f, p.color)
                    c.drawPath(path, p)
                    p.clearShadowLayer()
                }
            }

            // 4. Dot Matrix
            3 -> {
                for (row in 0 until 12) {
                    for (col in 0 until 28) {
                        val h = (sin(col * 0.4f + phase) + 1f) *
                            4f + 2f
                        if (row < h.toInt()) {
                            val color = Color.HSVToColor(
                                floatArrayOf(col * 12f, 1f, 1f)
                            )
                            fillCircle(
                                c, -94f + col * 7f,
                                66f - row * 11f, 2.4f, color
                            )
                        }
                    }
                }
            }

            // 5. Light Trails
            4 -> {
                for (i in 0 until 8) {
                    val path = Path()
                    for (j in 0..100) {
                        val t = j / 100f
                        val x = -105f + t * 210f
                        val y = sin(t * 8f + phase + i * 0.35f) *
                            (15f + i * 3f)
                        if (j == 0) path.moveTo(x, y)
                        else path.lineTo(x, y)
                    }
                    p.color = if (i % 2 == 0) cyan else pink
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 2.4f
                    p.setShadowLayer(10f, 0f, 0f, p.color)
                    c.drawPath(path, p)
                    p.clearShadowLayer()
                }
            }

            // 6. Particles
            5 -> {
                for (i in 0 until 75) {
                    val a = i * 137.5f + phase * 15f
                    val rad = 15f + (i % 9) * 9f
                    val x = cos(a * PI.toFloat() / 180f) * rad
                    val y = sin(a * PI.toFloat() / 180f) * rad
                    fillCircle(
                        c, x, y,
                        1.5f + (i % 4), if (i % 2 == 0) cyan else pink
                    )
                }
                fillCircle(c, -60f, 15f, 8f, cyan)
                fillCircle(c, 55f, -35f, 7f, pink)
                fillCircle(c, 65f, 48f, 6f, purple)
            }

            // 7. Triangle Tunnel
            6 -> {
                for (i in 0 until 12) {
                    val size = 12f + i * 13f
                    val color = if (i % 2 == 0) cyan else purple
                    val path = Path()
                    for (j in 0..2) {
                        val a = (j * 120f - 90f) *
                            PI.toFloat() / 180f
                        val x = cos(a) * size
                        val y = sin(a) * size
                        if (j == 0) path.moveTo(x, y)
                        else path.lineTo(x, y)
                    }
                    path.close()
                    p.color = color
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 2.5f
                    p.setShadowLayer(8f, 0f, 0f, color)
                    c.drawPath(path, p)
                    p.clearShadowLayer()
                }
            }

            // 8. 3D Cube
            7 -> {
                val points = arrayOf(
                    floatArrayOf(-45f, -45f),
                    floatArrayOf(45f, -45f),
                    floatArrayOf(45f, 45f),
                    floatArrayOf(-45f, 45f),
                    floatArrayOf(-15f, -75f),
                    floatArrayOf(75f, -75f),
                    floatArrayOf(75f, 15f),
                    floatArrayOf(-15f, 15f)
                )
                val edges = arrayOf(
                    intArrayOf(0,1), intArrayOf(1,2),
                    intArrayOf(2,3), intArrayOf(3,0),
                    intArrayOf(4,5), intArrayOf(5,6),
                    intArrayOf(6,7), intArrayOf(7,4),
                    intArrayOf(0,4), intArrayOf(1,5),
                    intArrayOf(2,6), intArrayOf(3,7)
                )
                for (i in edges.indices) {
                    val e = edges[i]
                    line(
                        c,
                        points[e[0]][0], points[e[0]][1],
                        points[e[1]][0], points[e[1]][1],
                        if (i % 2 == 0) cyan else pink, 3f
                    )
                }
            }

            // 9. Orbit Sphere
            8 -> {
                circle(c, 0f, 0f, 43f, purple, 3f)
                circle(c, 0f, 0f, 37f, cyan, 1.5f)
                c.save()
                c.rotate(-25f)
                p.color = pink
                p.style = Paint.Style.STROKE
                p.strokeWidth = 3f
                p.setShadowLayer(10f, 0f, 0f, pink)
                c.drawOval(-95f, -24f, 95f, 24f, p)
                p.clearShadowLayer()
                c.restore()
                fillCircle(c, 0f, 0f, 5f, white)
            }

            // 10. Star Burst
            9 -> {
                for (i in 0 until 48) {
                    val a = i * 7.5f * PI.toFloat() / 180f
                    val inner = 10f
                    val outer = 35f + (i % 5) * 13f
                    line(
                        c,
                        cos(a) * inner, sin(a) * inner,
                        cos(a) * outer, sin(a) * outer,
                        if (i % 2 == 0) cyan else purple, 2f
                    )
                }
                fillCircle(c, 0f, 0f, 7f, white)
            }

            // 11. Retro Grid
            10 -> {
                for (i in -6..6) {
                    line(c, i * 18f, -85f, i * 18f, 85f, purple, 1f)
                    line(c, -105f, i * 13f, 105f, i * 13f, cyan, 1f)
                }
                p.color = Color.rgb(255, 90, 20)
                p.style = Paint.Style.FILL
                p.setShadowLayer(15f, 0f, 0f, yellow)
                c.drawCircle(0f, -45f, 25f, p)
                p.clearShadowLayer()
            }

            // 12. Geometric Mandala
            11 -> {
                for (i in 0 until 12) {
                    val save2 = c.save()
                    c.rotate(i * 30f + phase * 3f)
                    circle(c, 0f, 0f, 45f, cyan, 2f)
                    circle(c, 0f, -48f, 24f, pink, 2f)
                    polygon(c, 0f, -48f, 18f, 6, purple, phase * 5f)
                    c.restoreToCount(save2)
                }
                circle(c, 0f, 0f, 15f, white, 2f)
            }

            // 13. 3D Wormhole
            12 -> {
                for (i in 0 until 28) {
                    val progress = i / 28f
                    val radius = 5f + progress * 95f
                    val oval = 0.45f + progress * 0.45f
                    val path = Path()
                    for (j in 0..100) {
                        val a = j * 2f * PI.toFloat() / 100f
                        val twist = phase * 0.3f + progress * 2f
                        val x = cos(a + twist) * radius
                        val y = sin(a + twist) * radius * oval
                        if (j == 0) path.moveTo(x, y)
                        else path.lineTo(x, y)
                    }
                    path.close()
                    p.color = if (i % 2 == 0) cyan else purple
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 2f
                    p.setShadowLayer(8f, 0f, 0f, p.color)
                    c.drawPath(path, p)
                    p.clearShadowLayer()
                }
                circle(c, 0f, 0f, 10f, white, 3f)
            }

            // 14. Quantum Kaleidoscope
            13 -> {
                for (i in 0 until 12) {
                    val save2 = c.save()
                    c.rotate(i * 30f + phase * 4f)
                    for (j in 0 until 4) {
                        val path = Path()
                        path.moveTo(0f, -10f)
                        path.cubicTo(
                            45f, -45f, 55f, -85f, 0f, -100f
                        )
                        path.cubicTo(
                            -55f, -85f, -45f, -45f, 0f, -10f
                        )
                        p.color = if (j % 2 == 0) cyan else pink
                        p.style = Paint.Style.STROKE
                        p.strokeWidth = 2f
                        p.setShadowLayer(8f, 0f, 0f, p.color)
                        c.drawPath(path, p)
                        p.clearShadowLayer()
                        c.rotate(90f)
                    }
                    c.restoreToCount(save2)
                }
                circle(c, 0f, 0f, 15f, white, 3f)
            }

            // 15. Plasma Vortex
            14 -> {
                for (arm in 0 until 8) {
                    val path = Path()
                    for (j in 0..180) {
                        val t = j / 180f
                        val a = t * PI.toFloat() * 6f +
                            arm * PI.toFloat() / 4f + phase
                        val radius = t * 105f
                        val x = cos(a) * radius
                        val y = sin(a) * radius
                        if (j == 0) path.moveTo(x, y)
                        else path.lineTo(x, y)
                    }
                    p.color = when (arm % 3) {
                        0 -> cyan
                        1 -> purple
                        else -> pink
                    }
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 3f
                    p.setShadowLayer(10f, 0f, 0f, p.color)
                    c.drawPath(path, p)
                    p.clearShadowLayer()
                }
            }

            // 16. Infinite Fractal
            15 -> {
                for (layer in 0 until 7) {
                    val radius = 12f + layer * 14f
                    for (i in 0 until 16) {
                        val a = (i * 22.5f + phase * 3f) *
                            PI.toFloat() / 180f
                        val x = cos(a) * radius
                        val y = sin(a) * radius
                        val color = when ((i + layer) % 3) {
                            0 -> cyan
                            1 -> purple
                            else -> pink
                        }
                        fillCircle(c, x, y, 3f, color)
                        line(
                            c, x, y,
                            x * 1.35f, y * 1.35f,
                            color, 1.4f
                        )
                    }
                    circle(
                        c, 0f, 0f, radius,
                        if (layer % 2 == 0) cyan else purple, 1.5f
                    )
                }
            }
        }

        canvas.restoreToCount(save)
        phase += 0.035f
        if (isAttachedToWindow) postInvalidateDelayed(40)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(null)
        super.onDetachedFromWindow()
    }
}
