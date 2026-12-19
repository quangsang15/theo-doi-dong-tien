package vn.sothuchi.domain

import java.time.ZoneId

enum class DebtInputError {
    INVALID_KIND,
    MISSING_ACCOUNT,
    INVALID_AMOUNT,
    INVALID_NOTE,
    INVALID_TIME,
    MISSING_PERSON,
    INVALID_PERSON_NAME,
    NEW_PERSON_NOT_ALLOWED,
    AMBIGUOUS_PERSON,
}

data class ValidatedDebtEntry(
    val kind: LedgerKind,
    val source: TransactionSource,
    val amountVnd: Long,
    val note: String?,
    val occurredAtEpochMs: Long,
    val existingPersonId: Long?,
    val newPersonName: String?,
)

sealed interface DebtInputValidation {
    data class Valid(val entry: ValidatedDebtEntry) : DebtInputValidation
    data class Invalid(val error: DebtInputError) : DebtInputValidation
}

/**
 * Pure validation for a debt posting form (lending / borrowing / collect / repay). New person
 * names are only allowed for lending/borrowing; collect/repay require an existing person.
 * Remaining checks (overpayment) are performed inside the repository transaction.
 */
object DebtInputValidator {
    fun validate(
        kind: LedgerKind?,
        source: TransactionSource?,
        rawAmount: String?,
        rawNote: String?,
        rawTime: String?,
        zoneId: ZoneId,
        existingPersonId: Long?,
        rawNewPersonName: String?,
    ): DebtInputValidation {
        if (kind == null || !kind.isDebt) return DebtInputValidation.Invalid(DebtInputError.INVALID_KIND)
        if (source == null) return DebtInputValidation.Invalid(DebtInputError.MISSING_ACCOUNT)
        val amount = when (val parsed = AmountInput.parse(rawAmount)) {
            is AmountParseResult.Valid -> parsed.valueVnd
            AmountParseResult.Invalid -> return DebtInputValidation.Invalid(DebtInputError.INVALID_AMOUNT)
        }
        val note = when (val normalized = NoteNormalizer.normalize(rawNote)) {
            is NoteNormalization.Rejected -> return DebtInputValidation.Invalid(DebtInputError.INVALID_NOTE)
            is NoteNormalization.Accepted -> normalized.note
        }
        val time = when (val parsed = DateTimeInput.parse(rawTime, zoneId)) {
            is DateTimeParseResult.Valid -> parsed.epochMs
            DateTimeParseResult.Invalid -> return DebtInputValidation.Invalid(DebtInputError.INVALID_TIME)
        }
        if (existingPersonId != null && existingPersonId <= 0L) {
            return DebtInputValidation.Invalid(DebtInputError.MISSING_PERSON)
        }
        val newNameProvided = rawNewPersonName != null && rawNewPersonName.isNotBlank()
        if (existingPersonId != null && newNameProvided) {
            return DebtInputValidation.Invalid(DebtInputError.AMBIGUOUS_PERSON)
        }
        if (existingPersonId == null && !newNameProvided) {
            return DebtInputValidation.Invalid(DebtInputError.MISSING_PERSON)
        }
        var normalizedNewName: String? = null
        if (newNameProvided) {
            if (kind != LedgerKind.DEBT_LENDING && kind != LedgerKind.DEBT_BORROWING) {
                return DebtInputValidation.Invalid(DebtInputError.NEW_PERSON_NOT_ALLOWED)
            }
            when (val result = PersonNameNormalizer.normalize(rawNewPersonName)) {
                is PersonNameNormalization.Rejected ->
                    return DebtInputValidation.Invalid(DebtInputError.INVALID_PERSON_NAME)
                is PersonNameNormalization.Accepted -> normalizedNewName = result.name
            }
        }
        return DebtInputValidation.Valid(
            ValidatedDebtEntry(
                kind = kind,
                source = source,
                amountVnd = amount,
                note = note,
                occurredAtEpochMs = time,
                existingPersonId = existingPersonId,
                newPersonName = normalizedNewName,
            ),
        )
    }
}
