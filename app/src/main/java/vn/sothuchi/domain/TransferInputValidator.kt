package vn.sothuchi.domain

import java.time.ZoneId

enum class TransferInputError {
    MISSING_ACCOUNT,
    SAME_ACCOUNT,
    INVALID_AMOUNT,
    INVALID_FEE,
    INVALID_NOTE,
    INVALID_TIME,
}

data class ValidatedTransferEntry(
    val from: TransactionSource,
    val to: TransactionSource,
    val amountVnd: Long,
    val feeVnd: Long,
    val note: String?,
    val occurredAtEpochMs: Long,
)

sealed interface TransferInputValidation {
    data class Valid(val entry: ValidatedTransferEntry) : TransferInputValidation
    data class Invalid(val error: TransferInputError) : TransferInputValidation
}

/**
 * Pure validation for an internal transfer: two different fixed accounts, amount > 0, optional
 * fee (blank/0 = no fee; negative/invalid rejected), optional normalized note and strict time.
 */
object TransferInputValidator {
    fun validate(
        from: TransactionSource?,
        to: TransactionSource?,
        rawAmount: String?,
        rawFee: String?,
        rawNote: String?,
        rawTime: String?,
        zoneId: ZoneId,
    ): TransferInputValidation {
        if (from == null || to == null) return TransferInputValidation.Invalid(TransferInputError.MISSING_ACCOUNT)
        if (from == to) return TransferInputValidation.Invalid(TransferInputError.SAME_ACCOUNT)
        val amount = when (val parsed = AmountInput.parse(rawAmount)) {
            is AmountParseResult.Valid -> parsed.valueVnd
            AmountParseResult.Invalid -> return TransferInputValidation.Invalid(TransferInputError.INVALID_AMOUNT)
        }
        val fee = when (val raw = rawFee?.trim()) {
            null, "" -> 0L
            else -> {
                if (raw.startsWith("-")) {
                    return TransferInputValidation.Invalid(TransferInputError.INVALID_FEE)
                }
                val parsed = Money.parseVnd(raw)
                    ?: return TransferInputValidation.Invalid(TransferInputError.INVALID_FEE)
                if (parsed < 0L) return TransferInputValidation.Invalid(TransferInputError.INVALID_FEE)
                parsed
            }
        }
        val note = when (val normalized = NoteNormalizer.normalize(rawNote)) {
            is NoteNormalization.Rejected -> return TransferInputValidation.Invalid(TransferInputError.INVALID_NOTE)
            is NoteNormalization.Accepted -> normalized.note
        }
        val time = when (val parsed = DateTimeInput.parse(rawTime, zoneId)) {
            is DateTimeParseResult.Valid -> parsed.epochMs
            DateTimeParseResult.Invalid -> return TransferInputValidation.Invalid(TransferInputError.INVALID_TIME)
        }
        return TransferInputValidation.Valid(
            ValidatedTransferEntry(
                from = from,
                to = to,
                amountVnd = amount,
                feeVnd = fee,
                note = note,
                occurredAtEpochMs = time,
            ),
        )
    }
}
