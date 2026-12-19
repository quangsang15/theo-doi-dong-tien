package vn.sothuchi.domain

/**
 * Fixed basic category vocabulary stored as stable keys on ledger entries. Labels live in
 * `res/values/strings.xml`; unknown keys are rejected on import/input and degrade to null only
 * when reading an already-stored row for display.
 */
enum class BasicCategory(val storageKey: String) {
    FOOD("FOOD"),
    TRANSPORT("TRANSPORT"),
    SHOPPING("SHOPPING"),
    BILL("BILL"),
    SALARY("SALARY"),
    OTHER("OTHER");

    companion object {
        fun fromStorageKey(raw: String?): BasicCategory? =
            if (raw == null) null else entries.firstOrNull { it.storageKey == raw }
    }
}
