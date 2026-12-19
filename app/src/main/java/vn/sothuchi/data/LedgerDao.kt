package vn.sothuchi.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import vn.sothuchi.domain.LedgerKind

data class LedgerRow(
    val id: Long,
    val sourceKey: String,
    val amountVnd: Long,
    val direction: String,
    val occurredAtEpochMs: Long,
    val note: String?,
    val category: String? = null,
    val kind: String = if (direction == "IN") LedgerKind.INCOME.storageKey else LedgerKind.EXPENSE.storageKey,
    val personId: Long? = null,
    val transferId: Long? = null,
)

@Dao
interface LedgerDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: LedgerEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExact(entry: LedgerEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAllExact(entries: List<LedgerEntryEntity>): List<Long>

    @Query("SELECT * FROM ledger_entries WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): LedgerEntryEntity?

    @Query("SELECT * FROM ledger_entries WHERE draftId = :draftId LIMIT 1")
    suspend fun findByDraftId(draftId: Long): LedgerEntryEntity?

    @Query(
        "UPDATE ledger_entries SET accountId = :accountId, amountVnd = :amountVnd, " +
            "direction = :direction, kind = :kind, occurredAtEpochMs = :occurredAtEpochMs, " +
            "note = :note, category = :category " +
            "WHERE id = :id AND kind IN ('INCOME','EXPENSE') AND transferId IS NULL",
    )
    suspend fun updateFields(
        id: Long,
        accountId: Long,
        amountVnd: Long,
        direction: String,
        kind: String,
        occurredAtEpochMs: Long,
        note: String?,
        category: String?,
    ): Int

    @Query(
        "DELETE FROM ledger_entries WHERE id = :id " +
            "AND kind IN ('INCOME','EXPENSE') AND transferId IS NULL",
    )
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM ledger_entries WHERE id = :id")
    suspend fun deleteRawById(id: Long): Int

    @Query("DELETE FROM ledger_entries WHERE id IN (:ids)")
    suspend fun deleteRawByIds(ids: List<Long>): Int

    @Query(
        "UPDATE ledger_entries SET transferId = :anchorId " +
            "WHERE id = :anchorId AND kind = 'TRANSFER' AND transferId IS NULL",
    )
    suspend fun setTransferAnchorId(anchorId: Long): Int

    @Query("SELECT * FROM ledger_entries WHERE personId = :personId ORDER BY id ASC")
    suspend fun readAllForPerson(personId: Long): List<LedgerEntryEntity>

    @Query(
        "SELECT * FROM ledger_entries WHERE id = :transferId OR transferId = :transferId " +
            "ORDER BY id ASC",
    )
    suspend fun readTransferGroup(transferId: Long): List<LedgerEntryEntity>

    @Query("DELETE FROM ledger_entries")
    suspend fun deleteAll(): Int

    @Query("SELECT * FROM ledger_entries ORDER BY id ASC")
    suspend fun readAll(): List<LedgerEntryEntity>

    @Query(
        "SELECT l.id AS id, a.sourceKey AS sourceKey, l.amountVnd AS amountVnd, " +
            "l.direction AS direction, l.occurredAtEpochMs AS occurredAtEpochMs, " +
            "l.note AS note, l.category AS category, l.kind AS kind, " +
            "l.personId AS personId, l.transferId AS transferId " +
            "FROM ledger_entries l INNER JOIN accounts a ON a.id = l.accountId " +
            "ORDER BY l.occurredAtEpochMs DESC, l.id DESC",
    )
    fun observeWithSource(): Flow<List<LedgerRow>>
}
