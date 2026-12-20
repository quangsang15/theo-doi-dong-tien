package vn.sothuchi.domain

/**
 * Storage port for atomic debt/transfer/person operations. The Room implementation wraps
 * [inTransaction] in `RoomDatabase.withTransaction`; JVM tests provide an in-memory fake.
 * Every insert/update/delete is explicit and checked for exact affected rows by
 * [DebtTransferRepository].
 */
interface DebtTransferStore {
    suspend fun <T> inTransaction(block: suspend () -> T): T

    suspend fun findDraft(draftId: Long): DraftRecord?

    suspend fun ledgerExistsForDraft(draftId: Long): Boolean

    suspend fun markDraftConfirmed(draftId: Long, direction: Direction, note: String?): Int

    suspend fun markSkippedFromConfirmed(draftId: Long): Int

    suspend fun markConfirmedFromSkipped(draftId: Long): Int

    suspend fun findAccount(source: TransactionSource): Account?

    suspend fun findPersonById(id: Long): Person?

    suspend fun findPersonByName(name: String): Person?

    /** Inserts a normalized person name with ABORT and returns the generated id. */
    suspend fun insertPerson(name: String): Long

    /** All stored ledger rows for a person (used to derive remaining debt per direction). */
    suspend fun listLedgerEntriesForPerson(personId: Long): List<LedgerStoredEntry>

    suspend fun findLedgerById(id: Long): LedgerStoredEntry?

    /**
     * Loads every row with `id = transferId OR transferId = :transferId` ordered by id ASC.
     * Implementations must fail closed (throw) when a raw row cannot be mapped to a valid shape.
     */
    suspend fun listTransferGroup(transferId: Long): List<LedgerStoredEntry>

    suspend fun insertDebtPosting(
        kind: LedgerKind,
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
        personId: Long,
        draftId: Long? = null,
    ): Long

    /** Inserts the transfer OUT anchor (kind TRANSFER, direction OUT, transferId null). */
    suspend fun insertTransferAnchor(
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
    ): Long

    /** Conditional self-link: `SET transferId = :anchorId WHERE id = :anchorId AND transferId IS NULL`. */
    suspend fun setTransferAnchorId(anchorId: Long): Int

    /** Inserts the transfer IN leg (kind TRANSFER, direction IN) linked to [transferId]. */
    suspend fun insertTransferLeg(
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
        transferId: Long,
    ): Long

    /** Inserts the optional fee row (kind EXPENSE, direction OUT) linked to [transferId]. */
    suspend fun insertTransferFee(
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
        transferId: Long,
    ): Long

    /** Unconditional-by-id delete (callers validate D3 row ownership before calling). */
    suspend fun deleteLedgerRow(id: Long): Int

    suspend fun deleteLedgerRows(ids: List<Long>): Int

    suspend fun insertLedgerExact(entry: LedgerStoredEntry): Long

    suspend fun insertAllLedgerExact(entries: List<LedgerStoredEntry>): List<Long>
}
