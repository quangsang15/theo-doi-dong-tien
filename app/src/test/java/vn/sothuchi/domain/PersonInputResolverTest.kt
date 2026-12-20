package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonInputResolverTest {

    private fun person(
        id: Long,
        name: String,
        receivable: Long = 0L,
        payable: Long = 0L,
    ) = PersonDebt(personId = id, name = name, receivableVnd = receivable, payableVnd = payable)

    private val debts = listOf(
        person(1L, "Nguyễn Văn A", receivable = 500_000L, payable = 0L),
        person(2L, "Trần B", receivable = 0L, payable = 300_000L),
        person(3L, "Lê Văn C", receivable = 0L, payable = 0L),
    )

    @Test
    fun blankNullAndWhitespaceAreMissing() {
        assertEquals(
            PersonInputResolution.Invalid(PersonInputError.MISSING),
            PersonInputResolver.resolve(null, debts, true),
        )
        assertEquals(
            PersonInputResolution.Invalid(PersonInputError.MISSING),
            PersonInputResolver.resolve("   \t\n ", debts, true),
        )
        assertEquals(
            PersonInputResolution.Invalid(PersonInputError.MISSING),
            PersonInputResolver.resolve("", debts, false),
        )
    }

    @Test
    fun normalizedMatchingTrimsCollapsesWhitespaceAndNfc() {
        assertEquals(
            PersonInputResolution.Existing(debts[0]),
            PersonInputResolver.resolve("  Nguyễn   Văn\tA ", debts, false),
        )
        val decomposed = "Nguye\u0302\u0303n Va\u0306n A"
        assertEquals(
            PersonInputResolution.Existing(debts[0]),
            PersonInputResolver.resolve(decomposed, debts, false),
        )
    }

    @Test
    fun matchingIsCaseSensitive() {
        assertEquals(
            PersonInputResolution.New("nguyễn văn a"),
            PersonInputResolver.resolve("nguyễn văn a", debts, true),
        )
        assertEquals(
            PersonInputResolution.Invalid(PersonInputError.NEW_PERSON_NOT_ALLOWED),
            PersonInputResolver.resolve("nguyễn văn a", debts, false),
        )
    }

    @Test
    fun newPersonAllowedOrNotAndInvalidNames() {
        assertEquals(
            PersonInputResolution.New("Người Mới"),
            PersonInputResolver.resolve("  Người   Mới ", debts, true),
        )
        assertEquals(
            PersonInputResolution.Invalid(PersonInputError.NEW_PERSON_NOT_ALLOWED),
            PersonInputResolver.resolve("Người Mới", debts, false),
        )
        assertEquals(
            PersonInputResolution.Invalid(PersonInputError.INVALID_NAME),
            PersonInputResolver.resolve("a".repeat(81), debts, true),
        )
        assertEquals(
            PersonInputResolution.Invalid(PersonInputError.INVALID_NAME),
            PersonInputResolver.resolve("bad\u0000name", debts, true),
        )
    }

    @Test
    fun existingPersonWithZeroRemainingStillMatches() {
        assertEquals(
            PersonInputResolution.Existing(debts[2]),
            PersonInputResolver.resolve("Lê Văn C", debts, false),
        )
    }

    @Test
    fun suggestionsFilterByKindAndNormalizedContains() {
        assertEquals(listOf(debts[0]), PersonInputResolver.eligibleForKind(LedgerKind.DEBT_COLLECT, debts))
        assertEquals(listOf(debts[1]), PersonInputResolver.eligibleForKind(LedgerKind.DEBT_REPAY, debts))
        assertEquals(debts, PersonInputResolver.eligibleForKind(LedgerKind.DEBT_LENDING, debts))
        assertEquals(debts, PersonInputResolver.eligibleForKind(LedgerKind.DEBT_BORROWING, debts))
        assertTrue(PersonInputResolver.eligibleForKind(LedgerKind.INCOME, debts).isEmpty())

        assertEquals(
            listOf(debts[0]),
            PersonInputResolver.suggestions(LedgerKind.DEBT_LENDING, "  Nguyễn  Văn ", debts),
        )
        assertEquals(
            emptyList<PersonDebt>(),
            PersonInputResolver.suggestions(LedgerKind.DEBT_LENDING, "văn", debts),
        )
        assertEquals(debts, PersonInputResolver.suggestions(LedgerKind.DEBT_BORROWING, "   ", debts))
        assertEquals(
            listOf(debts[1]),
            PersonInputResolver.suggestions(LedgerKind.DEBT_REPAY, "Trần", debts),
        )
    }

    @Test
    fun projectionIsDirectionSpecificAndOverflowSafe() {
        assertEquals(700_000L, DebtProjection.remainingAfter(LedgerKind.DEBT_LENDING, debts[0], 200_000L))
        assertEquals(300_000L, DebtProjection.remainingAfter(LedgerKind.DEBT_COLLECT, debts[0], 200_000L))
        assertEquals(500_000L, DebtProjection.remainingAfter(LedgerKind.DEBT_BORROWING, debts[1], 200_000L))
        assertEquals(100_000L, DebtProjection.remainingAfter(LedgerKind.DEBT_REPAY, debts[1], 200_000L))
        assertEquals(null, DebtProjection.remainingAfter(LedgerKind.INCOME, debts[0], 200_000L))
        assertEquals(-100L, DebtProjection.remainingAfter(LedgerKind.DEBT_COLLECT, debts[0], 500_100L))

        assertTrue(DebtProjection.exceeds(LedgerKind.DEBT_COLLECT, debts[0], 500_001L))
        assertFalse(DebtProjection.exceeds(LedgerKind.DEBT_COLLECT, debts[0], 500_000L))
        assertTrue(DebtProjection.exceeds(LedgerKind.DEBT_COLLECT, debts[2], 1L))
        assertTrue(DebtProjection.exceeds(LedgerKind.DEBT_REPAY, debts[2], 1L))
        assertTrue(DebtProjection.exceeds(LedgerKind.DEBT_REPAY, debts[1], 300_001L))
        assertFalse(DebtProjection.exceeds(LedgerKind.DEBT_LENDING, debts[0], Long.MAX_VALUE))

        val hugeReceivable = person(9L, "Huge", receivable = Long.MAX_VALUE)
        assertEquals(null, DebtProjection.remainingAfter(LedgerKind.DEBT_LENDING, hugeReceivable, 1L))
        val hugePayable = person(10L, "Huge Payable", payable = Long.MAX_VALUE)
        assertEquals(null, DebtProjection.remainingAfter(LedgerKind.DEBT_BORROWING, hugePayable, 1L))
    }
}
