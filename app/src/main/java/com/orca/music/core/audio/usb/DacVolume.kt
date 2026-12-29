package com.orca.music.core.audio.usb

import android.media.AudioManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Hardware USB DAC Feature Unit volume state and step control (fine-grained attenuation
 * without touching PCM samples). Active whenever a direct UAC transport with a writable
 * Feature Unit is open.
 */
object DacVolume {

    const val STEPS = 32
    private const val FLOOR_DB = -72.0

    private val _level = MutableStateFlow<Float?>(null)
    val level: StateFlow<Float?> = _level.asStateFlow()

    private val _currentDb = MutableStateFlow<Double?>(null)
    val currentDb: StateFlow<Double?> = _currentDb.asStateFlow()

    private val _minDb = MutableStateFlow<Double?>(null)
    val minDb: StateFlow<Double?> = _minDb.asStateFlow()

    private val _maxDb = MutableStateFlow<Double?>(null)
    val maxDb: StateFlow<Double?> = _maxDb.asStateFlow()

    private val _deviceName = MutableStateFlow<String?>(null)
    val deviceName: StateFlow<String?> = _deviceName.asStateFlow()

    @Volatile
    private var activeTransport: UsbDirectTransport? = null
    private var snapshot: UsbVolume.Snapshot? = null

    @Synchronized
    internal fun attach(transport: UsbDirectTransport?) {
        activeTransport = transport
        val snap = transport?.volume
        snapshot = snap
        _deviceName.value = transport?.deviceName?.takeIf { snap?.available == true }
        publishSnapshot(snap)
    }

    @Synchronized
    internal fun onSnapshot(value: UsbVolume.Snapshot?) {
        snapshot = value
        publishSnapshot(value)
    }

    private fun publishSnapshot(value: UsbVolume.Snapshot?) {
        if (value == null || !value.available) {
            _level.value = null
            _currentDb.value = null
            _minDb.value = null
            _maxDb.value = null
            return
        }
        _minDb.value = value.minDb
        _maxDb.value = value.maxDb
        _currentDb.value = value.currentDb
        _level.value = fractionOf(value)
    }

    @Synchronized
    fun set(fraction: Float) {
        val vol = snapshot?.takeIf { it.available } ?: return
        val transport = activeTransport ?: return
        val clamped = fraction.coerceIn(0f, 1f)
        val db = dbOf(vol, clamped)
        runCatching { transport.setVolume(db) }
            .onSuccess { updated ->
                snapshot = updated
                publishSnapshot(updated)
            }
    }

    @Synchronized
    fun setDb(db: Double) {
        val vol = snapshot?.takeIf { it.available } ?: return
        val transport = activeTransport ?: return
        val target = db.coerceIn(vol.minDb, vol.maxDb)
        runCatching { transport.setVolume(target) }
            .onSuccess { updated ->
                snapshot = updated
                publishSnapshot(updated)
            }
    }

    @Synchronized
    fun stepDb(deltaDb: Double): Boolean {
        val current = _currentDb.value ?: return false
        setDb(current + deltaDb)
        return true
    }

    @Synchronized
    fun step(direction: Int): Boolean {
        val current = _level.value ?: return false
        val next = ((Math.round(current * STEPS) + direction).coerceIn(0, STEPS)).toFloat() / STEPS
        if (next == current) return false
        set(next)
        return true
    }

    @Synchronized
    fun syncWithSystemVolume(audioManager: AudioManager?) {
        val vol = snapshot?.takeIf { it.available } ?: return
        val transport = activeTransport ?: return
        val am = audioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        val fraction = cur.toFloat() / max.toFloat()
        val targetDb = UsbVolume.Volume.targetDbForFraction(vol.minDb, vol.maxDb, fraction)
        runCatching { transport.setVolume(targetDb) }
            .onSuccess { updated ->
                snapshot = updated
                publishSnapshot(updated)
            }
    }

    internal fun fractionOf(volume: UsbVolume.Snapshot): Float {
        val floor = maxOf(volume.minDb, FLOOR_DB)
        if (volume.maxDb <= floor || volume.currentDb <= floor) return 0f
        return ((volume.currentDb - floor) / (volume.maxDb - floor)).toFloat().coerceIn(0f, 1f)
    }

    internal fun dbOf(volume: UsbVolume.Snapshot, fraction: Float): Double {
        if (fraction <= 0f) return volume.minDb
        val floor = maxOf(volume.minDb, FLOOR_DB)
        return floor + fraction * (volume.maxDb - floor)
    }
}
