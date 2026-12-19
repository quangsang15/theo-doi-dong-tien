package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerKindTest {

    @Test
    fun allSevenKindsRoundTripStorageKey() {
        val expected = listOf(
            "INCOME",
            "EXPENSE",
            "TRANSFER",
            "DEBT_LENDING",
            "DEBT_BORROWING",
            "DEBT_COLLECT",
            "DEBT_REPAY",
        )
        assertEquals(expected, LedgerKind.entries.map { it.storageKey })
        for (kind in LedgerKind.entries) {
            assertEquals(kind, LedgerKind.fromStorageKey(kind.storageKey))
        }
    }

    @Test
    fun unknownStorageKeysAreRejected() {
        assertNull(LedgerKind.fromStorageKey(null))
        assertNull(LedgerKind.fromStorageKey(""))
        assertNull(LedgerKind.fromStorageKey("income"))
        assertNull(LedgerKind.fromStorageKey("UNKNOWN"))
    }

    @Test
    fun directionMatrixMatchesPlan() {
        assertEquals(setOf(Direction.IN), LedgerKind.INCOME.allowedDirections)
        assertEquals(setOf(Direction.OUT), LedgerKind.EXPENSE.allowedDirections)
        assertEquals(setOf(Direction.IN, Direction.OUT), LedgerKind.TRANSFER.allowedDirections)
        assertEquals(setOf(Direction.OUT), LedgerKind.DEBT_LENDING.allowedDirections)
        assertEquals(setOf(Direction.IN), LedgerKind.DEBT_BORROWING.allowedDirections)
        assertEquals(setOf(Direction.IN), LedgerKind.DEBT_COLLECT.allowedDirections)
        assertEquals(setOf(Direction.OUT), LedgerKind.DEBT_REPAY.allowedDirections)

        assertTrue(LedgerKind.INCOME.allows(Direction.IN))
        assertFalse(LedgerKind.INCOME.allows(Direction.OUT))
        assertTrue(LedgerKind.EXPENSE.allows(Direction.OUT))
        assertFalse(LedgerKind.EXPENSE.allows(Direction.IN))
        assertTrue(LedgerKind.DEBT_LENDING.allows(Direction.OUT))
        assertFalse(LedgerKind.DEBT_LENDING.allows(Direction.IN))
        assertTrue(LedgerKind.DEBT_BORROWING.allows(Direction.IN))
        assertFalse(LedgerKind.DEBT_BORROWING.allows(Direction.OUT))
        assertTrue(LedgerKind.DEBT_COLLECT.allows(Direction.IN))
        assertFalse(LedgerKind.DEBT_COLLECT.allows(Direction.OUT))
        assertTrue(LedgerKind.DEBT_REPAY.allows(Direction.OUT))
        assertFalse(LedgerKind.DEBT_REPAY.allows(Direction.IN))
    }

    @Test
    fun classificationHelpersMatchContract() {
        assertTrue(LedgerKind.INCOME.isIncome)
        assertFalse(LedgerKind.EXPENSE.isIncome)
        assertTrue(LedgerKind.EXPENSE.isExpense)
        assertFalse(LedgerKind.INCOME.isExpense)
        assertTrue(LedgerKind.TRANSFER.isTransfer)
        for (kind in LedgerKind.DEBT_KINDS) {
            assertTrue(kind.isDebt)
            assertFalse(kind.isEditableByGeneric)
            assertTrue(kind.fixedDirection != null)
        }
        assertFalse(LedgerKind.TRANSFER.isDebt)
        assertNull(LedgerKind.TRANSFER.fixedDirection)
        assertEquals(Direction.IN, LedgerKind.INCOME.fixedDirection)
        assertEquals(Direction.OUT, LedgerKind.EXPENSE.fixedDirection)
        assertTrue(LedgerKind.INCOME.isEditableByGeneric)
        assertTrue(LedgerKind.EXPENSE.isEditableByGeneric)
        assertFalse(LedgerKind.TRANSFER.isEditableByGeneric)
    }

    @Test
    fun legacyKindForDirectionMapsIncomeAndExpense() {
        assertEquals(LedgerKind.INCOME, LedgerKind.legacyKindFor(Direction.IN))
        assertEquals(LedgerKind.EXPENSE, LedgerKind.legacyKindFor(Direction.OUT))
    }
}
