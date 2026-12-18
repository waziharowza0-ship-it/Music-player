@file:androidx.annotation.OptIn(
    androidx.media3.common.util.UnstableApi::class
)

package com.raju.bassplayer

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.cos

class TenBandEqualizer : BaseAudioProcessor() {

    companion object {
        val FREQUENCIES = intArrayOf(
            31, 62, 125, 250, 500,
            1000, 2000, 4000, 8000, 16000
        )
    }

    @Volatile
    private var gains = FloatArray(10)

    @Volatile
    private var qValues = FloatArray(10) { 1f }

    private var sampleRate = 44100
    private var channels = 2

    private data class Coefficients(
        val b0: Double,
        val b1: Double,
        val b2: Double,
        val a1: Double,
        val a2: Double
    )

    private class State {
        var x1 = 0.0
        var x2 = 0.0
        var y1 = 0.0
        var y2 = 0.0
    }

    private var states = Array(10) {
        Array(2) { State() }
    }

    @Volatile
    private var coefficients = emptyArray<Coefficients>()

    fun setBandGain(band: Int, gainDb: Float) {
        if (band !in 0..9) return

        val updated = gains.copyOf()
        updated[band] = gainDb.coerceIn(-12f, 12f)
        gains = updated
        updateCoefficients()
    }

    fun getBandGain(band: Int): Float {
        return gains.getOrElse(band) { 0f }
    }

    fun setBandFrequency(band: Int, frequency: Int) {
        if (band !in 0..9) return

        val updated = FREQUENCIES.copyOf()
        updated[band] = frequency.coerceIn(20, 20000)
        customFrequencies = updated
        updateCoefficients()
    }

    fun getBandFrequency(band: Int): Int {
        return customFrequencies.getOrElse(band) { 0 }
    }

    fun setBandQ(band: Int, q: Float) {
        if (band !in 0..9) return

        val updated = qValues.copyOf()
        updated[band] = q.coerceIn(0.1f, 10f)
        qValues = updated
        updateCoefficients()
    }

    fun getBandQ(band: Int): Float {
        return qValues.getOrElse(band) { 1f }
    }

    @Volatile
    private var customFrequencies = FREQUENCIES.copyOf()

    fun resetEqualizer() {
        gains = FloatArray(10)
        qValues = FloatArray(10) { 1f }
        customFrequencies = FREQUENCIES.copyOf()
        updateCoefficients()
    }

    fun setAllGains(values: FloatArray) {
        if (values.size != 10) return

        gains = FloatArray(10) { index ->
            values[index].coerceIn(-12f, 12f)
        }

        updateCoefficients()
    }

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat
    ): AudioProcessor.AudioFormat {

        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }

        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount.coerceAtLeast(1)

        states = Array(10) {
            Array(channels) { State() }
        }

        updateCoefficients()

        return inputAudioFormat
    }

    private fun updateCoefficients() {
        val currentGains = gains
        val currentQ = qValues
        val currentFrequencies = customFrequencies

        coefficients = Array(10) { index ->
            makePeakingFilter(
                currentFrequencies[index].toDouble(),
                currentGains[index].toDouble(),
                currentQ[index].toDouble()
            )
        }
    }

    private fun makePeakingFilter(
        frequency: Double,
        gainDb: Double,
        q: Double
    ): Coefficients {

        val safeFrequency = frequency.coerceAtMost(
            sampleRate * 0.45
        )

        val a = 10.0.pow(gainDb / 40.0)
        val omega = 2.0 * Math.PI *
            safeFrequency / sampleRate

        val alpha = sin(omega) / (2.0 * q)
        val cosOmega = cos(omega)

        val b0 = 1.0 + alpha * a
        val b1 = -2.0 * cosOmega
        val b2 = 1.0 - alpha * a

        val a0 = 1.0 + alpha / a
        val a1 = -2.0 * cosOmega
        val a2 = 1.0 - alpha / a

        return Coefficients(
            b0 / a0,
            b1 / a0,
            b2 / a0,
            a1 / a0,
            a2 / a0
        )
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        val size = inputBuffer.remaining()

        val output = replaceOutputBuffer(size)
            .order(ByteOrder.LITTLE_ENDIAN)

        val input = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val frameSamples = channels.coerceAtLeast(1)

        val currentGains = gains
        val currentCoefficients = coefficients

        while (input.remaining() >= 2 * frameSamples) {
            for (channel in 0 until frameSamples) {

                val raw = input.short.toInt()
                var sample = raw / 32768.0

                for (band in 0 until 10) {
                    if (currentGains[band] == 0f) continue

                    val c = currentCoefficients[band]
                    val state = states[band][channel]

                    val result =
                        c.b0 * sample +
                        c.b1 * state.x1 +
                        c.b2 * state.x2 -
                        c.a1 * state.y1 -
                        c.a2 * state.y2

                    state.x2 = state.x1
                    state.x1 = sample
                    state.y2 = state.y1
                    state.y1 = result

                    sample = result
                }

                val clipped = sample.coerceIn(-1.0, 0.999969)

                output.putShort(
                    (clipped * 32768.0).toInt().toShort()
                )
            }
        }

        inputBuffer.position(inputBuffer.limit())
        output.flip()
    }

    override fun onFlush() {
        clearStates()
    }

    private fun clearStates() {
        for (band in states) {
            for (state in band) {
                state.x1 = 0.0
                state.x2 = 0.0
                state.y1 = 0.0
                state.y2 = 0.0
            }
        }
    }

    override fun onReset() {
        resetEqualizer()
        clearStates()
    }
}
