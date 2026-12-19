package vn.sothuchi.domain

import java.security.MessageDigest

/**
 * Stable idempotency key for a notification posting: sha256(package + NUL + key + NUL + postTime).
 * Never uses raw notification content and never stores the raw notification key.
 */
object DedupeKey {
    fun compute(packageName: String, notificationKey: String, postTime: Long): String =
        sha256Hex(packageName + "\u0000" + notificationKey + "\u0000" + postTime)

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (byte in digest) {
                val value = byte.toInt() and 0xFF
                append(HEX[value ushr 4])
                append(HEX[value and 0x0F])
            }
        }
    }

    private const val HEX = "0123456789abcdef"
}
