package com.orca.music.core.audio.usb

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import com.orca.music.core.audio.rust.OrcaRustAudio
import java.nio.ByteBuffer

internal enum class BitPerfectDriver {
    USB_DIRECT,
    AAUDIO_EXCLUSIVE,
}

internal class BitPerfectTransportException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

internal interface BitPerfectTransport {
    val driver: BitPerfectDriver
    val deviceName: String
    val sampleRate: Int
    val channelCount: Int
    val outputBits: Int
    val validBits: Int get() = outputBits
    val bufferSizeFrames: Long

    fun write(buffer: ByteBuffer): Int
    fun play()
    fun pause()
    fun flush()
    fun stop()
    fun playedFrames(): Long
    fun release()
}

/**
 * Direct kernel UAC 1/2 isochronous transport driven by `rust-audio-core`.
 * Detaches Android's USB audio driver cleanly for the active playback session,
 * configures hardware clocking, and exposes USB Feature Unit hardware volume.
 */
internal class UsbDirectTransport private constructor(
    private val connection: UsbDeviceConnection,
    private var handle: Long,
    val usbDeviceId: Int,
    val usbVolumeKey: String?,
    override val deviceName: String,
    private val format: UsbDescriptors.OutputFormat,
    private val volumeControl: UsbVolume.Volume?,
) : BitPerfectTransport {

    override val driver = BitPerfectDriver.USB_DIRECT
    override val sampleRate = format.sampleRate
    override val channelCount = format.channels
    override val outputBits = format.subslot * 8
    override val validBits = format.bits
    override val bufferSizeFrames: Long =
        if (OrcaRustAudio.isLoaded) OrcaRustAudio.nativeUsbCapacity(handle).toLong() else 0L

    @Volatile
    private var failure: String? = null
    private var lastFrames = 0L

    private val control = UsbControl { input, request, value, index, data ->
        val reply = OrcaRustAudio.nativeUsbControl(handle, input, request, value, index, data)
        if (input) reply.copyInto(data)
    }

    val volume: UsbVolume.Snapshot? get() = volumeControl?.snapshot

    fun setVolume(db: Double): UsbVolume.Snapshot {
        val vol = volumeControl ?: throw IllegalStateException("USB hardware volume unavailable")
        val updated = synchronized(vol) { vol.set(control, db) }
        UsbDirectDevices.rememberVolume(usbDeviceId, usbVolumeKey, updated.currentDb)
        return updated
    }

    fun markDetached() {
        failure = "USB DAC disconnected"
    }

    override fun write(buffer: ByteBuffer): Int {
        val count = call {
            val res = OrcaRustAudio.nativeUsbWrite(handle, buffer, buffer.position(), minOf(buffer.remaining(), MAX_WRITE))
            if (res < 0) throw IllegalStateException("USB isochronous write failed")
            res
        }
        buffer.position(buffer.position() + count)
        return count
    }

    override fun play() = call { OrcaRustAudio.nativeUsbSetPlaying(handle, true) }

    override fun pause() = call { OrcaRustAudio.nativeUsbSetPlaying(handle, false) }

    override fun flush() {
        call { OrcaRustAudio.nativeUsbFlush(handle) }
        lastFrames = 0
    }

    override fun stop() = Unit

    override fun playedFrames(): Long {
        if (handle == 0L || failure != null || !OrcaRustAudio.isLoaded) return lastFrames
        lastFrames = maxOf(lastFrames, runCatching { OrcaRustAudio.nativeUsbFrames(handle) }.getOrDefault(lastFrames))
        return lastFrames
    }

    override fun release() {
        if (handle != 0L && failure == null && OrcaRustAudio.isLoaded) {
            volumeControl?.let { vol -> runCatching { synchronized(vol) { vol.restore(control) } } }
        }
        if (handle != 0L && OrcaRustAudio.isLoaded) {
            OrcaRustAudio.nativeUsbClose(handle)
        }
        handle = 0
        if (UsbDirectDevices.activeClaimedDeviceId == usbDeviceId) {
            UsbDirectDevices.activeClaimedDeviceId = null
        }
        runCatching { connection.close() }
    }

    private inline fun <T> call(block: () -> T): T {
        failure?.let { throw BitPerfectTransportException(it) }
        return try {
            block()
        } catch (error: IllegalStateException) {
            failure = error.message ?: "USB output failed"
            throw BitPerfectTransportException(failure!!, error)
        }
    }

    companion object {
        private const val MAX_WRITE = 256 * 1024
        private const val CANDIDATE_INTS = 17

        private fun encode(plans: List<UsbDescriptors.Plan>): IntArray = plans.flatMap { plan ->
            val a = plan.alternate
            val f = plan.format
            listOf(
                a.control, a.interface_, a.alternate, if (a.uac2) 1 else 0, a.clock,
                plan.data.address, plan.data.attributes, plan.data.maxPacket, plan.data.interval,
                if (plan.data.rateControl) 1 else 0,
                plan.feedback?.address ?: -1, plan.feedback?.maxPacket ?: 0,
                f.sampleRate, f.channels, f.subslot, f.bits, f.encoding.code,
            )
        }.toIntArray().also { require(it.size == plans.size * CANDIDATE_INTS) }

        fun open(
            manager: UsbManager,
            device: UsbDevice,
            rate: Int,
            channels: Int,
            sourceBits: Int,
            initialVolumeFraction: Float = 1f,
        ): UsbDirectTransport {
            if (!OrcaRustAudio.isLoaded) throw BitPerfectTransportException("rust_core_unloaded")
            val connection = manager.openDevice(device) ?: throw BitPerfectTransportException("cannot_open_usb")
            var handle = 0L
            try {
                val raw = connection.rawDescriptors ?: throw BitPerfectTransportException("no_descriptors")
                val plans = plans(raw, rate, channels, sourceBits)
                if (plans.isEmpty()) throw BitPerfectTransportException("format_unsupported")
                UsbDirectDevices.activeClaimedDeviceId = device.deviceId
                handle = OrcaRustAudio.nativeUsbOpen(connection.fileDescriptor, encode(plans))
                if (handle == 0L) throw BitPerfectTransportException("usb_open_failed")
                val chosenIndex = OrcaRustAudio.nativeUsbChosen(handle)
                if (chosenIndex !in plans.indices) throw BitPerfectTransportException("invalid_usb_plan")
                val plan = plans[chosenIndex]
                val opened = handle
                val control = UsbControl { input, request, value, index, data ->
                    val reply = OrcaRustAudio.nativeUsbControl(opened, input, request, value, index, data)
                    if (input) reply.copyInto(data)
                }
                val volume = UsbVolume.feature(raw, plan.alternate.control, plan.alternate.terminal, channels)
                    ?.let { feature -> runCatching { UsbVolume.Volume.open(control, feature, initialVolumeFraction) }.getOrNull() }
                val stableKey = runCatching {
                    UsbDirectDevices.stableKeyForSerial(device.serialNumber, device.vendorId, device.productId)
                }.getOrNull()
                return UsbDirectTransport(
                    connection = connection,
                    handle = handle,
                    usbDeviceId = device.deviceId,
                    usbVolumeKey = stableKey,
                    deviceName = device.productName?.takeIf { it.isNotBlank() } ?: "USB DAC",
                    format = plan.format,
                    volumeControl = volume,
                )
            } catch (error: Exception) {
                if (UsbDirectDevices.activeClaimedDeviceId == device.deviceId) {
                    UsbDirectDevices.activeClaimedDeviceId = null
                }
                if (handle != 0L && OrcaRustAudio.isLoaded) OrcaRustAudio.nativeUsbClose(handle)
                runCatching { connection.close() }
                throw error as? BitPerfectTransportException ?: BitPerfectTransportException("usb_unsupported", error)
            }
        }

        private fun plans(raw: ByteArray, rate: Int, channels: Int, sourceBits: Int): List<UsbDescriptors.Plan> {
            val device = try {
                UsbDescriptors.parse(raw)
            } catch (_: UsbDescriptors.MalformedDescriptorException) {
                return emptyList()
            }
            return UsbDescriptors.formats(device, rate, channels, sourceBits)
                .mapNotNull { (alternate, format) -> UsbDescriptors.plan(alternate, format) }
                .take(32)
        }
    }
}
