package vn.sothuchi.domain

enum class DebtRejection {
    INVALID_KIND,
    MISSING_ACCOUNT,
    INVALID_AMOUNT,
    INVALID_TIME,
    INVALID_NOTE,
    MISSING_PERSON,
    INVALID_PERSON_NAME,
    NEW_PERSON_NOT_ALLOWED,
    AMBIGUOUS_PERSON,
    PERSON_NOT_FOUND,
    EXCEEDS_RECEIVABLE,
    EXCEEDS_PAYABLE,
    NOT_FOUND,
    INVALID_STATE,
    DEPENDENT_POSTINGS,
    SKIPPED,
}

enum class TransferRejection {
    MISSING_ACCOUNT,
    SAME_ACCOUNT,
    INVALID_AMOUNT,
    INVALID_FEE,
    INVALID_TIME,
    INVALID_NOTE,
    NOT_FOUND,
    INVALID_STATE,
}

sealed interface AddDebtResult {
    data class Added(
        val ledgerId: Long,
        val personId: Long,
        val createdPerson: Boolean,
    ) : AddDebtResult

    data class Rejected(val reason: DebtRejection) : AddDebtResult
    data object Failed : AddDebtResult
}

sealed interface DeleteDebtResult {
    data class Deleted(val entry: LedgerStoredEntry) : DeleteDebtResult
    data class Rejected(val reason: DebtRejection) : DeleteDebtResult
    data object Failed : DeleteDebtResult
}

sealed interface AddTransferResult {
    data class Added(val transferId: Long, val legCount: Int) : AddTransferResult
    data class Rejected(val reason: TransferRejection) : AddTransferResult
    data object Failed : AddTransferResult
}

sealed interface DeleteTransferResult {
    data class Deleted(val transferId: Long, val rows: List<LedgerStoredEntry>) : DeleteTransferResult
    data class Rejected(val reason: TransferRejection) : DeleteTransferResult
    data object Failed : DeleteTransferResult
}

/**
 * Orchestrates D3 debt postings, internal transfers, person get-or-create and exact undo
 * restore over [DebtTransferStore]. Every mutation runs in one transaction; any exception
 * rolls the whole transaction back and returns [Failed]. Guards run on derived remaining
 * computed inside the same transaction; nothing is clamped or silently rewritten.
 */
class DebtTransferRepository(private val store: DebtTransferStore) {

    suspend fun addDebtPosting(
        kind: LedgerKind?,
        source: TransactionSource?,
        amountVnd: Long,
        occurredAtEpochMs: Long,
        rawNote: String?,
        existingPersonId: Long?,
        rawNewPersonName: String?,
    ): AddDebtResult {
        val validatedKind = kind?.takeIf { it.isDebt }
            ?: return AddDebtResult.Rejected(DebtRejection.INVALID_KIND)
        if (source == null) return AddDebtResult.Rejected(DebtRejection.MISSING_ACCOUNT)
        if (amountVnd <= 0L) return AddDebtResult.Rejected(DebtRejection.INVALID_AMOUNT)
        if (occurredAtEpochMs < 0L) return AddDebtResult.Rejected(DebtRejection.INVALID_TIME)
        val note = when (val normalized = NoteNormalizer.normalize(rawNote)) {
            is NoteNormalization.Rejected -> return AddDebtResult.Rejected(DebtRejection.INVALID_NOTE)
            is NoteNormalization.Accepted -> normalized.note
        }
        val personParams = when (val result = validatePersonParams(validatedKind, existingPersonId, rawNewPersonName)) {
            is PersonParamsResult.Rejected -> return AddDebtResult.Rejected(result.reason)
            is PersonParamsResult.Valid -> result
        }
        return try {
            store.inTransaction {
                store.findAccount(source)
                    ?: return@inTransaction AddDebtResult.Rejected(DebtRejection.MISSING_ACCOUNT)
                val resolved = when (val result = resolvePersonAndGuard(validatedKind, personParams, amountVnd)) {
                    is PersonResolveResult.Rejected -> return@inTransaction AddDebtResult.Rejected(result.reason)
                    is PersonResolveResult.Resolved -> result
                }
                val direction = validatedKind.fixedDirection ?: throw IllegalStateException()
                if (!validatedKind.allows(direction)) throw IllegalStateException()
                val ledgerId = store.insertDebtPosting(
                    kind = validatedKind,
                    source = source,
                    amountVnd = amountVnd,
                    occurredAtEpochMs = occurredAtEpochMs,
                    note = note,
                    personId = resolved.personId,
                )
                if (ledgerId <= 0L) throw IllegalStateException()
                AddDebtResult.Added(
                    ledgerId = ledgerId,
                    personId = resolved.personId,
                    createdPerson = resolved.createdPerson,
                )
            }
        } catch (_: Exception) {
            AddDebtResult.Failed
        }
    }

