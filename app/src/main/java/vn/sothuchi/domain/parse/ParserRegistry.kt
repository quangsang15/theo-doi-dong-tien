package vn.sothuchi.domain.parse

import vn.sothuchi.domain.TransactionSource

class ParserRegistry(parsers: List<NotificationParser>) {
    private val bySource: Map<TransactionSource, NotificationParser> = parsers.associateBy { it.source }

    fun parserFor(source: TransactionSource): NotificationParser? = bySource[source]

    companion object {
        fun default(): ParserRegistry = ParserRegistry(
            listOf(VcbParser(), BidvParser(), ZaloPayParser()),
        )
    }
}
