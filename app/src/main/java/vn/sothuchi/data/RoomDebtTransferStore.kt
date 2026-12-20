package vn.sothuchi.data

import androidx.room.withTransaction
import vn.sothuchi.domain.Account
import vn.sothuchi.domain.DebtTransferStore
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.LedgerStoredEntry
import vn.sothuchi.domain.Person
import vn.sothuchi.domain.TransactionSource

/**
 * Room implementation of [DebtTransferStore]. All operations run inside `withTransaction` from
 * the repository, so they serialize with capture/import writes through Room's single writer
 * transaction (no additional Mutex is needed here). Queries that load debt/transfer groups map
 * rows fail-closed via [toStoredOrNull].
 */
class RoomDebtTransferStore(
    private val database: AppDatabase,
    private val accountDao: AccountDao,
    private val draftDao: DraftDao,
    private val ledgerDao: LedgerDao,
    private val personDao: PersonDao,
) : DebtTransferStore {

    override suspend fun <T> inTransaction(block: suspend () -> T): T =
        database.withTransaction { block() }

    override suspend fun findDraft(draftId: Long): DraftRecord? =
        draftDao.findById(draftId)?.toRecord()

    override suspend fun ledgerExistsForDraft(draftId: Long): Boolean =
        ledgerDao.findByDraftId(draftId) != null

    override suspend fun markDraftConfirmed(draftId: Long, direction: Direction, note: String?): Int =
        draftDao.markConfirmed(draftId, direction.name, note)

    override suspend fun markSkippedFromConfirmed(draftId: Long): Int =
        draftDao.markSkippedFromConfirmed(draftId)

    override suspend fun markConfirmedFromSkipped(draftId: Long): Int =
        draftDao.markConfirmedFromSkipped(draftId)

    override suspend fun findAccount(source: TransactionSource): Account? =
        accountDao.findBySourceKey(source.storageKey)?.toDomain()

    override suspend fun findPersonById(id: Long): Person? =
        personDao.findById(id)?.toDomain()

    override suspend fun findPersonByName(name: String): Person? =
        personDao.findByName(name)?.toDomain()

    override suspend fun insertPerson(name: String): Long {
        val id = personDao.insert(PersonEntity(name = name))
        if (id <= 0L) throw IllegalStateException()
        return id
    }

    override suspend fun listLedgerEntriesForPerson(personId: Long): List<LedgerStoredEntry> {
        val accountsById = accountDao.readAll().associateBy { it.id }
        return ledgerDao.readAllForPerson(personId).mapNotNull { entity ->
            mapStored(entity, accountsById)
        }
    }

    override suspend fun findLedgerById(id: Long): LedgerStoredEntry? {
        val accountsById = accountDao.readAll().associateBy { it.id }
        val entity = ledgerDao.findById(id) ?: return null
        return mapStored(entity, accountsById)
    }

    override suspend fun listTransferGroup(transferId: Long): List<LedgerStoredEntry> {
        val accountsById = accountDao.readAll().associateBy { it.id }
        return ledgerDao.readTransferGroup(transferId).map { entity ->
            mapStored(entity, accountsById) ?: throw IllegalStateException()
        }
    }

    override suspend fun insertDebtPosting(
        kind: LedgerKind,
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
        personId: Long,
        draftId: Long?,
    ): Long {
        val direction = kind.fixedDirection ?: throw IllegalStateException()
        if (!kind.isDebt || !kind.allows(direction)) throw IllegalStateException()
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
                kind = kind.name,
                personId = personId,
                transferId = null,
            ),
        )
    }

    override suspend fun insertTransferAnchor(
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
    ): Long {
        val accountId = accountIdFor(source)
        return ledgerDao.insert(
            LedgerEntryEntity(
                accountId = accountId,
                amountVnd = amountVnd,
                direction = "OUT",
                occurredAtEpochMs = occurredAtEpochMs,
                note = note,
                draftId = null,
                category = null,
                kind = LedgerKind.TRANSFER.name,
                personId = null,
                transferId = null,
            ),
        )
    }

    override suspend fun setTransferAnchorId(anchorId: Long): Int =
        ledgerDao.setTransferAnchorId(anchorId)

    override suspend fun insertTransferLeg(
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
        transferId: Long,
    ): Long {
        val accountId = accountIdFor(source)
        return ledgerDao.insert(
            LedgerEntryEntity(
                accountId = accountId,
                amountVnd = amountVnd,
                direction = "IN",
                occurredAtEpochMs = occurredAtEpochMs,
                note = note,
                draftId = null,
                category = null,
                kind = LedgerKind.TRANSFER.name,
                personId = null,
                transferId = transferId,
            ),
        )
    }

    override suspend fun insertTransferFee(
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
        transferId: Long,
    ): Long {
        val accountId = accountIdFor(source)
        return ledgerDao.insert(
            LedgerEntryEntity(
                accountId = accountId,
                amountVnd = amountVnd,
                direction = "OUT",
                occurredAtEpochMs = occurredAtEpochMs,
                note = note,
                draftId = null,
                category = null,
                kind = LedgerKind.EXPENSE.name,
                personId = null,
                transferId = transferId,
            ),
        )
    }

    override suspend fun deleteLedgerRow(id: Long): Int = ledgerDao.deleteRawById(id)

    override suspend fun deleteLedgerRows(ids: List<Long>): Int {
        if (ids.isEmpty()) return 0
        return ledgerDao.deleteRawByIds(ids)
    }

    override suspend fun insertLedgerExact(entry: LedgerStoredEntry): Long {
        if (entry.id <= 0L) throw IllegalStateException()
        val accountId = accountIdFor(entry.source)
        return ledgerDao.insertExact(entry.toEntity(accountId))
    }

    override suspend fun insertAllLedgerExact(entries: List<LedgerStoredEntry>): List<Long> {
        if (entries.isEmpty()) return emptyList()
        val accountsById = accountDao.readAll().associateBy { it.id }
        val accountIdBySource = accountsById.values.mapNotNull { entity ->
            val source = TransactionSource.fromStorageKey(entity.sourceKey) ?: return@mapNotNull null
            source to entity.id
        }.toMap()
        val entities = entries.map { entry ->
            if (entry.id <= 0L) throw IllegalStateException()
            val accountId = accountIdBySource[entry.source] ?: throw IllegalStateException()
            entry.toEntity(accountId)
        }
        return ledgerDao.insertAllExact(entities)
    }

    private fun LedgerStoredEntry.toEntity(accountId: Long): LedgerEntryEntity = LedgerEntryEntity(
        id = id,
        accountId = accountId,
        amountVnd = amountVnd,
        direction = direction.name,
        occurredAtEpochMs = occurredAtEpochMs,
        note = note,
        draftId = draftId,
        category = category?.storageKey,
        kind = kind.name,
        personId = personId,
        transferId = transferId,
    )

    private fun mapStored(
        entity: LedgerEntryEntity,
        accountsById: Map<Long, AccountEntity>,
    ): LedgerStoredEntry? {
        val account = accountsById[entity.accountId] ?: return null
        val source = TransactionSource.fromStorageKey(account.sourceKey) ?: return null
        return entity.toStoredOrNull(source)
    }

    private suspend fun accountIdFor(source: TransactionSource): Long =
        accountDao.findBySourceKey(source.storageKey)?.id ?: throw IllegalStateException()
}
