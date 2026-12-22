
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
    private var lastCaptureError: String? = null
    private var phase = 0f

    private var restartRunnable: Runnable? = null

    private val levels = FloatArray(64)

    private val cyan = Color.rgb(25, 225, 255)
    private val blue = Color.rgb(30, 105, 255)
    private val purple = Color.rgb(165, 65, 255)
    private val pink = Color.rgb(255, 45, 190)
    private val white = Color.WHITE
    private val dark = Color.rgb(3, 5, 18)

    private fun cancelRestart() {
        restartRunnable?.let { removeCallbacks(it) }
        restartRunnable = null
    }

    private fun showCaptureError(message: String) {
        if (lastCaptureError == message) return
        lastCaptureError = message

        android.widget.Toast.makeText(
            context,
            message,
            android.widget.Toast.LENGTH_LONG
        ).show()
    }

    fun setStyle(value: Int) {
        style = value.coerceIn(0, 15)
        invalidate()
    }

    fun setAudioSessionId(id: Int) {
        if (id <= 0) return

        if (sessionId != id) {
            sessionId = id
            cancelRestart()

            if (playing) {
                startCapture(id)
            }
        }
    }

    fun setPlaying(value: Boolean) {
        playing = value

        if (value) {
            if (sessionId > 0 && activeSession != sessionId) {
                startCapture(sessionId)
            }
            invalidate()
        } else {
            cancelRestart()
            stopCapture()

            synchronized(lock) {
                levels.fill(0f)
            }

            invalidate()
        }
    }

    fun restartCapture(attempt: Int = 0) {
        if (!playing || sessionId <= 0) return

        cancelRestart()
        stopCapture()

        val task = Runnable {
            restartRunnable = null

            if (
                isAttachedToWindow &&
                playing &&
                sessionId > 0
            ) {
                startCapture(sessionId)
            }
        }

        restartRunnable = task
        postDelayed(task, 500)
    }

    private fun startCapture(id: Int) {
        if (!playing || id <= 0) return

        cancelRestart()
        stopCapture()

        try {
            val capture = Visualizer(id)

            capture.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {

                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int
                    ) {
                        if (waveform == null || waveform.isEmpty()) return

                        synchronized(lock) {
                            val step = maxOf(
                                1,
                                waveform.size / levels.size
                            )

                            for (i in levels.indices) {
                                val start = i * step
                                val end = minOf(
                                    waveform.size,
                                    start + step
                                )

                                var peak = 0f

                                for (j in start until end) {
                                    val sample = abs(
                                        (waveform[j].toInt() and 0xFF) - 128
                                    ) / 128f

                                    if (sample > peak) {
                                        peak = sample
                                    }
                                }

                                val value = (peak * 2.5f)
                                    .coerceIn(0f, 1f)

                                levels[i] = maxOf(
                                    levels[i] * 0.35f,
                                    value
                                )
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
                            val totalBins = (fft.size - 2) / 2

                            val binsPerLevel = maxOf(
                                1,
                                totalBins / levels.size
                            )

                            for (i in levels.indices) {
                                val firstBin = 1 + i * binsPerLevel

                                val lastBin = minOf(
                                    totalBins,
                                    firstBin + binsPerLevel
                                )

                                var peak = 0f

                                for (bin in firstBin until lastBin) {
                                    val index = 2 + bin * 2

                                    if (index + 1 >= fft.size) break

                                    val real = fft[index].toInt()
                                    val imaginary = fft[index + 1].toInt()

                                    val magnitude = sqrt(
                                        (
                                            real * real +
                                            imaginary * imaginary
                                        ).toFloat()
                                    )

                                    val value = (magnitude / 24f)
                                        .coerceIn(0f, 1f)

                                    if (value > peak) {
                                        peak = value
                                    }
                                }

                                levels[i] = (
                                    levels[i] * 0.25f +
                                    peak * 0.75f
                                ).coerceIn(0f, 1f)
                            }
                        }

                        postInvalidate()
                    }
                },
                Visualizer.getMaxCaptureRate(),
                true,
                true
            )

            val status = capture.setEnabled(true)

            if (
                status != Visualizer.SUCCESS ||
                !capture.enabled
            ) {
                showCaptureError(
                    "Visualizer চালু হয়নি। Status: $status"
                )

                capture.release()
                activeSession = -1
                visualizer = null
                return
            }

            visualizer = capture
            activeSession = id
            lastCaptureError = null

        } catch (e: Exception) {
            showCaptureError(
                "Visualizer Error: ${e.javaClass.simpleName}: ${e.message}"
            )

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

    private fun color(index: Int): Int {
        return when (index % 4) {
            0 -> cyan
            1 -> blue
            2 -> purple
            else -> pink
        }
    }

    private fun glow(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float,
        color: Int,
        stroke: Float = 3f
    ) {
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.setShadowLayer(stroke * 3f, 0f, 0f, color)

        canvas.drawCircle(x, y, radius, paint)

        paint.clearShadowLayer()
    }

    private fun line(
        canvas: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        color: Int,
        stroke: Float = 2.5f
    ) {
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.setShadowLayer(stroke * 2.5f, 0f, 0f, color)

        canvas.drawLine(x1, y1, x2, y2, paint)

        paint.clearShadowLayer()
    }

    private fun dot(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float,
        color: Int
    ) {
        paint.color = color
        paint.style = Paint.Style.FILL
        paint.setShadowLayer(radius * 3f, 0f, 0f, color)

        canvas.drawCircle(x, y, radius, paint)

        paint.clearShadowLayer()
    }

    private fun background(canvas: Canvas) {
        canvas.drawColor(dark)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = Color.argb(22, 30, 180, 255)
        paint.clearShadowLayer()

        var x = 0f

        while (x < width) {
            canvas.drawLine(
                x, 0f, x, height.toFloat(), paint
            )
            x += 36f
        }

        var y = 0f

        while (y < height) {
            canvas.drawLine(
                0f, y, width.toFloat(), y, paint
            )
            y += 36f
        }

        paint.color = Color.argb(25, 160, 60, 255)

        canvas.drawCircle(
            width / 2f,
            height / 2f,
            minOf(width, height) * 0.43f,
            paint
        )
    }

    private fun polygon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        sides: Int,
        rotation: Float,
        color: Int,
        stroke: Float = 2f
    ) {
        val path = Path()

        for (i in 0..sides) {
            val a = (
                i * 360f / sides + rotation
            ) * PI.toFloat() / 180f

            val x = cx + cos(a) * radius
            val y = cy + sin(a) * radius

            if (i == 0) {
                path.moveTo(x, y)
            } else {
                path.lineTo(x, y)
            }
        }

        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.setShadowLayer(stroke * 3f, 0f, 0f, color)

        canvas.drawPath(path, paint)

        paint.clearShadowLayer()
    }

    private fun drawBars(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        values: FloatArray,
        mirror: Boolean
    ) {
        val gap = width.toFloat() / values.size

        for (i in values.indices) {
            val h = 5f + values[i] * height * 0.68f
            val x = i * gap + gap * 0.18f
            val w = gap * 0.64f

            paint.color = color(i)
            paint.style = Paint.Style.FILL
            paint.setShadowLayer(12f, 0f, 0f, paint.color)

            if (mirror) {
                canvas.drawRoundRect(
                    x,
                    cy - h,
                    x + w,
                    cy + h,
                    w / 2f,
                    w / 2f,
                    paint
                )
            } else {
                canvas.drawRoundRect(
                    x,
                    height - h,
                    x + w,
                    height.toFloat(),
                    w / 2f,
                    w / 2f,
                    paint
                )
            }

            paint.clearShadowLayer()
        }
    }

    private fun drawRadialBars(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        values: FloatArray,
        rotation: Float
    ) {
        for (i in values.indices) {
            val a = (
                i * 360f / values.size + rotation - 90f
            ) * PI.toFloat() / 180f

            val inner = radius * 0.62f
            val outer = inner + 8f + values[i] * radius * 0.65f

            line(
                canvas,
                cx + cos(a) * inner,
                cy + sin(a) * inner,
                cx + cos(a) * outer,
                cy + sin(a) * outer,
                color(i),
                2f + values[i] * 3f
            )
        }
    }

    private fun drawWave(
        canvas: Canvas,
        values: FloatArray,
        cy: Float,
        amplitude: Float,
        color: Int,
        offset: Float
    ) {
        val path = Path()

        for (i in values.indices) {
            val x = i * width.toFloat() / (values.size - 1)

            val y = cy +
                sin(i * 0.22f + phase * 2f + offset) *
                amplitude * 0.12f -
                values[i] * amplitude

            if (i == 0) {
                path.moveTo(x, y)
            } else {
                path.lineTo(x, y)
            }
        }

        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3.5f
        paint.strokeCap = Paint.Cap.ROUND
        paint.setShadowLayer(12f, 0f, 0f, color)

        canvas.drawPath(path, paint)

        paint.clearShadowLayer()
    }

    private fun drawTunnel(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        values: FloatArray,
        sides: Int,
        speed: Float
    ) {
        for (layer in 0 until 24) {
            val progress = (
                layer / 24f + phase * speed
            ) % 1f

            val r = 8f + progress * radius * 1.7f
            val audio = values[(layer * 3) % values.size]

            polygon(
                canvas,
                cx,
                cy,
                r + audio * 12f,
                sides,
                phase * 12f + layer * 4f,
                color(layer),
                1.5f + (1f - progress) * 2f
            )
        }

        for (i in 0 until sides) {
            val a = (
                i * 360f / sides
            ) * PI.toFloat() / 180f

            line(
                canvas,
                cx + cos(a) * 8f,
                cy + sin(a) * 8f,
                cx + cos(a) * radius * 1.45f,
                cy + sin(a) * radius * 1.45f,
                color(i + 1),
                1.2f
            )
        }
    }

    private fun drawCube(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        rotation: Float,
        colorIndex: Int
    ) {
        val points = ArrayList<Pair<Float, Float>>()

        val angle = rotation * PI.toFloat() / 180f
        val tilt = 0.55f

        for (i in 0 until 8) {
            val x = if (i and 1 == 0) -1f else 1f
            val y = if (i and 2 == 0) -1f else 1f
            val z = if (i and 4 == 0) -1f else 1f

            val rx = x * cos(angle) - z * sin(angle)
            val rz = x * sin(angle) + z * cos(angle)

            val py = y * cos(tilt) - rz * sin(tilt)
            val depth = y * sin(tilt) + rz * cos(tilt)

            val perspective = 2.6f / (
                2.6f + depth * 0.45f
            )

            points.add(
                Pair(
                    cx + rx * size * perspective,
                    cy + py * size * perspective
                )
            )
        }

        val edges = arrayOf(
            intArrayOf(0, 1),
            intArrayOf(0, 2),
            intArrayOf(0, 4),
            intArrayOf(1, 3),
            intArrayOf(1, 5),
            intArrayOf(2, 3),
            intArrayOf(2, 6),
            intArrayOf(3, 7),
            intArrayOf(4, 5),
            intArrayOf(4, 6),
            intArrayOf(5, 7),
            intArrayOf(6, 7)
        )

        for (i in edges.indices) {
            val a = points[edges[i][0]]
            val b = points[edges[i][1]]

            line(
                canvas,
                a.first,
                a.second,
                b.first,
                b.second,
                color(colorIndex + i),
                2.8f
            )
        }

        for (p in points) {
            dot(
                canvas,
                p.first,
                p.second,
                4f,
                cyan
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (width <= 0 || height <= 0) return

        background(canvas)

        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) * 0.43f

        val values = synchronized(lock) {
            levels.copyOf()
        }

        val count = values.size
        val energy = values.average().toFloat()

        if (playing) {
            phase += 0.025f + energy * 0.12f

            if (phase > 10000f) {
                phase = 0f
            }
        }

        when (style) {

            // 1. Neon Spectrum
            0 -> {
                drawRadialBars(
                    canvas, cx, cy, radius,
                    values, phase * 8f
                )

                for (i in 0 until 5) {
                    glow(
                        canvas,
                        cx,
                        cy,
                        radius * (0.2f + i * 0.13f) +
                            energy * 15f,
                        color(i),
                        1.5f
                    )
                }

                glow(
                    canvas,
                    cx,
                    cy,
                    10f + energy * 25f,
                    white,
                    3f
                )
            }

            // 2. Circular Illusion
            1 -> {
                for (ring in 0 until 9) {
                    val r = radius * (
                        0.22f + ring * 0.085f
                    )

                    val rotation = phase * (
                        if (ring % 2 == 0) 9f else -7f
                    )

                    polygon(
                        canvas,
                        cx,
                        cy,
                        r,
                        6 + ring % 3,
                        rotation,
                        color(ring),
                        2.2f
                    )
                }

                drawRadialBars(
                    canvas,
                    cx,
                    cy,
                    radius * 0.45f,
                    values,
                    phase * 12f
                )

                glow(
                    canvas,
                    cx,
                    cy,
                    18f + energy * 20f,
                    white,
                    3f
                )
            }

            // 3. Mirror Equalizer
            2 -> {
                drawBars(canvas, cx, cy, values, true)

                line(
                    canvas,
                    0f,
                    cy,
                    width.toFloat(),
                    cy,
                    white,
                    1.5f
                )

                for (i in 0 until 8) {
                    glow(
                        canvas,
                        cx,
                        cy,
                        radius * (0.15f + i * 0.09f),
                        color(i),
                        1.2f
                    )
                }
            }

            // 4. Dual Waveform
            3 -> {
                drawWave(
                    canvas,
                    values,
                    cy,
                    height * 0.72f,
                    cyan,
                    0f
                )

                val reversed = values.reversedArray()

                drawWave(
                    canvas,
                    reversed,
                    cy,
                    height * 0.65f,
                    pink,
                    PI.toFloat()
                )

                polygon(
                    canvas,
                    cx,
                    cy,
                    radius * 0.35f,
                    4,
                    phase * 8f,
                    purple,
                    2f
                )
            }

            // 5. Light Trails
            4 -> {
                for (arm in 0 until 12) {
                    val path = Path()

                    for (i in 0..100) {
                        val t = i / 100f

                        val a = t * PI.toFloat() * 5f +
                            arm * PI.toFloat() / 6f +
                            phase

                        val audio = values[
                            (i * count / 100) % count
                        ]

                        val r = t * radius * (
                            0.25f + audio * 0.85f
                        )

                        val x = cx + cos(a) * r
                        val y = cy + sin(a) * r

                        if (i == 0) {
                            path.moveTo(x, y)
                        } else {
                            path.lineTo(x, y)
                        }
                    }

                    paint.color = color(arm)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2.6f
                    paint.setShadowLayer(
                        12f, 0f, 0f, paint.color
                    )

                    canvas.drawPath(path, paint)

                    paint.clearShadowLayer()
                }
            }

            // 6. Particle Galaxy
            5 -> {
                for (i in 0 until 180) {
                    val a = i * 2.399f +
                        phase * (
                            if (i % 2 == 0) 1f else -1f
                        )

                    val audio = values[(i * 7) % count]

                    val r = radius * (
                        0.12f + (i % 60) / 60f * 0.9f
                    ) + audio * 24f

                    val x = cx + cos(a) * r
                    val y = cy + sin(a) * r

                    dot(
                        canvas,
                        x,
                        y,
                        1.2f + audio * 4f,
                        color(i)
                    )
                }

                glow(
                    canvas,
                    cx,
                    cy,
                    18f + energy * 30f,
                    white,
                    3f
                )
            }

            // 7. 3D Triangle Tunnel
            6 -> {
                drawTunnel(
                    canvas,
                    cx,
                    cy,
                    radius,
                    values,
                    3,
                    0.045f
                )

                for (i in 0 until 3) {
                    polygon(
                        canvas,
                        cx,
                        cy,
                        radius * (0.35f + i * 0.18f),
                        3,
                        phase * 20f + i * 60f,
                        color(i),
                        3f
                    )
                }
            }

            // 8. 3D Cube
            7 -> {
                drawCube(
                    canvas,
                    cx,
                    cy,
                    radius * 0.65f,
                    phase * 30f,
                    0
                )

                drawCube(
                    canvas,
                    cx,
                    cy,
                    radius * 0.38f,
                    -phase * 45f,
                    2
                )

                glow(
                    canvas,
                    cx,
                    cy,
                    radius * 0.12f + energy * 12f,
                    white,
                    2f
                )
            }

            // 9. Orbit Sphere
            8 -> {
                for (ring in 0 until 14) {
                    val save = canvas.save()

                    canvas.rotate(
                        ring * 13f +
                            phase * (
                                if (ring % 2 == 0) 12f else -10f
                            ),
                        cx,
                        cy
                    )

                    paint.color = color(ring)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2f
                    paint.setShadowLayer(
                        9f, 0f, 0f, paint.color
                    )

                    val rect = RectF(
                        cx - radius * 0.75f,
                        cy - radius * (
                            0.16f + ring * 0.025f
                        ),
                        cx + radius * 0.75f,
                        cy + radius * (
                            0.16f + ring * 0.025f
                        )
                    )

                    canvas.drawOval(rect, paint)
                    paint.clearShadowLayer()
                    canvas.restoreToCount(save)
                }

                for (i in 0 until 64) {
                    val a = (
                        i * 360f / 64f
                    ) * PI.toFloat() / 180f

                    val r = radius * (
                        0.65f + values[i] * 0.25f
                    )

                    dot(
                        canvas,
                        cx + cos(a) * r,
                        cy + sin(a) * r,
                        2.5f,
                        color(i)
                    )
                }

                glow(
                    canvas,
                    cx,
                    cy,
                    radius * 0.18f,
                    cyan,
                    3f
                )
            }

            // 10. Star Burst
            9 -> {
                for (i in 0 until 120) {
                    val a = (
                        i * 3f
                    ) * PI.toFloat() / 180f

                    val audio = values[i % count]
                    val inner = radius * 0.12f

                    val outer = radius * (
                        0.35f + (i % 7) * 0.1f +
                            audio * 0.55f
                    )

                    line(
                        canvas,
                        cx + cos(a) * inner,
                        cy + sin(a) * inner,
                        cx + cos(a + phase * 0.02f) * outer,
                        cy + sin(a + phase * 0.02f) * outer,
                        color(i),
                        1.5f + audio * 2f
                    )
                }

                glow(
                    canvas,
                    cx,
                    cy,
                    15f + energy * 35f,
                    white,
                    4f
                )
            }

            // 11. Retro Neon Grid
            10 -> {
                val horizon = cy * 0.8f

                for (i in 0 until 16) {
                    val x = i * width.toFloat() / 15f

                    line(
                        canvas,
                        cx,
                        horizon,
                        x,
                        height.toFloat(),
                        if (i % 2 == 0) cyan else purple,
                        1.5f
                    )
                }

                for (i in 0 until 18) {
                    val p = (
                        i / 18f + phase * 0.09f
                    ) % 1f

                    val y = horizon +
                        p * p * (height - horizon)

                    line(
                        canvas,
                        0f,
                        y,
                        width.toFloat(),
                        y,
                        if (i % 2 == 0) pink else blue,
                        1.6f
                    )
                }

                drawWave(
                    canvas,
                    values,
                    horizon,
                    height * 0.45f,
                    cyan,
                    0f
                )
            }

            // 12. Geometric Mandala
            11 -> {
                for (layer in 0 until 10) {
                    val r = radius * (
                        0.16f + layer * 0.085f
                    )

                    for (i in 0 until 16) {
                        val a = (
                            i * 22.5f +
                                phase * (
                                    if (layer % 2 == 0) 8f else -8f
                                )
                        ) * PI.toFloat() / 180f

                        val audio = values[
                            (i * 4 + layer) % count
                        ]

                        val x = cx + cos(a) * (
                            r + audio * 15f
                        )

                        val y = cy + sin(a) * (
                            r + audio * 15f
                        )

                        dot(
                            canvas,
                            x,
                            y,
                            2f + audio * 3f,
                            color(layer + i)
                        )

                        line(
                            canvas,
                            cx,
                            cy,
                            x,
                            y,
                            color(layer + i),
                            0.9f
                        )
                    }

                    glow(
                        canvas,
                        cx,
                        cy,
                        r,
                        color(layer),
                        1.3f
                    )
                }
            }

            // 13. 3D Wormhole
            12 -> {
                val maxR = minOf(width, height) * 0.72f

                for (layer in 0 until 42) {
                    val progress = (
                        layer / 42f + phase * 0.07f
                    ) % 1f

                    val r = 5f + progress * maxR
                    val rotation = phase * 20f +
                        progress * 55f

                    polygon(
                        canvas,
                        cx,
                        cy,
                        r + values[(layer * 3) % count] * 20f,
                        8,
                        rotation,
                        color(layer),
                        1.2f + (1f - progress) * 3f
                    )
                }

                for (i in 0 until 32) {
                    val a = (
                        i * 11.25f + phase * 24f
                    ) * PI.toFloat() / 180f

                    val audio = values[(i * 2) % count]
                    val r = maxR * (0.2f + audio * 0.8f)

                    line(
                        canvas,
                        cx + cos(a) * 5f,
                        cy + sin(a) * 5f,
                        cx + cos(a + phase * 0.02f) * r,
                        cy + sin(a + phase * 0.02f) * r,
                        color(i),
                        1.5f + audio * 2f
                    )
                }

                glow(
                    canvas,
                    cx,
                    cy,
                    8f + energy * 25f,
                    white,
                    3f
                )
            }

            // 14. Quantum Kaleidoscope
            13 -> {
                for (sector in 0 until 12) {
                    val save = canvas.save()

                    canvas.rotate(
                        sector * 30f + phase * 7f,
                        cx,
                        cy
                    )

                    val path = Path()

                    for (i in 0..160) {
                        val t = i / 160f
                        val a = t * PI.toFloat() * 5f + phase

                        val audio = values[
                            (i * count / 160) % count
                        ]

                        val r = t * radius * (
                            0.15f + audio * 0.85f
                        )

                        val x = cx + cos(a) * r
                        val y = cy + sin(a) * r

                        if (i == 0) {
                            path.moveTo(x, y)
                        } else {
                            path.lineTo(x, y)
                        }
                    }

                    paint.color = color(sector)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2.5f
                    paint.setShadowLayer(
                        12f, 0f, 0f, paint.color
                    )

                    canvas.drawPath(path, paint)
                    paint.clearShadowLayer()

                    polygon(
                        canvas,
                        cx,
                        cy,
                        radius * 0.72f,
                        4,
                        phase * 10f,
                        pink,
                        1.8f
                    )

                    canvas.restoreToCount(save)
                }

                glow(
                    canvas,
                    cx,
                    cy,
                    12f + energy * 22f,
                    white,
                    3f
                )
            }

            // 15. Plasma Vortex
            14 -> {
                for (arm in 0 until 12) {
                    val path = Path()

                    for (i in 0..220) {
                        val t = i / 220f

                        val a = t * PI.toFloat() * 9f +
                            arm * PI.toFloat() / 6f +
                            phase

                        val audio = values[
                            (i * count / 220) % count
                        ]

                        val r = t * radius * (
                            0.12f + audio * 0.88f
                        )

                        val x = cx + cos(a) * r
                        val y = cy + sin(a) * r

                        if (i == 0) {
                            path.moveTo(x, y)
                        } else {
                            path.lineTo(x, y)
                        }
                    }

                    paint.color = color(arm)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2.7f
                    paint.setShadowLayer(
                        14f, 0f, 0f, paint.color
                    )

                    canvas.drawPath(path, paint)
                    paint.clearShadowLayer()
                }

                for (i in 0 until 20) {
                    val p = (
                        i / 20f + phase * 0.05f
                    ) % 1f

                    val r = p * radius * 1.7f

                    polygon(
                        canvas,
                        cx,
                        cy,
                        r,
                        4,
                        phase * 20f + i * 9f,
                        color(i),
                        1.6f
                    )
                }

                glow(
                    canvas,
                    cx,
                    cy,
                    10f + energy * 30f,
                    white,
                    3f
                )
            }

            // 16. Infinite Fractal
            15 -> {
                for (layer in 0 until 9) {
                    val r = radius * (
                        0.12f + layer * 0.095f
                    )

                    val rotation = phase * (
                        if (layer % 2 == 0) 8f else -7f
                    )

                    polygon(
                        canvas,
                        cx,
                        cy,
                        r,
                        8,
                        rotation,
                        color(layer),
                        1.8f
                    )

                    for (i in 0 until 32) {
                        val a = (
                            i * 11.25f + rotation
                        ) * PI.toFloat() / 180f

                        val audio = values[
                            (i * 2 + layer * 5) % count
                        ]

                        val outer = r + audio * 25f

                        val x = cx + cos(a) * outer
                        val y = cy + sin(a) * outer

                        val innerA = a + PI.toFloat() / 16f
                        val innerR = r * 0.65f

                        line(
                            canvas,
                            x,
                            y,
                            cx + cos(innerA) * innerR,
                            cy + sin(innerA) * innerR,
                            color(i + layer),
                            1.4f
                        )

                        dot(
                            canvas,
                            x,
                            y,
                            1.8f + audio * 3f,
                            color(i)
                        )
                    }
                }

                for (i in 0 until 24) {
                    val a = (
                        i * 15f - phase * 12f
                    ) * PI.toFloat() / 180f

                    line(
                        canvas,
                        cx + cos(a) * radius * 0.1f,
                        cy + sin(a) * radius * 0.1f,
                        cx + cos(a) * radius * (
                            0.8f + values[(i * 2) % count] * 0.2f
                        ),
                        cy + sin(a) * radius * (
                            0.8f + values[(i * 2) % count] * 0.2f
                        ),
                        color(i),
                        1.5f
                    )
                }

                glow(
                    canvas,
                    cx,
                    cy,
                    12f + energy * 25f,
                    white,
                    3f
                )
            }
        }

        if (playing && isAttachedToWindow) {
            postInvalidateDelayed(16)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()

        if (
            playing &&
            sessionId > 0 &&
            activeSession != sessionId
        ) {
            startCapture(sessionId)
        }
    }

    override fun onDetachedFromWindow() {
        cancelRestart()
        stopCapture()
        super.onDetachedFromWindow()
    }
}
