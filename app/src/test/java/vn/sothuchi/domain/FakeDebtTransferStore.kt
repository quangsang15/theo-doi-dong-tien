package vn.sothuchi.domain

/**
 * In-memory transactional fake for [DebtTransferStore] with snapshot rollback semantics and
 * fault-injection hooks for tests. Synthetic data only.
 */
class FakeDebtTransferStore : DebtTransferStore {
    val accounts = LinkedHashMap<TransactionSource, Account>()
    val persons = LinkedHashMap<Long, Person>()
    val ledger = LinkedHashMap<Long, LedgerStoredEntry>()
    val drafts = LinkedHashMap<Long, DraftRecord>()
    var nextPersonId = 1L
    var nextLedgerId = 1L
    var transactionCount = 0

    var failInsertPerson = false
    var failInsertDebtPosting = false
    var failInsertTransferAnchor = false
    var setTransferAnchorIdResult: Int? = null
    var failInsertTransferLeg = false
    var failInsertTransferFee = false
    var deleteRowResult: Int? = null
    var deleteRowsResult: Int? = null
    var markDraftConfirmedResult: Int? = null
    var markSkippedFromConfirmedResult: Int? = null
    var markConfirmedFromSkippedResult: Int? = null
    val failExactIds = HashSet<Long>()
    val failAllExactIds = HashSet<Long>()

    fun seedAccounts(openings: Map<TransactionSource, Long> = TransactionSource.entries.associateWith { 0L }) {
        openings.forEach { (source, opening) -> accounts[source] = Account(source, opening) }
    }

    fun putPerson(id: Long, name: String) {
        persons[id] = Person(id, name)
        if (id >= nextPersonId) nextPersonId = id + 1
    }

    fun putLedger(entry: LedgerStoredEntry) {
        ledger[entry.id] = entry
        if (entry.id >= nextLedgerId) nextLedgerId = entry.id + 1
    }

    fun putDraft(draft: DraftRecord) {
        drafts[draft.id] = draft
    }

    fun derivedFor(source: TransactionSource): Long {
        var total = accounts[source]?.openingBalanceVnd ?: 0L
        for (entry in ledger.values) {
            if (entry.source != source) continue
            total += when (entry.direction) {
                Direction.IN -> entry.amountVnd
                Direction.OUT -> -entry.amountVnd
            }
        }
        return total
    }

    override suspend fun <T> inTransaction(block: suspend () -> T): T {
        transactionCount++
        val accountsBackup = LinkedHashMap(accounts)
        val personsBackup = LinkedHashMap(persons)
        val ledgerBackup = LinkedHashMap(ledger)
        val draftsBackup = LinkedHashMap(drafts)
        val nextPersonBackup = nextPersonId
        val nextLedgerBackup = nextLedgerId
        return try {
            block()
        } catch (error: Throwable) {
            accounts.clear()
            accounts.putAll(accountsBackup)
            persons.clear()
            persons.putAll(personsBackup)
            ledger.clear()
            ledger.putAll(ledgerBackup)
            drafts.clear()
            drafts.putAll(draftsBackup)
            nextPersonId = nextPersonBackup
            nextLedgerId = nextLedgerBackup
            throw error
        }
    }

    override suspend fun findDraft(draftId: Long): DraftRecord? = drafts[draftId]

    override suspend fun ledgerExistsForDraft(draftId: Long): Boolean =
        ledger.values.any { it.draftId == draftId }

    override suspend fun markDraftConfirmed(draftId: Long, direction: Direction, note: String?): Int {
        markDraftConfirmedResult?.let { return it }
        val current = drafts[draftId] ?: return 0
        if (current.status != DraftStatus.DRAFT) return 0
        drafts[draftId] = current.copy(
            direction = direction,
            note = note,
            status = DraftStatus.CONFIRMED,
        )
        return 1
    }

    override suspend fun markSkippedFromConfirmed(draftId: Long): Int {
        markSkippedFromConfirmedResult?.let { return it }
        val current = drafts[draftId] ?: return 0
        if (current.status != DraftStatus.CONFIRMED) return 0
        drafts[draftId] = current.copy(status = DraftStatus.SKIPPED)
        return 1
    }

    override suspend fun markConfirmedFromSkipped(draftId: Long): Int {
        markConfirmedFromSkippedResult?.let { return it }
        val current = drafts[draftId] ?: return 0
        if (current.status != DraftStatus.SKIPPED) return 0
        drafts[draftId] = current.copy(status = DraftStatus.CONFIRMED)
        return 1
    }

    override suspend fun findAccount(source: TransactionSource): Account? = accounts[source]

    override suspend fun findPersonById(id: Long): Person? = persons[id]

    override suspend fun findPersonByName(name: String): Person? = persons.values.firstOrNull { it.name == name }

    override suspend fun insertPerson(name: String): Long {
        if (failInsertPerson) throw IllegalStateException("synthetic person insert failure")
        if (persons.values.any { it.name == name }) throw IllegalStateException("synthetic unique name conflict")
        val id = nextPersonId++
        persons[id] = Person(id, name)
        return id
    }

