package vn.sothuchi.domain.parse

import vn.sothuchi.domain.NotificationContent
import vn.sothuchi.domain.TransactionSource

class VcbParser : NotificationParser {
    override val source: TransactionSource = TransactionSource.VCB

    override fun parse(content: NotificationContent): ParsedTransaction? =
        TransactionTextHelper.parse(content)
}
