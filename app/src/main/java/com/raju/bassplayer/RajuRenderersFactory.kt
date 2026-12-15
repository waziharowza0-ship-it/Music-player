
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
    val tenBandEqualizer: TenBandEqualizer
) : DefaultRenderersFactory(context) {

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean
    ): AudioSink {
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(
                enableAudioOutputPlaybackParams
            )
            .setAudioProcessors(
                arrayOf<AudioProcessor>(tenBandEqualizer)
            )
            .build()
    }
}
