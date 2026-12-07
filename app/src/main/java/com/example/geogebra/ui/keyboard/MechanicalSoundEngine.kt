package com.example.geogebra.ui.keyboard

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.view.SoundEffectConstants
import android.view.View
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class KeySoundType {
    STANDARD,
    THOCK,       // Spacebar, Enter
    MODIFIER,    // Shift, Caps, Ctrl, Alt, Fn, Tab, Backspace
    MOUSE_CLICK  // Virtual trackpad tap & physical L/R mouse buttons
}

/**
 * Low-latency polyphonic mechanical keyboard sound synthesizer backed by Android SoundPool.
 * Generates tiny 16-bit PCM WAV transients in cacheDir once so rapid typing plays crisp
 * tactile desktop key-switch sounds with zero external audio asset bloat or permissions.
 */
class MechanicalSoundEngine(private val context: Context) {

    private var soundPool: SoundPool? = null
    private var standardSoundId: Int = 0
    private var thockSoundId: Int = 0
    private var modifierSoundId: Int = 0
    private var mouseClickSoundId: Int = 0
    @Volatile
    private var loadedCount = 0

    init {
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val pool = SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(attrs)
                .build()
            pool.setOnLoadCompleteListener { _, _, status ->
                if (status == 0) loadedCount++
            }

            val dir = File(context.cacheDir, "ggb_pc_keys").apply { mkdirs() }
            val stdFile = File(dir, "key_std_v1.wav")
            val thockFile = File(dir, "key_thock_v1.wav")
            val modFile = File(dir, "key_mod_v1.wav")
            val mouseFile = File(dir, "mouse_click_v1.wav")

            if (!stdFile.exists() || stdFile.length() < 100L) {
                writeWav(stdFile, synthesizeKeyClick(freqHz = 1480.0, thumpHz = 360.0, durationMs = 20, clickSharpness = 0.72))
            }
            if (!thockFile.exists() || thockFile.length() < 100L) {
                writeWav(thockFile, synthesizeKeyClick(freqHz = 780.0, thumpHz = 210.0, durationMs = 28, clickSharpness = 0.52))
            }
            if (!modFile.exists() || modFile.length() < 100L) {
                writeWav(modFile, synthesizeKeyClick(freqHz = 1920.0, thumpHz = 440.0, durationMs = 16, clickSharpness = 0.60))
            }
            if (!mouseFile.exists() || mouseFile.length() < 100L) {
                writeWav(mouseFile, synthesizeKeyClick(freqHz = 2750.0, thumpHz = 680.0, durationMs = 12, clickSharpness = 0.88))
            }

            standardSoundId = pool.load(stdFile.absolutePath, 1)
            thockSoundId = pool.load(thockFile.absolutePath, 1)
            modifierSoundId = pool.load(modFile.absolutePath, 1)
            mouseClickSoundId = pool.load(mouseFile.absolutePath, 1)
            soundPool = pool
        }
    }

    fun play(type: KeySoundType, enabled: Boolean, fallbackView: View? = null) {
        if (!enabled) return
        val pool = soundPool
        val sid = when (type) {
            KeySoundType.STANDARD -> standardSoundId
            KeySoundType.THOCK -> thockSoundId
            KeySoundType.MODIFIER -> modifierSoundId
            KeySoundType.MOUSE_CLICK -> mouseClickSoundId
        }
        if (pool != null && sid != 0 && loadedCount > 0) {
            // Slight organic pitch variation like real physical switches
            val pitch = 0.96f + Random.nextFloat() * 0.08f
            val vol = when (type) {
                KeySoundType.THOCK -> 0.58f
                KeySoundType.MODIFIER -> 0.44f
                KeySoundType.STANDARD -> 0.50f
                KeySoundType.MOUSE_CLICK -> 0.48f
            }
            val stream = pool.play(sid, vol, vol, 1, 0, pitch)
            if (stream != 0) return
        }
        fallbackView?.playSoundEffect(SoundEffectConstants.CLICK)
    }

    fun release() {
        runCatching { soundPool?.release() }
        soundPool = null
    }

    private fun synthesizeKeyClick(
        freqHz: Double,
        thumpHz: Double,
        durationMs: Int,
        clickSharpness: Double
    ): ShortArray {
        val sampleRate = 22050
        val count = (sampleRate * durationMs) / 1000
        val pcm = ShortArray(count)
        val rng = Random(freqHz.toInt() * 31 + durationMs)
        var prevNoise = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            // Crisp switch-stem attack transient (first 3ms)
            val noiseRaw = rng.nextDouble(-1.0, 1.0)
            val highPassNoise = noiseRaw - 0.72 * prevNoise
            prevNoise = noiseRaw
            val clickEnv = exp(-t / 0.0018) * clickSharpness
            // Keycap body resonance + bottom-out thump
            val bodyEnv = exp(-t / 0.0045)
            val thumpEnv = exp(-t / 0.0075)
            val wave = clickEnv * highPassNoise +
                bodyEnv * 0.42 * sin(2.0 * PI * freqHz * t) +
                thumpEnv * 0.48 * sin(2.0 * PI * thumpHz * t)
            // Soft 0.4ms attack ramp to prevent speaker pop
            val attack = if (i < 8) i / 8.0 else 1.0
            val sample = (wave * attack * 26000.0).coerceIn(-32767.0, 32767.0)
            pcm[i] = sample.toInt().toShort()
        }
        return pcm
    }

    private fun writeWav(file: File, pcm: ShortArray) {
        val sampleRate = 22050
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2) // Byte rate
            putShort(2) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        val data = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) data.putShort(s)

        FileOutputStream(file).use { out ->
            out.write(header)
            out.write(data.array())
        }
    }
}
