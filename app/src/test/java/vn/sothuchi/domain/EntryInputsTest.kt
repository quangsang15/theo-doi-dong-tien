package vn.sothuchi.domain

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryInputsTest {

    private val utc: ZoneId = ZoneId.of("UTC")
    private val hcm: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")

    @Test
    fun basicCategoriesExposeExactlySixFixedKeys() {
        assertEquals(
            listOf("FOOD", "TRANSPORT", "SHOPPING", "BILL", "SALARY", "OTHER"),
            BasicCategory.entries.map { it.storageKey },
        )
        assertEquals(6, BasicCategory.entries.size)
        BasicCategory.entries.forEach { assertEquals(it, BasicCategory.fromStorageKey(it.storageKey)) }
        assertNull(BasicCategory.fromStorageKey(null))
        assertNull(BasicCategory.fromStorageKey("UNKNOWN"))
        assertNull(BasicCategory.fromStorageKey("food"))
    }

    @Test
    fun amountInputAcceptsPositiveVndFormats() {
        assertEquals(120_000L, (AmountInput.parse("120000") as AmountParseResult.Valid).valueVnd)
        assertEquals(120_000L, (AmountInput.parse("120.000") as AmountParseResult.Valid).valueVnd)
        assertEquals(120_000L, (AmountInput.parse("120,000 đ") as AmountParseResult.Valid).valueVnd)
        assertEquals(2_500_000_000L, (AmountInput.parse(" 2.500.000.000 VND ") as AmountParseResult.Valid).valueVnd)
        assertEquals(5_000L, (AmountInput.parse("+5000") as AmountParseResult.Valid).valueVnd)
    }

    @Test
    fun amountInputRejectsBlankZeroNegativeInvalidAndOverflow() {
        val rejected = listOf(
            null, "", "   ", "0", "0 đ", "-10", "-10.000 đ", "abc", "1.5", "12.34.5",
            "99999999999999999999", "1e6",
        )
        for (raw in rejected) {
            assertEquals("raw=$raw", AmountParseResult.Invalid, AmountInput.parse(raw))
        }
    }

    @Test
    fun dateTimeInputParsesAndFormatsStrictlyInProvidedZone() {
        val parsed = DateTimeInput.parse("18/12/2026 10:30", hcm)
        assertTrue(parsed is DateTimeParseResult.Valid)
        val epoch = (parsed as DateTimeParseResult.Valid).epochMs
        assertEquals("18/12/2026 10:30", DateTimeInput.format(epoch, hcm))
        assertEquals(epoch, (DateTimeInput.parse("18/12/2026 03:30", utc) as DateTimeParseResult.Valid).epochMs)
        assertEquals(0L, (DateTimeInput.parse("01/01/1970 00:00", utc) as DateTimeParseResult.Valid).epochMs)
        assertTrue(DateTimeInput.parse("29/02/2024 23:59", utc) is DateTimeParseResult.Valid)
    }

    @Test
    fun dateTimeInputRejectsImpossibleBlankWrongFormatAndNegativeEpoch() {
        val rejected = listOf(
            null, "", "  ", "31/02/2024 10:00", "30/02/2024 10:00", "31/13/2026 10:00",
            "18/12/2026 24:00", "18/12/2026 10:60", "2026-12-18 10:30", "18/12/26 10:30",
            "18/12/2026", "18/12/2026 10:30:00", "garbage",
        )
        for (raw in rejected) {
            assertEquals("raw=$raw", DateTimeParseResult.Invalid, DateTimeInput.parse(raw, hcm))
        }
        assertEquals(
            DateTimeParseResult.Invalid,
            DateTimeInput.parse("31/12/1969 23:59", utc),
        )
    }

    @Test
    fun manualEntryInputValidatesAllFieldsAndNormalizesNote() {
        val valid = ManualEntryInput.validate(
            direction = Direction.OUT,
            source = TransactionSource.VCB,
            category = BasicCategory.FOOD,
            rawAmount = "45.000 đ",
            rawNote = "  Ăn   trưa\nSYNTHETIC  ",
            rawTime = "18/12/2026 10:30",
            zoneId = hcm,
        )
        assertTrue(valid is ManualEntryValidation.Valid)
        val entry = (valid as ManualEntryValidation.Valid).entry
        assertEquals(Direction.OUT, entry.direction)
        assertEquals(TransactionSource.VCB, entry.source)
        assertEquals(BasicCategory.FOOD, entry.category)
        assertEquals(45_000L, entry.amountVnd)
        assertEquals("Ăn trưa SYNTHETIC", entry.note)
        assertEquals("18/12/2026 10:30", DateTimeInput.format(entry.occurredAtEpochMs, hcm))

        val blankNote = ManualEntryInput.validate(
            Direction.IN, TransactionSource.BIDV, BasicCategory.SALARY,
            "1.000.000", "   ", "18/12/2026 10:30", hcm,
        )
        assertNull((blankNote as ManualEntryValidation.Valid).entry.note)
    }

    @Test
    fun manualEntryInputRejectsEachInvalidField() {
        fun errorOf(
            direction: Direction? = Direction.IN,
            source: TransactionSource? = TransactionSource.VCB,
            category: BasicCategory? = BasicCategory.OTHER,
            amount: String? = "1000",
            note: String? = null,
            time: String? = "18/12/2026 10:30",
        ): EntryInputError? = (
            ManualEntryInput.validate(direction, source, category, amount, note, time, utc)
                as? ManualEntryValidation.Invalid
            )?.error

        assertEquals(EntryInputError.MISSING_DIRECTION, errorOf(direction = null))
        assertEquals(EntryInputError.MISSING_ACCOUNT, errorOf(source = null))
        assertEquals(EntryInputError.MISSING_CATEGORY, errorOf(category = null))
        assertEquals(EntryInputError.INVALID_AMOUNT, errorOf(amount = "0"))
        assertEquals(EntryInputError.INVALID_AMOUNT, errorOf(amount = "-5"))
        assertEquals(EntryInputError.INVALID_AMOUNT, errorOf(amount = "abc"))
        assertEquals(EntryInputError.INVALID_NOTE, errorOf(note = "a".repeat(121)))
        assertEquals(EntryInputError.INVALID_NOTE, errorOf(note = "bad\u0000note"))
        assertEquals(EntryInputError.INVALID_TIME, errorOf(time = "31/02/2026 10:00"))
        assertEquals(EntryInputError.INVALID_TIME, errorOf(time = ""))
    }

    @Test
    fun ledgerEditInputAllowsNullCategoryAndRejectsInvalidFields() {
        val valid = LedgerEditInput.validate(
            Direction.IN, TransactionSource.ZALOPAY, null, "250.000", " syn ", "18/12/2026 09:00", hcm,
        )
        assertTrue(valid is LedgerEditValidation.Valid)
        val edit = (valid as LedgerEditValidation.Valid).edit
        assertNull(edit.category)
        assertEquals(TransactionSource.ZALOPAY, edit.source)
        assertEquals(250_000L, edit.amountVnd)
        assertEquals("syn", edit.note)

        val known = LedgerEditInput.validate(
            Direction.OUT, TransactionSource.VCB, BasicCategory.BILL, "10", null, "18/12/2026 09:00", hcm,
        )
        assertEquals(BasicCategory.BILL, (known as LedgerEditValidation.Valid).edit.category)

        assertEquals(
            EntryInputError.MISSING_DIRECTION,
            (LedgerEditInput.validate(null, TransactionSource.VCB, null, "10", null, "18/12/2026 09:00", hcm) as LedgerEditValidation.Invalid).error,
        )
        assertEquals(
            EntryInputError.MISSING_ACCOUNT,
            (LedgerEditInput.validate(Direction.IN, null, null, "10", null, "18/12/2026 09:00", hcm) as LedgerEditValidation.Invalid).error,
        )
        assertEquals(
            EntryInputError.INVALID_AMOUNT,
            (LedgerEditInput.validate(Direction.IN, TransactionSource.VCB, null, "0", null, "18/12/2026 09:00", hcm) as LedgerEditValidation.Invalid).error,
        )
        assertEquals(
            EntryInputError.INVALID_NOTE,
            (LedgerEditInput.validate(Direction.IN, TransactionSource.VCB, null, "10", "a".repeat(121), "18/12/2026 09:00", hcm) as LedgerEditValidation.Invalid).error,
        )
        assertEquals(
            EntryInputError.INVALID_TIME,
            (LedgerEditInput.validate(Direction.IN, TransactionSource.VCB, null, "10", null, "nope", hcm) as LedgerEditValidation.Invalid).error,
        )
    }

    @Test
    fun draftEditInputValidatesAmountDirectionNoteOnly() {
        val valid = DraftEditInput.validate(Direction.IN, "75.000", "  ghi chu  ")
        assertTrue(valid is DraftEditValidation.Valid)
        val edit = (valid as DraftEditValidation.Valid).edit
        assertEquals(75_000L, edit.amountVnd)
        assertEquals(Direction.IN, edit.direction)
        assertEquals("ghi chu", edit.note)

        assertEquals(
            EntryInputError.MISSING_DIRECTION,
            (DraftEditInput.validate(null, "1000", null) as DraftEditValidation.Invalid).error,
        )
        assertEquals(
            EntryInputError.INVALID_AMOUNT,
            (DraftEditInput.validate(Direction.IN, "0", null) as DraftEditValidation.Invalid).error,
        )
        assertEquals(
            EntryInputError.INVALID_NOTE,
            (DraftEditInput.validate(Direction.IN, "1000", "a".repeat(121)) as DraftEditValidation.Invalid).error,
        )
    }

    @Test
    fun backupFileNamesUseTimestampOnly() {
        val epoch = DateTimeInput.parse("18/12/2026 10:30", hcm) as DateTimeParseResult.Valid
        assertEquals(
            "so-thu-chi-backup-20261218-103000.json",
            BackupFileNames.defaultExportName(epoch.epochMs, hcm),
        )
    }
}
