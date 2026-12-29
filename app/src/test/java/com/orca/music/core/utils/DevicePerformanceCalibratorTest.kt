package com.orca.music.core.utils

import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicePerformanceCalibratorTest {

    @Test
    fun `classifyGpu identifies flagship, mid-range, and entry mobile GPUs`() {
        assertEquals(GpuTier.HIGH, DevicePerformanceCalibrator.classifyGpu("Adreno (TM) 735", "Qualcomm"))
        assertEquals(GpuTier.HIGH, DevicePerformanceCalibrator.classifyGpu("Adreno (TM) 750", "Qualcomm"))
        assertEquals(GpuTier.HIGH, DevicePerformanceCalibrator.classifyGpu("Immortalis-G720 MC12", "ARM"))

        assertEquals(GpuTier.MID, DevicePerformanceCalibrator.classifyGpu("Adreno (TM) 642L", "Qualcomm"))
        assertEquals(GpuTier.MID, DevicePerformanceCalibrator.classifyGpu("Mali-G68 MC4", "ARM"))

        assertEquals(GpuTier.ENTRY, DevicePerformanceCalibrator.classifyGpu("Adreno (TM) 610", "Qualcomm"))
        assertEquals(GpuTier.ENTRY, DevicePerformanceCalibrator.classifyGpu("Mali-G57 MC2", "ARM"))
        assertEquals(GpuTier.ENTRY, DevicePerformanceCalibrator.classifyGpu("PowerVR Rogue GE8320", "Imagination"))
    }

    @Test
    fun `classifyDeviceTier maps hardware profiles cleanly to LITE, BALANCED, and ULTRA`() {
        // Flagship 120Hz 12GB phone -> ULTRA
        assertEquals(
            DevicePerformanceTier.ULTRA,
            DevicePerformanceCalibrator.classifyDeviceTier(
                totalRamMb = 12_288L,
                cpuCores = 8,
                isLowRamDevice = false,
                gpuTier = GpuTier.HIGH,
                maxRefreshRateHz = 120f,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            ),
        )

        // Mid-range 6GB 90Hz phone -> BALANCED
        assertEquals(
            DevicePerformanceTier.BALANCED,
            DevicePerformanceCalibrator.classifyDeviceTier(
                totalRamMb = 6_144L,
                cpuCores = 8,
                isLowRamDevice = false,
                gpuTier = GpuTier.MID,
                maxRefreshRateHz = 90f,
                sdkInt = Build.VERSION_CODES.TIRAMISU,
            ),
        )

        // Budget 4GB or entry GPU -> LITE
        assertEquals(
            DevicePerformanceTier.LITE,
            DevicePerformanceCalibrator.classifyDeviceTier(
                totalRamMb = 4_096L,
                cpuCores = 8,
                isLowRamDevice = false,
                gpuTier = GpuTier.MID,
                maxRefreshRateHz = 90f,
                sdkInt = Build.VERSION_CODES.TIRAMISU,
            ),
        )
        assertEquals(
            DevicePerformanceTier.LITE,
            DevicePerformanceCalibrator.classifyDeviceTier(
                totalRamMb = 8_192L,
                cpuCores = 8,
                isLowRamDevice = false,
                gpuTier = GpuTier.ENTRY,
                maxRefreshRateHz = 90f,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            ),
        )
    }

    @Test
    fun `shouldRunInitialCalibration runs once per device and never overwrites across updates`() {
        val deviceSig = "Xiaomi|24069PC21I|peridot|SM8635|12288"
        val differentDeviceSig = "samsung|SM-A145F|a14|MT6769|4096"

        // First install -> calibrate once
        assertTrue(DevicePerformanceCalibrator.shouldRunInitialCalibration(false, null, deviceSig))

        // App updated on same device -> NEVER re-run calibration or overwrite settings
        assertFalse(DevicePerformanceCalibrator.shouldRunInitialCalibration(true, deviceSig, deviceSig))

        // Restored prefs onto different phone hardware -> re-calibrate cleanly for the new phone
        assertTrue(DevicePerformanceCalibrator.shouldRunInitialCalibration(true, deviceSig, differentDeviceSig))
    }

    @Test
    fun `PerformanceProfileSelection resolves auto and manual overrides cleanly`() {
        assertEquals(PerformanceProfileSelection.AUTO, PerformanceProfileSelection.fromName(null))
        assertEquals(PerformanceProfileSelection.AUTO, PerformanceProfileSelection.fromName("AUTO"))
        assertEquals(PerformanceProfileSelection.MANUAL_ULTRA, PerformanceProfileSelection.fromName("MANUAL_ULTRA"))
        assertEquals(PerformanceProfileSelection.MANUAL_BALANCED, PerformanceProfileSelection.fromName("MANUAL_BALANCED"))
        assertEquals(PerformanceProfileSelection.MANUAL_LITE, PerformanceProfileSelection.fromName("MANUAL_LITE"))
        assertEquals(null, PerformanceProfileSelection.AUTO.fixedTierOrNull())
        assertEquals(DevicePerformanceTier.ULTRA, PerformanceProfileSelection.MANUAL_ULTRA.fixedTierOrNull())
        assertEquals(DevicePerformanceTier.BALANCED, PerformanceProfileSelection.MANUAL_BALANCED.fixedTierOrNull())
        assertEquals(DevicePerformanceTier.LITE, PerformanceProfileSelection.MANUAL_LITE.fixedTierOrNull())
    }
}
