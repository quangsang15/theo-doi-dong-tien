package vn.sothuchi.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PersonDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(person: PersonEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExact(person: PersonEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAllExact(persons: List<PersonEntity>): List<Long>

    @Query("SELECT * FROM persons WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): PersonEntity?

    @Query("SELECT * FROM persons WHERE name = :name LIMIT 1")
    suspend fun findByName(name: String): PersonEntity?

    @Query("SELECT * FROM persons ORDER BY id ASC")
    suspend fun readAll(): List<PersonEntity>

    @Query("SELECT * FROM persons ORDER BY id ASC")
    fun observeAll(): Flow<List<PersonEntity>>

    @Query("DELETE FROM persons")
    suspend fun deleteAll(): Int
}