    override suspend fun listLedgerEntriesForPerson(personId: Long): List<LedgerStoredEntry> =
        ledger.values.filter { it.personId == personId }.sortedBy { it.id }

    override suspend fun findLedgerById(id: Long): LedgerStoredEntry? = ledger[id]

    override suspend fun listTransferGroup(transferId: Long): List<LedgerStoredEntry> =
        ledger.values.filter { it.id == transferId || it.transferId == transferId }.sortedBy { it.id }

    override suspend fun insertDebtPosting(
        kind: LedgerKind,
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
        personId: Long,
        draftId: Long?,
    ): Long {
        if (failInsertDebtPosting) throw IllegalStateException("synthetic debt insert failure")
        if (draftId != null && ledger.values.any { it.draftId == draftId }) {
            throw IllegalStateException("synthetic unique draftId conflict")
        }
        val direction = kind.fixedDirection ?: throw IllegalStateException()
        val id = nextLedgerId++
        ledger[id] = LedgerStoredEntry(
            id = id,
            source = source,
            amountVnd = amountVnd,
            direction = direction,
            occurredAtEpochMs = occurredAtEpochMs,
            note = note,
            category = null,
            draftId = draftId,
            kind = kind,
            personId = personId,
            transferId = null,
        )
        return id
    }

    override suspend fun insertTransferAnchor(
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
    ): Long {
        if (failInsertTransferAnchor) throw IllegalStateException("synthetic anchor insert failure")
        val id = nextLedgerId++
        ledger[id] = LedgerStoredEntry(
            id = id,
            source = source,
            amountVnd = amountVnd,
            direction = Direction.OUT,
            occurredAtEpochMs = occurredAtEpochMs,
            note = note,
            category = null,
            draftId = null,
            kind = LedgerKind.TRANSFER,
            personId = null,
            transferId = null,
        )
        return id
    }

    override suspend fun setTransferAnchorId(anchorId: Long): Int {
        setTransferAnchorIdResult?.let { return it }
        val row = ledger[anchorId] ?: return 0
        if (row.kind != LedgerKind.TRANSFER || row.direction != Direction.OUT || row.transferId != null) return 0
        ledger[anchorId] = row.copy(transferId = anchorId)
        return 1
    }

    override suspend fun insertTransferLeg(
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
        transferId: Long,
    ): Long {
        if (failInsertTransferLeg) throw IllegalStateException("synthetic leg insert failure")
        val id = nextLedgerId++
        ledger[id] = LedgerStoredEntry(
            id = id,
            source = source,
            amountVnd = amountVnd,
            direction = Direction.IN,
            occurredAtEpochMs = occurredAtEpochMs,
            note = note,
            category = null,
            draftId = null,
            kind = LedgerKind.TRANSFER,
            personId = null,
            transferId = transferId,
        )
        return id
    }

    override suspend fun insertTransferFee(
        source: TransactionSource,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        note: String?,
        transferId: Long,
    ): Long {
        if (failInsertTransferFee) throw IllegalStateException("synthetic fee insert failure")
        val id = nextLedgerId++
        ledger[id] = LedgerStoredEntry(
            id = id,
            source = source,
            amountVnd = amountVnd,
            direction = Direction.OUT,
            occurredAtEpochMs = occurredAtEpochMs,
            note = note,
            category = null,
            draftId = null,
            kind = LedgerKind.EXPENSE,
            personId = null,
            transferId = transferId,
        )
        return id
    }

    override suspend fun deleteLedgerRow(id: Long): Int {
        deleteRowResult?.let { return it }
        return if (ledger.remove(id) != null) 1 else 0
    }

    override suspend fun deleteLedgerRows(ids: List<Long>): Int {
        deleteRowsResult?.let { return it }
        var deleted = 0
        for (id in ids) {
            if (ledger.remove(id) != null) deleted++
        }
        return deleted
    }

    override suspend fun insertLedgerExact(entry: LedgerStoredEntry): Long {
        if (entry.id <= 0L) throw IllegalStateException()
        if (entry.id in failExactIds) throw IllegalStateException("synthetic exact insert failure")
        if (ledger.containsKey(entry.id)) throw IllegalStateException("synthetic primary key conflict")
        if (entry.draftId != null && ledger.values.any { it.draftId == entry.draftId }) {
            throw IllegalStateException("synthetic unique draftId conflict")
        }
        ledger[entry.id] = entry
        if (entry.id >= nextLedgerId) nextLedgerId = entry.id + 1
        return entry.id
    }

    override suspend fun insertAllLedgerExact(entries: List<LedgerStoredEntry>): List<Long> {
        val ids = ArrayList<Long>(entries.size)
        for (entry in entries) {
            if (entry.id <= 0L) throw IllegalStateException()
            if (entry.id in failAllExactIds) throw IllegalStateException("synthetic batch insert failure")
            if (ledger.containsKey(entry.id)) throw IllegalStateException("synthetic primary key conflict")
            ledger[entry.id] = entry
            if (entry.id >= nextLedgerId) nextLedgerId = entry.id + 1
            ids.add(entry.id)
        }
        return ids
    }
}
