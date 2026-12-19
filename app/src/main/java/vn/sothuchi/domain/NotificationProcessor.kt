package vn.sothuchi.domain

import vn.sothuchi.domain.parse.ParserRegistry

/**
 * Coordinates the fixed, fail-closed pipeline:
 * allowlist -> extract text slots (supplier) -> OTP/auth-first -> non-financial -> parse -> draft.
 */
class NotificationProcessor(private val registry: ParserRegistry) {

    fun process(
        packageName: String?,
        notificationKey: String?,
        postTime: Long,
        extractContent: () -> NotificationContent,
    ): Draft? {
        if (packageName == null || notificationKey == null) return null
        val source = TransactionSource.fromPackage(packageName) ?: return null
        return try {
            val content = extractContent()
            processAllowed(source, packageName, notificationKey, postTime, content)
        } catch (_: Exception) {
            null
        }
    }

    private fun processAllowed(
        source: TransactionSource,
        packageName: String,
        notificationKey: String,
        postTime: Long,
        content: NotificationContent,
    ): Draft? {
        if (AuthContentFilter.containsAuthContent(content)) return null
        if (NonFinancialFilter.isNonFinancial(content)) return null
        val parser = registry.parserFor(source) ?: return null
        val parsed = parser.parse(content) ?: return null
        if (parsed.amountVnd <= 0) return null
        return Draft(
            source = source,
            amountVnd = parsed.amountVnd,
            direction = parsed.direction,
            occurredAtEpochMs = postTime,
            balanceVnd = parsed.balanceVnd,
            dedupeKey = DedupeKey.compute(packageName, notificationKey, postTime),
        )
    }
}
