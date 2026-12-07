package com.riyadm.tellybari.core.playback

import android.app.ActivityManager
import android.content.Context

/**
 * Low-RAM detection shared by the playback engine (buffer caps) and the app (image caches).
 *
 * Cheap TV sticks and boxes often have 1 GB of RAM, of which the system leaves a few hundred megabytes to apps.
 * On those devices TellyBari keeps less media and fewer decoded logos in memory (docs/performance.md).
 */
object DeviceMemory {
    /** Devices with less physical memory than this count as low-RAM (1.5 GiB: catches 1 GB boxes, not 2 GB ones). */
    const val LOW_RAM_TOTAL_BYTES: Long = 1536L * 1024 * 1024

    /** A per-app heap limit at or below this (MB) counts as low-RAM. */
    const val LOW_RAM_MEMORY_CLASS_MB: Int = 128

    /** Reads the system's view of this device. Never throws; unknown values count as "not low-RAM". */
    fun isLowRam(context: Context): Boolean {
        val am = context.getSystemService(ActivityManager::class.java) ?: return false
        return try {
            val info = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
            isLowRam(isLowRamDevice = am.isLowRamDevice, memoryClassMb = am.memoryClass, totalMemBytes = info.totalMem)
        } catch (_: RuntimeException) {
            false
        }
    }

    /**
     * True when Android itself declares a low-RAM device (`ro.config.low_ram`), when the per-app heap is small, or when
     * the device has less than [LOW_RAM_TOTAL_BYTES] of RAM. Values <= 0 mean "unknown" and are ignored.
     */
    fun isLowRam(isLowRamDevice: Boolean, memoryClassMb: Int, totalMemBytes: Long): Boolean =
        isLowRamDevice ||
            (memoryClassMb in 1..LOW_RAM_MEMORY_CLASS_MB) ||
            (totalMemBytes in 1 until LOW_RAM_TOTAL_BYTES)
}
