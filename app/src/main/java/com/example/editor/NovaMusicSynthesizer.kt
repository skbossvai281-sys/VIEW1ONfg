package com.example.editor

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

data class LicensedMusicPreset(
    val id: String,
    val title: String,
    val bpm: Int,
    val rootFreqHz: Double,
    val moodLabel: String
)

/**
 * Generates clean, royalty-free, original PCM WAV ambient/electronic loops locally on device
 * so users can attach licensed NOVA background music offline or online and export it cleanly via Media3.
 */
object NovaMusicSynthesizer {

    val LICENSED_TRACKS = listOf(
        LicensedMusicPreset(
            id = "nova_midnight_pulse",
            title = "NOVA Midnight Pulse",
            bpm = 118,
            rootFreqHz = 220.0,
            moodLabel = "Electronic • Licensed"
        ),
        LicensedMusicPreset(
            id = "cyber_chillwave",
            title = "Cyber Chillwave",
            bpm = 96,
            rootFreqHz = 261.63,
            moodLabel = "Chill • Licensed"
        ),
        LicensedMusicPreset(
            id = "neon_uplift",
            title = "Neon Uplift",
            bpm = 124,
            rootFreqHz = 293.66,
            moodLabel = "Upbeat • Licensed"
        ),
        LicensedMusicPreset(
            id = "cosmic_lofi",
            title = "Cosmic Lo-Fi Drift",
            bpm = 85,
            rootFreqHz = 196.0,
            moodLabel = "Lo-Fi • Licensed"
        )
    )

    suspend fun getOrCreateTrackUri(
        context: Context,
        preset: LicensedMusicPreset,
        durationSeconds: Int = 12
    ): Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "nova_licensed_music").apply { mkdirs() }
        val outFile = File(dir, "${preset.id}.wav")
        if (!outFile.exists() || outFile.length() < 44_100L) {
            writeSynthesizedWav(outFile, preset, durationSeconds.coerceIn(6, 20))
        }
        Uri.fromFile(outFile)
    }

    private fun writeSynthesizedWav(
        target: File,
        preset: LicensedMusicPreset,
        durationSeconds: Int
    ) {
        val sampleRate = 44100
        val totalSamples = sampleRate * durationSeconds
        val beatSeconds = 60.0 / preset.bpm.toDouble()
        val chordRatios = doubleArrayOf(1.0, 1.25, 1.5, 1.875)

        val pcmBuffer = ByteBuffer.allocate(totalSamples * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate.toDouble()
            val beatIndex = (t / beatSeconds).toInt()
            val chordStep = chordRatios[(beatIndex / 4) % chordRatios.size]
            val localBeatPos = (t % beatSeconds) / beatSeconds

            val baseFreq = preset.rootFreqHz * chordStep
            val pad = sin(2.0 * PI * baseFreq * t) * 0.25 +
                sin(2.0 * PI * (baseFreq * 1.5) * t) * 0.14
            val pulseEnv = (1.0 - localBeatPos).coerceIn(0.0, 1.0)
            val pulse = sin(2.0 * PI * (preset.rootFreqHz * 0.5) * t) * pulseEnv * pulseEnv * 0.28
            val shimmer = sin(2.0 * PI * (baseFreq * 2.0) * t) * (1.0 - (localBeatPos * 0.7)).coerceIn(0.0, 1.0) * 0.10

            // Smooth loop fade in/out over 0.2s so looping inside Media3 is click-free
            val fadeIn = (t / 0.2).coerceIn(0.0, 1.0)
            val fadeOut = ((durationSeconds - t) / 0.2).coerceIn(0.0, 1.0)
            val sampleFloat = (pad + pulse + shimmer) * fadeIn * fadeOut
            val sampleShort = (sampleFloat.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
            pcmBuffer.putShort(sampleShort)
        }

        val pcmBytes = pcmBuffer.array()
        val header = buildWavHeader(pcmBytes.size, sampleRate, channels = 1, bitsPerSample = 16)
        FileOutputStream(target).use { fos ->
            fos.write(header)
            fos.write(pcmBytes)
        }
    }

    private fun buildWavHeader(
        pcmDataSize: Int,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val baos = ByteArrayOutputStream(44)
        val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + pcmDataSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1.toShort())
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(byteRate)
        buf.putShort(blockAlign.toShort())
        buf.putShort(bitsPerSample.toShort())
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(pcmDataSize)
        baos.write(buf.array())
        return baos.toByteArray()
    }
}
