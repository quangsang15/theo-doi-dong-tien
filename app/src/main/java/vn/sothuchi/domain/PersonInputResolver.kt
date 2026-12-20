package vn.sothuchi.domain

enum class PersonInputError {
    MISSING,
    INVALID_NAME,
    NEW_PERSON_NOT_ALLOWED,
}

sealed interface PersonInputResolution {
    data class Existing(val person: PersonDebt) : PersonInputResolution
    data class New(val normalizedName: String) : PersonInputResolution
    data class Invalid(val error: PersonInputError) : PersonInputResolution
}

/** New debt persons may only be created for lending/borrowing postings. */
fun LedgerKind.allowsNewPerson(): Boolean =
    this == LedgerKind.DEBT_LENDING || this == LedgerKind.DEBT_BORROWING

/**
 * Pure live resolution of a typed person name against existing debt summaries. Names are matched
 * by exact normalized form (NFC, trimmed, collapsed whitespace) and case-sensitive, matching the
 * D3 `persons.name` identity rule.
 */
object PersonInputResolver {
    fun resolve(
        raw: String?,
        debts: List<PersonDebt>,
        allowsNewPerson: Boolean,
    ): PersonInputResolution {
        val normalized = when (val result = PersonNameNormalizer.normalize(raw)) {
            is PersonNameNormalization.Rejected -> {
                return if (result.reason == PersonNameNormalization.RejectionReason.EMPTY) {
                    PersonInputResolution.Invalid(PersonInputError.MISSING)
                } else {
                    PersonInputResolution.Invalid(PersonInputError.INVALID_NAME)
                }
            }
            is PersonNameNormalization.Accepted -> result.name
        }
        val existing = debts.firstOrNull { it.name == normalized }
        if (existing != null) return PersonInputResolution.Existing(existing)
        return if (allowsNewPerson) {
            PersonInputResolution.New(normalized)
        } else {
            PersonInputResolution.Invalid(PersonInputError.NEW_PERSON_NOT_ALLOWED)
        }
    }

    fun eligibleForKind(kind: LedgerKind, debts: List<PersonDebt>): List<PersonDebt> = when (kind) {
        LedgerKind.DEBT_COLLECT -> debts.filter { it.receivableVnd > 0L }
        LedgerKind.DEBT_REPAY -> debts.filter { it.payableVnd > 0L }
        LedgerKind.DEBT_LENDING, LedgerKind.DEBT_BORROWING -> debts
        else -> emptyList()
    }

    fun suggestions(kind: LedgerKind, raw: String?, debts: List<PersonDebt>): List<PersonDebt> {
        val eligible = eligibleForKind(kind, debts)
        val normalizedQuery = when (val result = PersonNameNormalizer.normalize(raw)) {
            is PersonNameNormalization.Accepted -> result.name
            is PersonNameNormalization.Rejected -> null
        } ?: return eligible
        return eligible.filter { it.name.contains(normalizedQuery) }
    }
}

/**
 * Pure projection/overpay preview for an existing person (overflow-safe). The repository guard
 * remains authoritative on confirm/save.
 */
object DebtProjection {
    fun exceeds(kind: LedgerKind, person: PersonDebt, amountVnd: Long): Boolean {
        if (amountVnd <= 0L) return false
        return when (kind) {
            LedgerKind.DEBT_COLLECT -> amountVnd > person.receivableVnd
            LedgerKind.DEBT_REPAY -> amountVnd > person.payableVnd
            else -> false
        }
    }

    fun remainingAfter(kind: LedgerKind, person: PersonDebt, amountVnd: Long): Long? {
        if (amountVnd <= 0L) return null
        return try {
            when (kind) {
                LedgerKind.DEBT_LENDING -> Math.addExact(person.receivableVnd, amountVnd)
                LedgerKind.DEBT_COLLECT -> Math.subtractExact(person.receivableVnd, amountVnd)
                LedgerKind.DEBT_BORROWING -> Math.addExact(person.payableVnd, amountVnd)
                LedgerKind.DEBT_REPAY -> Math.subtractExact(person.payableVnd, amountVnd)
                else -> null
            }
        } catch (_: ArithmeticException) {
            null
        }
    }
}
