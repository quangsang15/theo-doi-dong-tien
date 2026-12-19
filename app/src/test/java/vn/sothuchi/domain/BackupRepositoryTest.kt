package vn.sothuchi.domain

import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.yield
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRepositoryTest {

    private val key1 = "1".repeat(64)
    private val key2 = "2".repeat(64)
    private val key3 = "3".repeat(64)
    private val key4 = "4".repeat(64)

    private fun dataA() = BackupData(
        accounts = listOf(
            BackupAccount(TransactionSource.VCB, 1_000_000L),
            BackupAccount(TransactionSource.BIDV, 0L),
            BackupAccount(TransactionSource.ZALOPAY, 250_000L),
        ),
        drafts = listOf(
            BackupDraft(1L, TransactionSource.VCB, 120_000L, Direction.OUT, 1_000L, 880_000L, key1, null, DraftStatus.DRAFT),
            BackupDraft(2L, TransactionSource.VCB, 50_000L, Direction.IN, 2_000L, null, key2, "syn note", DraftStatus.CONFIRMED),
            BackupDraft(3L, TransactionSource.ZALOPAY, 30_000L, Direction.OUT, 3_000L, 220_000L, key3, null, DraftStatus.SKIPPED),
        ),
        ledgerEntries = listOf(
            BackupLedgerEntry(10L, TransactionSource.VCB, 50_000L, Direction.IN, 2_000L, "syn note", BasicCategory.FOOD, 2L),
            BackupLedgerEntry(11L, TransactionSource.BIDV, 25_000L, Direction.OUT, 4_000L, null, null, null),
        ),
    )

    private fun dataB() = BackupData(
        accounts = listOf(
            BackupAccount(TransactionSource.VCB, 7_000_000L),
            BackupAccount(TransactionSource.BIDV, 100_000L),
            BackupAccount(TransactionSource.ZALOPAY, 0L),
        ),
        drafts = listOf(
            BackupDraft(20L, TransactionSource.BIDV, 90_000L, Direction.OUT, 5_000L, 10_000L, key4, "imported note", DraftStatus.CONFIRMED),
        ),
        ledgerEntries = listOf(
            BackupLedgerEntry(20L, TransactionSource.BIDV, 90_000L, Direction.OUT, 5_000L, "imported note", BasicCategory.TRANSPORT, 20L),
        ),
    )

    private fun validated(data: BackupData, exportedAt: Long = 77L): ValidatedBackup {
        val document = BackupDocument(exportedAt, data)
        return when (val decoded = BackupCodec.decode(BackupCodec.encode(document))) {
            is BackupDecodeResult.Success -> decoded.validated
            is BackupDecodeResult.Failure -> throw AssertionError("synthetic fixture invalid: ${decoded.error}")
        }
    }

    private class FakeBackupStore(
        initial: BackupData,
        val events: MutableList<String>,
    ) : BackupStore {
        var data: BackupData = initial
        var readFailure = false
        var replaceFailure = false
        var partialReplaceThenFail = false
        var replaceCount = 0

        override suspend fun <T> inTransaction(block: suspend () -> T): T {
            val backup = data
            return try {
                block()
            } catch (error: Exception) {
                data = backup
                throw error
            }
        }

        override suspend fun readSnapshot(): BackupData {
            events.add("read")
            if (readFailure) throw IllegalStateException("synthetic read failure")
            return data
        }

        override suspend fun replaceAll(data: BackupData) {
            replaceCount++
            events.add("replace-start")
            if (replaceFailure) throw IllegalStateException("synthetic replace failure")
            if (partialReplaceThenFail) {
                this.data = data.copy(accounts = emptyList(), drafts = emptyList())
                throw IllegalStateException("synthetic partial replace failure")
            }
            this.data = data
            events.add("replace-done")
        }
    }

    private class FakeSnapshotStore(
        val events: MutableList<String>,
        initial: Map<String, ByteArray> = emptyMap(),
    ) : SnapshotStore {
        val files = LinkedHashMap<String, ByteArray>().apply { putAll(initial) }
        var failWrite = false
        var failPrune = false
        var writeCalls = 0
        var pruneCalls = 0
        var lastKeep: Int? = null

        override suspend fun writeSnapshot(bytes: ByteArray, timestampMs: Long): SnapshotInfo {
            writeCalls++
            events.add("snapshot-write")
            if (failWrite) throw IllegalStateException("synthetic write failure")
            var stamp = timestampMs
            var name = "pre-import-$stamp.json"
            while (files.containsKey(name)) {
                stamp++
                name = "pre-import-$stamp.json"
            }
            files[name] = bytes.copyOf()
            return SnapshotInfo(name, stamp, bytes.size.toLong())
        }

        override suspend fun listSnapshots(): List<SnapshotInfo> =
            files.entries
                .map { (name, bytes) ->
                    val stamp = SNAPSHOT_NAME.matchEntire(name)!!.groupValues[1].toLong()
                    SnapshotInfo(name, stamp, bytes.size.toLong())
                }
                .sortedWith(compareByDescending<SnapshotInfo> { it.timestampMs }.thenByDescending { it.name })

        override suspend fun readSnapshot(name: String): ByteArray? = files[name]?.copyOf()

        override suspend fun prune(keep: Int) {
            pruneCalls++
            lastKeep = keep
            events.add("prune:$keep")
            if (failPrune) throw IllegalStateException("synthetic prune failure")
            listSnapshots().drop(keep).forEach { files.remove(it.name) }
        }

        companion object {
            private val SNAPSHOT_NAME = Regex("^pre-import-(\\d+)\\.json$")
        }
    }

    private class Harness(
        initial: BackupData,
        initialSnapshots: Map<String, ByteArray> = emptyMap(),
        var now: Long = 1_000L,
        withMutex: Boolean = false,
    ) {
        val events = ArrayList<String>()
        val store = FakeBackupStore(initial, events)
        val snapshots = FakeSnapshotStore(events, initialSnapshots)
        val mutex = if (withMutex) Mutex() else null
        val repository = BackupRepository(store, snapshots, { now }, mutex)
    }

    private fun snapshotDocument(data: BackupData, exportedAt: Long): ByteArray =
        BackupCodec.encode(BackupDocument(exportedAt, data))

    @Test
    fun buildExportReadsSnapshotAndEncodesVersionedDocument() = runBlocking {
        val harness = Harness(dataA(), now = 42L)
        val result = harness.repository.buildExport()
        assertTrue(result is ExportBackupResult.Success)
        val decoded = BackupCodec.decode((result as ExportBackupResult.Success).bytes) as BackupDecodeResult.Success
        assertEquals(42L, decoded.validated.document.exportedAtEpochMs)
        assertEquals(dataA(), decoded.validated.data)
        assertEquals(listOf("read"), harness.events)
        assertEquals(0, harness.snapshots.writeCalls)
        assertEquals(0, harness.snapshots.pruneCalls)
    }

    @Test
    fun buildExportFailsOnReadFailureWithoutSideEffects() = runBlocking {
        val harness = Harness(dataA())
        harness.store.readFailure = true
        assertEquals(ExportBackupResult.Failed, harness.repository.buildExport())
        assertEquals(dataA(), harness.store.data)
        assertEquals(0, harness.snapshots.writeCalls)
    }

    @Test
    fun validatePayloadIsPureAndDoesNotTouchStoreOrSnapshots() {
        val harness = Harness(dataA())
        val validBytes = BackupCodec.encode(BackupDocument(1L, dataB()))
        val valid = harness.repository.validatePayload(validBytes)
        assertTrue(valid is BackupDecodeResult.Success)
        val invalid = harness.repository.validatePayload("not json".toByteArray())
        assertTrue(invalid is BackupDecodeResult.Failure)
        assertTrue(harness.events.isEmpty())
        assertEquals(0, harness.snapshots.writeCalls)
        assertEquals(0, harness.store.replaceCount)
    }

    @Test
    fun importWritesPreImportSnapshotBeforeReplaceAndPrunesAfterCommit() = runBlocking {
        val harness = Harness(dataA(), now = 5_000L)
        val incoming = validated(dataB())

        val result = harness.repository.importReplace(incoming)

        assertEquals(ImportBackupResult.Imported, result)
        assertEquals(dataB(), harness.store.data)
        assertEquals(
            listOf("read", "snapshot-write", "replace-start", "replace-done", "prune:2"),
            harness.events,
        )
        assertEquals(1, harness.snapshots.writeCalls)
        assertEquals(1, harness.snapshots.pruneCalls)
        assertEquals(2, harness.snapshots.lastKeep)
        val snapshotBytes = harness.snapshots.files.values.single()
        val snapshotDoc = BackupCodec.decode(snapshotBytes) as BackupDecodeResult.Success
        assertEquals(5_000L, snapshotDoc.validated.document.exportedAtEpochMs)
        assertEquals(dataA(), snapshotDoc.validated.data)
    }

    @Test
    fun snapshotWriteFailureAbortsBeforeAnyDbMutationOrPrune() = runBlocking {
        val harness = Harness(dataA())
        harness.snapshots.failWrite = true
        val result = harness.repository.importReplace(validated(dataB()))
        assertEquals(ImportBackupResult.Failed, result)
        assertEquals(dataA(), harness.store.data)
        assertEquals(0, harness.store.replaceCount)
        assertEquals(0, harness.snapshots.pruneCalls)
        assertEquals(listOf("read", "snapshot-write"), harness.events)
    }

    @Test
    fun replaceFailureRollsBackToExactPriorStateAndSkipsPrune() = runBlocking {
        val harness = Harness(dataA())
        harness.store.replaceFailure = true
        assertEquals(ImportBackupResult.Failed, harness.repository.importReplace(validated(dataB())))
        assertEquals(dataA(), harness.store.data)
        assertEquals(0, harness.snapshots.pruneCalls)
        assertEquals(1, harness.snapshots.files.size)

        val harness2 = Harness(dataA())
        harness2.store.partialReplaceThenFail = true
        assertEquals(ImportBackupResult.Failed, harness2.repository.importReplace(validated(dataB())))
        assertEquals(dataA(), harness2.store.data)
        assertEquals(0, harness2.snapshots.pruneCalls)
    }

    @Test
    fun readFailureDuringImportWritesNoSnapshotAndSkipsPrune() = runBlocking {
        val harness = Harness(dataA())
        harness.store.readFailure = true
        assertEquals(ImportBackupResult.Failed, harness.repository.importReplace(validated(dataB())))
        assertEquals(dataA(), harness.store.data)
        assertEquals(0, harness.snapshots.writeCalls)
        assertEquals(0, harness.snapshots.pruneCalls)
    }

    @Test
    fun repeatedImportOfSameBackupIsIdempotentWithoutDuplication() = runBlocking {
        val harness = Harness(dataA())
        val incoming = validated(dataB())
        assertEquals(ImportBackupResult.Imported, harness.repository.importReplace(incoming))
        assertEquals(dataB(), harness.store.data)
        assertEquals(ImportBackupResult.Imported, harness.repository.importReplace(incoming))
        assertEquals(dataB(), harness.store.data)
        assertEquals(1, harness.store.data.drafts.size)
        assertEquals(1, harness.store.data.ledgerEntries.size)
        assertEquals(3, harness.store.data.accounts.size)
    }

    @Test
    fun exportImportExportRoundTripPreservesDataIgnoringExportedAt() = runBlocking {
        val source = Harness(dataA(), now = 111L)
        val exported = source.repository.buildExport() as ExportBackupResult.Success
        val validatedIncoming = source.repository.validatePayload(exported.bytes) as BackupDecodeResult.Success

        val target = Harness(dataB(), now = 999L)
        assertEquals(ImportBackupResult.Imported, target.repository.importReplace(validatedIncoming.validated))
        assertEquals(dataA(), target.store.data)

        val reexported = target.repository.buildExport() as ExportBackupResult.Success
        val decoded = BackupCodec.decode(reexported.bytes) as BackupDecodeResult.Success
        assertEquals(dataA(), decoded.validated.data)
        assertEquals(999L, decoded.validated.document.exportedAtEpochMs)
        assertEquals(
            dataA(),
            (BackupCodec.decode(exported.bytes) as BackupDecodeResult.Success).validated.data,
        )
    }

    @Test
    fun pruneKeepsNewestTwoSnapshotsOnlyAfterSuccess() = runBlocking {
        val initialSnapshots = linkedMapOf(
            "pre-import-1.json" to snapshotDocument(dataB(), 1L),
            "pre-import-2.json" to snapshotDocument(dataB(), 2L),
            "pre-import-3.json" to snapshotDocument(dataB(), 3L),
        )
        val harness = Harness(dataA(), initialSnapshots, now = 10L)
        assertEquals(ImportBackupResult.Imported, harness.repository.importReplace(validated(dataB())))
        assertEquals(
            listOf("pre-import-10.json", "pre-import-3.json"),
            harness.snapshots.listSnapshots().map { it.name },
        )
        assertEquals(
            dataA(),
            (BackupCodec.decode(harness.snapshots.files.getValue("pre-import-10.json")) as BackupDecodeResult.Success).validated.data,
        )
    }

    @Test
    fun pruneFailureDoesNotUndoCommittedImport() = runBlocking {
        val harness = Harness(dataA())
        harness.snapshots.failPrune = true
        assertEquals(ImportBackupResult.Imported, harness.repository.importReplace(validated(dataB())))
        assertEquals(dataB(), harness.store.data)
        assertEquals(1, harness.snapshots.pruneCalls)
    }

    @Test
    fun snapshotRestoreReusesValidationAndWritesFreshSnapshotBeforeReplace() = runBlocking {
        val snapshotBytes = snapshotDocument(dataA(), 3L)
        val harness = Harness(
            initial = dataB(),
            initialSnapshots = mapOf(
                "pre-import-1.json" to snapshotDocument(dataB(), 1L),
                "pre-import-3.json" to snapshotBytes,
            ),
            now = 20L,
        )

        val validatedSnapshot = harness.repository.validateSnapshot("pre-import-3.json") as BackupDecodeResult.Success
        assertEquals(dataA(), validatedSnapshot.validated.data)
        assertTrue(harness.events.isEmpty())

        val result = harness.repository.importReplace(validatedSnapshot.validated)
        assertEquals(ImportBackupResult.Imported, result)
        assertEquals(dataA(), harness.store.data)
        assertEquals(
            dataB(),
            (BackupCodec.decode(harness.snapshots.files.getValue("pre-import-20.json")) as BackupDecodeResult.Success).validated.data,
        )
        assertFalse(harness.snapshots.files.containsKey("pre-import-1.json"))
        assertTrue(harness.snapshots.files.containsKey("pre-import-3.json"))
        assertEquals(
            listOf("pre-import-20.json", "pre-import-3.json"),
            harness.snapshots.listSnapshots().map { it.name },
        )
    }

    @Test
    fun validateSnapshotRejectsMissingAndInvalidFilesWithoutStoreSideEffects() = runBlocking {
        val harness = Harness(
            initial = dataA(),
            initialSnapshots = mapOf(
                "pre-import-1.json" to "{\"format\":\"bad\"}".toByteArray(),
            ),
        )
        assertEquals(
            BackupDecodeResult.Failure(BackupError.INVALID_STRUCTURE),
            harness.repository.validateSnapshot("pre-import-99.json"),
        )
        assertTrue(harness.repository.validateSnapshot("pre-import-1.json") is BackupDecodeResult.Failure)
        assertTrue(harness.repository.validateSnapshot("../pre-import-1.json") is BackupDecodeResult.Failure)
        assertTrue(harness.events.isEmpty())
        assertEquals(0, harness.snapshots.writeCalls)
    }

    @Test
    fun localCountsAndListSnapshotsReflectStoreAndSnapshotState() = runBlocking {
        val harness = Harness(
            initial = dataA(),
            initialSnapshots = mapOf(
                "pre-import-1.json" to snapshotDocument(dataB(), 1L),
                "pre-import-2.json" to snapshotDocument(dataB(), 2L),
            ),
        )
        assertEquals(
            BackupCounts(
                accounts = 3,
                draftsTotal = 3,
                draftsDraft = 1,
                draftsConfirmed = 1,
                draftsSkipped = 1,
                ledgerEntries = 2,
            ),
            harness.repository.localCounts(),
        )
        assertEquals(
            listOf("pre-import-2.json", "pre-import-1.json"),
            harness.repository.listSnapshots().map { it.name },
        )
    }

    @Test
    fun importIsMutuallyExclusiveWithCaptureWriterOnSharedMutex() = runBlocking {
        val harness = Harness(dataA(), withMutex = true)
        val mutex = harness.mutex!!
        mutex.lock()
        var result: ImportBackupResult? = null
        val job = launch {
            result = harness.repository.importReplace(validated(dataB()))
        }
        yield()
        assertNull(result)
        assertEquals(dataA(), harness.store.data)
        mutex.unlock()
        job.join()
        assertEquals(ImportBackupResult.Imported, result)
        assertEquals(dataB(), harness.store.data)
    }

    @Test
    fun snapshotCollisionTimestampBumpKeepsBothFiles() = runBlocking {
        val harness = Harness(
            initial = dataA(),
            initialSnapshots = mapOf("pre-import-1000.json" to snapshotDocument(dataB(), 1L)),
            now = 1_000L,
        )
        assertEquals(ImportBackupResult.Imported, harness.repository.importReplace(validated(dataA())))
        assertEquals(2, harness.snapshots.files.size)
        assertEquals(1, harness.snapshots.writeCalls)
        assertTrue(harness.snapshots.files.containsKey("pre-import-1000.json"))
        assertTrue(harness.snapshots.files.containsKey("pre-import-1001.json"))
    }
}
