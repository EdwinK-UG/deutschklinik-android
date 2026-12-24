package com.deutschklinik.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IsoTest {
    @Test fun times() {
        assertEquals(1_795_342_272_345L, Iso.ms("2026-11-22T10:11:12.345678+00:00")); assertEquals("2026-11-22T10:11:12.345Z", Iso.text(1_795_342_272_345L))
        assertEquals(Iso.ms("2026-11-22T10:11:12Z"), Iso.ms("2026-11-22T13:11:12+03:00")); assertEquals(0L, Iso.ms("1970-01-01")); assertNull(Iso.ms("yesterday")); assertNull(Iso.ms(null))
        for (t in listOf(0L, 951_782_400_000L, 1_709_164_800_123L, 4_102_444_799_999L)) assertEquals(t, Iso.ms(Iso.text(t)))
    }
}
