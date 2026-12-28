package com.orca.music.core.audio.rust

import com.orca.music.core.audio.AudioBlock
import com.orca.music.core.audio.FloatAudioProcessor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lock-free 32-bit float 10-band Parametric EQ + headroom preamp + soft limiter
 * powered by `rust-audio-core`. Runs directly inside [com.orca.music.core.audio.DspChain].
 */
class RustPeqAudioProcessor : FloatAudioProcessor {

    private val lock = Any()
    private var handle: Long = 0L
    private var sampleRate: Int = 48_000
    private var channelCount: Int = AudioBlock.DEFAULT_CHANNELS

    @Volatile
    private var enabled: Boolean = false

    @Volatile
    private var preampDb: Float = 0f

    @Volatile
    private var types = IntArray(10) { RustFilterType.PEAKING.code }.also {
        it[0] = RustFilterType.LOW_SHELF.code
        it[9] = RustFilterType.HIGH_SHELF.code
    }

    @Volatile
    private var freqs = floatArrayOf(
        32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f,
    )

    @Volatile
    private var gains = FloatArray(10) { 0f }

    @Volatile
    private var qs = floatArrayOf(
        0.71f, 1.41f, 1.41f, 1.41f, 1.41f, 1.41f, 1.41f, 1.41f, 1.41f, 0.71f,
    )

    @Volatile
    private var activePresetName: String = "Flat Reference"

    val isEnabled: Boolean get() = enabled
    val currentPresetLabel: String get() = activePresetName

    override fun configure(sampleRate: Int, channelCount: Int) {
        this.sampleRate = sampleRate.coerceAtLeast(8_000)
        this.channelCount = channelCount.coerceIn(1, 8)
        if (!OrcaRustAudio.isLoaded) return
        synchronized(lock) {
            if (handle == 0L) {
                handle = OrcaRustAudio.nativePeqCreate(this.sampleRate, this.channelCount)
            } else {
                OrcaRustAudio.nativePeqConfigure(handle, this.sampleRate, this.channelCount)
            }
            pushStateLocked()
        }
    }

    fun setEnabled(isEnabled: Boolean) {
        enabled = isEnabled
        if (!OrcaRustAudio.isLoaded) return
        synchronized(lock) {
            if (handle != 0L) {
                OrcaRustAudio.nativePeqSetEnabled(handle, isEnabled)
            }
        }
    }

    fun applyConfig(
        enabled: Boolean,
        presetName: String,
        preampDb: Float,
        bands: List<RustPeqBand>,
    ) {
        this.enabled = enabled
        this.activePresetName = presetName
        this.preampDb = preampDb.coerceIn(-24f, 6f)
        if (bands.isNotEmpty()) {
            val newTypes = IntArray(10)
            val newFreqs = FloatArray(10)
            val newGains = FloatArray(10)
            val newQs = FloatArray(10)
            for (i in 0 until 10) {
                val b = bands.getOrNull(i)
                newTypes[i] = b?.filterTypeCode ?: if (i == 0) 0 else if (i == 9) 2 else 1
                newFreqs[i] = b?.freqHz ?: freqs[i]
                newGains[i] = b?.gainDb ?: 0f
                newQs[i] = (b?.q ?: 1.41f).coerceIn(0.1f, 20f)
            }
            types = newTypes
            freqs = newFreqs
            gains = newGains
            qs = newQs
        }
        if (!OrcaRustAudio.isLoaded) return
        synchronized(lock) {
            if (handle != 0L) {
                pushStateLocked()
            }
        }
    }

    private fun pushStateLocked() {
        val h = handle
        if (h == 0L) return
        OrcaRustAudio.nativePeqSetEnabled(h, enabled)
        OrcaRustAudio.nativePeqUpdateAll(h, preampDb, types, freqs, gains, qs)
    }

    override fun process(block: AudioBlock) {
        if (!enabled || !OrcaRustAudio.isLoaded || block.frameCount <= 0) return
        val h = handle
        if (h == 0L) {
            configure(sampleRate, block.channelCount)
        }
        val activeHandle = handle
        if (activeHandle == 0L) return
        val totalSamples = (block.frameCount * block.channelCount).coerceAtMost(block.samples.size)
        if (totalSamples <= 0) return
        OrcaRustAudio.nativePeqProcessFloat(activeHandle, block.samples, totalSamples)
    }

    override fun flush() {
        if (!OrcaRustAudio.isLoaded) return
        synchronized(lock) {
            if (handle != 0L) {
                OrcaRustAudio.nativePeqReset(handle)
            }
        }
    }

    override fun reset() {
        if (!OrcaRustAudio.isLoaded) return
        synchronized(lock) {
            if (handle != 0L) {
                OrcaRustAudio.nativePeqDestroy(handle)
                handle = 0L
            }
        }
    }
}
