
package com.raju.bassplayer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.media.audiofx.Visualizer
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class LiveVisualizerView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lock = Any()
    private var visualizer: Visualizer? = null
    private var sessionId = 0
    private var activeSession = -1
    private var playing = false
    private var style = 0
    private var phase = 0f
    private val levels = FloatArray(64)

    private val colors = intArrayOf(
        Color.rgb(0, 238, 255),
        Color.rgb(30, 105, 255),
        Color.rgb(165, 65, 255),
        Color.rgb(255, 45, 190),
        Color.WHITE
    )

    private fun color(i: Int) = colors[i.mod(colors.size)]

    fun setStyle(value: Int) {
        style = value.coerceIn(0, 15)
        invalidate()
    }

    fun setAudioSessionId(id: Int) {
        if (id <= 0 || sessionId == id) return
        sessionId = id
        if (playing) startCapture()
    }

    fun setPlaying(value: Boolean) {
        playing = value
        if (value) {
            if (sessionId > 0 && activeSession != sessionId) startCapture()
        } else {
            stopCapture()
            synchronized(lock) { levels.fill(0f) }
        }
        invalidate()
    }

    fun restartCapture() {
        if (playing && sessionId > 0) startCapture()
        else {
            stopCapture()
            invalidate()
        }
    }

    private fun startCapture() {
        if (!playing || sessionId <= 0) return
        stopCapture()

        try {
            val v = Visualizer(sessionId)
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int
                    ) {
                        if (waveform == null || waveform.isEmpty()) return
                        synchronized(lock) {
                            val step = maxOf(1, waveform.size / 64)
                            for (i in 0 until 64) {
                                val p = minOf(i * step, waveform.lastIndex)
                                val value = abs(
                                    (waveform[p].toInt() and 255) - 128
                                ) / 128f
                                levels[i] = maxOf(levels[i] * 0.35f, value)
                            }
                        }
                        postInvalidate()
                    }

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int
                    ) {
                        if (fft == null || fft.size < 8) return
                        synchronized(lock) {
                            for (i in 0 until 64) {
                                val index = 2 + i * 2
                                if (index + 1 >= fft.size) break
                                val real = fft[index].toInt()
                                val imag = fft[index + 1].toInt()
                                val magnitude = sqrt(
                                    (real * real + imag * imag).toFloat()
                                )
                                val value = (magnitude / 28f).coerceIn(0f, 1f)
                                levels[i] = (
                                    levels[i] * 0.2f + value * 0.8f
                                ).coerceIn(0f, 1f)
                            }
                        }
                        postInvalidate()
                    }
                },
                minOf(Visualizer.getMaxCaptureRate(), 20000),
                true,
                true
            )

            if (v.setEnabled(true) == Visualizer.SUCCESS) {
                visualizer = v
                activeSession = sessionId
            } else {
                v.release()
            }
        } catch (_: Exception) {
            visualizer = null
            activeSession = -1
        }
    }

    private fun stopCapture() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Exception) {
        }
        visualizer = null
        activeSession = -1
    }

    private fun audioAt(i: Int): Float =
        synchronized(lock) { levels[i.mod(64)] }

    private fun glow(
        c: Canvas, x: Float, y: Float, r: Float,
        col: Int, stroke: Float = 2.5f
    ) {
        paint.color = col
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.setShadowLayer(stroke * 3f, 0f, 0f, col)
        c.drawCircle(x, y, r, paint)
        paint.clearShadowLayer()
    }

    private fun drawLine(
        c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float,
        col: Int, stroke: Float = 2f
    ) {
        paint.color = col
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.setShadowLayer(stroke * 2f, 0f, 0f, col)
        c.drawLine(x1, y1, x2, y2, paint)
        paint.clearShadowLayer()
    }

    private fun polygon(
        c: Canvas, x: Float, y: Float, r: Float,
        sides: Int, rotation: Float, col: Int, stroke: Float = 2f
    ) {
        if (r <= 0f) return
        val path = Path()
        for (i in 0..sides) {
            val a = (i * 2f * PI / sides + rotation * PI / 180f).toFloat()
            val px = x + cos(a) * r
            val py = y + sin(a) * r
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        paint.color = col
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.setShadowLayer(stroke * 2f, 0f, 0f, col)
        c.drawPath(path, paint)
        paint.clearShadowLayer()
    }

    private fun dot(c: Canvas, x: Float, y: Float, r: Float, col: Int) {
        paint.color = col
        paint.style = Paint.Style.FILL
        paint.setShadowLayer(r * 2f, 0f, 0f, col)
        c.drawCircle(x, y, r, paint)
        paint.clearShadowLayer()
    }

    private fun wave(
        c: Canvas, cy: Float, amplitude: Float,
        col: Int, offset: Float
    ) {
        val path = Path()
        for (i in 0 until 160) {
            val x = width * i / 159f
            val level = audioAt(i / 2)
            val y = cy +
                sin(i * 0.15f + phase + offset) * amplitude * 0.25f -
                level * amplitude * 0.75f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        paint.color = col
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f
        paint.setShadowLayer(7f, 0f, 0f, col)
        c.drawPath(path, paint)
        paint.clearShadowLayer()
    }

    private fun spiral(
        c: Canvas, cx: Float, cy: Float, radius: Float,
        arms: Int, turns: Float, rotation: Float
    ) {
        for (arm in 0 until arms) {
            val path = Path()
            for (i in 0..90) {
                val t = i / 90f
                val a = t * turns * 2f * PI.toFloat() +
                    arm * 2f * PI.toFloat() / arms + rotation
                val r = t * radius * (0.45f + audioAt(i + arm * 7) * 0.55f)
                val x = cx + cos(a) * r
                val y = cy + sin(a) * r
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            paint.color = color(arm)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            paint.setShadowLayer(7f, 0f, 0f, paint.color)
            c.drawPath(path, paint)
            paint.clearShadowLayer()
        }
    }

    private fun radial(
        c: Canvas, cx: Float, cy: Float, radius: Float,
        rotation: Float, bars: Int = 64
    ) {
        for (i in 0 until bars) {
            val a = (i * 2f * PI / bars + rotation).toFloat()
            val level = audioAt(i)
            val inner = radius * 0.45f
            val outer = inner + 5f + level * radius * 0.65f
            drawLine(
                c,
                cx + cos(a) * inner, cy + sin(a) * inner,
                cx + cos(a) * outer, cy + sin(a) * outer,
                color(i), 1.5f + level * 2f
            )
        }
    }

    private fun tunnel(
        c: Canvas, cx: Float, cy: Float,
        radius: Float, sides: Int, speed: Float
    ) {
        for (i in 0 until 24) {
            val t = (i / 24f + phase * speed) % 1f
            val r = 5f + t * radius * 1.65f
            polygon(
                c, cx, cy, r + audioAt(i * 2) * 10f,
                sides, phase * 35f + i * 5f,
                color(i), 1.5f + (1f - t) * 1.5f
            )
        }
    }

    private fun cube(c: Canvas, cx: Float, cy: Float, size: Float, rotation: Float) {
        val points = ArrayList<Pair<Float, Float>>()
        val a = rotation * PI.toFloat() / 180f
        for (i in 0 until 8) {
            val x = if (i and 1 == 0) -1f else 1f
            val y = if (i and 2 == 0) -1f else 1f
            val z = if (i and 4 == 0) -1f else 1f
            val rx = x * cos(a) - z * sin(a)
            val rz = x * sin(a) + z * cos(a)
            val py = y * 0.82f - rz * 0.57f
            val depth = y * 0.57f + rz * 0.82f
            val scale = 2.5f / (2.5f + depth * 0.35f)
            points.add(Pair(cx + rx * size * scale, cy + py * size * scale))
        }
        val edges = arrayOf(
            intArrayOf(0,1), intArrayOf(0,2), intArrayOf(0,4),
            intArrayOf(1,3), intArrayOf(1,5), intArrayOf(2,3),
            intArrayOf(2,6), intArrayOf(3,7), intArrayOf(4,5),
            intArrayOf(4,6), intArrayOf(5,7), intArrayOf(6,7)
        )
        for (i in edges.indices) {
            val p = points[edges[i][0]]
            val q = points[edges[i][1]]
            drawLine(c, p.first, p.second, q.first, q.second, color(i), 2f)
        }
        points.forEach { dot(c, it.first, it.second, 2.5f, colors[0]) }
    }

    private fun background(c: Canvas) {
        c.drawColor(Color.rgb(2, 4, 16))
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = Color.argb(20, 20, 160, 255)
        for (x in 0..width step 32) {
            c.drawLine(x.toFloat(), 0f, x.toFloat(), height.toFloat(), paint)
        }
        for (y in 0..height step 32) {
            c.drawLine(0f, y.toFloat(), width.toFloat(), y.toFloat(), paint)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        background(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) * 0.43f
        val energy = synchronized(lock) { levels.average().toFloat() }

        if (playing) {
            phase += 0.12f + energy * 0.30f
            if (phase > 100000f) phase = 0f
        }

        when (style) {
            // 1 - Large Audio Bars
            0 -> {
                val gap = width / 64f
                for (i in 0 until 64) {
                    val level = audioAt(i)
                    val h = height * (0.08f + level * 0.40f)
                    val x = i * gap
                    paint.color = color(i)
                    paint.style = Paint.Style.FILL
                    paint.setShadowLayer(10f, 0f, 0f, paint.color)
                    canvas.drawRoundRect(
                        x, cy - h, x + gap * 0.82f, cy + h,
                        gap * 0.3f, gap * 0.3f, paint
                    )
                    paint.clearShadowLayer()
                }
                drawLine(canvas, 0f, cy, width.toFloat(), cy, Color.WHITE, 1f)
            }

            // 2 - Circular Bars
            1 -> {
                radial(canvas, cx, cy, radius, phase * 0.035f, 96)
                for (i in 0..4) {
                    glow(canvas, cx, cy, radius * (0.18f + i * 0.12f), color(i), 1.5f)
                }
            }

            // 3 - Waveform
            2 -> {
                wave(canvas, cy, radius, colors[0], 0f)
                wave(canvas, cy, radius * 0.85f, colors[3], PI.toFloat())
                wave(canvas, cy, radius * 0.60f, colors[2], 1.5f)
            }

            // 4 - Dot Matrix
            3 -> {
                for (row in 0 until 13) {
                    for (col in 0 until 23) {
                        val i = row * 5 + col
                        val x = (col + 1) * width / 24f
                        val y = (row + 1) * height / 14f
                        val level = audioAt(i)
                        val pulse = abs(sin(phase * 0.8f + i * 0.15f))
                        dot(canvas, x, y, 1.5f + level * 4f + pulse * 1.2f, color(i))
                    }
                }
            }

            // 5 - Light Trails
            4 -> {
                spiral(canvas, cx, cy, radius, 10, 4.5f, phase * 0.07f)
            }

            // 6 - Particles
            5 -> {
                for (i in 0 until 180) {
                    val a = i * 2.399f + phase * (if (i % 2 == 0) 1f else -1f)
                    val level = audioAt(i)
                    val r = radius * (0.10f + (i % 60) / 60f) + level * 24f
                    dot(
                        canvas, cx + cos(a) * r, cy + sin(a) * r,
                        1.2f + level * 3f, color(i)
                    )
                }
                glow(canvas, cx, cy, 10f + energy * 20f, Color.WHITE)
            }

            // 7 - Triangle Tunnel
            6 -> {
                tunnel(canvas, cx, cy, radius, 3, 0.018f)
                for (i in 0..4) {
                    polygon(
                        canvas, cx, cy, radius * (0.25f + i * 0.16f),
                        3, phase * 1.5f + i * 60f, color(i), 2f
                    )
                }
            }

            // 8 - 3D Cube
            7 -> {
                cube(canvas, cx, cy, radius * 0.75f, phase * 2f)
                cube(canvas, cx, cy, radius * 0.40f, -phase * 2.8f)
                glow(canvas, cx, cy, 9f + energy * 18f, Color.WHITE)
            }

            // 9 - Orbit Sphere
            8 -> {
                for (i in 0 until 18) {
                    val save = canvas.save()
                    canvas.rotate(i * 10f + phase * (if (i % 2 == 0) 1f else -1f), cx, cy)
                    paint.color = color(i)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2f
                    paint.setShadowLayer(7f, 0f, 0f, paint.color)
                    canvas.drawOval(
                        RectF(
                            cx - radius * 0.8f,
                            cy - radius * (0.12f + i * 0.018f),
                            cx + radius * 0.8f,
                            cy + radius * (0.12f + i * 0.018f)
                        ), paint
                    )
                    paint.clearShadowLayer()
                    canvas.restoreToCount(save)
                }
                glow(canvas, cx, cy, 10f + energy * 20f, Color.WHITE)
            }

            // 10 - Star Burst
            9 -> {
                for (i in 0 until 144) {
                    val a = i * 2f * PI.toFloat() / 144f
                    val level = audioAt(i)
                    val inner = radius * 0.12f
                    val outer = radius * (0.35f + level * 0.75f)
                    drawLine(
                        canvas,
                        cx + cos(a) * inner, cy + sin(a) * inner,
                        cx + cos(a + phase * 0.025f) * outer,
                        cy + sin(a + phase * 0.025f) * outer,
                        color(i), 1.5f + level * 2f
                    )
                }
                glow(canvas, cx, cy, 15f + energy * 20f, Color.WHITE)
            }

            // 11 - Retro Grid
            10 -> {
                val horizon = cy * 0.65f
                for (i in 0..18) {
                    val x = i * width / 18f
                    drawLine(canvas, cx, horizon, x, height.toFloat(), color(i), 1.5f)
                }
                for (i in 0..20) {
                    val p = (i / 20f + phase * 0.012f) % 1f
                    val y = horizon + p * p * (height - horizon)
                    drawLine(canvas, 0f, y, width.toFloat(), y, color(i + 2), 1.5f)
                }
                wave(canvas, horizon, radius * 0.7f, colors[0], 0f)
            }

            // 12 - Geometric Mandala
            11 -> {
                for (layer in 0 until 10) {
                    val r = radius * (0.12f + layer * 0.085f)
                    for (i in 0 until 24) {
                        val a = i * 2f * PI.toFloat() / 24f +
                            phase * 0.035f * (if (layer % 2 == 0) 1f else -1f)
                        val level = audioAt(i + layer)
                        val x = cx + cos(a) * (r + level * 15f)
                        val y = cy + sin(a) * (r + level * 15f)
                        drawLine(canvas, cx, cy, x, y, color(i + layer), 0.8f)
                        dot(canvas, x, y, 2f + level * 2f, color(i))
                    }
                    glow(canvas, cx, cy, r, color(layer), 1.2f)
                }
            }

            // 13 - 3D Wormhole
            12 -> {
                for (sector in 0 until 10) {
                    val save = canvas.save()
                    canvas.rotate(sector * 36f + phase * 0.8f, cx, cy)
                    spiral(canvas, cx, cy, radius * 0.95f, 2, 3.5f, phase * 0.08f)
                    polygon(
                        canvas, cx, cy, radius * 0.7f, 4,
                        phase * 0.8f, color(sector), 1.5f
                    )
                    canvas.restoreToCount(save)
                }
                glow(canvas, cx, cy, 10f + energy * 20f, Color.WHITE)
            }

            // 14 - Quantum Kaleidoscope
            13 -> {
                for (sector in 0 until 12) {
                    val save = canvas.save()
                    canvas.rotate(sector * 30f + phase * 0.7f, cx, cy)
                    polygon(canvas, cx, cy, radius * 0.9f, 6, phase * 1.2f, color(sector), 2f)
                    polygon(canvas, cx, cy, radius * 0.55f, 4, -phase * 1.5f, color(sector + 2), 1.5f)
                    canvas.restoreToCount(save)
                }
                spiral(canvas, cx, cy, radius, 8, 5f, phase * 0.1f)
                glow(canvas, cx, cy, 12f + energy * 20f, Color.WHITE)
            }

            // 15 - Plasma Vortex
            14 -> {
                for (layer in 0 until 12) {
                    val r = radius * (0.1f + layer * 0.075f)
                    polygon(
                        canvas, cx, cy, r, 8,
                        phase * (if (layer % 2 == 0) 1.2f else -1f),
                        color(layer), 1.8f
                    )
                    for (i in 0 until 24) {
                        val a = i * 2f * PI.toFloat() / 24f + phase * 0.08f
                        val level = audioAt(i + layer * 3)
                        val x = cx + cos(a) * (r + level * 20f)
                        val y = cy + sin(a) * (r + level * 20f)
                        drawLine(
                            canvas, x, y,
                            cx + cos(a + 0.25f) * r * 0.6f,
                            cy + sin(a + 0.25f) * r * 0.6f,
                            color(i + layer), 1.2f
                        )
                    }
                }
                glow(canvas, cx, cy, 10f + energy * 25f, Color.WHITE)
            }

            // 16 - Infinite Fractal
            15 -> {
                for (layer in 0 until 7) {
                    val save = canvas.save()
                    val rotation = phase * (if (layer % 2 == 0) 1.1f else -1.1f)
                    canvas.rotate(rotation + layer * 12f, cx, cy)
                    val r = radius * (1f - layer * 0.105f)
                    polygon(canvas, cx, cy, r, 6, phase * 1.4f, color(layer), 2f)
                    polygon(canvas, cx, cy, r * 0.72f, 6, -phase * 1.8f, color(layer + 1), 1.5f)
                    polygon(canvas, cx, cy, r * 0.46f, 6, phase * 2.2f, color(layer + 2), 1.3f)
                    canvas.restoreToCount(save)
                }
                spiral(canvas, cx, cy, radius * 0.95f, 6, 6f, phase * 0.12f)
                glow(canvas, cx, cy, 8f + energy * 25f, Color.WHITE)
            }
        }

        if (playing && isAttachedToWindow) {
            postInvalidateDelayed(16)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (playing && sessionId > 0 && activeSession != sessionId) startCapture()
    }

    override fun onDetachedFromWindow() {
        stopCapture()
        super.onDetachedFromWindow()
    }
}