    suspend fun confirmDraftAsDebt(
        draftId: Long,
        kind: LedgerKind?,
        rawNote: String?,
        existingPersonId: Long?,
        rawNewPersonName: String?,
    ): DebtConfirmResult {
        if (kind == null || !kind.isDebt) {
            return DebtConfirmResult.Rejected(DebtRejection.INVALID_KIND)
        }
        val personParams = when (val result = validatePersonParams(kind, existingPersonId, rawNewPersonName)) {
            is PersonParamsResult.Rejected -> return DebtConfirmResult.Rejected(result.reason)
            is PersonParamsResult.Valid -> result
        }
        return try {
            store.inTransaction {
                val draft = store.findDraft(draftId)
                    ?: return@inTransaction DebtConfirmResult.Rejected(DebtRejection.NOT_FOUND)
                when (draft.status) {
                    DraftStatus.CONFIRMED -> return@inTransaction DebtConfirmResult.AlreadyConfirmed
                    DraftStatus.SKIPPED -> return@inTransaction DebtConfirmResult.Rejected(DebtRejection.SKIPPED)
                    DraftStatus.DRAFT -> confirmDraftAsDebtInTransaction(kind, draft, rawNote, personParams)
                }
            }
        } catch (_: Exception) {
            if (ledgerExistsForDraftSafely(draftId)) {
                DebtConfirmResult.AlreadyConfirmed
            } else {
                DebtConfirmResult.Failed
            }
        }
    }

    private suspend fun confirmDraftAsDebtInTransaction(
        kind: LedgerKind,
        draft: DraftRecord,
        rawNote: String?,
        personParams: PersonParamsResult.Valid,
    ): DebtConfirmResult {
        if (draft.amountVnd <= 0L) {
            return DebtConfirmResult.Rejected(DebtRejection.INVALID_AMOUNT)
        }
        val note = when (val normalized = NoteNormalizer.normalize(rawNote)) {
            is NoteNormalization.Rejected -> return DebtConfirmResult.Rejected(DebtRejection.INVALID_NOTE)
            is NoteNormalization.Accepted -> normalized.note
        }
        store.findAccount(draft.source)
            ?: return DebtConfirmResult.Rejected(DebtRejection.MISSING_ACCOUNT)
        val resolved = when (val result = resolvePersonAndGuard(kind, personParams, draft.amountVnd)) {
            is PersonResolveResult.Rejected -> return DebtConfirmResult.Rejected(result.reason)
            is PersonResolveResult.Resolved -> result
        }
        val direction = kind.fixedDirection ?: throw IllegalStateException()
        if (!kind.allows(direction)) throw IllegalStateException()
        val ledgerId = store.insertDebtPosting(
            kind = kind,
            source = draft.source,
            amountVnd = draft.amountVnd,
            occurredAtEpochMs = draft.occurredAtEpochMs,
            note = note,
            personId = resolved.personId,
            draftId = draft.id,
        )
        if (ledgerId <= 0L) throw IllegalStateException()
        val updatedRows = store.markDraftConfirmed(draft.id, direction, note)
        if (updatedRows != 1) throw IllegalStateException()
        return DebtConfirmResult.Posted(ledgerId)
    }

    private sealed interface PersonParamsResult {
        data class Valid(
            val existingPersonId: Long?,
            val normalizedNewName: String?,
        ) : PersonParamsResult

        data class Rejected(val reason: DebtRejection) : PersonParamsResult
    }

    private sealed interface PersonResolveResult {
        data class Resolved(
            val personId: Long,
            val createdPerson: Boolean,
        ) : PersonResolveResult

        data class Rejected(val reason: DebtRejection) : PersonResolveResult
    }

