
@file:androidx.annotation.OptIn(
    androidx.media3.common.util.UnstableApi::class
)

package com.raju.bassplayer

import android.content.Context
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink

class RajuRenderersFactory(
    context: Context,
    private val tenBandEqualizer: TenBandEqualizer,
    private val audioLabProcessor: AudioLabProcessor
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean
    ): AudioSink {

        val sink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(
                enableAudioOutputPlaybackParams
            )
            .setAudioProcessors(
                arrayOf<AudioProcessor>(
                    tenBandEqualizer,
                    audioLabProcessor
                )
            )
            .build()

        sink.setListener(object : AudioSink.Listener {
            override fun onAudioSessionIdChanged(
                audioSessionId: Int
            ) {
                onSessionIdChanged?.invoke(audioSessionId)
            }
        })

        return sink
    }

    companion object {
        var onSessionIdChanged: ((Int) -> Unit)? = null
    }
}
