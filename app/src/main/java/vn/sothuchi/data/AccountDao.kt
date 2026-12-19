package vn.sothuchi.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExact(account: AccountEntity): Long

    @Query("SELECT * FROM accounts ORDER BY id ASC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY id ASC")
    suspend fun readAll(): List<AccountEntity>

    @Query("DELETE FROM accounts")
    suspend fun deleteAll(): Int

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): AccountEntity?

    @Query("SELECT * FROM accounts WHERE sourceKey = :sourceKey LIMIT 1")
    suspend fun findBySourceKey(sourceKey: String): AccountEntity?

    @Query("UPDATE accounts SET openingBalanceVnd = :openingBalanceVnd WHERE sourceKey = :sourceKey")
    suspend fun updateOpeningBalance(sourceKey: String, openingBalanceVnd: Long): Int
}
