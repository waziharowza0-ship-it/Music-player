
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

private fun showCaptureError(message: String) {
    if (lastCaptureError == message) return
    lastCaptureError = message

    android.widget.Toast.makeText(
        context,
        message,
        android.widget.Toast.LENGTH_LONG
    ).show()
}

    private val levels = FloatArray(64)

    private val cyan = Color.rgb(30, 220, 255)
    private val purple = Color.rgb(170, 65, 255)
    private val white = Color.WHITE

    fun setStyle(value: Int) {
        style = value.coerceIn(0, 11)
        invalidate()
    }

    fun setAudioSessionId(id: Int) {
        if (id <= 0) return

        if (sessionId != id) {
            sessionId = id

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

                                val value = (
                                    peak * 2.5f
                                ).coerceIn(0f, 1f)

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

                                    val value = (
                                        magnitude / 24f
                                    ).coerceIn(0f, 1f)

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
        thickness: Float = 4f
    ) {
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = thickness
        paint.strokeCap = Paint.Cap.ROUND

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

        canvas.drawCircle(x, y, radius, paint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (width <= 0 || height <= 0) return

        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(cx, cy) * 0.48f

        val values = synchronized(lock) {
            levels.copyOf()
        }

        val count = values.size

        when (style) {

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

            1, 2, 7 -> {
                val gap = width.toFloat() / count

                for (i in 0 until count) {
                    val h = 5f + values[i] * height * 0.75f
                    val x = i * gap + gap * 0.2f
                    val barW = gap * 0.6f

                    val top = if (style == 2) {
                        cy - h / 2f
                    } else {
                        height - h
                    }

                    val bottom = if (style == 2) {
                        cy + h / 2f
                    } else {
                        height.toFloat()
                    }

                    paint.color = if (i % 2 == 0) cyan else purple
                    paint.style = Paint.Style.FILL

                    canvas.drawRoundRect(
                        x,
                        top,
                        x + barW,
                        bottom,
                        barW / 2f,
                        barW / 2f,
                        paint
                    )

                    if (style == 7) {
                        paint.color = white
                        canvas.drawCircle(
                            x + barW / 2f,
                            top,
                            2f,
                            paint
                        )
                    }
                }
            }

            3, 8 -> {
                val path = Path()
                val mirror = Path()

                for (i in 0 until count) {
                    val x = i * width.toFloat() / (count - 1)

                    val y = cy -
                        (values[i] - 0.25f) * height * 0.9f

                    val y2 = cy +
                        (values[i] - 0.25f) * height * 0.9f

                    if (i == 0) {
                        path.moveTo(x, y)
                        mirror.moveTo(x, y2)
                    } else {
                        path.lineTo(x, y)
                        mirror.lineTo(x, y2)
                    }
                }

                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 4f
                paint.color = if (style == 3) cyan else purple

                canvas.drawPath(path, paint)

                if (style == 8) {
                    paint.color = cyan
                    canvas.drawPath(mirror, paint)
                }
            }

            4, 10 -> {
                for (i in 0 until count) {
                    val a = (
                        i * 360f / count - 90f
                    ) * PI.toFloat() / 180f

                    val len = 8f + values[i] * radius * 0.9f

                    val inner = if (style == 4) {
                        radius * 0.25f
                    } else {
                        radius * 0.55f
                    }

                    drawLine(
                        canvas,
                        cx + cos(a) * inner,
                        cy + sin(a) * inner,
                        cx + cos(a) * (inner + len),
                        cy + sin(a) * (inner + len),
                        if (i % 2 == 0) cyan else purple,
                        3.5f
                    )
                }

                drawCircle(
                    canvas,
                    cx,
                    cy,
                    radius * 0.2f,
                    purple
                )
            }

            5, 11 -> {
                for (i in 0 until 6) {
                    val energy = values[(i * 9) % count]

                    val r = radius * (0.25f + i * 0.13f) +
                        energy * radius * 0.18f

                    drawCircle(
                        canvas,
                        cx,
                        cy,
                        r,
                        if (i % 2 == 0) cyan else purple,
                        if (style == 5) 3f else 5f
                    )
                }
            }

            6 -> {
                for (i in 0 until count) {
                    val a = (
                        i * 360f / count - 90f
                    ) * PI.toFloat() / 180f

                    val r = radius * (
                        0.55f + values[i] * 0.55f
                    )

                    paint.style = Paint.Style.FILL
                    paint.color = if (i % 2 == 0) cyan else purple

                    canvas.drawCircle(
                        cx + cos(a) * r,
                        cy + sin(a) * r,
                        2.5f + values[i] * 5f,
                        paint
                    )
                }
            }

            9 -> {
                for (i in 0 until 8) {
                    val v = values[i * 7]
                    val y = (i + 1) * height / 9f
                    val w = width * (0.15f + v * 0.8f)

                    drawLine(
                        canvas,
                        cx - w / 2f,
                        y,
                        cx + w / 2f,
                        y,
                        if (i % 2 == 0) cyan else purple,
                        6f
                    )
                }
            }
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
