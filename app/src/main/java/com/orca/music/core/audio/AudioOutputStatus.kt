package com.orca.music.core.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Live audio pipeline status published from the playback sink for Settings and Diagnostics UI.
 */
object AudioOutputStatus {

    data class Snapshot(
        val outputExact: Boolean = false,
        val outputExactDetail: String? = null,
        val hardwareBitPerfect: Boolean = false,
        val hardwareBitPerfectDetail: String? = null,
        val decoderOutputEncoding: String? = null,
        val dspFormat: String = "32-bit Float PCM",
        val dspAvailable: Boolean = true,
        val mixerModeLabel: String = "Rust Parametric EQ / DSP Mode",
        val sinkDeviceName: String = "Android AudioTrack",
        val sinkSampleRateHz: Int = 48_000,
        val activePeqLabel: String = "Flat Reference",
        val usbVolumeDb: Double? = null,
        val usbVolumeMinDb: Double? = null,
        val usbVolumeMaxDb: Double? = null,
        val usbVolumeSupported: Boolean = false,
    )

    private val _current = MutableStateFlow(Snapshot())
    val current: StateFlow<Snapshot> = _current.asStateFlow()

    fun publishOutputExactness(exact: Boolean, detail: String?) {
        _current.update { it.copy(outputExact = exact, outputExactDetail = detail) }
    }

    fun publishHardwareBitPerfect(active: Boolean, detail: String?) {
        _current.update { it.copy(hardwareBitPerfect = active, hardwareBitPerfectDetail = detail) }
    }

    fun publishDsp(decoderOutputEncoding: String?, dspFormat: String, dspAvailable: Boolean) {
        _current.update {
            it.copy(
                decoderOutputEncoding = decoderOutputEncoding,
                dspFormat = dspFormat,
                dspAvailable = dspAvailable,
            )
        }
    }

    fun publishPipelineSummary(
        mixerModeLabel: String,
        sinkDeviceName: String,
        sinkSampleRateHz: Int,
        activePeqLabel: String,
        usbVolumeDb: Double? = _current.value.usbVolumeDb,
        usbVolumeMinDb: Double? = _current.value.usbVolumeMinDb,
        usbVolumeMaxDb: Double? = _current.value.usbVolumeMaxDb,
        usbVolumeSupported: Boolean = _current.value.usbVolumeSupported,
    ) {
        _current.update {
            it.copy(
                mixerModeLabel = mixerModeLabel,
                sinkDeviceName = sinkDeviceName,
                sinkSampleRateHz = sinkSampleRateHz,
                activePeqLabel = activePeqLabel,
                usbVolumeDb = usbVolumeDb,
                usbVolumeMinDb = usbVolumeMinDb,
                usbVolumeMaxDb = usbVolumeMaxDb,
                usbVolumeSupported = usbVolumeSupported,
            )
        }
    }

    fun publishUsbVolume(
        currentDb: Double?,
        minDb: Double?,
        maxDb: Double?,
        supported: Boolean,
    ) {
        _current.update {
            it.copy(
                usbVolumeDb = currentDb,
                usbVolumeMinDb = minDb,
                usbVolumeMaxDb = maxDb,
                usbVolumeSupported = supported,
            )
        }
    }

    fun publishActivePeq(label: String) {
        _current.update { it.copy(activePeqLabel = label) }
    }
}
