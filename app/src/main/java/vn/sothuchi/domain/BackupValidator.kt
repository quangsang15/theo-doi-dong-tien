package vn.sothuchi.domain

internal class BackupValidationFailure(val error: BackupError) : Exception()

/**
 * Strict schema + cross-table validator for backup format versions 1 and 2.
 *
 * Version 1 is validated against its exact legacy key sets and upgraded in memory (
 * `persons = []`, `kind` derived from direction, `personId`/`transferId = null`). Version 2
 * adds strict person rows and D3 posting shape rules (debt/person, transfer group anchor/leg/fee,
 * debt remaining >= 0 overflow-safe, no draft links on transfer/fee rows; draft-linked debt rows
 * require a CONFIRMED draft via cross-reference validation). Unknown/missing/duplicate fields,
 * ids or links reject the whole document with a safe error enum.
 */
internal object BackupValidator {

    private val TOP_KEYS_V1 = setOf("format", "version", "exportedAtEpochMs", "accounts", "drafts", "ledgerEntries")
    private val TOP_KEYS_V2 = setOf(
        "format", "version", "exportedAtEpochMs", "accounts", "persons", "drafts", "ledgerEntries",
    )
    private val ACCOUNT_KEYS = setOf("sourceKey", "openingBalanceVnd")
    private val PERSON_KEYS = setOf("id", "name")
    private val DRAFT_KEYS = setOf(
        "id", "source", "amountVnd", "direction", "occurredAtEpochMs",
        "balanceVnd", "dedupeKey", "note", "status",
    )
    private val LEDGER_KEYS_V1 = setOf(
        "id", "account", "amountVnd", "direction", "occurredAtEpochMs",
        "note", "category", "draftId",
    )
    private val LEDGER_KEYS_V2 = LEDGER_KEYS_V1 + setOf("kind", "personId", "transferId")

    fun validate(root: JsonValue): BackupDecodeResult = try {
        BackupDecodeResult.Success(validateOrThrow(root))
    } catch (failure: BackupValidationFailure) {
        BackupDecodeResult.Failure(failure.error)
    }

    private fun invalid(): Nothing = throw BackupValidationFailure(BackupError.INVALID_STRUCTURE)

    private fun unsupported(): Nothing = throw BackupValidationFailure(BackupError.UNSUPPORTED_VERSION)

    private fun validateOrThrow(root: JsonValue): ValidatedBackup {
        val top = root.asObject() ?: invalid()
        val formatValue = top["format"]
        val versionValue = top["version"]
        if (formatValue !is JsonValue.Str || formatValue.value != BackupCodec.FORMAT) unsupported()
        if (versionValue !is JsonValue.IntVal) unsupported()
        return when (versionValue.value) {
            BackupCodec.LEGACY_VERSION_V1 -> validateV1(top)
            BackupCodec.VERSION -> validateV2(top)
            else -> unsupported()
        }
    }

    private fun validateV1(top: Map<String, JsonValue>): ValidatedBackup {
        if (top.keys != TOP_KEYS_V1) invalid()
        val exportedAt = parseExportedAt(top)
        val accounts = validateAccounts(top.getValue("accounts"))
        val drafts = validateDrafts(top.getValue("drafts"))
        val legacyLedger = validateLedgerV1(top.getValue("ledgerEntries"))
        val ledgerEntries = legacyLedger.map { entry ->
            entry.copy(
                kind = LedgerKind.legacyKindFor(entry.direction),
                personId = null,
                transferId = null,
            )
        }
        validateDraftCrossReferences(drafts, ledgerEntries)
        val data = BackupData(
            accounts = accounts,
            drafts = drafts,
            ledgerEntries = ledgerEntries,
            persons = emptyList(),
        )
        return ValidatedBackup(
            document = BackupDocument(exportedAtEpochMs = exportedAt, data = data),
            counts = BackupCounts.from(data),
            sourceVersion = BackupCodec.LEGACY_VERSION_V1,
        )
    }

    private fun validateV2(top: Map<String, JsonValue>): ValidatedBackup {
        if (top.keys != TOP_KEYS_V2) invalid()
        val exportedAt = parseExportedAt(top)
        val accounts = validateAccounts(top.getValue("accounts"))
        val persons = validatePersons(top.getValue("persons"))
        val drafts = validateDrafts(top.getValue("drafts"))
        val ledgerEntries = validateLedgerV2(top.getValue("ledgerEntries"), persons)
        validateDraftCrossReferences(drafts, ledgerEntries)
        validateTransferGroups(ledgerEntries)
        validateDebtNonNegative(persons, ledgerEntries)
        val data = BackupData(
            accounts = accounts,
            drafts = drafts,
            ledgerEntries = ledgerEntries,
            persons = persons,
        )
        return ValidatedBackup(
            document = BackupDocument(exportedAtEpochMs = exportedAt, data = data),
            counts = BackupCounts.from(data),
            sourceVersion = BackupCodec.VERSION,
        )
    }

