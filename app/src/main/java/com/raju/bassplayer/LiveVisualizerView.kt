
package com.raju.bassplayer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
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

    private val levels = FloatArray(64)

    private val cyan = Color.rgb(30, 220, 255)
    private val purple = Color.rgb(170, 65, 255)
    private val pink = Color.rgb(255, 45, 190)
    private val white = Color.WHITE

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
            if (playing) startCapture(id)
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
            stopCapture()
            synchronized(lock) {
                levels.fill(0f)
            }
            invalidate()
        }
    }

    fun restartCapture(attempt: Int = 0) {
        if (!playing || sessionId <= 0) return

        stopCapture()

        postDelayed({
            if (!isAttachedToWindow || !playing || sessionId <= 0) {
                return@postDelayed
            }

            startCapture(sessionId)

            if (attempt < 5) {
                postDelayed({
                    if (playing && isAttachedToWindow) {
                        restartCapture(attempt + 1)
                    }
                }, 1000)
            }
        }, 1000)
    }

    private fun startCapture(id: Int) {
        if (!playing || id <= 0) return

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
                            val step = maxOf(1, waveform.size / levels.size)

                            for (i in levels.indices) {
                                val start = i * step
                                val end = minOf(waveform.size, start + step)
                                var peak = 0f

                                for (j in start until end) {
                                    val sample = abs(
                                        (waveform[j].toInt() and 0xFF) - 128
                                    ) / 128f

                                    if (sample > peak) peak = sample
                                }

                                val value = (peak * 2.5f).coerceIn(0f, 1f)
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
                            val totalBins = (fft.size - 2) / 2
                            val binsPerLevel = maxOf(1, totalBins / levels.size)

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
                                        (real * real + imaginary * imaginary).toFloat()
                                    )

                                    val value = (magnitude / 24f).coerceIn(0f, 1f)
                                    if (value > peak) peak = value
                                }

                                levels[i] = (
                                    levels[i] * 0.25f + peak * 0.75f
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

            if (status != Visualizer.SUCCESS || !capture.enabled) {
                showCaptureError("Visualizer চালু হয়নি। Status: $status")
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

    private fun drawLine(
        canvas: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        color: Int,
        thickness: Float = 3f
    ) {
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = thickness
        paint.strokeCap = Paint.Cap.ROUND
        paint.clearShadowLayer()
        canvas.drawLine(x1, y1, x2, y2, paint)
    }

    private fun drawCircle(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float,
        color: Int,
        thickness: Float = 3f
    ) {
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = thickness
        paint.clearShadowLayer()
        canvas.drawCircle(x, y, radius, paint)
    }

    private fun drawGlowCircle(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float,
        color: Int,
        thickness: Float
    ) {
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = thickness
        paint.setShadowLayer(thickness * 2f, 0f, 0f, color)
        canvas.drawCircle(x, y, radius, paint)
        paint.clearShadowLayer()
    }

    private fun drawCyberBackground(canvas: Canvas) {
        canvas.drawColor(Color.rgb(3, 5, 18))

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = Color.argb(24, 30, 220, 255)
        paint.clearShadowLayer()

        var gx = 0f
        while (gx < width) {
            canvas.drawLine(gx, 0f, gx, height.toFloat(), paint)
            gx += 32f
        }

        var gy = 0f
        while (gy < height) {
            canvas.drawLine(0f, gy, width.toFloat(), gy, paint)
            gy += 32f
        }

        paint.color = Color.argb(35, 170, 65, 255)
        paint.strokeWidth = 1.5f
        canvas.drawCircle(
            width / 2f,
            height / 2f,
            minOf(width, height) * 0.43f,
            paint
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (width <= 0 || height <= 0) return

        drawCyberBackground(canvas)

        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(cx, cy) * 0.48f

        val values = synchronized(lock) {
            levels.copyOf()
        }

        val count = values.size
        val energy = values.average().toFloat()

        if (playing) {
            phase += 0.025f + energy * 0.12f
            if (phase > 10000f) phase = 0f
        }

        when (style) {

            // 1. Circular Spectrum
            0 -> {
                for (i in 0 until count) {
                    val a = (
                        i * 360f / count - 90f
                    ) * PI.toFloat() / 180f

                    val len = 5f + values[i] * radius * 0.75f

                    drawLine(
                        canvas,
                        cx + cos(a) * radius,
                        cy + sin(a) * radius,
                        cx + cos(a) * (radius + len),
                        cy + sin(a) * (radius + len),
                        if (i % 2 == 0) cyan else purple
                    )
                }
            }

            // 2. Equalizer Bars
            1 -> {
                val gap = width.toFloat() / count

                for (i in 0 until count) {
                    val h = 5f + values[i] * height * 0.75f
                    val x = i * gap + gap * 0.2f
                    val barW = gap * 0.6f

                    paint.color = if (i % 2 == 0) cyan else purple
                    paint.style = Paint.Style.FILL
                    paint.setShadowLayer(8f, 0f, 0f, paint.color)

                    canvas.drawRoundRect(
                        x, height - h, x + barW, height.toFloat(),
                        barW / 2f, barW / 2f, paint
                    )

                    paint.clearShadowLayer()
                }
            }

            // 3. Mirror Spectrum
            2 -> {
                val gap = width.toFloat() / count

                for (i in 0 until count) {
                    val h = 4f + values[i] * height * 0.38f
                    val x = i * gap + gap * 0.2f
                    val barW = gap * 0.6f

                    paint.color = if (i % 2 == 0) cyan else purple
                    paint.style = Paint.Style.FILL
                    paint.setShadowLayer(7f, 0f, 0f, paint.color)

                    canvas.drawRoundRect(
                        x, cy - h, x + barW, cy + h,
                        barW / 2f, barW / 2f, paint
                    )

                    paint.clearShadowLayer()
                }
            }

            // 4. Waveform
            3 -> {
                val path = Path()

                for (i in 0 until count) {
                    val x = i * width.toFloat() / (count - 1)
                    val y = cy - (values[i] - 0.25f) * height * 0.9f

                    if (i == 0) path.moveTo(x, y)
                    else path.lineTo(x, y)
                }

                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 4f
                paint.color = cyan
                paint.setShadowLayer(12f, 0f, 0f, cyan)
                canvas.drawPath(path, paint)
                paint.clearShadowLayer()
            }

            // 5. Radial Energy
            4 -> {
                for (i in 0 until count) {
                    val a = (
                        i * 360f / count - 90f
                    ) * PI.toFloat() / 180f

                    val inner = radius * 0.25f
                    val outer = inner + 8f + values[i] * radius

                    drawLine(
                        canvas,
                        cx + cos(a) * inner,
                        cy + sin(a) * inner,
                        cx + cos(a) * outer,
                        cy + sin(a) * outer,
                        if (i % 2 == 0) cyan else purple,
                        3f
                    )
                }

                drawGlowCircle(canvas, cx, cy, radius * 0.2f, purple, 3f)
            }

            // 6. Neon Rings
            5 -> {
                for (i in 0 until 7) {
                    val sample = values[(i * 9) % count]
                    val r = radius * (0.2f + i * 0.12f) +
                        sample * radius * 0.15f

                    drawGlowCircle(
                        canvas, cx, cy, r,
                        if (i % 2 == 0) cyan else purple, 2.5f
                    )
                }
            }

            // 7. Particle Orbit
            6 -> {
                for (i in 0 until count) {
                    val a = (
                        i * 360f / count + phase * 25f
                    ) * PI.toFloat() / 180f

                    val r = radius * (0.45f + values[i] * 0.5f)
                    val color = if (i % 2 == 0) cyan else purple

                    paint.style = Paint.Style.FILL
                    paint.color = color
                    paint.setShadowLayer(10f, 0f, 0f, color)

                    canvas.drawCircle(
                        cx + cos(a) * r,
                        cy + sin(a) * r,
                        2.5f + values[i] * 5f,
                        paint
                    )

                    paint.clearShadowLayer()
                }
            }

            // 8. Spectrum Glow
            7 -> {
                val gap = width.toFloat() / count

                for (i in 0 until count) {
                    val h = 5f + values[i] * height * 0.7f
                    val x = i * gap + gap * 0.2f
                    val barW = gap * 0.6f

                    paint.color = if (i % 2 == 0) cyan else pink
                    paint.style = Paint.Style.FILL
                    paint.setShadowLayer(14f, 0f, 0f, paint.color)

                    canvas.drawRoundRect(
                        x, height - h, x + barW, height.toFloat(),
                        barW / 2f, barW / 2f, paint
                    )

                    paint.clearShadowLayer()
                }
            }

            // 9. Dual Wave
            8 -> {
                for (wave in 0..1) {
                    val path = Path()

                    for (i in 0 until count) {
                        val x = i * width.toFloat() / (count - 1)
                        val direction = if (wave == 0) -1f else 1f
                        val y = cy + direction *
                            (values[i] - 0.25f) * height * 0.8f

                        if (i == 0) path.moveTo(x, y)
                        else path.lineTo(x, y)
                    }

                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 3.5f
                    paint.color = if (wave == 0) cyan else purple
                    paint.setShadowLayer(9f, 0f, 0f, paint.color)
                    canvas.drawPath(path, paint)
                    paint.clearShadowLayer()
                }
            }

            // 10. Laser Lines
            9 -> {
                for (i in 0 until 12) {
                    val v = values[(i * 5) % count]
                    val y = (i + 1) * height / 13f
                    val w = width * (0.15f + v * 0.8f)
                    val color = if (i % 2 == 0) cyan else pink

                    paint.color = color
                    paint.strokeWidth = 3f + v * 5f
                    paint.style = Paint.Style.STROKE
                    paint.setShadowLayer(12f, 0f, 0f, color)

                    canvas.drawLine(cx - w / 2f, y, cx + w / 2f, y, paint)
                    paint.clearShadowLayer()
                }
            }

            // 11. Star Burst
            10 -> {
                for (i in 0 until count) {
                    val a = (
                        i * 360f / count + phase * 8f
                    ) * PI.toFloat() / 180f

                    val inner = radius * 0.15f
                    val outer = radius * (
                        0.55f + values[i] * 0.55f
                    )

                    drawLine(
                        canvas,
                        cx + cos(a) * inner,
                        cy + sin(a) * inner,
                        cx + cos(a) * outer,
                        cy + sin(a) * outer,
                        if (i % 2 == 0) cyan else pink,
                        2f + values[i] * 3f
                    )
                }

                drawGlowCircle(
                    canvas, cx, cy,
                    12f + energy * 25f, white, 3f
                )
            }

            // 12. Pulse Rings
            11 -> {
                for (i in 0 until 9) {
                    val progress = (i / 9f + phase * 0.08f) % 1f
                    val r = progress * radius * 1.7f +
                        values[(i * 7) % count] * 12f

                    val color = if (i % 2 == 0) cyan else purple

                    paint.color = color
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2f + (1f - progress) * 3f
                    paint.setShadowLayer(8f, 0f, 0f, color)

                    canvas.drawCircle(cx, cy, r, paint)
                    paint.clearShadowLayer()
                }
            }

            // 13. 3D Wormhole / Neon Tunnel
            12 -> {
                val maxRadius = minOf(width, height) * 0.72f

                for (i in 0 until 24) {
                    val progress = (i / 24f + phase * 0.055f) % 1f
                    val r = 8f + progress * maxRadius +
                        values[(i * 3) % count] * 12f

                    val color = if (i % 2 == 0) cyan else purple

                    drawGlowCircle(
                        canvas, cx, cy, r, color,
                        1.5f + (1f - progress) * 3f
                    )
                }

                for (i in 0 until 16) {
                    val angle = (
                        i * 22.5f + phase * 18f
                    ) * PI.toFloat() / 180f

                    val outer = maxRadius +
                        values[(i * 4) % count] * 20f

                    drawLine(
                        canvas,
                        cx + cos(angle) * 8f,
                        cy + sin(angle) * 8f,
                        cx + cos(angle) * outer,
                        cy + sin(angle) * outer,
                        if (i % 2 == 0) cyan else purple,
                        1.5f
                    )
                }
            }

            // 14. Quantum Kaleidoscope / Hypnotic Spiral
            13 -> {
                val path = Path()
                val maxRadius = minOf(width, height) * 0.47f
                val turns = 6f
                val points = 500

                for (i in 0..points) {
                    val t = i / points.toFloat()
                    val angle = t * turns * 2f * PI.toFloat() +
                        phase * 0.9f

                    val audio = values[
                        (i * count / points).coerceIn(0, count - 1)
                    ]

                    val r = t * maxRadius * (1f + audio * 0.12f)
                    val x = cx + cos(angle) * r
                    val y = cy + sin(angle) * r

                    if (i == 0) path.moveTo(x, y)
                    else path.lineTo(x, y)
                }

                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3.5f
                paint.color = cyan
                paint.setShadowLayer(12f, 0f, 0f, cyan)
                canvas.drawPath(path, paint)
                paint.clearShadowLayer()

                for (i in 0 until 12) {
                    val angle = (
                        i * 30f - phase * 12f
                    ) * PI.toFloat() / 180f

                    val r = radius * (0.4f + energy * 0.3f)

                    drawLine(
                        canvas, cx, cy,
                        cx + cos(angle) * r,
                        cy + sin(angle) * r,
                        if (i % 2 == 0) pink else purple, 2f
                    )
                }
            }

            // 15. Plasma Vortex / Infinity Mirror
            14 -> {
                val maxSize = minOf(width, height) * 0.88f

                for (i in 0 until 22) {
                    val progress = (i / 22f + phase * 0.045f) % 1f
                    val size = 10f + progress * maxSize
                    val half = size / 2f
                    val rotation = phase * 14f + i * 7f

                    val save = canvas.save()
                    canvas.rotate(rotation, cx, cy)

                    val color = when (i % 3) {
                        0 -> cyan
                        1 -> purple
                        else -> pink
                    }

                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2f + (1f - progress) * 2f
                    paint.color = color
                    paint.setShadowLayer(9f, 0f, 0f, color)

                    canvas.drawRoundRect(
                        cx - half, cy - half,
                        cx + half, cy + half,
                        12f, 12f, paint
                    )

                    paint.clearShadowLayer()
                    canvas.restoreToCount(save)
                }

                drawGlowCircle(
                    canvas, cx, cy,
                    8f + energy * 25f, white, 3f
                )
            }

            // 16. Infinite Fractal / Fractal Mandala
            15 -> {
                val maxRadius = minOf(width, height) * 0.43f

                for (layer in 0 until 7) {
                    val layerRadius = maxRadius * (0.16f + layer * 0.13f)
                    val rotation = phase *
                        (if (layer % 2 == 0) 9f else -7f)

                    for (i in 0 until 32) {
                        val angle = (
                            i * 11.25f + rotation
                        ) * PI.toFloat() / 180f

                        val audio = values[
                            (i * 2 + layer * 7) % count
                        ]

                        val r = layerRadius + audio * 18f
                        val x = cx + cos(angle) * r
                        val y = cy + sin(angle) * r

                        val dotSize = 2f + audio * 5f
                        val color = when ((i + layer) % 3) {
                            0 -> cyan
                            1 -> purple
                            else -> pink
                        }

                        paint.style = Paint.Style.FILL
                        paint.color = color
                        paint.setShadowLayer(8f, 0f, 0f, color)
                        canvas.drawCircle(x, y, dotSize, paint)
                        paint.clearShadowLayer()

                        val innerAngle = angle + PI.toFloat() / 16f
                        val innerR = layerRadius * 0.72f

                        drawLine(
                            canvas,
                            x, y,
                            cx + cos(innerAngle) * innerR,
                            cy + sin(innerAngle) * innerR,
                            color, 1.5f
                        )
                    }

                    drawGlowCircle(
                        canvas, cx, cy, layerRadius,
                        if (layer % 2 == 0) cyan else purple,
                        1.6f
                    )
                }

                for (i in 0 until 16) {
                    val angle = (
                        i * 22.5f - phase * 10f
                    ) * PI.toFloat() / 180f

                    val inner = maxRadius * 0.1f
                    val outer = maxRadius * (
                        0.8f + values[i * 3] * 0.18f
                    )

                    drawLine(
                        canvas,
                        cx + cos(angle) * inner,
                        cy + sin(angle) * inner,
                        cx + cos(angle) * outer,
                        cy + sin(angle) * outer,
                        if (i % 2 == 0) cyan else pink,
                        2f
                    )
                }

                drawGlowCircle(
                    canvas, cx, cy,
                    12f + energy * 20f, white, 3f
                )
            }
        }

        if (playing) {
            postInvalidateDelayed(16)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()

        if (playing && sessionId > 0 && activeSession != sessionId) {
            startCapture(sessionId)
        }
    }

    override fun onDetachedFromWindow() {
        stopCapture()
        super.onDetachedFromWindow()
    }
}
