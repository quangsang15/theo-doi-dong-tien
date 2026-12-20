package vn.sothuchi.data

import androidx.room.withTransaction
import vn.sothuchi.domain.BackupAccount
import vn.sothuchi.domain.BackupData
import vn.sothuchi.domain.BackupDraft
import vn.sothuchi.domain.BackupLedgerEntry
import vn.sothuchi.domain.BackupPerson
import vn.sothuchi.domain.BackupStore
import vn.sothuchi.domain.BasicCategory
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftStatus
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.PersonNameNormalization
import vn.sothuchi.domain.PersonNameNormalizer
import vn.sothuchi.domain.TransactionSource

/**
 * Room implementation of the backup store (format v2). Reads/writes happen inside the caller's
 * transaction (`RoomDatabase.withTransaction`), so snapshot + replace are all-or-nothing.
 * Read mapping is strict: unknown kind/direction/source, invalid D3 shape or a missing person
 * reference for a debt row throws so export fails closed instead of emitting an invalid document.
 */
class RoomBackupStore(
    private val database: AppDatabase,
    private val accountDao: AccountDao,
    private val draftDao: DraftDao,
    private val ledgerDao: LedgerDao,
    private val personDao: PersonDao,
) : BackupStore {

    override suspend fun <T> inTransaction(block: suspend () -> T): T =
        database.withTransaction { block() }

    override suspend fun readSnapshot(): BackupData {
        val accounts = accountDao.readAll()
        val accountById = accounts.associateBy { it.id }
        val domainAccounts = accounts.map { entity ->
            val source = TransactionSource.fromStorageKey(entity.sourceKey) ?: throw IllegalStateException()
            if (entity.openingBalanceVnd < 0L) throw IllegalStateException()
            BackupAccount(source = source, openingBalanceVnd = entity.openingBalanceVnd)
        }
        val persons = personDao.readAll().map { entity ->
            if (entity.id <= 0L) throw IllegalStateException()
            val normalized = PersonNameNormalizer.normalize(entity.name)
            if (normalized !is PersonNameNormalization.Accepted || normalized.name != entity.name) {
                throw IllegalStateException()
            }
            BackupPerson(id = entity.id, name = entity.name)
        }.sortedBy { it.id }
        val personIds = persons.map { it.id }.toSet()
        val drafts = draftDao.readAll().map { entity ->
            val source = TransactionSource.fromStorageKey(entity.source) ?: throw IllegalStateException()
            val direction = Direction.entries.firstOrNull { it.name == entity.direction } ?: throw IllegalStateException()
            val status = DraftStatus.fromStorageKey(entity.status) ?: throw IllegalStateException()
            BackupDraft(
                id = entity.id,
                source = source,
                amountVnd = entity.amountVnd,
                direction = direction,
                occurredAtEpochMs = entity.occurredAtEpochMs,
                balanceVnd = entity.balanceVnd,
                dedupeKey = entity.dedupeKey,
                note = entity.note,
                status = status,
            )
        }
        val draftsById = drafts.associateBy { it.id }
        val ledgerEntries = ledgerDao.readAll().map { entity ->
            val account = accountById[entity.accountId] ?: throw IllegalStateException()
            val source = TransactionSource.fromStorageKey(account.sourceKey) ?: throw IllegalStateException()
            val direction = Direction.entries.firstOrNull { it.name == entity.direction } ?: throw IllegalStateException()
            val kind = LedgerKind.fromStorageKey(entity.kind) ?: throw IllegalStateException()
            if (!isValidLedgerShape(kind, direction, entity.personId, entity.transferId, entity.category)) {
                throw IllegalStateException()
            }
            val isTransferOrFee = kind == LedgerKind.TRANSFER || entity.transferId != null
            if (isTransferOrFee && entity.draftId != null) throw IllegalStateException()
            if (entity.draftId != null) {
                val linkedDraft = draftsById[entity.draftId] ?: throw IllegalStateException()
                if (linkedDraft.status != DraftStatus.CONFIRMED) throw IllegalStateException()
            }
            val debtPersonId = entity.personId
            if (kind.isDebt && (debtPersonId == null || debtPersonId !in personIds)) {
                throw IllegalStateException()
            }
            BackupLedgerEntry(
                id = entity.id,
                account = source,
                amountVnd = entity.amountVnd,
                direction = direction,
                occurredAtEpochMs = entity.occurredAtEpochMs,
                note = entity.note,
                category = BasicCategory.fromStorageKey(entity.category),
                draftId = entity.draftId,
                kind = kind,
                personId = entity.personId,
                transferId = entity.transferId,
            )
        }
        return BackupData(
            accounts = domainAccounts.sortedBy { it.source.ordinal },
            drafts = drafts,
            ledgerEntries = ledgerEntries,
            persons = persons,
        )
    }

    override suspend fun replaceAll(data: BackupData) {
        val orderedAccounts = data.accounts.sortedBy { it.source.ordinal }
        if (orderedAccounts.size != TransactionSource.entries.size ||
            orderedAccounts.map { it.source }.toSet() != TransactionSource.entries.toSet()
        ) {
            throw IllegalStateException()
        }
        if (orderedAccounts.any { it.openingBalanceVnd < 0L }) throw IllegalStateException()

        ledgerDao.deleteAll()
        draftDao.deleteAll()
        accountDao.deleteAll()
        personDao.deleteAll()

        for (account in orderedAccounts) {
            accountDao.insertExact(
                AccountEntity(
                    id = account.source.ordinal + 1L,
                    sourceKey = account.source.storageKey,
                    openingBalanceVnd = account.openingBalanceVnd,
                ),
            )
        }
        if (data.persons.isNotEmpty()) {
            personDao.insertAllExact(
                data.persons.map { person ->
                    PersonEntity(
                        id = person.id,
                        name = person.name,
                    )
                },
            )
        }
        if (data.drafts.isNotEmpty()) {
            draftDao.insertAllExact(
                data.drafts.map { draft ->
                    DraftEntity(
                        id = draft.id,
                        source = draft.source.storageKey,
                        amountVnd = draft.amountVnd,
                        direction = draft.direction.name,
                        occurredAtEpochMs = draft.occurredAtEpochMs,
                        balanceVnd = draft.balanceVnd,
                        dedupeKey = draft.dedupeKey,
                        note = draft.note,
                        status = draft.status.name,
                    )
                },
            )
        }
        if (data.ledgerEntries.isNotEmpty()) {
            ledgerDao.insertAllExact(
                data.ledgerEntries.map { entry ->
                    LedgerEntryEntity(
                        id = entry.id,
                        accountId = entry.account.ordinal + 1L,
                        amountVnd = entry.amountVnd,
                        direction = entry.direction.name,
                        occurredAtEpochMs = entry.occurredAtEpochMs,
                        note = entry.note,
                        draftId = entry.draftId,
                        category = entry.category?.storageKey,
                        kind = entry.kind.name,
                        personId = entry.personId,
                        transferId = entry.transferId,
                    )
                },
            )
        }
        val accountsCount = accountDao.readAll().size
        val personsCount = personDao.readAll().size
        val draftsCount = draftDao.readAll().size
        val ledgerCount = ledgerDao.readAll().size
        if (accountsCount != data.accounts.size ||
            personsCount != data.persons.size ||
            draftsCount != data.drafts.size ||
            ledgerCount != data.ledgerEntries.size
        ) {
            throw IllegalStateException()
        }
    }
}
