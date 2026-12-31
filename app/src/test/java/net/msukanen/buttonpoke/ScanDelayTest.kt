package net.msukanen.buttonpoke

import org.junit.Assert.assertEquals
import org.junit.Test

class ScanDelayTest {
    @Test
    fun slowOnlyWhenEnabledAndNotCharging() {
        assertEquals(700L, pickScanDelay(700, slowEnabled = false, slowMs = 2000, charging = false))
        assertEquals(700L, pickScanDelay(700, slowEnabled = true, slowMs = 2000, charging = true))
        assertEquals(2000L, pickScanDelay(700, slowEnabled = true, slowMs = 2000, charging = false))
    }
}
