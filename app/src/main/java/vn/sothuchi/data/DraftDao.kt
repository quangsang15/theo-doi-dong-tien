package vn.sothuchi.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DraftDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(draft: DraftEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExact(draft: DraftEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAllExact(drafts: List<DraftEntity>): List<Long>

    @Query("SELECT * FROM drafts WHERE status = 'DRAFT' ORDER BY occurredAtEpochMs DESC, id DESC")
    fun observeInbox(): Flow<List<DraftEntity>>

    @Query("SELECT * FROM drafts WHERE status = 'SKIPPED' ORDER BY occurredAtEpochMs DESC, id DESC")
    fun observeSkipped(): Flow<List<DraftEntity>>

    @Query("SELECT * FROM drafts WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): DraftEntity?

    @Query("SELECT * FROM drafts ORDER BY id ASC")
    suspend fun readAll(): List<DraftEntity>

    @Query("DELETE FROM drafts")
    suspend fun deleteAll(): Int

    @Query(
        "UPDATE drafts SET direction = :direction, note = :note, status = 'CONFIRMED' " +
            "WHERE id = :id AND status = 'DRAFT'",
    )
    suspend fun markConfirmed(id: Long, direction: String, note: String?): Int

    @Query("UPDATE drafts SET status = 'SKIPPED' WHERE id = :id AND status = 'DRAFT'")
    suspend fun markSkipped(id: Long): Int

    @Query("UPDATE drafts SET status = 'SKIPPED' WHERE id = :id AND status = 'CONFIRMED'")
    suspend fun markSkippedFromConfirmed(id: Long): Int

    @Query("UPDATE drafts SET status = 'CONFIRMED' WHERE id = :id AND status = 'SKIPPED'")
    suspend fun markConfirmedFromSkipped(id: Long): Int

    @Query("UPDATE drafts SET status = 'DRAFT' WHERE id = :id AND status = 'SKIPPED'")
    suspend fun restoreSkippedToDraft(id: Long): Int

    @Query(
        "UPDATE drafts SET amountVnd = :amountVnd, direction = :direction, note = :note " +
            "WHERE id = :id AND status = 'DRAFT'",
    )
    suspend fun updateDraftFields(id: Long, amountVnd: Long, direction: String, note: String?): Int

    @Query("DELETE FROM drafts WHERE id = :id AND status = 'DRAFT'")
    suspend fun deleteDraft(id: Long): Int

    @Query("SELECT * FROM drafts WHERE balanceVnd IS NOT NULL ORDER BY occurredAtEpochMs DESC, id DESC")
    fun observeReportedCandidates(): Flow<List<DraftEntity>>
}
