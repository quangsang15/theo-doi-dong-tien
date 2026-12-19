package vn.sothuchi.domain

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebtTransferInputValidatorsTest {

    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    private val time = "19/12/2026 10:30"

    private fun invalidDebt(
        kind: LedgerKind? = LedgerKind.DEBT_LENDING,
        source: TransactionSource? = TransactionSource.VCB,
        rawAmount: String? = "100000",
        rawNote: String? = null,
        rawTime: String? = time,
        personId: Long? = null,
        newName: String? = "Nguyễn Văn A",
    ): DebtInputError {
        val result = DebtInputValidator.validate(kind, source, rawAmount, rawNote, rawTime, zone, personId, newName)
        assertTrue(result is DebtInputValidation.Invalid)
        return (result as DebtInputValidation.Invalid).error
    }

    private fun invalidTransfer(
        from: TransactionSource? = TransactionSource.VCB,
        to: TransactionSource? = TransactionSource.BIDV,
        rawAmount: String? = "100000",
        rawFee: String? = null,
        rawNote: String? = null,
        rawTime: String? = time,
    ): TransferInputError {
        val result = TransferInputValidator.validate(from, to, rawAmount, rawFee, rawNote, rawTime, zone)
        assertTrue(result is TransferInputValidation.Invalid)
        return (result as TransferInputValidation.Invalid).error
    }

    @Test
    fun debtValidatorAcceptsNewPersonOnlyForLendingAndBorrowing() {
        for (kind in listOf(LedgerKind.DEBT_LENDING, LedgerKind.DEBT_BORROWING)) {
            val result = DebtInputValidator.validate(
                kind, TransactionSource.BIDV, "1500000", "  syn note  ", time, zone, null, "  Nguyễn   Văn A ",
            )
            assertTrue(result is DebtInputValidation.Valid)
            val entry = (result as DebtInputValidation.Valid).entry
            assertEquals(kind, entry.kind)
            assertEquals(TransactionSource.BIDV, entry.source)
            assertEquals(1_500_000L, entry.amountVnd)
            assertEquals("syn note", entry.note)
            assertEquals("Nguyễn Văn A", entry.newPersonName)
            assertEquals(null, entry.existingPersonId)
        }
        for (kind in listOf(LedgerKind.DEBT_COLLECT, LedgerKind.DEBT_REPAY)) {
            val invalid = DebtInputValidator.validate(
                kind, TransactionSource.VCB, "100000", null, time, zone, null, "New Person",
            ) as DebtInputValidation.Invalid
            assertEquals(DebtInputError.NEW_PERSON_NOT_ALLOWED, invalid.error)
        }
    }

    @Test
    fun debtValidatorAcceptsExistingPersonAndSelectsKindAnyway() {
        val result = DebtInputValidator.validate(
            LedgerKind.DEBT_COLLECT, TransactionSource.ZALOPAY, "100000", null, time, zone, 7L, null,
        )
        assertTrue(result is DebtInputValidation.Valid)
        val entry = (result as DebtInputValidation.Valid).entry
        assertEquals(7L, entry.existingPersonId)
        assertEquals(null, entry.newPersonName)
    }

    @Test
    fun debtValidatorRejectsInvalidKindsPeopleAmountsNotesAndTimes() {
        assertEquals(DebtInputError.INVALID_KIND, invalidDebt(kind = LedgerKind.INCOME))
        assertEquals(DebtInputError.INVALID_KIND, invalidDebt(kind = null))
        assertEquals(DebtInputError.MISSING_ACCOUNT, invalidDebt(source = null))
        assertEquals(DebtInputError.INVALID_AMOUNT, invalidDebt(rawAmount = ""))
        assertEquals(DebtInputError.INVALID_AMOUNT, invalidDebt(rawAmount = "0"))
        assertEquals(DebtInputError.INVALID_AMOUNT, invalidDebt(rawAmount = "-5"))
        assertEquals(DebtInputError.INVALID_NOTE, invalidDebt(rawNote = "a".repeat(121)))
        assertEquals(DebtInputError.INVALID_NOTE, invalidDebt(rawNote = "bad\u0000"))
        assertEquals(DebtInputError.INVALID_TIME, invalidDebt(rawTime = "2026-12-19 10:30"))
        assertEquals(DebtInputError.INVALID_TIME, invalidDebt(rawTime = "31/02/2026 10:30"))
        assertEquals(DebtInputError.MISSING_PERSON, invalidDebt(personId = null, newName = "  "))
        assertEquals(DebtInputError.INVALID_PERSON_NAME, invalidDebt(newName = "a".repeat(81)))
        assertEquals(DebtInputError.INVALID_PERSON_NAME, invalidDebt(newName = "bad\u0000name"))
        assertEquals(DebtInputError.AMBIGUOUS_PERSON, invalidDebt(personId = 3L, newName = "Other"))
        assertEquals(DebtInputError.MISSING_PERSON, invalidDebt(kind = LedgerKind.DEBT_REPAY, personId = null, newName = null))
    }

    @Test
    fun transferValidatorAcceptsValidMinimalAndFullInputs() {
        val minimal = TransferInputValidator.validate(
            TransactionSource.VCB, TransactionSource.BIDV, "250000", "", null, time, zone,
        )
        assertTrue(minimal is TransferInputValidation.Valid)
        val minEntry = (minimal as TransferInputValidation.Valid).entry
        assertEquals(250_000L, minEntry.amountVnd)
        assertEquals(0L, minEntry.feeVnd)
        assertEquals(null, minEntry.note)

        val full = TransferInputValidator.validate(
            TransactionSource.VCB, TransactionSource.ZALOPAY, "250000", " 5500 ", "  syn  note ", time, zone,
        ) as TransferInputValidation.Valid
        assertEquals(5_500L, full.entry.feeVnd)
        assertEquals("syn note", full.entry.note)
        assertEquals(TransactionSource.ZALOPAY, full.entry.to)
    }

    @Test
    fun transferValidatorAcceptsZeroFeeAndRejectsInvalidInputs() {
        val zeroFee = TransferInputValidator.validate(
            TransactionSource.VCB, TransactionSource.BIDV, "1000", "0", null, time, zone,
        ) as TransferInputValidation.Valid
        assertEquals(0L, zeroFee.entry.feeVnd)

        assertEquals(TransferInputError.MISSING_ACCOUNT, invalidTransfer(from = null))
        assertEquals(TransferInputError.MISSING_ACCOUNT, invalidTransfer(to = null))
        assertEquals(TransferInputError.SAME_ACCOUNT, invalidTransfer(to = TransactionSource.VCB))
        assertEquals(TransferInputError.INVALID_AMOUNT, invalidTransfer(rawAmount = "0"))
        assertEquals(TransferInputError.INVALID_AMOUNT, invalidTransfer(rawAmount = "-1"))
        assertEquals(TransferInputError.INVALID_AMOUNT, invalidTransfer(rawAmount = "abc"))
        assertEquals(TransferInputError.INVALID_FEE, invalidTransfer(rawFee = "-1"))
        assertEquals(TransferInputError.INVALID_FEE, invalidTransfer(rawFee = "abc"))
        assertEquals(TransferInputError.INVALID_FEE, invalidTransfer(rawFee = "1.5"))
        assertEquals(TransferInputError.INVALID_NOTE, invalidTransfer(rawNote = "a".repeat(121)))
        assertEquals(TransferInputError.INVALID_NOTE, invalidTransfer(rawNote = "bad\u0001"))
        assertEquals(TransferInputError.INVALID_TIME, invalidTransfer(rawTime = "19/13/2026 10:30"))
    }
}
