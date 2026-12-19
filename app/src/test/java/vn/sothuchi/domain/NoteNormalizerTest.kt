package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteNormalizerTest {

    private fun accepted(raw: String?): String? {
        val result = NoteNormalizer.normalize(raw)
        assertTrue("expected accepted but was $result", result is NoteNormalization.Accepted)
        return (result as NoteNormalization.Accepted).note
    }

    private fun rejected(raw: String?): NoteNormalization.RejectionReason {
        val result = NoteNormalizer.normalize(raw)
        assertTrue("expected rejected but was $result", result is NoteNormalization.Rejected)
        return (result as NoteNormalization.Rejected).reason
    }

    @Test
    fun trimsSurroundingWhitespace() {
        assertEquals("Mua sắm", accepted("  Mua sắm  "))
    }

    @Test
    fun convertsNewlinesAndTabsToSingleSpace() {
        assertEquals("an uong ca phe", accepted("an uong\r\nca\tphe"))
    }

    @Test
    fun collapsesRepeatedWhitespace() {
        assertEquals("an uong", accepted("an    uong"))
    }

    @Test
    fun blankOrNullBecomesNull() {
        assertEquals(null, accepted(null))
        assertEquals(null, accepted(""))
        assertEquals(null, accepted("   \t\r\n  "))
    }

    @Test
    fun keepsNormalTextUnchanged() {
        assertEquals("Tra sua SYNTHETIC", accepted("Tra sua SYNTHETIC"))
    }

    @Test
    fun acceptsExactlyMaxLength() {
        val text = "a".repeat(NoteNormalizer.MAX_LENGTH)
        assertEquals(text, accepted(text))
    }

    @Test
    fun rejectsLongerThanMaxLength() {
        val text = "a".repeat(NoteNormalizer.MAX_LENGTH + 1)
        assertEquals(NoteNormalization.RejectionReason.TOO_LONG, rejected(text))
    }

    @Test
    fun rejectsControlCharacters() {
        assertEquals(NoteNormalization.RejectionReason.INVALID_CHARACTER, rejected("abc\u0000def"))
        assertEquals(NoteNormalization.RejectionReason.INVALID_CHARACTER, rejected("abc\u0007def"))
        assertEquals(NoteNormalization.RejectionReason.INVALID_CHARACTER, rejected("abc\u001Bdef"))
    }

    @Test
    fun normalizingTwiceIsStable() {
        val once = accepted("  an \n uong  ")
        val twice = accepted(once)
        assertEquals(once, twice)
    }
}
