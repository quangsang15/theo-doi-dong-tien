package vn.sothuchi.domain

/**
 * Storage port for atomic ledger operations. The Room implementation wraps [inTransaction] in
 * `RoomDatabase.withTransaction`; JVM tests provide an in-memory fake. Every mutation is an
 * explicit conditional statement checked for exactly one affected row by the repository.
 */
interface LedgerStore {
    suspend fun <T> inTransaction(block: suspend () -> T): T

    suspend fun findDraft(draftId: Long): DraftRecord?

    suspend fun findAccount(source: TransactionSource): Account?

    suspend fun ledgerExistsForDraft(draftId: Long): Boolean

    suspend fun insertLedger(
        draftId: Long,
        source: TransactionSource,
        amountVnd: Long,
        direction: Direction,
        occurredAtEpochMs: Long,
        note: String?,
    ): Long

    suspend fun markDraftConfirmed(draftId: Long, direction: Direction, note: String?): Int

    suspend fun markDraftSkipped(draftId: Long): Int

    suspend fun updateOpeningBalance(source: TransactionSource, openingBalanceVnd: Long): Int

    suspend fun insertManualLedger(
        source: TransactionSource,
        amountVnd: Long,
        direction: Direction,
        occurredAtEpochMs: Long,
        note: String?,
        category: BasicCategory,
    ): Long

    suspend fun findLedgerById(id: Long): LedgerStoredEntry?

    suspend fun insertLedgerExact(entry: LedgerStoredEntry): Long

    suspend fun updateLedger(
        id: Long,
        source: TransactionSource,
        amountVnd: Long,
        direction: Direction,
        occurredAtEpochMs: Long,
        note: String?,
        category: BasicCategory?,
    ): Int

    suspend fun deleteLedgerById(id: Long): Int

    suspend fun updateDraftFields(id: Long, amountVnd: Long, direction: Direction, note: String?): Int

    suspend fun deleteDraftById(id: Long): Int

    suspend fun insertDraftExact(record: DraftRecord): Long

    suspend fun restoreSkippedToDraft(id: Long): Int

    suspend fun markSkippedFromConfirmed(id: Long): Int

    suspend fun markConfirmedFromSkipped(id: Long): Int
}
