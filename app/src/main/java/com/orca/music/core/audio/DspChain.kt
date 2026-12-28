package com.orca.music.core.audio

import android.util.Log
import com.orca.music.BuildConfig
import com.orca.music.core.audio.rust.RustPeqAudioProcessor

/**
 * Composite DSP chain executing custom audio processors in their canonical sequence:
 *
 * AudioBlock(Float32) -> RustPeqAudioProcessor -> SpatialAudioProcessor -> Spatial8dReverbProcessor -> TransitionFilterProcessor -> LoudnessProcessor -> AudioBlock(Float32)
 *
 * Operates purely on in-place Float32 audio blocks without intermediate fixed-point quantization,
 * preserving full dynamic range and headroom.
 */
class DspChain(
    val rustPeq: RustPeqAudioProcessor = RustPeqAudioProcessor(),
    val spatial: SpatialAudioProcessor = SpatialAudioProcessor(),
    val spatial8dReverb: Spatial8dReverbProcessor = Spatial8dReverbProcessor(),
    val transition: TransitionFilterProcessor = TransitionFilterProcessor(),
    val loudness: LoudnessProcessor = LoudnessProcessor(),
) : FloatAudioProcessor {

    private var currentSampleRate: Int = 0
    private var processCounter: Long = 0L

    override fun configure(sampleRate: Int, channelCount: Int) {
        this.currentSampleRate = sampleRate
        rustPeq.configure(sampleRate, channelCount)
        spatial.configure(sampleRate, channelCount)
        spatial8dReverb.configure(sampleRate, channelCount)
        transition.configure(sampleRate, channelCount)
        loudness.configure(sampleRate, channelCount)
    }

    /** A new track has begun gaplessly on this sink. */
    fun onStreamBoundary() {
        loudness.onStreamBoundary()
    }

    override fun process(block: AudioBlock) {
        if (block.frameCount == 0) return

        if (BuildConfig.DEBUG) {
            processCounter++
            if (processCounter == 1L || processCounter % 500L == 0L) {
                try {
                    val count = processCounter
                    val frames = block.frameCount
                    val sr = currentSampleRate
                    val peqOn = rustPeq.isEnabled
                    val spatialOn = spatial.enabled
                    val fx8dRev = spatial8dReverb.isProcessing
                    val transitionOn = transition.isFiltering
                    Log.d(
                        TAG,
                        "process() #$count frames=$frames sr=$sr peq=$peqOn spatial=$spatialOn fx8dRev=$fx8dRev transition=$transitionOn",
                    )
                } catch (_: Throwable) {
                }
            }
        }

        rustPeq.process(block)
        spatial.process(block)
        spatial8dReverb.process(block)
        transition.process(block)
        loudness.process(block)
    }

    override fun flush() {
        rustPeq.flush()
        spatial.flush()
        spatial8dReverb.flush()
        transition.flush()
        loudness.flush()
    }

    override fun reset() {
        processCounter = 0L
        rustPeq.reset()
        spatial.reset()
        spatial8dReverb.reset()
        transition.reset()
        loudness.reset()
    }

    companion object {
        private const val TAG = "DspChain"
    }
}