    private fun parseExportedAt(top: Map<String, JsonValue>): Long {
        val exportedAt = top.getValue("exportedAtEpochMs").asLong() ?: invalid()
        if (exportedAt < 0L) invalid()
        return exportedAt
    }

    private fun validateAccounts(value: JsonValue): List<BackupAccount> {
        val items = value.asArray() ?: invalid()
        if (items.size != TransactionSource.entries.size) invalid()
        val parsed = items.map { item ->
            val obj = item.asObject() ?: invalid()
            if (obj.keys != ACCOUNT_KEYS) invalid()
            val source = TransactionSource.fromStorageKey(obj.getValue("sourceKey").asString() ?: invalid()) ?: invalid()
            val opening = obj.getValue("openingBalanceVnd").asLong() ?: invalid()
            if (opening < 0L) invalid()
            BackupAccount(source = source, openingBalanceVnd = opening)
        }
        val sources = parsed.map { it.source }.toSet()
        if (sources.size != parsed.size || sources != TransactionSource.entries.toSet()) invalid()
        return parsed.sortedBy { it.source.ordinal }
    }

    private fun validatePersons(value: JsonValue): List<BackupPerson> {
        val items = value.asArray() ?: invalid()
        if (items.size > BackupCodec.MAX_RECORD_COUNT) invalid()
        val ids = HashSet<Long>()
        val names = HashSet<String>()
        val result = ArrayList<BackupPerson>(items.size)
        for (item in items) {
            val obj = item.asObject() ?: invalid()
            if (obj.keys != PERSON_KEYS) invalid()
            val id = obj.getValue("id").asLong() ?: invalid()
            if (id <= 0L || !ids.add(id)) invalid()
            val rawName = obj.getValue("name").asString() ?: invalid()
            val normalized = PersonNameNormalizer.normalize(rawName)
            if (normalized !is PersonNameNormalization.Accepted || normalized.name != rawName) invalid()
            if (!names.add(rawName)) invalid()
            result.add(BackupPerson(id = id, name = rawName))
        }
        return result.sortedBy { it.id }
    }

    private fun validateDrafts(value: JsonValue): List<BackupDraft> {
        val items = value.asArray() ?: invalid()
        if (items.size > BackupCodec.MAX_RECORD_COUNT) invalid()
        val ids = HashSet<Long>()
        val dedupeKeys = HashSet<String>()
        val result = ArrayList<BackupDraft>(items.size)
        for (item in items) {
            val obj = item.asObject() ?: invalid()
            if (obj.keys != DRAFT_KEYS) invalid()
            val id = obj.getValue("id").asLong() ?: invalid()
            if (id <= 0L || !ids.add(id)) invalid()
            val source = TransactionSource.fromStorageKey(obj.getValue("source").asString() ?: invalid()) ?: invalid()
            val amount = obj.getValue("amountVnd").asLong() ?: invalid()
            if (amount <= 0L) invalid()
            val direction = parseDirection(obj.getValue("direction"))
            val occurredAt = obj.getValue("occurredAtEpochMs").asLong() ?: invalid()
            if (occurredAt < 0L) invalid()
            val balanceVnd = obj.getValue("balanceVnd").asNullableLong()
            val dedupeKey = obj.getValue("dedupeKey").asString() ?: invalid()
            if (!BackupCodec.isValidDedupeKey(dedupeKey) || !dedupeKeys.add(dedupeKey)) invalid()
            val note = obj.getValue("note").asNullableString()
            if (!BackupCodec.isNormalizedNote(note)) invalid()
            val status = DraftStatus.fromStorageKey(obj.getValue("status").asString() ?: invalid()) ?: invalid()
            result.add(
                BackupDraft(
                    id = id,
                    source = source,
                    amountVnd = amount,
                    direction = direction,
                    occurredAtEpochMs = occurredAt,
                    balanceVnd = balanceVnd,
                    dedupeKey = dedupeKey,
                    note = note,
                    status = status,
                ),
            )
        }
        return result
    }

    private fun validateLedgerV1(value: JsonValue): List<BackupLedgerEntry> {
        val items = value.asArray() ?: invalid()
        if (items.size > BackupCodec.MAX_RECORD_COUNT) invalid()
        val ids = HashSet<Long>()
        val result = ArrayList<BackupLedgerEntry>(items.size)
        for (item in items) {
            val obj = item.asObject() ?: invalid()
            if (obj.keys != LEDGER_KEYS_V1) invalid()
            result.add(parseCommonLedgerFields(obj, ids))
        }
        return result
    }

