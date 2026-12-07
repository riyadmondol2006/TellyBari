package com.riyadm.tellybari.core.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceMemoryTest {
    private val gib = 1024L * 1024 * 1024

    @Test
    fun `system low-RAM flag wins`() {
        assertTrue(DeviceMemory.isLowRam(isLowRamDevice = true, memoryClassMb = 512, totalMemBytes = 8 * gib))
    }

    @Test
    fun `one gigabyte box is low-RAM`() {
        // The 1 GB test emulator reports ~988 MB total and a 192 MB heap.
        assertTrue(DeviceMemory.isLowRam(isLowRamDevice = false, memoryClassMb = 192, totalMemBytes = 988L * 1024 * 1024))
    }

    @Test
    fun `small app heap is low-RAM`() {
        assertTrue(DeviceMemory.isLowRam(isLowRamDevice = false, memoryClassMb = 128, totalMemBytes = 2 * gib))
    }

    @Test
    fun `two gigabyte TV and phones are not low-RAM`() {
        assertFalse(DeviceMemory.isLowRam(isLowRamDevice = false, memoryClassMb = 192, totalMemBytes = 2 * gib))
        assertFalse(DeviceMemory.isLowRam(isLowRamDevice = false, memoryClassMb = 256, totalMemBytes = 8 * gib))
    }

    @Test
    fun `unknown values do not make a device low-RAM`() {
        assertFalse(DeviceMemory.isLowRam(isLowRamDevice = false, memoryClassMb = 0, totalMemBytes = 0))
        assertFalse(DeviceMemory.isLowRam(isLowRamDevice = false, memoryClassMb = -1, totalMemBytes = -1))
    }
}
