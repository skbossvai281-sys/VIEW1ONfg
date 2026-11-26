package com.example.editor

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * Real PCM gain processor used during Media3 Transformer export and ExoPlayer preview
 * to adjust original clip audio and music bed volume independently.
 */
@UnstableApi
class VolumeAudioProcessor(
    initialGain: Float = 1f
) : BaseAudioProcessor() {

    @Volatile
    private var gain: Float = initialGain.coerceIn(0f, 2f)

    fun setVolumeGain(newGain: Float) {
        gain = newGain.coerceIn(0f, 2f)
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val currentGain = gain
        if (currentGain == 1f) {
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        val out = replaceOutputBuffer(remaining)
        if (currentGain <= 0.001f) {
            for (i in 0 until remaining) {
                out.put(0.toByte())
            }
            inputBuffer.position(inputBuffer.limit())
            out.flip()
            return
        }

        while (inputBuffer.remaining() >= 2) {
            val sample = inputBuffer.short.toInt()
            val scaled = (sample * currentGain).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out.putShort(scaled.toShort())
        }
        if (inputBuffer.hasRemaining()) {
            out.put(inputBuffer.get())
        }
        out.flip()
    }
}