    private fun validateLedgerV2(
        value: JsonValue,
        persons: List<BackupPerson>,
    ): List<BackupLedgerEntry> {
        val items = value.asArray() ?: invalid()
        if (items.size > BackupCodec.MAX_RECORD_COUNT) invalid()
        val ids = HashSet<Long>()
        val personIds = persons.map { it.id }.toSet()
        val result = ArrayList<BackupLedgerEntry>(items.size)
        for (item in items) {
            val obj = item.asObject() ?: invalid()
            if (obj.keys != LEDGER_KEYS_V2) invalid()
            val base = parseCommonLedgerFields(obj, ids)
            val kind = LedgerKind.fromStorageKey(obj.getValue("kind").asString() ?: invalid()) ?: invalid()
            val personId = obj.getValue("personId").asNullableLong()
            if (personId != null && personId <= 0L) invalid()
            val transferId = obj.getValue("transferId").asNullableLong()
            if (transferId != null && transferId <= 0L) invalid()
            validateKindShape(base, kind, personId, transferId, personIds)
            result.add(
                base.copy(
                    kind = kind,
                    personId = personId,
                    transferId = transferId,
                ),
            )
        }
        return result
    }

    private fun parseCommonLedgerFields(
        obj: Map<String, JsonValue>,
        ids: MutableSet<Long>,
    ): BackupLedgerEntry {
        val id = obj.getValue("id").asLong() ?: invalid()
        if (id <= 0L || !ids.add(id)) invalid()
        val account = TransactionSource.fromStorageKey(obj.getValue("account").asString() ?: invalid()) ?: invalid()
        val amount = obj.getValue("amountVnd").asLong() ?: invalid()
        if (amount <= 0L) invalid()
        val direction = parseDirection(obj.getValue("direction"))
        val occurredAt = obj.getValue("occurredAtEpochMs").asLong() ?: invalid()
        if (occurredAt < 0L) invalid()
        val note = obj.getValue("note").asNullableString()
        if (!BackupCodec.isNormalizedNote(note)) invalid()
        val category = when (val rawCategory = obj.getValue("category")) {
            JsonValue.Null -> null
            is JsonValue.Str -> BasicCategory.fromStorageKey(rawCategory.value) ?: invalid()
            else -> invalid()
        }
        val draftId = obj.getValue("draftId").asNullableLong()
        if (draftId != null && draftId <= 0L) invalid()
        return BackupLedgerEntry(
            id = id,
            account = account,
            amountVnd = amount,
            direction = direction,
            occurredAtEpochMs = occurredAt,
            note = note,
            category = category,
            draftId = draftId,
        )
    }

    private fun validateKindShape(
        base: BackupLedgerEntry,
        kind: LedgerKind,
        personId: Long?,
        transferId: Long?,
        personIds: Set<Long>,
    ) {
        if (!kind.allows(base.direction)) invalid()
        when (kind) {
            LedgerKind.INCOME -> {
                if (base.direction != Direction.IN) invalid()
                if (personId != null || transferId != null) invalid()
            }
            LedgerKind.EXPENSE -> {
                if (base.direction != Direction.OUT) invalid()
                if (personId != null) invalid()
                if (transferId != null) {
                    // Transfer fee row: separate expense from the source account, no metadata.
                    if (base.category != null || base.draftId != null) invalid()
                }
            }
            LedgerKind.TRANSFER -> {
                if (transferId == null || personId != null) invalid()
                if (base.category != null || base.draftId != null) invalid()
            }
            LedgerKind.DEBT_LENDING,
            LedgerKind.DEBT_BORROWING,
            LedgerKind.DEBT_COLLECT,
            LedgerKind.DEBT_REPAY -> {
                if (personId == null || personId !in personIds) invalid()
                if (transferId != null) invalid()
                if (base.category != null) invalid()
            }
        }
    }

