package vn.sothuchi.data

import androidx.room.withTransaction
import vn.sothuchi.domain.Account
import vn.sothuchi.domain.BasicCategory
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.DraftStatus
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.LedgerStoredEntry
import vn.sothuchi.domain.LedgerStore
import vn.sothuchi.domain.TransactionSource

class RoomLedgerStore(
    private val database: AppDatabase,
    private val draftDao: DraftDao,
    private val accountDao: AccountDao,
    private val ledgerDao: LedgerDao,
) : LedgerStore {

    override suspend fun <T> inTransaction(block: suspend () -> T): T =
        database.withTransaction { block() }

    override suspend fun findDraft(draftId: Long): DraftRecord? =
        draftDao.findById(draftId)?.toRecord()

    override suspend fun findAccount(source: TransactionSource): Account? =
        accountDao.findBySourceKey(source.storageKey)?.toDomain()

    override suspend fun ledgerExistsForDraft(draftId: Long): Boolean =
        ledgerDao.findByDraftId(draftId) != null

    override suspend fun insertLedger(
        draftId: Long,
        source: TransactionSource,
        amountVnd: Long,
        direction: Direction,
        occurredAtEpochMs: Long,
        note: String?,
    ): Long {
        val accountId = accountIdFor(source)
        return ledgerDao.insert(
            LedgerEntryEntity(
                accountId = accountId,
                amountVnd = amountVnd,
                direction = direction.name,
                occurredAtEpochMs = occurredAtEpochMs,
                note = note,
                draftId = draftId,
                category = null,
                kind = LedgerKind.legacyKindFor(direction).name,
                personId = null,
                transferId = null,
            ),
        )
    }

    override suspend fun markDraftConfirmed(draftId: Long, direction: Direction, note: String?): Int =
        draftDao.markConfirmed(draftId, direction.name, note)

    override suspend fun markDraftSkipped(draftId: Long): Int =
        draftDao.markSkipped(draftId)

    override suspend fun updateOpeningBalance(source: TransactionSource, openingBalanceVnd: Long): Int =
        accountDao.updateOpeningBalance(source.storageKey, openingBalanceVnd)

    override suspend fun insertManualLedger(
        source: TransactionSource,
        amountVnd: Long,
        direction: Direction,
        occurredAtEpochMs: Long,
        note: String?,
        category: BasicCategory,
    ): Long {
        val accountId = accountIdFor(source)
        return ledgerDao.insert(
            LedgerEntryEntity(
                accountId = accountId,
                amountVnd = amountVnd,
                direction = direction.name,
                occurredAtEpochMs = occurredAtEpochMs,
                note = note,
                draftId = null,
                category = category.storageKey,
                kind = LedgerKind.legacyKindFor(direction).name,
                personId = null,
                transferId = null,
            ),
        )
    }

    override suspend fun findLedgerById(id: Long): LedgerStoredEntry? {
        val entity = ledgerDao.findById(id) ?: return null
        val account = accountDao.findById(entity.accountId) ?: return null
        val source = TransactionSource.fromStorageKey(account.sourceKey) ?: return null
        return entity.toStoredOrNull(source)
    }

    override suspend fun insertLedgerExact(entry: LedgerStoredEntry): Long {
        if (entry.id <= 0L) throw IllegalStateException()
        val accountId = accountIdFor(entry.source)
        return ledgerDao.insertExact(
            LedgerEntryEntity(
                id = entry.id,
                accountId = accountId,
                amountVnd = entry.amountVnd,
                direction = entry.direction.name,
                occurredAtEpochMs = entry.occurredAtEpochMs,
                note = entry.note,
                draftId = entry.draftId,
                category = entry.category?.storageKey,
                kind = entry.kind.name,
                personId = entry.personId,
                transferId = entry.transferId,
            ),
        )
    }

    override suspend fun updateLedger(
        id: Long,
        source: TransactionSource,
        amountVnd: Long,
        direction: Direction,
        occurredAtEpochMs: Long,
        note: String?,
        category: BasicCategory?,
    ): Int {
        val accountId = accountIdFor(source)
        return ledgerDao.updateFields(
            id = id,
            accountId = accountId,
            amountVnd = amountVnd,
            direction = direction.name,
            kind = LedgerKind.legacyKindFor(direction).name,
            occurredAtEpochMs = occurredAtEpochMs,
            note = note,
            category = category?.storageKey,
        )
    }

    override suspend fun deleteLedgerById(id: Long): Int = ledgerDao.deleteById(id)

    override suspend fun updateDraftFields(
        id: Long,
        amountVnd: Long,
        direction: Direction,
        note: String?,
    ): Int = draftDao.updateDraftFields(id, amountVnd, direction.name, note)

    override suspend fun deleteDraftById(id: Long): Int = draftDao.deleteDraft(id)

    override suspend fun insertDraftExact(record: DraftRecord): Long {
        if (record.id <= 0L) throw IllegalStateException()
        return draftDao.insertExact(
            DraftEntity(
                id = record.id,
                source = record.source.storageKey,
                amountVnd = record.amountVnd,
                direction = record.direction.name,
                occurredAtEpochMs = record.occurredAtEpochMs,
                balanceVnd = record.balanceVnd,
                dedupeKey = record.dedupeKey,
                note = record.note,
                status = record.status.name,
            ),
        )
    }

    override suspend fun restoreSkippedToDraft(id: Long): Int = draftDao.restoreSkippedToDraft(id)

    override suspend fun markSkippedFromConfirmed(id: Long): Int = draftDao.markSkippedFromConfirmed(id)

    override suspend fun markConfirmedFromSkipped(id: Long): Int = draftDao.markConfirmedFromSkipped(id)

    private suspend fun accountIdFor(source: TransactionSource): Long =
        accountDao.findBySourceKey(source.storageKey)?.id ?: throw IllegalStateException()
}
