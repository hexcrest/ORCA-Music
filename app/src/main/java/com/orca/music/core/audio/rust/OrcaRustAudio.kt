package com.orca.music.core.audio.rust

import android.util.Log
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer

enum class RustFilterType(val code: Int, val aboTag: String) {
    LOW_SHELF(0, "LSC"),
    PEAKING(1, "PK"),
    HIGH_SHELF(2, "HSC");

    companion object {
        fun fromCode(code: Int): RustFilterType = entries.firstOrNull { it.code == code } ?: PEAKING
        fun fromTag(tag: String): RustFilterType = when (tag.uppercase()) {
            "LSC", "LOW_SHELF", "LS" -> LOW_SHELF
            "HSC", "HIGH_SHELF", "HS" -> HIGH_SHELF
            else -> PEAKING
        }
    }
}

@Serializable
data class RustPeqBand(
    @SerialName("type") val filterTypeCode: Int = RustFilterType.PEAKING.code,
    val freqHz: Float = 1000f,
    val gainDb: Float = 0f,
    val q: Float = 1.41f,
) {
    val filterType: RustFilterType
        get() = RustFilterType.fromCode(filterTypeCode)
}

@Serializable
data class RustPeqPreset(
    val id: String = "custom",
    val brand: String = "Custom",
    val name: String = "Custom Preset",
    val preampDb: Float = 0f,
    val bands: List<RustPeqBand> = emptyList(),
    val isBuiltIn: Boolean = true,
)

@Serializable
private data class AutoEqParsePayload(
    val ok: Boolean = false,
    val preampDb: Float = 0f,
    val bands: List<RustPeqBand> = emptyList(),
)

/**
 * Direct JNI bridge to `liborca_audio_core.so` (`rust-audio-core/`).
 */
object OrcaRustAudio {
    private const val TAG = "OrcaRustAudio"
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    var isLoaded: Boolean = false
        private set

    init {
        isLoaded = try {
            System.loadLibrary("orca_audio_core")
            true
        } catch (t: Throwable) {
            runCatching { Log.e(TAG, "Failed to load liborca_audio_core.so", t) }
            false
        }
    }

    val builtinPresets: List<RustPeqPreset> by lazy {
        if (!isLoaded) {
            emptyList()
        } else {
            runCatching {
                json.decodeFromString<List<RustPeqPreset>>(nativeGetBuiltinPresetsJson())
                    .map { it.copy(isBuiltIn = true) }
            }.onFailure {
                Log.e(TAG, "Failed to parse built-in Rust PEQ presets", it)
            }.getOrDefault(emptyList())
        }
    }

    fun parseAutoEqTxt(rawTxt: String, fallbackName: String = "Imported AutoEQ"): RustPeqPreset? {
        if (!isLoaded || rawTxt.isBlank()) return null
        return runCatching {
            val payload = nativeParseAutoEqTxt(rawTxt)
            if (payload.isBlank() || payload == "null") return null
            val parsed = json.decodeFromString<AutoEqParsePayload>(payload)
            if (!parsed.ok || parsed.bands.isEmpty()) return null
            RustPeqPreset(
                id = "custom_${System.currentTimeMillis()}",
                brand = "Custom",
                name = fallbackName,
                preampDb = parsed.preampDb,
                bands = parsed.bands,
                isBuiltIn = false,
            )
        }.onFailure {
            Log.w(TAG, "AutoEQ parse failed: ${it.message}")
        }.getOrNull()
    }

    fun exportAutoEqTxt(preset: RustPeqPreset): String {
        if (!isLoaded || preset.bands.size < 10) return ""
        val padded = preset.bands.take(10)
        return nativeExportAutoEqTxt(
            name = preset.name,
            preampDb = preset.preampDb,
            types = IntArray(10) { padded[it].filterTypeCode },
            freqs = FloatArray(10) { padded[it].freqHz },
            gains = FloatArray(10) { padded[it].gainDb },
            qs = FloatArray(10) { padded[it].q },
        )
    }

    // ── PEQ / DSP Native Methods ───────────────────────────────────────────────
    external fun nativePeqCreate(sampleRate: Int, channels: Int): Long
    external fun nativePeqConfigure(handle: Long, sampleRate: Int, channels: Int)
    external fun nativePeqSetEnabled(handle: Long, enabled: Boolean)
    external fun nativePeqUpdateAll(
        handle: Long,
        preampDb: Float,
        types: IntArray,
        freqs: FloatArray,
        gains: FloatArray,
        qs: FloatArray,
    )
    external fun nativePeqProcessFloat(handle: Long, samples: FloatArray, sampleCount: Int)
    external fun nativePeqReset(handle: Long)
    external fun nativePeqDestroy(handle: Long)

    external fun nativeGetBuiltinPresetsJson(): String
    external fun nativeParseAutoEqTxt(rawTxt: String): String
    external fun nativeExportAutoEqTxt(
        name: String,
        preampDb: Float,
        types: IntArray,
        freqs: FloatArray,
        gains: FloatArray,
        qs: FloatArray,
    ): String

    // ── Direct USB UAC 1/2 Isochronous Transport ──────────────────────────────
    external fun nativeUsbOpen(fd: Int, candidates: IntArray): Long
    external fun nativeUsbChosen(handle: Long): Int
    external fun nativeUsbCapacity(handle: Long): Int
    external fun nativeUsbWrite(handle: Long, buffer: ByteBuffer, offset: Int, count: Int): Int
    external fun nativeUsbSetPlaying(handle: Long, playing: Boolean)
    external fun nativeUsbFlush(handle: Long)
    external fun nativeUsbFrames(handle: Long): Long
    external fun nativeUsbControl(
        handle: Long,
        input: Boolean,
        request: Int,
        value: Int,
        index: Int,
        data: ByteArray,
    ): ByteArray
    external fun nativeUsbClose(handle: Long)

    // ── Verified AAudio Exclusive Transport ────────────────────────────────────
    external fun nativeAAudioOpen(rate: Int, channels: Int, precisionBits: Int, deviceId: Int): Long
    external fun nativeAAudioOutputBits(handle: Long): Int
    external fun nativeAAudioWrite(handle: Long, buffer: ByteBuffer, offset: Int, count: Int): Int
    external fun nativeAAudioSetPlaying(handle: Long, playing: Boolean)
    external fun nativeAAudioFlush(handle: Long)
    external fun nativeAAudioFrames(handle: Long): Long
    external fun nativeAAudioClose(handle: Long)
}