    private fun validateTransferGroups(ledger: List<BackupLedgerEntry>) {
        val groups = ledger.filter { it.transferId != null }.groupBy { it.transferId!! }
        for ((groupId, rows) in groups) {
            val anchor = rows.firstOrNull { it.id == groupId } ?: invalid()
            if (anchor.kind != LedgerKind.TRANSFER || anchor.direction != Direction.OUT) invalid()
            if (anchor.transferId != groupId) invalid()
            if (anchor.personId != null || anchor.category != null || anchor.draftId != null) invalid()
            val others = rows.filter { it.id != anchor.id }
            val legs = others.filter { it.kind == LedgerKind.TRANSFER }
            val fees = others.filter { it.kind == LedgerKind.EXPENSE }
            if (legs.size != 1) invalid()
            if (fees.size > 1) invalid()
            if (legs.size + fees.size != others.size) invalid()
            val leg = legs.single()
            if (leg.direction != Direction.IN) invalid()
            if (leg.account == anchor.account) invalid()
            if (leg.amountVnd != anchor.amountVnd) invalid()
            if (leg.occurredAtEpochMs != anchor.occurredAtEpochMs) invalid()
            if (leg.note != anchor.note) invalid()
            if (leg.personId != null || leg.category != null || leg.draftId != null) invalid()
            if (leg.transferId != groupId) invalid()
            if (fees.isNotEmpty()) {
                val fee = fees.single()
                if (fee.kind != LedgerKind.EXPENSE || fee.direction != Direction.OUT) invalid()
                if (fee.account != anchor.account) invalid()
                if (fee.occurredAtEpochMs != anchor.occurredAtEpochMs) invalid()
                if (fee.note != anchor.note) invalid()
                if (fee.personId != null || fee.category != null || fee.draftId != null) invalid()
                if (fee.transferId != groupId) invalid()
                if (fee.amountVnd <= 0L) invalid()
            }
        }
    }

    private fun validateDebtNonNegative(
        persons: List<BackupPerson>,
        ledger: List<BackupLedgerEntry>,
    ) {
        val receivable = HashMap<Long, Long>()
        val payable = HashMap<Long, Long>()
        for (person in persons) {
            receivable[person.id] = 0L
            payable[person.id] = 0L
        }
        try {
            for (entry in ledger) {
                val personId = entry.personId ?: continue
                when (entry.kind) {
                    LedgerKind.DEBT_LENDING ->
                        receivable[personId] = Math.addExact(receivable.getValue(personId), entry.amountVnd)
                    LedgerKind.DEBT_COLLECT ->
                        receivable[personId] = Math.subtractExact(receivable.getValue(personId), entry.amountVnd)
                    LedgerKind.DEBT_BORROWING ->
                        payable[personId] = Math.addExact(payable.getValue(personId), entry.amountVnd)
                    LedgerKind.DEBT_REPAY ->
                        payable[personId] = Math.subtractExact(payable.getValue(personId), entry.amountVnd)
                    else -> Unit
                }
            }
        } catch (_: ArithmeticException) {
            invalid()
        }
        for (person in persons) {
            if (receivable.getValue(person.id) < 0L) invalid()
            if (payable.getValue(person.id) < 0L) invalid()
        }
    }

    private fun validateDraftCrossReferences(drafts: List<BackupDraft>, ledger: List<BackupLedgerEntry>) {
        val draftById = drafts.associateBy { it.id }
        val linkedDraftIds = HashSet<Long>()
        val ledgerCountByDraft = HashMap<Long, Int>()
        for (entry in ledger) {
            val linkedId = entry.draftId ?: continue
            val draft = draftById[linkedId] ?: invalid()
            if (draft.status != DraftStatus.CONFIRMED) invalid()
            if (!linkedDraftIds.add(linkedId)) invalid()
            ledgerCountByDraft[linkedId] = (ledgerCountByDraft[linkedId] ?: 0) + 1
        }
        for (draft in drafts) {
            val count = ledgerCountByDraft[draft.id] ?: 0
            when (draft.status) {
                DraftStatus.CONFIRMED -> if (count != 1) invalid()
                DraftStatus.DRAFT, DraftStatus.SKIPPED -> if (count != 0) invalid()
            }
        }
    }

    private fun parseDirection(value: JsonValue): Direction {
        val raw = value.asString() ?: invalid()
        return Direction.entries.firstOrNull { it.name == raw } ?: invalid()
    }

    private fun JsonValue.asObject(): Map<String, JsonValue>? = (this as? JsonValue.Obj)?.fields

    private fun JsonValue.asArray(): List<JsonValue>? = (this as? JsonValue.Arr)?.items

    private fun JsonValue.asString(): String? = (this as? JsonValue.Str)?.value

    private fun JsonValue.asLong(): Long? = (this as? JsonValue.IntVal)?.value

    private fun JsonValue.asNullableLong(): Long? = when (this) {
        JsonValue.Null -> null
        is JsonValue.IntVal -> value
        else -> invalid()
    }

    private fun JsonValue.asNullableString(): String? = when (this) {
        JsonValue.Null -> null
        is JsonValue.Str -> value
        else -> invalid()
    }
}
