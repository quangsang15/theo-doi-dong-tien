package vn.sothuchi.data

import vn.sothuchi.domain.Account
import vn.sothuchi.domain.BasicCategory
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.DraftStatus
import vn.sothuchi.domain.LedgerEntry
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.LedgerStoredEntry
import vn.sothuchi.domain.Person
import vn.sothuchi.domain.PersonNameNormalization
import vn.sothuchi.domain.PersonNameNormalizer
import vn.sothuchi.domain.TransactionSource

/**
 * Fail-closed entity -> domain mapping: rows with unknown source/status/direction/kind or an
 * invalid D3 shape (person/transfer links, category on D3 rows) are dropped so corrupt rows
 * cannot affect balances, history or inbox.
 *
 * Unknown category on a plain stored INCOME/EXPENSE row degrades to null while preserving the
 * transaction row and its amount (category is display metadata; dropping the row would silently
 * change derived balances). D3 rows must have a null category. Strict rejection of unknown
 * category keys still applies on import and input.
 */
internal fun DraftEntity.toRecord(): DraftRecord? {
    val parsedSource = TransactionSource.fromStorageKey(source) ?: return null
    val parsedDirection = Direction.entries.firstOrNull { it.name == direction } ?: return null
    val parsedStatus = DraftStatus.fromStorageKey(status) ?: return null
    return DraftRecord(
        id = id,
        source = parsedSource,
        amountVnd = amountVnd,
        direction = parsedDirection,
        occurredAtEpochMs = occurredAtEpochMs,
        balanceVnd = balanceVnd,
        dedupeKey = dedupeKey,
        note = note,
        status = parsedStatus,
    )
}

internal fun AccountEntity.toDomain(): Account? {
    val parsedSource = TransactionSource.fromStorageKey(sourceKey) ?: return null
    if (openingBalanceVnd < 0L) return null
    return Account(
        source = parsedSource,
        openingBalanceVnd = openingBalanceVnd,
    )
}

internal fun PersonEntity.toDomain(): Person? {
    if (id <= 0L) return null
    val normalized = PersonNameNormalizer.normalize(name)
    if (normalized !is PersonNameNormalization.Accepted || normalized.name != name) return null
    return Person(id = id, name = name)
}

/**
 * Shared D3 shape check: kind/direction pair plus link/category ownership rules for each kind.
 * [rawCategory] is the stored category string (before degradation) so D3 rows with any stored
 * category are rejected.
 */
internal fun isValidLedgerShape(
    kind: LedgerKind,
    direction: Direction,
    personId: Long?,
    transferId: Long?,
    rawCategory: String?,
): Boolean {
    if (!kind.allows(direction)) return false
    return when (kind) {
        LedgerKind.INCOME -> personId == null && transferId == null
        LedgerKind.EXPENSE -> when {
            transferId == null -> personId == null
            else -> personId == null && rawCategory == null
        }
        LedgerKind.TRANSFER -> personId == null && transferId != null && rawCategory == null
        LedgerKind.DEBT_LENDING,
        LedgerKind.DEBT_BORROWING,
        LedgerKind.DEBT_COLLECT,
        LedgerKind.DEBT_REPAY -> personId != null && transferId == null && rawCategory == null
    }
}

internal fun LedgerRow.toDomain(): LedgerEntry? {
    val parsedSource = TransactionSource.fromStorageKey(sourceKey) ?: return null
    val parsedDirection = Direction.entries.firstOrNull { it.name == direction } ?: return null
    if (amountVnd <= 0L) return null
    val parsedKind = LedgerKind.fromStorageKey(kind) ?: return null
    if (!isValidLedgerShape(parsedKind, parsedDirection, personId, transferId, category)) return null
    return LedgerEntry(
        id = id,
        source = parsedSource,
        amountVnd = amountVnd,
        direction = parsedDirection,
        occurredAtEpochMs = occurredAtEpochMs,
        note = note,
        category = BasicCategory.fromStorageKey(category),
        kind = parsedKind,
        personId = personId,
        transferId = transferId,
    )
}

/**
 * Maps a stored ledger entity to the full snapshot model; returns null fail-closed on unknown
 * source/direction/kind, invalid D3 shape or a draft link on a transfer/fee row. Keeps amount as
 * stored (callers validate before mutation).
 */
internal fun LedgerEntryEntity.toStoredOrNull(source: TransactionSource): LedgerStoredEntry? {
    val directionParsed = Direction.entries.firstOrNull { it.name == direction } ?: return null
    val kindParsed = LedgerKind.fromStorageKey(kind) ?: return null
    if (!isValidLedgerShape(kindParsed, directionParsed, personId, transferId, category)) return null
    val isTransferOrFee = kindParsed == LedgerKind.TRANSFER || transferId != null
    if (isTransferOrFee && draftId != null) return null
    return LedgerStoredEntry(
        id = id,
        source = source,
        amountVnd = amountVnd,
        direction = directionParsed,
        occurredAtEpochMs = occurredAtEpochMs,
        note = note,
        category = BasicCategory.fromStorageKey(category),
        draftId = draftId,
        kind = kindParsed,
        personId = personId,
        transferId = transferId,
    )
}
