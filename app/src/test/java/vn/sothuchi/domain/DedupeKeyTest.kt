package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DedupeKeyTest {

    @Test
    fun sha256MatchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            DedupeKey.sha256Hex("abc"),
        )
    }

    @Test
    fun computeIsDeterministicAndHexEncoded() {
        val key = DedupeKey.compute("com.VCB", "tag:synthetic-1", 1_700_000_000_000L)
        assertEquals(64, key.length)
        assertTrue(key.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(key, DedupeKey.compute("com.VCB", "tag:synthetic-1", 1_700_000_000_000L))
    }

    @Test
    fun computeDiffersWhenPostTimeOrKeyOrPackageChanges() {
        val base = DedupeKey.compute("com.VCB", "tag:synthetic-1", 1_700_000_000_000L)
        val otherTime = DedupeKey.compute("com.VCB", "tag:synthetic-1", 1_700_000_000_001L)
        val otherKey = DedupeKey.compute("com.VCB", "tag:synthetic-2", 1_700_000_000_000L)
        val otherPackage = DedupeKey.compute("com.vnpay.bidv", "tag:synthetic-1", 1_700_000_000_000L)
        assertNotEquals(base, otherTime)
        assertNotEquals(base, otherKey)
        assertNotEquals(base, otherPackage)
    }

    @Test
    fun computeDoesNotUseConcatenationAmbiguity() {
        val a = DedupeKey.compute("com.VCB", "a\u0000b", 1L)
        val b = DedupeKey.compute("com.VCB", "a", 1L)
        assertNotEquals(a, b)
    }
}
