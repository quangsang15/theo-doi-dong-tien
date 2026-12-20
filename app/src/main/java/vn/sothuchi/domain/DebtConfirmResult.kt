package vn.sothuchi.domain

sealed interface DebtConfirmResult {
    data class Posted(val ledgerId: Long) : DebtConfirmResult
    data object AlreadyConfirmed : DebtConfirmResult
    data class Rejected(val reason: DebtRejection) : DebtConfirmResult
    data object Failed : DebtConfirmResult
}
