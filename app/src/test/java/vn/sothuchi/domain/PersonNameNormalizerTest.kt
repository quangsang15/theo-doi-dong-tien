package vn.sothuchi.domain

import java.text.Normalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonNameNormalizerTest {

    private fun accepted(raw: String): String {
        val result = PersonNameNormalizer.normalize(raw)
        assertTrue("expected accepted for [$raw] but was $result", result is PersonNameNormalization.Accepted)
        return (result as PersonNameNormalization.Accepted).name
    }

    private fun rejectedReason(raw: String?): PersonNameNormalization.RejectionReason {
        val result = PersonNameNormalizer.normalize(raw)
        assertTrue("expected rejected for [$raw] but was $result", result is PersonNameNormalization.Rejected)
        return (result as PersonNameNormalization.Rejected).reason
    }

    @Test
    fun trimsAndCollapsesWhitespaceTabAndNewlines() {
        assertEquals("Nguyễn Văn A", accepted("  Nguyễn\tVăn\nA  "))
        assertEquals("syn name", accepted("syn\r\nname"))
        assertEquals("A B", accepted("A\u00A0B"))
    }

    @Test
    fun nfcNormalizationMakesComposedAndDecomposedNamesEqual() {
        val composed = "Nguyễn Văn Ánh"
        val decomposed = Normalizer.normalize(composed, Normalizer.Form.NFD)
        assertEquals(composed, accepted(composed))
        assertEquals(composed, accepted(decomposed))
        assertEquals(accepted(composed), accepted(decomposed))
    }

    @Test
    fun blankOrNullOrWhitespaceOnlyIsEmpty() {
        assertEquals(PersonNameNormalization.RejectionReason.EMPTY, rejectedReason(null))
        assertEquals(PersonNameNormalization.RejectionReason.EMPTY, rejectedReason(""))
        assertEquals(PersonNameNormalization.RejectionReason.EMPTY, rejectedReason("   \t\n "))
    }

    @Test
    fun lengthBoundaryIsEightyCharacters() {
        val eighty = "ă".repeat(80)
        assertEquals(eighty, accepted(eighty))
        val eightyOne = "ă".repeat(81)
        assertEquals(PersonNameNormalization.RejectionReason.TOO_LONG, rejectedReason(eightyOne))
    }

    @Test
    fun controlCharactersAreRejectedAndUnicodeIsAccepted() {
        assertEquals(PersonNameNormalization.RejectionReason.INVALID_CHARACTER, rejectedReason("bad\u0000name"))
        assertEquals(PersonNameNormalization.RejectionReason.INVALID_CHARACTER, rejectedReason("bad\u0007name"))
        assertEquals("Trần Thị Bích 🍀", accepted("Trần Thị Bích 🍀"))
    }

    @Test
    fun normalizationIsIdempotent() {
        val once = accepted("  Lê   Văn   Bình ")
        assertEquals(once, accepted(once))
    }
}
