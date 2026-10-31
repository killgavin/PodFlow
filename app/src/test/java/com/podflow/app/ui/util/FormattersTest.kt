package com.podflow.app.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {

    @Test
    fun `clock shows minutes and hours`() {
        assertEquals("0:00", Formatters.clock(0))
        assertEquals("0:05", Formatters.clock(5_000))
        assertEquals("12:34", Formatters.clock(754_000))
        assertEquals("1:02:03", Formatters.clock(3_723_000))
    }

    @Test
    fun `clock clamps negative values`() {
        assertEquals("0:00", Formatters.clock(-5_000))
    }

    @Test
    fun `duration hides unknown values`() {
        assertEquals("", Formatters.duration(null))
        assertEquals("", Formatters.duration(0))
        assertEquals("30:00", Formatters.duration(1_800_000))
    }

    @Test
    fun `bytes uses readable units`() {
        assertEquals("0 MB", Formatters.bytes(0))
        assertEquals("512 KB", Formatters.bytes(512 * 1024L))
        assertEquals("5 MB", Formatters.bytes(5 * 1024L * 1024L))
        assertEquals("1.5 GB", Formatters.bytes((1.5 * 1024 * 1024 * 1024).toLong()))
    }
}
