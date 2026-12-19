package vn.sothuchi.ui

import androidx.annotation.StringRes
import vn.sothuchi.R
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.TransactionSource

@StringRes
internal fun TransactionSource.labelRes(): Int = when (this) {
    TransactionSource.VCB -> R.string.source_vcb
    TransactionSource.BIDV -> R.string.source_bidv
    TransactionSource.ZALOPAY -> R.string.source_zalopay
}

@StringRes
internal fun Direction.labelRes(): Int = when (this) {
    Direction.IN -> R.string.direction_in
    Direction.OUT -> R.string.direction_out
}
