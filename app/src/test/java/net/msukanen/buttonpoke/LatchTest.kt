package net.msukanen.buttonpoke

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LatchTest {
    @Test
    fun tapsOncePerAppearance() {
        val l = Latch()
        assertTrue(l.hit())
        assertFalse(l.hit())
        l.miss()
        assertTrue(l.hit())
    }
}
