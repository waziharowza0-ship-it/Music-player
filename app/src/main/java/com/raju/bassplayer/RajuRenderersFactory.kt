
@file:androidx.annotation.OptIn(
    androidx.media3.common.util.UnstableApi::class
)

package com.raju.bassplayer

import android.content.Context
import android.media.AudioTrack
import androidx.media3.common.AudioAttributes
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

        val provider = object : DefaultAudioSink.AudioTrackProvider {

            override fun getAudioTrack(
                audioTrackConfig: AudioSink.AudioTrackConfig,
                audioAttributes: AudioAttributes,
                audioSessionId: Int
            ): AudioTrack {

                val track =
                    DefaultAudioSink.AudioTrackProvider.DEFAULT
                        .getAudioTrack(
                            audioTrackConfig,
                            audioAttributes,
                            audioSessionId
                        )

                onSessionIdChanged?.invoke(
                    track.audioSessionId
                )

                return track
            }
        }

        return DefaultAudioSink.Builder(context)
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
            .setAudioTrackProvider(provider)
            .build()
    }

    companion object {
        var onSessionIdChanged: ((Int) -> Unit)? = null
    }
}
