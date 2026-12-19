package vn.sothuchi.domain

/**
 * Backup domain model (format version 2; version 1 documents are upgraded in memory on decode).
 * Contains only already-stored fields and user-authored names/notes/categories: never raw
 * notification text, OTP/auth codes, account numbers or device ids. [exportedAtEpochMs] is
 * metadata and is ignored when comparing round-trip data.
 */
data class BackupAccount(
    val source: TransactionSource,
    val openingBalanceVnd: Long,
)

data class BackupPerson(
    val id: Long,
    val name: String,
)

data class BackupDraft(
    val id: Long,
    val source: TransactionSource,
    val amountVnd: Long,
    val direction: Direction,
    val occurredAtEpochMs: Long,
    val balanceVnd: Long?,
    val dedupeKey: String,
    val note: String?,
    val status: DraftStatus,
)

data class BackupLedgerEntry(
    val id: Long,
    val account: TransactionSource,
    val amountVnd: Long,
    val direction: Direction,
    val occurredAtEpochMs: Long,
    val note: String?,
    val category: BasicCategory?,
    val draftId: Long?,
    val kind: LedgerKind = LedgerKind.legacyKindFor(direction),
    val personId: Long? = null,
    val transferId: Long? = null,
)

data class BackupData(
    val accounts: List<BackupAccount>,
    val drafts: List<BackupDraft>,
    val ledgerEntries: List<BackupLedgerEntry>,
    val persons: List<BackupPerson> = emptyList(),
)

data class BackupDocument(
    val exportedAtEpochMs: Long,
    val data: BackupData,
)

data class BackupCounts(
    val accounts: Int,
    val draftsTotal: Int,
    val draftsDraft: Int,
    val draftsConfirmed: Int,
    val draftsSkipped: Int,
    val ledgerEntries: Int,
    val persons: Int = 0,
) {
    companion object {
        fun from(data: BackupData): BackupCounts = BackupCounts(
            accounts = data.accounts.size,
            draftsTotal = data.drafts.size,
            draftsDraft = data.drafts.count { it.status == DraftStatus.DRAFT },
            draftsConfirmed = data.drafts.count { it.status == DraftStatus.CONFIRMED },
            draftsSkipped = data.drafts.count { it.status == DraftStatus.SKIPPED },
            ledgerEntries = data.ledgerEntries.size,
            persons = data.persons.size,
        )
    }
}

data class ValidatedBackup(
    val document: BackupDocument,
    val counts: BackupCounts,
    val sourceVersion: Long = BackupCodec.VERSION,
) {
    val data: BackupData get() = document.data
}

data class SnapshotInfo(
    val name: String,
    val timestampMs: Long,
    val sizeBytes: Long,
)

interface BackupStore {
    suspend fun <T> inTransaction(block: suspend () -> T): T

    suspend fun readSnapshot(): BackupData

    suspend fun replaceAll(data: BackupData)
}

interface SnapshotStore {
    suspend fun writeSnapshot(bytes: ByteArray, timestampMs: Long): SnapshotInfo

    suspend fun listSnapshots(): List<SnapshotInfo>

    suspend fun readSnapshot(name: String): ByteArray?

    suspend fun prune(keep: Int)
}
