package vn.sothuchi.domain

/**
 * Minimal person identity: only an auto-generated id and a normalized display name.
 */
data class Person(
    val id: Long,
    val name: String,
)
