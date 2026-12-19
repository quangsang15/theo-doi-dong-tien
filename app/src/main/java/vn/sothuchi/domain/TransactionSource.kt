package vn.sothuchi.domain

/**
 * The single allowlist of notification sources and their exact package names.
 */
enum class TransactionSource(val packageName: String, val storageKey: String) {
    VCB("com.VCB", "VCB"),
    BIDV("com.vnpay.bidv", "BIDV"),
    ZALOPAY("vn.com.vng.zalopay", "ZALOPAY");

    companion object {
        private val byPackage: Map<String, TransactionSource> = entries.associateBy { it.packageName }
        private val byStorageKey: Map<String, TransactionSource> = entries.associateBy { it.storageKey }

        fun fromPackage(packageName: String?): TransactionSource? =
            if (packageName == null) null else byPackage[packageName]

        fun fromStorageKey(storageKey: String?): TransactionSource? =
            if (storageKey == null) null else byStorageKey[storageKey]
    }
}
