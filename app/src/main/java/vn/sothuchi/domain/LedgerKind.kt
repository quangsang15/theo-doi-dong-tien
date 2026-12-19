package vn.sothuchi.domain

/**
 * Classification of a confirmed ledger posting. [storageKey] is the exact value persisted in
 * `ledger_entries.kind` and serialized in backup format v2.
 *
 * Fixed direction rules: INCOME->IN, EXPENSE->OUT (a transfer fee is an EXPENSE with a
 * `transferId`), TRANSFER->IN|OUT, DEBT_LENDING->OUT, DEBT_BORROWING->IN, DEBT_COLLECT->IN,
 * DEBT_REPAY->OUT. Unknown storage keys are rejected fail-closed.
 */
enum class LedgerKind {
    INCOME,
    EXPENSE,
    TRANSFER,
    DEBT_LENDING,
    DEBT_BORROWING,
    DEBT_COLLECT,
    DEBT_REPAY;

    val storageKey: String get() = name

    val allowedDirections: Set<Direction>
        get() = when (this) {
            INCOME -> setOf(Direction.IN)
            EXPENSE -> setOf(Direction.OUT)
            TRANSFER -> setOf(Direction.IN, Direction.OUT)
            DEBT_LENDING -> setOf(Direction.OUT)
            DEBT_BORROWING -> setOf(Direction.IN)
            DEBT_COLLECT -> setOf(Direction.IN)
            DEBT_REPAY -> setOf(Direction.OUT)
        }

    val fixedDirection: Direction?
        get() = when (this) {
            INCOME -> Direction.IN
            EXPENSE -> Direction.OUT
            TRANSFER -> null
            DEBT_LENDING -> Direction.OUT
            DEBT_BORROWING -> Direction.IN
            DEBT_COLLECT -> Direction.IN
            DEBT_REPAY -> Direction.OUT
        }

    fun allows(direction: Direction): Boolean = direction in allowedDirections

    val isIncome: Boolean get() = this == INCOME

    val isExpense: Boolean get() = this == EXPENSE

    val isTransfer: Boolean get() = this == TRANSFER

    val isDebt: Boolean get() = this == DEBT_LENDING || this == DEBT_BORROWING ||
        this == DEBT_COLLECT || this == DEBT_REPAY

    /** Only plain INCOME/EXPENSE rows may be edited/deleted through the generic D2.1 flow. */
    val isEditableByGeneric: Boolean get() = this == INCOME || this == EXPENSE

    companion object {
        private val byStorageKey: Map<String, LedgerKind> = entries.associateBy { it.storageKey }

        fun fromStorageKey(raw: String?): LedgerKind? =
            if (raw == null) null else byStorageKey[raw]

        fun legacyKindFor(direction: Direction): LedgerKind =
            if (direction == Direction.IN) INCOME else EXPENSE

        val DEBT_KINDS: List<LedgerKind> = listOf(DEBT_LENDING, DEBT_BORROWING, DEBT_COLLECT, DEBT_REPAY)
    }
}
