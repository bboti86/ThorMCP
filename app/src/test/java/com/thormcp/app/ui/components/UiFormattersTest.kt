package com.thormcp.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class UiFormattersTest {

    @Test
    fun `formatByteSize formats B, KB, MB, and GB accurately`() {
        assertEquals("0 B", formatByteSize(0L))
        assertEquals("512 B", formatByteSize(512L))
        assertEquals("4 KB", formatByteSize(4_096L))
        assertEquals("1.5 MB", formatByteSize(1_572_864L))
        assertEquals("2.50 GB", formatByteSize(2_684_354_560L))
    }

    @Test
    fun `formatUptime formats HH MM SS cleanly`() {
        assertEquals("00:00:00", formatUptime(0L))
        assertEquals("00:01:05", formatUptime(65_000L))
        assertEquals("02:03:04", formatUptime(7_384_000L))
    }
}
