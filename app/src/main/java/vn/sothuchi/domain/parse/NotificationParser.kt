package vn.sothuchi.domain.parse

import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.NotificationContent
import vn.sothuchi.domain.TransactionSource

data class ParsedTransaction(
    val amountVnd: Long,
    val direction: Direction,
    val balanceVnd: Long?,
)

interface NotificationParser {
    val source: TransactionSource
    fun parse(content: NotificationContent): ParsedTransaction?
}
