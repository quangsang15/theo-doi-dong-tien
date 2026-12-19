package vn.sothuchi.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import vn.sothuchi.domain.DraftStatus

@Entity(
    tableName = "drafts",
    indices = [Index(value = ["dedupeKey"], unique = true)],
)
data class DraftEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val source: String,
    val amountVnd: Long,
    val direction: String,
    val occurredAtEpochMs: Long,
    val balanceVnd: Long?,
    val dedupeKey: String,
    val note: String? = null,
    @ColumnInfo(defaultValue = "'DRAFT'")
    val status: String = DraftStatus.DRAFT.name,
)
