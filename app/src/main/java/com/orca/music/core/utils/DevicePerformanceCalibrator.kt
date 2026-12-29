package com.orca.music.core.utils

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.opengl.GLES20
import android.os.Build
import android.view.Display
import com.orca.music.core.data.local.TrackTransitionStyle
import com.orca.music.core.data.local.UserPreferencesManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import kotlin.math.roundToInt

enum class GpuTier(val label: String) {
    ENTRY("Entry GPU"),
    MID("Mid-Range GPU"),
    HIGH("Flagship GPU"),
}

enum class DevicePerformanceTier(val label: String, val summary: String) {
    ULTRA("Ultra Smooth", "Full glass blur, shaders & native max refresh rate"),
    BALANCED("Balanced Smooth", "Downscaled glass blur, fast slide transitions & max Hz"),
    LITE("Lite Smooth", "Static frosted UI, shaders off & maximum frame pacing"),
}

enum class PerformanceProfileSelection(val label: String, val description: String) {
    AUTO("Auto (Recommended)", "Detects CPU, RAM, GPU & Max Hz once for this device and locks across updates"),
    MANUAL_ULTRA("Manual · Ultra", "Full glass blur, dynamic shaders, lyrics blur & max refresh rate"),
    MANUAL_BALANCED("Manual · Balanced", "Downscaled fast blur, smooth slide transitions & max refresh rate"),
    MANUAL_LITE("Manual · Butter Smooth", "Blur & heavy shaders off for lag-free 60–144 FPS on every device");

    fun fixedTierOrNull(): DevicePerformanceTier? = when (this) {
        AUTO -> null
        MANUAL_ULTRA -> DevicePerformanceTier.ULTRA
        MANUAL_BALANCED -> DevicePerformanceTier.BALANCED
        MANUAL_LITE -> DevicePerformanceTier.LITE
    }

    companion object {
        fun fromName(raw: String?): PerformanceProfileSelection =
            entries.firstOrNull { it.name == raw } ?: AUTO
    }
}

data class DeviceHardwareProfile(
    val socModel: String,
    val cpuCores: Int,
    val totalRamMb: Long,
    val isLowRamDevice: Boolean,
    val gpuRenderer: String,
    val gpuVendor: String,
    val gpuTier: GpuTier,
    val maxRefreshRateHz: Float,
    val tier: DevicePerformanceTier,
    val deviceSignature: String,
    val calibratedOnce: Boolean,
) {
    val ramLabel: String
        get() = if (totalRamMb >= 1024L) {
            val gb = (totalRamMb / 1024.0).roundToInt().coerceAtLeast(1)
            "${gb} GB RAM"
        } else {
            "${totalRamMb} MB RAM"
        }

    val gpuSummary: String
        get() = gpuRenderer.takeIf { it.isNotBlank() && it != "Unknown" } ?: gpuTier.label
}

/**
 * Verifies the physical hardware of the current Android device (SoC/CPU, RAM, GPU, max display
 * refresh rate), classifies it into an optimal smoothness tier, locks maximum supported display
 * refresh rate, and applies lag-free defaults **once per device** so app updates never reset
 * this device's calibrated or user-customized settings.
 */
object DevicePerformanceCalibrator {

    private const val PROFILE_PREFS = "orca_device_profile"
    private const val KEY_CALIBRATION_DONE = "calibration_done"
    private const val KEY_CALIBRATED_SIGNATURE = "calibrated_signature"
    private const val KEY_CALIBRATED_TIER = "calibrated_tier"
    private const val KEY_SELECTION_MODE = "performance_selection_mode"
    private const val KEY_CACHED_GPU_RENDERER = "cached_gpu_renderer"
    private const val KEY_CACHED_GPU_VENDOR = "cached_gpu_vendor"
    private const val KEY_CACHED_MAX_HZ = "cached_max_hz"

    private val _profile = MutableStateFlow<DeviceHardwareProfile?>(null)
    val profile: StateFlow<DeviceHardwareProfile?> = _profile.asStateFlow()

    private val _selectionMode = MutableStateFlow(PerformanceProfileSelection.AUTO)
    val selectionMode: StateFlow<PerformanceProfileSelection> = _selectionMode.asStateFlow()

    private val _effectiveTier = MutableStateFlow(DevicePerformanceTier.BALANCED)
    val effectiveTier: StateFlow<DevicePerformanceTier> = _effectiveTier.asStateFlow()

