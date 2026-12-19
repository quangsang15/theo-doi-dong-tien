package vn.sothuchi.ui

import androidx.annotation.StringRes
import vn.sothuchi.R
import vn.sothuchi.domain.LedgerEntry
import vn.sothuchi.domain.LedgerKind

@StringRes
internal fun LedgerKind.labelRes(): Int = when (this) {
    LedgerKind.INCOME -> R.string.kind_income
    LedgerKind.EXPENSE -> R.string.kind_expense
    LedgerKind.TRANSFER -> R.string.kind_transfer
    LedgerKind.DEBT_LENDING -> R.string.kind_debt_lending
    LedgerKind.DEBT_BORROWING -> R.string.kind_debt_borrowing
    LedgerKind.DEBT_COLLECT -> R.string.kind_debt_collect
    LedgerKind.DEBT_REPAY -> R.string.kind_debt_repay
}

@StringRes
internal fun LedgerKind.actionLabelRes(): Int = when (this) {
    LedgerKind.DEBT_LENDING -> R.string.action_debt_lending
    LedgerKind.DEBT_BORROWING -> R.string.action_debt_borrowing
    LedgerKind.DEBT_COLLECT -> R.string.action_debt_collect
    LedgerKind.DEBT_REPAY -> R.string.action_debt_repay
    else -> labelRes()
}

@StringRes
internal fun LedgerEntry.displayKindLabelRes(): Int =
    if (kind == LedgerKind.EXPENSE && transferId != null) {
        R.string.kind_transfer_fee
    } else {
        kind.labelRes()
    }

internal fun LedgerEntry.isGenericEditable(): Boolean =
    kind.isEditableByGeneric && transferId == null

internal fun LedgerEntry.isTransferGroupRow(): Boolean =
    kind == LedgerKind.TRANSFER || transferId != null
