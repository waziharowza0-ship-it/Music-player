package com.raju.bassplayer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.media.audiofx.Visualizer
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class LiveVisualizerView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var visualizer: Visualizer? = null
    private var sessionId = 0
    private var playing = false

    private val levels = FloatArray(48)
    private val lock = Any()

    private val cyan = Color.rgb(30, 220, 255)
    private val purple = Color.rgb(170, 65, 255)

    fun setAudioSessionId(id: Int) {
        if (id <= 0 || id == sessionId) return
        sessionId = id
        if (playing) startCapture()
    }

    fun setPlaying(value: Boolean) {
    if (playing == value) return

    playing = value

    if (value) {
        startCapture()
    } else {
        stopCapture()
    }
}

    private fun startCapture() {
        if (!playing || sessionId <= 0) return

        stopCapture()

        try {
            val capture = Visualizer(sessionId)
            capture.captureSize = Visualizer.getCaptureSizeRange()[1]

            capture.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {

                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int
                    ) = Unit

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int
                    ) {
                        if (fft == null || fft.size < 4) return

                        synchronized(lock) {
                            for (i in levels.indices) {
                                val index = 2 + i * 2
                                if (index + 1 >= fft.size) break

                                val real = fft[index].toInt()
                                val imaginary = fft[index + 1].toInt()

                                val magnitude = sqrt(
                                    (real * real + imaginary * imaginary)
                                        .toFloat()
                                )

                                val value = (
                                    magnitude / 22f
                                ).coerceIn(0f, 1f)

                                levels[i] = (
                                    levels[i] * 0.55f + value * 0.45f
                                ).coerceIn(0f, 1f)
                            }
                        }

                        postInvalidate()
                    }
                },
                Visualizer.getMaxCaptureRate(),
                false,
                true
            )

            capture.enabled = true
            visualizer = capture

        } catch (_: Exception) {
            visualizer = null
        }
    }

    private fun stopCapture() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Exception) {
        }

        visualizer = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(cx, cy) * 0.72f

        val values = synchronized(lock) {
            levels.copyOf()
        }

        for (i in values.indices) {
            val angle = (i * 360f / values.size - 90f) *
                (PI.toFloat() / 180f)

            val amount = values[i]
            val barLength = 5f + amount * radius * 0.35f

            val inner = radius
            val outer = radius + barLength

            val x1 = cx + cos(angle) * inner
            val y1 = cy + sin(angle) * inner
            val x2 = cx + cos(angle) * outer
            val y2 = cy + sin(angle) * outer

            paint.color = if (i % 2 == 0) cyan else purple
            paint.strokeWidth = 4f
            paint.strokeCap = Paint.Cap.ROUND

            canvas.drawLine(x1, y1, x2, y2, paint)
        }
    }

    override fun onDetachedFromWindow() {
        stopCapture()
        super.onDetachedFromWindow()
    }
}
