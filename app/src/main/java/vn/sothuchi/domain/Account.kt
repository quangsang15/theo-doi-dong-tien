package vn.sothuchi.domain

data class Account(
    val source: TransactionSource,
    val openingBalanceVnd: Long,
)
