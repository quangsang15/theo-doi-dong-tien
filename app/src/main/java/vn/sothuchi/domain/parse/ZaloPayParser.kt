package vn.sothuchi.domain.parse

import vn.sothuchi.domain.NotificationContent
import vn.sothuchi.domain.TransactionSource

class ZaloPayParser : NotificationParser {
    override val source: TransactionSource = TransactionSource.ZALOPAY

    override fun parse(content: NotificationContent): ParsedTransaction? =
        TransactionTextHelper.parse(content)
}