    private fun validatePersonParams(
        kind: LedgerKind,
        existingPersonId: Long?,
        rawNewPersonName: String?,
    ): PersonParamsResult {
        if (existingPersonId != null && existingPersonId <= 0L) {
            return PersonParamsResult.Rejected(DebtRejection.PERSON_NOT_FOUND)
        }
        val newNameProvided = rawNewPersonName != null && rawNewPersonName.isNotBlank()
        if (existingPersonId != null && newNameProvided) {
            return PersonParamsResult.Rejected(DebtRejection.AMBIGUOUS_PERSON)
        }
        if (existingPersonId == null && !newNameProvided) {
            return PersonParamsResult.Rejected(DebtRejection.MISSING_PERSON)
        }
        var normalizedNewName: String? = null
        if (newNameProvided) {
            if (!kind.allowsNewPerson()) {
                return PersonParamsResult.Rejected(DebtRejection.NEW_PERSON_NOT_ALLOWED)
            }
            when (val nameResult = PersonNameNormalizer.normalize(rawNewPersonName)) {
                is PersonNameNormalization.Rejected ->
                    return PersonParamsResult.Rejected(DebtRejection.INVALID_PERSON_NAME)
                is PersonNameNormalization.Accepted -> normalizedNewName = nameResult.name
            }
        }
        return PersonParamsResult.Valid(existingPersonId, normalizedNewName)
    }

    private suspend fun resolvePersonAndGuard(
        kind: LedgerKind,
        params: PersonParamsResult.Valid,
        amountVnd: Long,
    ): PersonResolveResult {
        val resolvedPersonId: Long
        val createdPerson: Boolean
        if (params.existingPersonId != null) {
            val person = store.findPersonById(params.existingPersonId)
                ?: return PersonResolveResult.Rejected(DebtRejection.PERSON_NOT_FOUND)
            resolvedPersonId = person.id
            createdPerson = false
        } else {
            val normalizedName = params.normalizedNewName ?: throw IllegalStateException()
            val existing = store.findPersonByName(normalizedName)
            if (existing != null) {
                resolvedPersonId = existing.id
                createdPerson = false
            } else {
                val newId = store.insertPerson(normalizedName)
                if (newId <= 0L) throw IllegalStateException()
                resolvedPersonId = newId
                createdPerson = true
            }
        }
        if (kind == LedgerKind.DEBT_COLLECT || kind == LedgerKind.DEBT_REPAY) {
            val entries = store.listLedgerEntriesForPerson(resolvedPersonId).map { it.toDomain() }
            if (kind == LedgerKind.DEBT_COLLECT) {
                val receivable = DebtCalculator.receivable(resolvedPersonId, entries)
                if (amountVnd > receivable) {
                    return PersonResolveResult.Rejected(DebtRejection.EXCEEDS_RECEIVABLE)
                }
            } else {
                val payable = DebtCalculator.payable(resolvedPersonId, entries)
                if (amountVnd > payable) {
                    return PersonResolveResult.Rejected(DebtRejection.EXCEEDS_PAYABLE)
                }
            }
        }
        return PersonResolveResult.Resolved(resolvedPersonId, createdPerson)
    }

    private suspend fun ledgerExistsForDraftSafely(draftId: Long): Boolean =
        try {
            store.ledgerExistsForDraft(draftId)
        } catch (_: Exception) {
            false
        }

    suspend fun deleteDebtPosting(id: Long): DeleteDebtResult {
        return try {
            store.inTransaction {
                val row = store.findLedgerById(id)
                    ?: return@inTransaction DeleteDebtResult.Rejected(DebtRejection.NOT_FOUND)
                if (!isValidDebtRow(row)) {
                    return@inTransaction DeleteDebtResult.Rejected(DebtRejection.INVALID_STATE)
                }
                val personId = row.personId ?: return@inTransaction DeleteDebtResult.Rejected(DebtRejection.INVALID_STATE)
                val linkedDraftId = row.draftId
                if (linkedDraftId != null) {
                    val draft = store.findDraft(linkedDraftId)
                    if (draft == null || draft.status != DraftStatus.CONFIRMED) {
                        return@inTransaction DeleteDebtResult.Rejected(DebtRejection.INVALID_STATE)
                    }
                }
                val remaining = store.listLedgerEntriesForPerson(personId)
                    .filter { it.id != row.id }
                    .map { it.toDomain() }
                val receivable = DebtCalculator.receivable(personId, remaining)
                val payable = DebtCalculator.payable(personId, remaining)
                if (receivable < 0L || payable < 0L) {
                    return@inTransaction DeleteDebtResult.Rejected(DebtRejection.DEPENDENT_POSTINGS)
                }
                if (linkedDraftId != null) {
                    val draftRows = store.markSkippedFromConfirmed(linkedDraftId)
                    if (draftRows != 1) throw IllegalStateException()
                }
                val affected = store.deleteLedgerRow(row.id)
                if (affected != 1) throw IllegalStateException()
                DeleteDebtResult.Deleted(row)
            }
        } catch (_: Exception) {
            DeleteDebtResult.Failed
        }
    }

