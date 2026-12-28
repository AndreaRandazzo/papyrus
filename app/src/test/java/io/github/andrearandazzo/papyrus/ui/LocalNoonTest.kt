package io.github.andrearandazzo.papyrus.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class LocalNoonTest {
    @Test
    fun isTheSameDayInLocalTimeAndInUtc() {
        val day = LocalDate.of(2027, 1, 2)
        for (name in listOf("Europe/Rome", "America/New_York", "America/Los_Angeles", "Asia/Tokyo", "UTC")) {
            val zone = ZoneId.of(name)
            val instant = Instant.ofEpochMilli(localNoon(day, zone))
            assertEquals(name, day, instant.atZone(zone).toLocalDate())
            assertEquals(name, day, instant.atZone(ZoneOffset.UTC).toLocalDate())
        }
    }
}
