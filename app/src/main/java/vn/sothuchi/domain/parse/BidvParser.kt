package vn.sothuchi.domain.parse

import vn.sothuchi.domain.NotificationContent
import vn.sothuchi.domain.TransactionSource

class BidvParser : NotificationParser {
    override val source: TransactionSource = TransactionSource.BIDV

    override fun parse(content: NotificationContent): ParsedTransaction? =
        TransactionTextHelper.parse(content)
}