    suspend fun undoDeleteDebtPosting(previous: LedgerStoredEntry): UndoResult {
        return try {
            store.inTransaction {
                if (!isValidDebtRow(previous)) throw IllegalStateException()
                val personId = previous.personId ?: throw IllegalStateException()
                if (store.findPersonById(personId) == null) throw IllegalStateException()
                store.insertLedgerExact(previous)
                val entries = store.listLedgerEntriesForPerson(personId).map { it.toDomain() }
                val receivable = DebtCalculator.receivable(personId, entries)
                val payable = DebtCalculator.payable(personId, entries)
                if (receivable < 0L || payable < 0L) throw IllegalStateException()
                val linkedDraftId = previous.draftId
                if (linkedDraftId != null) {
                    val draftRows = store.markConfirmedFromSkipped(linkedDraftId)
                    if (draftRows != 1) throw IllegalStateException()
                }
                UndoResult.Restored
            }
        } catch (_: Exception) {
            UndoResult.Failed
        }
    }

    suspend fun addTransfer(
        fromSource: TransactionSource?,
        toSource: TransactionSource?,
        amountVnd: Long,
        feeVnd: Long?,
        occurredAtEpochMs: Long,
        rawNote: String?,
    ): AddTransferResult {
        if (fromSource == null || toSource == null) {
            return AddTransferResult.Rejected(TransferRejection.MISSING_ACCOUNT)
        }
        if (fromSource == toSource) return AddTransferResult.Rejected(TransferRejection.SAME_ACCOUNT)
        if (amountVnd <= 0L) return AddTransferResult.Rejected(TransferRejection.INVALID_AMOUNT)
        if (feeVnd != null && feeVnd < 0L) return AddTransferResult.Rejected(TransferRejection.INVALID_FEE)
        if (occurredAtEpochMs < 0L) return AddTransferResult.Rejected(TransferRejection.INVALID_TIME)
        val note = when (val normalized = NoteNormalizer.normalize(rawNote)) {
            is NoteNormalization.Rejected -> return AddTransferResult.Rejected(TransferRejection.INVALID_NOTE)
            is NoteNormalization.Accepted -> normalized.note
        }
        val fee = feeVnd ?: 0L
        return try {
            store.inTransaction {
                store.findAccount(fromSource)
                    ?: return@inTransaction AddTransferResult.Rejected(TransferRejection.MISSING_ACCOUNT)
                store.findAccount(toSource)
                    ?: return@inTransaction AddTransferResult.Rejected(TransferRejection.MISSING_ACCOUNT)
                val anchorId = store.insertTransferAnchor(
                    source = fromSource,
                    amountVnd = amountVnd,
                    occurredAtEpochMs = occurredAtEpochMs,
                    note = note,
                )
                if (anchorId <= 0L) throw IllegalStateException()
                val anchorUpdated = store.setTransferAnchorId(anchorId)
                if (anchorUpdated != 1) throw IllegalStateException()
                val legId = store.insertTransferLeg(
                    source = toSource,
                    amountVnd = amountVnd,
                    occurredAtEpochMs = occurredAtEpochMs,
                    note = note,
                    transferId = anchorId,
                )
                if (legId <= 0L) throw IllegalStateException()
                var legCount = 2
                if (fee > 0L) {
                    val feeId = store.insertTransferFee(
                        source = fromSource,
                        amountVnd = fee,
                        occurredAtEpochMs = occurredAtEpochMs,
                        note = note,
                        transferId = anchorId,
                    )
                    if (feeId <= 0L) throw IllegalStateException()
                    legCount = 3
                }
                AddTransferResult.Added(transferId = anchorId, legCount = legCount)
            }
        } catch (_: Exception) {
            AddTransferResult.Failed
        }
    }

