package vn.sothuchi.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "ledger_entries",
    indices = [
        Index(value = ["draftId"], unique = true),
        Index(value = ["accountId"]),
        Index(value = ["personId"]),
        Index(value = ["transferId"]),
    ],
)
data class LedgerEntryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val accountId: Long,
    val amountVnd: Long,
    val direction: String,
    val occurredAtEpochMs: Long,
    val note: String?,
    val draftId: Long?,
    val category: String? = null,
    @ColumnInfo(defaultValue = "'EXPENSE'")
    val kind: String,
    val personId: Long? = null,
    val transferId: Long? = null,
)
