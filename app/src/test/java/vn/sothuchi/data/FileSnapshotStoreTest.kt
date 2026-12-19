package vn.sothuchi.data

import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileSnapshotStoreTest {

    @Test
    fun writesTimestampedSnapshotAndReadsBack() = runBlocking {
        val dir = Files.createTempDirectory("stc-snap").toFile()
        try {
            val store = FileSnapshotStore(dir)
            val info = store.writeSnapshot("{\"syn\":1}".toByteArray(), 1_700_000_000_000L)
            assertEquals("pre-import-1700000000000.json", info.name)
            assertEquals(1_700_000_000_000L, info.timestampMs)
            assertArrayEquals("{\"syn\":1}".toByteArray(), store.readSnapshot(info.name))
            val listed = store.listSnapshots()
            assertEquals(listOf(info.name), listed.map { it.name })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun collisionBumpsTimestampInsteadOfOverwriting() = runBlocking {
        val dir = Files.createTempDirectory("stc-snap").toFile()
        try {
            val store = FileSnapshotStore(dir)
            val first = store.writeSnapshot("first".toByteArray(), 100L)
            val second = store.writeSnapshot("second".toByteArray(), 100L)
            assertEquals("pre-import-100.json", first.name)
            assertEquals("pre-import-101.json", second.name)
            assertArrayEquals("first".toByteArray(), store.readSnapshot(first.name))
            assertArrayEquals("second".toByteArray(), store.readSnapshot(second.name))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun listsNewestFirstAndPruneKeepsOnlyNewestTwoMatchingFiles() = runBlocking {
        val dir = Files.createTempDirectory("stc-snap").toFile()
        try {
            val store = FileSnapshotStore(dir)
            store.writeSnapshot("a".toByteArray(), 100L)
            store.writeSnapshot("b".toByteArray(), 300L)
            store.writeSnapshot("c".toByteArray(), 200L)
            val unrelated = java.io.File(dir, "unrelated.json").apply { writeText("keep") }
            val badName = java.io.File(dir, "pre-import-abc.json").apply { writeText("keep") }
            val tmp = java.io.File(dir, "pre-import-999.json.tmp").apply { writeText("keep") }

            assertEquals(
                listOf("pre-import-300.json", "pre-import-200.json", "pre-import-100.json"),
                store.listSnapshots().map { it.name },
            )
            store.prune(2)
            assertEquals(
                listOf("pre-import-300.json", "pre-import-200.json"),
                store.listSnapshots().map { it.name },
            )
            assertFalse(java.io.File(dir, "pre-import-100.json").exists())
            assertTrue(unrelated.exists())
            assertTrue(badName.exists())
            assertTrue(tmp.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun readRejectsInvalidNamesMissingFilesAndPruneZeroRemovesAllSnapshots() = runBlocking {
        val dir = Files.createTempDirectory("stc-snap").toFile()
        try {
            val store = FileSnapshotStore(dir)
            store.writeSnapshot("x".toByteArray(), 1L)
            assertNull(store.readSnapshot("../pre-import-1.json"))
            assertNull(store.readSnapshot("pre-import-abc.json"))
            assertNull(store.readSnapshot("pre-import-999.json"))
            assertArrayEquals("x".toByteArray(), store.readSnapshot("pre-import-1.json"))
            store.prune(0)
            assertTrue(store.listSnapshots().isEmpty())
            assertTrue(store.listSnapshots().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
