package com.orca.music.core.audio.usb

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.orca.music.core.audio.rust.OrcaRustAudio
import java.nio.ByteBuffer

/**
 * Verified exclusive AAudio transport via `rust-audio-core`.
 * Never accepts a silently-downgraded shared Android OS mixer stream.
 */
internal class ExclusiveTransport private constructor(
    private val manager: AudioManager,
    private var handle: Long,
    override val sampleRate: Int,
    override val channelCount: Int,
    override val outputBits: Int,
    override val deviceName: String,
    private val deviceId: Int,
) : BitPerfectTransport {

    override val driver = BitPerfectDriver.AAUDIO_EXCLUSIVE
    override val bufferSizeFrames: Long = (sampleRate / 10).toLong().coerceAtLeast(1024L)

    @Volatile
    private var failure: String? = null
    private var lastFrames = 0L

    private val route = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            if (removed.any { it.id == deviceId }) {
                failure = "Audio output device disconnected"
            }
        }
    }

    init {
        manager.registerAudioDeviceCallback(route, Handler(Looper.getMainLooper()))
    }

    override fun write(buffer: ByteBuffer): Int {
        val count = call {
            val res = OrcaRustAudio.nativeAAudioWrite(handle, buffer, buffer.position(), minOf(buffer.remaining(), MAX_WRITE))
            if (res < 0) throw IllegalStateException("AAudio exclusive write failed")
            res
        }
        buffer.position(buffer.position() + count)
        return count
    }

    override fun play() = call { OrcaRustAudio.nativeAAudioSetPlaying(handle, true) }

    override fun pause() = call { OrcaRustAudio.nativeAAudioSetPlaying(handle, false) }

    override fun flush() {
        call { OrcaRustAudio.nativeAAudioFlush(handle) }
        lastFrames = 0
    }

    override fun stop() = Unit

    override fun playedFrames(): Long {
        if (handle == 0L || failure != null || !OrcaRustAudio.isLoaded) return lastFrames
        lastFrames = maxOf(lastFrames, runCatching { OrcaRustAudio.nativeAAudioFrames(handle) }.getOrDefault(lastFrames))
        return lastFrames
    }

    override fun release() {
        runCatching { manager.unregisterAudioDeviceCallback(route) }
        if (handle != 0L && OrcaRustAudio.isLoaded) {
            OrcaRustAudio.nativeAAudioClose(handle)
        }
        handle = 0
    }

    private inline fun <T> call(block: () -> T): T {
        failure?.let { throw BitPerfectTransportException(it) }
        return try {
            block()
        } catch (error: IllegalStateException) {
            failure = error.message ?: "AAudio exclusive output failed"
            throw BitPerfectTransportException(failure!!, error)
        }
    }

    companion object {
        private const val MAX_WRITE = 262_144

        fun open(
            manager: AudioManager,
            rate: Int,
            channels: Int,
            sourceBits: Int,
        ): ExclusiveTransport {
            if (!OrcaRustAudio.isLoaded) throw BitPerfectTransportException("rust_core_unloaded")
            val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val targetDevice = outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
            } ?: throw BitPerfectTransportException("no_exclusive_hardware_route")

            val handle = OrcaRustAudio.nativeAAudioOpen(rate, channels, sourceBits, targetDevice.id)
            if (handle == 0L) throw BitPerfectTransportException("aaudio_exclusive_refused")
            val actualBits = OrcaRustAudio.nativeAAudioOutputBits(handle).takeIf { it > 0 } ?: sourceBits
            val name = targetDevice.productName?.toString()?.takeIf { it.isNotBlank() } ?: "AAudio Exclusive"
            return ExclusiveTransport(
                manager = manager,
                handle = handle,
                sampleRate = rate,
                channelCount = channels,
                outputBits = actualBits,
                deviceName = name,
                deviceId = targetDevice.id,
            )
        }
    }
}
