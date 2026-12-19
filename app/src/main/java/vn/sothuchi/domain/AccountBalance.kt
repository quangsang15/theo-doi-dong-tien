package vn.sothuchi.domain

/**
 * Derived balance per account plus the separate, read-only latest source-reported balance
 * observation. The reported value never feeds [derivedVnd].
 */
data class AccountBalance(
    val account: Account,
    val derivedVnd: Long,
    val reportedVnd: Long?,
    val reportedAtEpochMs: Long?,
)
