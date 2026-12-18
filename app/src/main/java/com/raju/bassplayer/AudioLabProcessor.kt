@file:androidx.annotation.OptIn(
    androidx.media3.common.util.UnstableApi::class
)

package com.raju.bassplayer

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioLabProcessor : BaseAudioProcessor() {

    @Volatile
    private var balance = 0f

    @Volatile
    private var stereoWidth = 1f

    @Volatile
    private var mono = false

    fun setBalance(value: Float) {
        balance = value.coerceIn(-1f, 1f)
    }

    fun getBalance(): Float = balance

    fun setStereoWidth(value: Float) {
        stereoWidth = value.coerceIn(0f, 2f)
    }

    fun getStereoWidth(): Float = stereoWidth

    fun setMono(enabled: Boolean) {
        mono = enabled
    }

    fun isMono(): Boolean = mono

    private var channels = 2

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat
    ): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            inputAudioFormat.channelCount < 2
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }

        channels = inputAudioFormat.channelCount
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        val size = inputBuffer.remaining()
        val input = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)

        val output = replaceOutputBuffer(size)
            .order(ByteOrder.LITTLE_ENDIAN)

        val currentBalance = balance
        val currentWidth = stereoWidth
        val currentMono = mono

        while (input.remaining() >= channels * 2) {
            val left = input.short.toFloat() / 32768f
            val right = input.short.toFloat() / 32768f

            val leftGain = if (currentBalance > 0f) {
                1f - currentBalance
            } else 1f

            val rightGain = if (currentBalance < 0f) {
                1f + currentBalance
            } else 1f

            var outLeft = left
            var outRight = right

            if (currentMono) {
                val center = (left + right) / 2f
                outLeft = center
                outRight = center
            } else {
                val mid = (left + right) / 2f
                val side = (left - right) / 2f * currentWidth

                outLeft = mid + side
                outRight = mid - side
            }

            output.putShort(
                (outLeft * leftGain)
                    .coerceIn(-1f, 0.999969f)
                    .times(32768f).toInt().toShort()
            )

            output.putShort(
                (outRight * rightGain)
                    .coerceIn(-1f, 0.999969f)
                    .times(32768f).toInt().toShort()
            )

            repeat(channels - 2) {
                output.putShort(input.short)
            }
        }

        inputBuffer.position(inputBuffer.limit())
        output.flip()
    }
}
