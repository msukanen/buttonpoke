package net.msukanen.buttonpoke

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextPatternTest {
    @Test
    fun matchesInsideALabelIgnoringCase() {
        val r = TextPattern.compile("skip( ad)?")!!
        assertTrue(r.containsMatchIn("SKIP AD >"))
        assertFalse(r.containsMatchIn("Continue"))
    }

    @Test
    fun rejectsBrokenAndMatchEverythingPatterns() {
        for (bad in listOf("", "(", ".*", "a?")) assertNull(bad, TextPattern.compile(bad))
    }
}