    internal fun classifyGpu(renderer: String, vendor: String): GpuTier {
        val r = renderer.lowercase()
        val v = vendor.lowercase()
        if (r.isBlank() || r == "unknown") return GpuTier.MID
        if (r.contains("swiftshader") || r.contains("powervr") || r.contains("vivante") ||
            r.contains("mali-g31") || r.contains("mali-g52") || r.contains("mali-g57") ||
            r.contains("mali-t") || r.contains("mali-4") ||
            Regex("adreno\\s*(?:\\(tm\\)|)?\\s*(?:3\\d\\d|4\\d\\d|5\\d\\d|60\\d|61\\d)").containsMatchIn(r)
        ) {
            return GpuTier.ENTRY
        }
        if (r.contains("immortalis") || r.contains("xclipse 9") ||
            r.contains("mali-g710") || r.contains("mali-g715") || r.contains("mali-g720") ||
            Regex("adreno\\s*(?:\\(tm\\)|)?\\s*[789]\\d\\d").containsMatchIn(r) ||
            (v.contains("nvidia") || v.contains("apple"))
        ) {
            return GpuTier.HIGH
        }
        return GpuTier.MID
    }

    internal fun classifyDeviceTier(
        totalRamMb: Long,
        cpuCores: Int,
        isLowRamDevice: Boolean,
        gpuTier: GpuTier,
        maxRefreshRateHz: Float,
        sdkInt: Int,
    ): DevicePerformanceTier {
        if (isLowRamDevice || sdkInt <= Build.VERSION_CODES.R || totalRamMb in 1L..4_500L || cpuCores <= 4 || gpuTier == GpuTier.ENTRY) {
            return DevicePerformanceTier.LITE
        }
        if (totalRamMb >= 7_200L && cpuCores >= 8 && gpuTier == GpuTier.HIGH && maxRefreshRateHz >= 89f) {
            return DevicePerformanceTier.ULTRA
        }
        if (totalRamMb >= 10_000L && cpuCores >= 8 && gpuTier != GpuTier.ENTRY && maxRefreshRateHz >= 115f) {
            return DevicePerformanceTier.ULTRA
        }
        return DevicePerformanceTier.BALANCED
    }

    internal fun shouldRunInitialCalibration(
        alreadyCalibrated: Boolean,
        savedSignature: String?,
        currentSignature: String,
    ): Boolean {
        if (!alreadyCalibrated) return true
        return savedSignature.isNullOrBlank() || savedSignature != currentSignature
    }

    internal fun computeDeviceSignature(socModel: String, totalRamMb: Long): String {
        val roundedRam = ((totalRamMb + 255L) / 256L) * 256L
        return "${Build.MANUFACTURER}|${Build.MODEL}|${Build.BOARD}|$socModel|$roundedRam"
    }

    internal fun hazeInputScaleForCurrentTier(): Float = when (_effectiveTier.value) {
        DevicePerformanceTier.ULTRA -> 0.35f
        DevicePerformanceTier.BALANCED -> 0.22f
        DevicePerformanceTier.LITE -> 0.18f
    }

