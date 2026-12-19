package vn.sothuchi.domain

enum class DraftStatus {
    DRAFT,
    CONFIRMED,
    SKIPPED;

    companion object {
        fun fromStorageKey(raw: String?): DraftStatus? =
            if (raw == null) null else entries.firstOrNull { it.name == raw }
    }
}
