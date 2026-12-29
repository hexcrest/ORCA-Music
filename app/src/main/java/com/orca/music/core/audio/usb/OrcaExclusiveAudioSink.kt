package com.orca.music.core.audio.usb

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import com.orca.music.core.audio.AudioOutputStatus
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Delegating [AudioSink] coordinating ORCA's Bit-Perfect USB mode safely with Android OS calls,
 * notifications, and concurrent apps:
 *  A) Android 14+ `MIXER_BEHAVIOR_BIT_PERFECT` via Media3 `DefaultAudioSink` (when supported cleanly)
 *  B) Standard high-precision `DefaultAudioSink` (`Bit-Exact PCM`), bypassing PEQ/DSP without
 *     detaching kernel USB drivers or requesting exclusive USB hardware locks that break calls
 *     or trigger OS permission popups.
 */
@OptIn(UnstableApi::class)
internal class OrcaExclusiveAudioSink(
    context: Context,
    private val fallback: AudioSink,
    private val isBitPerfectDirectEnabled: () -> Boolean,
    private val isApi34BitPerfectGranted: () -> Boolean,
    private val isAudible: () -> Boolean,
    private val activePeqLabelProvider: () -> String,
    private val onRequestRebuild: () -> Unit,
) : AudioSink {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)

    private var transport: BitPerfectTransport? = null
    private var activeInputFormat: Format? = null
    private var pendingPackedBuffer: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.LITTLE_ENDIAN)
    private var stagingBuffer: ByteBuffer = ByteBuffer.allocateDirect(128 * 1024).order(ByteOrder.LITTLE_ENDIAN)

    private var transportPlaying = false
    private var hasBasePositionUs = false
    private var basePositionUs = 0L
    private var totalFramesWritten = 0L
    private var currentSampleRate = 48_000
    private var currentChannels = 2
    private var listener: AudioSink.Listener? = null
    private var ended = false

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
        fallback.setListener(listener)
    }

    override fun supportsFormat(format: Format): Boolean = fallback.supportsFormat(format)

    override fun getFormatSupport(format: Format): Int = fallback.getFormatSupport(format)

    override fun getAudioTrackBufferSizeUs(): Long =
        fallback.audioTrackBufferSizeUs

    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?,
    ) {
        releaseExclusiveTransport()
        activeInputFormat = inputFormat
        currentSampleRate = inputFormat.sampleRate.coerceAtLeast(8_000)
        currentChannels = inputFormat.channelCount.coerceIn(1, 2)
        ended = false
        hasBasePositionUs = false
        basePositionUs = 0L
        totalFramesWritten = 0L

        val bitPerfectMode = isBitPerfectDirectEnabled()
        if (!bitPerfectMode) {
            if (isAudible()) {
                AudioOutputStatus.publishHardwareBitPerfect(active = false, detail = null)
                AudioOutputStatus.publishPipelineSummary(
                    mixerModeLabel = "Rust Parametric EQ / DSP Mode",
                    sinkDeviceName = "Android AudioTrack (32-bit Float)",
                    sinkSampleRateHz = currentSampleRate,
                    activePeqLabel = activePeqLabelProvider(),
                )
            }
            fallback.configure(inputFormat, specifiedBufferSize, outputChannels)
            return
        }

        // Priority A: Android 14+ native USB MIXER_BEHAVIOR_BIT_PERFECT already negotiated
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && isApi34BitPerfectGranted()) {
            if (isAudible()) {
                AudioOutputStatus.publishPipelineSummary(
                    mixerModeLabel = "Bit-Perfect USB Direct (Android 14+ Mixer)",
                    sinkDeviceName = AudioOutputStatus.current.value.hardwareBitPerfectDetail ?: "USB DAC",
                    sinkSampleRateHz = currentSampleRate,
                    activePeqLabel = "Bypassed (Bit-Perfect)",
                )
            }
            fallback.configure(inputFormat, specifiedBufferSize, outputChannels)
            return
        }

        // Coexists cleanly with phone calls, notifications, and other apps (no kernel usbdevfs hijack
        // and no exclusive MMAP HAL lock that blocks calls or drops audio on interruption).
        if (isAudible()) {
            AudioOutputStatus.publishHardwareBitPerfect(
                active = false,
                detail = "Bit-Exact PCM (Calls & Apps Coexist)",
            )
            AudioOutputStatus.publishPipelineSummary(
                mixerModeLabel = "Bit-Exact PCM (Calls & Apps Coexist)",
                sinkDeviceName = "Android OS Mixer",
                sinkSampleRateHz = currentSampleRate,
                activePeqLabel = "Bypassed (Bit-Exact)",
            )
        }
        fallback.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        val active = transport ?: return fallback.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        val encoding = activeInputFormat?.pcmEncoding ?: C.ENCODING_PCM_16BIT

        return try {
            if (!hasBasePositionUs && presentationTimeUs != C.TIME_UNSET) {
                basePositionUs = presentationTimeUs
                hasBasePositionUs = true
            }
            if (pendingPackedBuffer.hasRemaining()) {
                active.write(pendingPackedBuffer)
                if (pendingPackedBuffer.hasRemaining()) {
                    return false
                }
            }

            if (!buffer.hasRemaining()) return true

            val inBytesPerFrame = (BitPerfectPcm.bytesPerSample(encoding).coerceAtLeast(2)) * currentChannels
            val outBytesPerFrame = ((active.outputBits / 8).coerceAtLeast(2)) * currentChannels
            while (buffer.remaining() >= inBytesPerFrame) {
                val availableInputFrames = buffer.remaining() / inBytesPerFrame
                val chunkFrames = minOf(availableInputFrames, 4096)
                val neededOutBytes = chunkFrames * outBytesPerFrame
                if (stagingBuffer.capacity() < neededOutBytes) {
                    stagingBuffer = ByteBuffer.allocateDirect(neededOutBytes).order(ByteOrder.LITTLE_ENDIAN)
                }

                val savedInputPos = buffer.position()
                stagingBuffer.clear()
                stagingBuffer.limit(neededOutBytes)
                BitPerfectPcm.convert(buffer, encoding, currentChannels, active.outputBits, stagingBuffer)
                stagingBuffer.flip()

                val writtenOutBytes = active.write(stagingBuffer)
                val acceptedFrames = (writtenOutBytes / outBytesPerFrame).toLong()
                val remainderOutBytes = writtenOutBytes % outBytesPerFrame
                if (remainderOutBytes == 0) {
                    buffer.position(savedInputPos + acceptedFrames.toInt() * inBytesPerFrame)
                    totalFramesWritten += acceptedFrames
                    if (writtenOutBytes < neededOutBytes) {
                        return false
                    }
                } else {
                    // Partial frame fallback (normally prevented by frame-aligned Rust writes)
                    totalFramesWritten += (chunkFrames - 1).toLong().coerceAtLeast(0L)
                    pendingPackedBuffer = stagingBuffer
                    return false
                }
            }

            if (buffer.hasRemaining()) {
                buffer.position(buffer.limit())
            }
            true
        } catch (error: BitPerfectTransportException) {
            Log.w(TAG, "Exclusive transport error: ${error.message}, triggering clean fallback rebuild")
            releaseExclusiveTransport()
            onRequestRebuild()
            true
        }
    }

    override fun play() {
        transportPlaying = true
        transport?.let {
            runCatching { it.play() }.onFailure { releaseExclusiveTransport(); onRequestRebuild() }
        } ?: fallback.play()
    }

    override fun pause() {
        transportPlaying = false
        transport?.let { runCatching { it.pause() } } ?: fallback.pause()
    }

    override fun flush() {
        pendingPackedBuffer.clear()
        pendingPackedBuffer.limit(0)
        ended = false
        hasBasePositionUs = false
        basePositionUs = 0L
        totalFramesWritten = 0L
        transport?.let { runCatching { it.flush() } } ?: fallback.flush()
    }

    override fun reset() {
        releaseExclusiveTransport()
        fallback.reset()
    }

    override fun release() {
        releaseExclusiveTransport()
        fallback.release()
    }

    override fun handleDiscontinuity() {
        fallback.handleDiscontinuity()
    }

    override fun playToEndOfStream() {
        ended = true
        if (transport == null) {
            fallback.playToEndOfStream()
        }
    }

    override fun isEnded(): Boolean =
        if (transport != null) ended && !hasPendingData() else fallback.isEnded()

    override fun hasPendingData(): Boolean =
        if (transport != null) {
            val active = transport!!
            pendingPackedBuffer.hasRemaining() || totalFramesWritten > active.playedFrames()
        } else {
            fallback.hasPendingData()
        }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val active = transport ?: return fallback.getCurrentPositionUs(sourceEnded)
        if (!hasBasePositionUs) return AudioSink.CURRENT_POSITION_NOT_SET
        val played = active.playedFrames()
        return basePositionUs + Util.sampleCountToDurationUs(played, active.sampleRate)
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        if (transport == null) fallback.setPlaybackParameters(playbackParameters)
    }

    override fun getPlaybackParameters(): PlaybackParameters = fallback.playbackParameters

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
        if (transport == null) fallback.setSkipSilenceEnabled(skipSilenceEnabled)
    }

    override fun getSkipSilenceEnabled(): Boolean =
        if (transport != null) false else fallback.skipSilenceEnabled

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        fallback.setAudioAttributes(audioAttributes)
    }

    override fun getAudioAttributes(): AudioAttributes? = fallback.audioAttributes

    override fun setAudioSessionId(audioSessionId: Int) {
        fallback.setAudioSessionId(audioSessionId)
    }

    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) {
        fallback.setAuxEffectInfo(auxEffectInfo)
    }

    override fun enableTunnelingV21() {
        fallback.enableTunnelingV21()
    }

    override fun disableTunneling() {
        fallback.disableTunneling()
    }

    override fun setVolume(volume: Float) {
        if (transport == null) fallback.setVolume(volume)
    }

    private fun releaseExclusiveTransport() {
        DacVolume.attach(null)
        transport?.let { runCatching { it.release() } }
        transport = null
        pendingPackedBuffer.clear()
        pendingPackedBuffer.limit(0)
        if (isAudible()) {
            AudioOutputStatus.publishUsbVolume(null, null, null, false)
        }
    }

    companion object {
        private const val TAG = "OrcaExclusiveSink"
    }
}