    fun inspectHardware(context: Context): DeviceHardwareProfile {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PROFILE_PREFS, Context.MODE_PRIVATE)

        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1024L)
        val isLowRam = am?.isLowRamDevice == true
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
                ?: "${Build.HARDWARE} (${Build.BOARD})"
        } else {
            "${Build.HARDWARE} (${Build.BOARD})"
        }

        val signature = computeDeviceSignature(socModel, totalRamMb)
        val savedSig = prefs.getString(KEY_CALIBRATED_SIGNATURE, null)

        var gpuRenderer = prefs.getString(KEY_CACHED_GPU_RENDERER, null).orEmpty()
        var gpuVendor = prefs.getString(KEY_CACHED_GPU_VENDOR, null).orEmpty()
        if (gpuRenderer.isBlank() || savedSig != signature) {
            val probed = probeGlesGpu()
            gpuRenderer = probed.first
            gpuVendor = probed.second
            prefs.edit()
                .putString(KEY_CACHED_GPU_RENDERER, gpuRenderer)
                .putString(KEY_CACHED_GPU_VENDOR, gpuVendor)
                .apply()
        }

        val gpuTier = classifyGpu(gpuRenderer, gpuVendor)
        val maxHz = detectMaxDisplayRefreshRate(app).also { hz ->
            prefs.edit().putFloat(KEY_CACHED_MAX_HZ, hz).apply()
        }

        val tier = classifyDeviceTier(
            totalRamMb = totalRamMb,
            cpuCores = cpuCores,
            isLowRamDevice = isLowRam,
            gpuTier = gpuTier,
            maxRefreshRateHz = maxHz,
            sdkInt = Build.VERSION.SDK_INT,
        )

        val done = prefs.getBoolean(KEY_CALIBRATION_DONE, false) && savedSig == signature
        return DeviceHardwareProfile(
            socModel = socModel,
            cpuCores = cpuCores,
            totalRamMb = totalRamMb,
            isLowRamDevice = isLowRam,
            gpuRenderer = gpuRenderer,
            gpuVendor = gpuVendor,
            gpuTier = gpuTier,
            maxRefreshRateHz = maxHz,
            tier = tier,
            deviceSignature = signature,
            calibratedOnce = done,
        ).also { _profile.value = it }
    }

    /**
     * Verifies device hardware and applies the optimal lag-free settings ONCE per physical device.
     * Across future app updates on the same device, saved settings are never overwritten.
     */
    fun calibrateOnceIfNeeded(
        context: Context,
        prefsManager: UserPreferencesManager,
    ): DeviceHardwareProfile {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PROFILE_PREFS, Context.MODE_PRIVATE)
        val hardware = inspectHardware(app)
        val alreadyDone = prefs.getBoolean(KEY_CALIBRATION_DONE, false)
        val savedSignature = prefs.getString(KEY_CALIBRATED_SIGNATURE, null)
        val selection = PerformanceProfileSelection.fromName(prefs.getString(KEY_SELECTION_MODE, null))
        _selectionMode.value = selection
        _effectiveTier.value = selection.fixedTierOrNull() ?: hardware.tier

        if (selection != PerformanceProfileSelection.AUTO) {
            return hardware
        }

        if (!shouldRunInitialCalibration(alreadyDone, savedSignature, hardware.deviceSignature)) {
            return hardware
        }

        applyTierSettings(app, prefsManager, hardware.tier)
        prefs.edit()
            .putBoolean(KEY_CALIBRATION_DONE, true)
            .putString(KEY_CALIBRATED_SIGNATURE, hardware.deviceSignature)
            .putString(KEY_CALIBRATED_TIER, hardware.tier.name)
            .apply()

        val updated = hardware.copy(calibratedOnce = true)
        _profile.value = updated
        OrcaLog.i(
            "DeviceCalibrator",
            "Calibrated ONCE for device=${hardware.deviceSignature}: tier=${hardware.tier.name}, " +
                "gpu=${hardware.gpuRenderer}, ram=${hardware.totalRamMb}MB, maxHz=${hardware.maxRefreshRateHz}",
        )
        return updated
    }

    /**
     * Switches between Automatic device calibration and Manual performance tiers, persisting
     * the choice cleanly across all app updates.
     */
    fun setPerformanceSelection(
        context: Context,
        prefsManager: UserPreferencesManager,
        selection: PerformanceProfileSelection,
    ): DeviceHardwareProfile {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PROFILE_PREFS, Context.MODE_PRIVATE)
        val hardware = inspectHardware(app)
        val targetTier = selection.fixedTierOrNull() ?: hardware.tier
        _selectionMode.value = selection
        _effectiveTier.value = targetTier
        applyTierSettings(app, prefsManager, targetTier)
        prefs.edit()
            .putString(KEY_SELECTION_MODE, selection.name)
            .putBoolean(KEY_CALIBRATION_DONE, true)
            .putString(KEY_CALIBRATED_SIGNATURE, hardware.deviceSignature)
            .putString(KEY_CALIBRATED_TIER, targetTier.name)
            .apply()
        return hardware.copy(calibratedOnce = true).also { _profile.value = it }
    }

    /**
     * Explicit user-triggered re-verification from Settings. Re-probes hardware and re-applies
     * the Auto preset for the current device.
     */
    fun reverifyAndApply(
        context: Context,
        prefsManager: UserPreferencesManager,
    ): DeviceHardwareProfile {
        val app = context.applicationContext
        app.getSharedPreferences(PROFILE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SELECTION_MODE, PerformanceProfileSelection.AUTO.name)
            .remove(KEY_CACHED_GPU_RENDERER)
            .remove(KEY_CACHED_GPU_VENDOR)
            .remove(KEY_CALIBRATION_DONE)
            .apply()
        _selectionMode.value = PerformanceProfileSelection.AUTO
        return calibrateOnceIfNeeded(app, prefsManager)
    }

    private fun applyTierSettings(
        context: Context,
        prefsManager: UserPreferencesManager,
        tier: DevicePerformanceTier,
    ) {
        when (tier) {
            DevicePerformanceTier.ULTRA -> {
                prefsManager.reducedEffects = false
                prefsManager.lyricsBlur = true
                prefsManager.trackTransitionStyle = TrackTransitionStyle.SKETCH
            }
            DevicePerformanceTier.BALANCED -> {
                prefsManager.reducedEffects = false
                prefsManager.lyricsBlur = false
                prefsManager.trackTransitionStyle = TrackTransitionStyle.CLASSIC
            }
            DevicePerformanceTier.LITE -> {
                prefsManager.reducedEffects = true
                prefsManager.lyricsBlur = false
                prefsManager.showCanvas = false
                prefsManager.trackTransitionStyle = TrackTransitionStyle.CLASSIC
            }
        }
        PerformanceMode.init(context)
    }

    /**
     * Requests the Android display compositor run at the highest refresh rate matching the
     * physical resolution (e.g., 120 Hz / 144 Hz / 90 Hz instead of OS-throttled 60 Hz).
     */
    fun applyMaxRefreshRate(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        runCatching {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display
            } else {
                @Suppress("DEPRECATION")
                activity.windowManager.defaultDisplay
            } ?: return
            val currentMode = display.mode ?: return
            val bestMode = display.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
                ?: display.supportedModes.maxByOrNull { it.refreshRate }
                ?: return
            val lp = activity.window.attributes
            if (lp.preferredDisplayModeId != bestMode.modeId) {
                lp.preferredDisplayModeId = bestMode.modeId
                activity.window.attributes = lp
            }
        }
    }

    private fun detectMaxDisplayRefreshRate(context: Context): Float {
        return runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            if (display != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val cur = display.mode
                val maxMatching = display.supportedModes
                    .filter { cur == null || (it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight) }
                    .maxOfOrNull { it.refreshRate }
                maxMatching ?: display.refreshRate
            } else {
                display?.refreshRate ?: 60f
            }
        }.getOrDefault(60f)
    }

    private fun probeGlesGpu(): Pair<String, String> {
        return runCatching {
            val egl = EGLContext.getEGL() as? EGL10 ?: return "Unknown" to "Unknown"
            val display = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
            if (display === EGL10.EGL_NO_DISPLAY) return "Unknown" to "Unknown"
            val version = IntArray(2)
            if (!egl.eglInitialize(display, version)) return "Unknown" to "Unknown"
            var surface: javax.microedition.khronos.egl.EGLSurface = EGL10.EGL_NO_SURFACE
            var context: EGLContext = EGL10.EGL_NO_CONTEXT
            try {
                val configAttr = intArrayOf(
                    EGL10.EGL_RENDERABLE_TYPE, 4, // EGL_OPENGL_ES2_BIT
                    EGL10.EGL_SURFACE_TYPE, EGL10.EGL_PBUFFER_BIT,
                    EGL10.EGL_RED_SIZE, 8,
                    EGL10.EGL_GREEN_SIZE, 8,
                    EGL10.EGL_BLUE_SIZE, 8,
                    EGL10.EGL_NONE,
                )
                val configs = arrayOfNulls<EGLConfig>(1)
                val numConfig = IntArray(1)
                if (!egl.eglChooseConfig(display, configAttr, configs, 1, numConfig) || numConfig[0] <= 0) {
                    return "Unknown" to "Unknown"
                }
                val ctxAttr = intArrayOf(0x3098 /* EGL_CONTEXT_CLIENT_VERSION */, 2, EGL10.EGL_NONE)
                context = egl.eglCreateContext(display, configs[0], EGL10.EGL_NO_CONTEXT, ctxAttr)
                if (context === EGL10.EGL_NO_CONTEXT) return "Unknown" to "Unknown"
                val surfAttr = intArrayOf(EGL10.EGL_WIDTH, 1, EGL10.EGL_HEIGHT, 1, EGL10.EGL_NONE)
                surface = egl.eglCreatePbufferSurface(display, configs[0], surfAttr)
                if (surface === EGL10.EGL_NO_SURFACE) return "Unknown" to "Unknown"
                if (!egl.eglMakeCurrent(display, surface, surface, context)) return "Unknown" to "Unknown"
                val renderer = GLES20.glGetString(GLES20.GL_RENDERER)?.trim().orEmpty().ifEmpty { "Unknown" }
                val vendor = GLES20.glGetString(GLES20.GL_VENDOR)?.trim().orEmpty().ifEmpty { "Unknown" }
                renderer to vendor
            } finally {
                egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)
                if (surface !== EGL10.EGL_NO_SURFACE) egl.eglDestroySurface(display, surface)
                if (context !== EGL10.EGL_NO_CONTEXT) egl.eglDestroyContext(display, context)
                egl.eglTerminate(display)
            }
        }.getOrDefault("Unknown" to "Unknown")
    }
}
