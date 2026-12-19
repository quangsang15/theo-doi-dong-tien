package vn.sothuchi.ui

import androidx.annotation.StringRes
import vn.sothuchi.R
import vn.sothuchi.domain.BasicCategory

@StringRes
internal fun BasicCategory.labelRes(): Int = when (this) {
    BasicCategory.FOOD -> R.string.category_food
    BasicCategory.TRANSPORT -> R.string.category_transport
    BasicCategory.SHOPPING -> R.string.category_shopping
    BasicCategory.BILL -> R.string.category_bill
    BasicCategory.SALARY -> R.string.category_salary
    BasicCategory.OTHER -> R.string.category_other
}