    suspend fun deleteTransferGroup(rowId: Long): DeleteTransferResult {
        return try {
            store.inTransaction {
                val clicked = store.findLedgerById(rowId)
                    ?: return@inTransaction DeleteTransferResult.Rejected(TransferRejection.NOT_FOUND)
                val groupId = clicked.transferId
                    ?: return@inTransaction DeleteTransferResult.Rejected(TransferRejection.INVALID_STATE)
                val rows = store.listTransferGroup(groupId)
                if (!isValidTransferGroup(rows, expectedGroupId = groupId)) {
                    return@inTransaction DeleteTransferResult.Rejected(TransferRejection.INVALID_STATE)
                }
                val ids = rows.map { it.id }
                val deletedCount = store.deleteLedgerRows(ids)
                if (deletedCount != rows.size) throw IllegalStateException()
                DeleteTransferResult.Deleted(transferId = groupId, rows = rows)
            }
        } catch (_: Exception) {
            DeleteTransferResult.Failed
        }
    }

    suspend fun undoDeleteTransferGroup(previousRows: List<LedgerStoredEntry>): UndoResult {
        return try {
            store.inTransaction {
                val anchor = previousRows.firstOrNull { row ->
                    row.kind == LedgerKind.TRANSFER &&
                        row.direction == Direction.OUT &&
                        row.transferId == row.id
                } ?: throw IllegalStateException()
                if (!isValidTransferGroup(previousRows, expectedGroupId = anchor.id)) {
                    throw IllegalStateException()
                }
                val inserted = store.insertAllLedgerExact(previousRows)
                if (inserted.size != previousRows.size) throw IllegalStateException()
                UndoResult.Restored
            }
        } catch (_: Exception) {
            UndoResult.Failed
        }
    }

    private fun LedgerStoredEntry.toDomain(): LedgerEntry = LedgerEntry(
        id = id,
        source = source,
        amountVnd = amountVnd,
        direction = direction,
        occurredAtEpochMs = occurredAtEpochMs,
        note = note,
        category = category,
        kind = kind,
        personId = personId,
        transferId = transferId,
    )

    private fun isValidDebtRow(row: LedgerStoredEntry): Boolean {
        if (!row.kind.isDebt) return false
        if (!row.kind.allows(row.direction)) return false
        if (row.personId == null || row.transferId != null) return false
        if (row.amountVnd <= 0L || row.occurredAtEpochMs < 0L) return false
        if (row.category != null) return false
        return true
    }

    private fun isValidTransferGroup(rows: List<LedgerStoredEntry>, expectedGroupId: Long): Boolean {
        if (rows.size !in 2..3) return false
        if (rows.any { it.transferId != expectedGroupId }) return false
        val anchor = rows.firstOrNull { it.id == expectedGroupId } ?: return false
        if (anchor.kind != LedgerKind.TRANSFER || anchor.direction != Direction.OUT) return false
        if (anchor.transferId != anchor.id) return false
        if (anchor.personId != null || anchor.category != null || anchor.draftId != null) return false
        if (anchor.amountVnd <= 0L || anchor.occurredAtEpochMs < 0L) return false
        val others = rows.filter { it.id != anchor.id }
        if (others.size !in 1..2) return false
        val legs = others.filter { it.kind == LedgerKind.TRANSFER }
        if (legs.size != 1) return false
        val fees = others.filter { it.kind == LedgerKind.EXPENSE }
        if (fees.size != others.size - 1) return false
        val leg = legs.single()
        if (leg.direction != Direction.IN) return false
        if (leg.source == anchor.source) return false
        if (leg.amountVnd != anchor.amountVnd) return false
        if (leg.occurredAtEpochMs != anchor.occurredAtEpochMs) return false
        if (leg.note != anchor.note) return false
        if (leg.personId != null || leg.category != null || leg.draftId != null) return false
        if (leg.transferId != expectedGroupId) return false
        if (fees.size > 1) return false
        if (fees.isNotEmpty()) {
            val fee = fees.single()
            if (fee.direction != Direction.OUT) return false
            if (fee.source != anchor.source) return false
            if (fee.amountVnd <= 0L) return false
            if (fee.occurredAtEpochMs != anchor.occurredAtEpochMs) return false
            if (fee.note != anchor.note) return false
            if (fee.personId != null || fee.category != null || fee.draftId != null) return false
            if (fee.transferId != expectedGroupId) return false
        }
        return true
    }
}
