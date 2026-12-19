package vn.sothuchi.domain

import java.time.ZoneId

enum class EntryInputError {
    MISSING_DIRECTION,
    MISSING_ACCOUNT,
    MISSING_CATEGORY,
    INVALID_AMOUNT,
    INVALID_NOTE,
    INVALID_TIME,
}

data class ValidatedNewEntry(
    val direction: Direction,
    val source: TransactionSource,
    val category: BasicCategory,
    val amountVnd: Long,
    val note: String?,
    val occurredAtEpochMs: Long,
)

sealed interface ManualEntryValidation {
    data class Valid(val entry: ValidatedNewEntry) : ManualEntryValidation
    data class Invalid(val error: EntryInputError) : ManualEntryValidation
}

/**
 * Pure validation for a new manual ledger entry: direction, one of the 3 fixed accounts, one of
 * the 6 fixed categories, amount > 0, optional normalized note and strict local time.
 */
object ManualEntryInput {
    fun validate(
        direction: Direction?,
        source: TransactionSource?,
        category: BasicCategory?,
        rawAmount: String?,
        rawNote: String?,
        rawTime: String?,
        zoneId: ZoneId,
    ): ManualEntryValidation {
        if (direction == null) return ManualEntryValidation.Invalid(EntryInputError.MISSING_DIRECTION)
        if (source == null) return ManualEntryValidation.Invalid(EntryInputError.MISSING_ACCOUNT)
        if (category == null) return ManualEntryValidation.Invalid(EntryInputError.MISSING_CATEGORY)
        val amount = when (val parsed = AmountInput.parse(rawAmount)) {
            is AmountParseResult.Valid -> parsed.valueVnd
            AmountParseResult.Invalid -> return ManualEntryValidation.Invalid(EntryInputError.INVALID_AMOUNT)
        }
        val note = when (val normalized = NoteNormalizer.normalize(rawNote)) {
            is NoteNormalization.Rejected -> return ManualEntryValidation.Invalid(EntryInputError.INVALID_NOTE)
            is NoteNormalization.Accepted -> normalized.note
        }
        val time = when (val parsed = DateTimeInput.parse(rawTime, zoneId)) {
            is DateTimeParseResult.Valid -> parsed.epochMs
            DateTimeParseResult.Invalid -> return ManualEntryValidation.Invalid(EntryInputError.INVALID_TIME)
        }
        return ManualEntryValidation.Valid(
            ValidatedNewEntry(
                direction = direction,
                source = source,
                category = category,
                amountVnd = amount,
                note = note,
                occurredAtEpochMs = time,
            ),
        )
    }
}

data class ValidatedLedgerEdit(
    val source: TransactionSource,
    val direction: Direction,
    val category: BasicCategory?,
    val amountVnd: Long,
    val note: String?,
    val occurredAtEpochMs: Long,
)

sealed interface LedgerEditValidation {
    data class Valid(val edit: ValidatedLedgerEdit) : LedgerEditValidation
    data class Invalid(val error: EntryInputError) : LedgerEditValidation
}

/**
 * Pure validation for editing a confirmed ledger entry. Category may be null (legacy/uncategorized
 * rows stay nullable) or a known basic category.
 */
object LedgerEditInput {
    fun validate(
        direction: Direction?,
        source: TransactionSource?,
        category: BasicCategory?,
        rawAmount: String?,
        rawNote: String?,
        rawTime: String?,
        zoneId: ZoneId,
    ): LedgerEditValidation {
        if (direction == null) return LedgerEditValidation.Invalid(EntryInputError.MISSING_DIRECTION)
        if (source == null) return LedgerEditValidation.Invalid(EntryInputError.MISSING_ACCOUNT)
        val amount = when (val parsed = AmountInput.parse(rawAmount)) {
            is AmountParseResult.Valid -> parsed.valueVnd
            AmountParseResult.Invalid -> return LedgerEditValidation.Invalid(EntryInputError.INVALID_AMOUNT)
        }
        val note = when (val normalized = NoteNormalizer.normalize(rawNote)) {
            is NoteNormalization.Rejected -> return LedgerEditValidation.Invalid(EntryInputError.INVALID_NOTE)
            is NoteNormalization.Accepted -> normalized.note
        }
        val time = when (val parsed = DateTimeInput.parse(rawTime, zoneId)) {
            is DateTimeParseResult.Valid -> parsed.epochMs
            DateTimeParseResult.Invalid -> return LedgerEditValidation.Invalid(EntryInputError.INVALID_TIME)
        }
        return LedgerEditValidation.Valid(
            ValidatedLedgerEdit(
                source = source,
                direction = direction,
                category = category,
                amountVnd = amount,
                note = note,
                occurredAtEpochMs = time,
            ),
        )
    }
}

data class ValidatedDraftEdit(
    val amountVnd: Long,
    val direction: Direction,
    val note: String?,
)

sealed interface DraftEditValidation {
    data class Valid(val edit: ValidatedDraftEdit) : DraftEditValidation
    data class Invalid(val error: EntryInputError) : DraftEditValidation
}

/**
 * Pure validation for editing a DRAFT row: amount > 0, direction and optional normalized note.
 */
object DraftEditInput {
    fun validate(
        direction: Direction?,
        rawAmount: String?,
        rawNote: String?,
    ): DraftEditValidation {
        if (direction == null) return DraftEditValidation.Invalid(EntryInputError.MISSING_DIRECTION)
        val amount = when (val parsed = AmountInput.parse(rawAmount)) {
            is AmountParseResult.Valid -> parsed.valueVnd
            AmountParseResult.Invalid -> return DraftEditValidation.Invalid(EntryInputError.INVALID_AMOUNT)
        }
        val note = when (val normalized = NoteNormalizer.normalize(rawNote)) {
            is NoteNormalization.Rejected -> return DraftEditValidation.Invalid(EntryInputError.INVALID_NOTE)
            is NoteNormalization.Accepted -> normalized.note
        }
        return DraftEditValidation.Valid(
            ValidatedDraftEdit(amountVnd = amount, direction = direction, note = note),
        )
    }
}
