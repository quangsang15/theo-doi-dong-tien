package vn.sothuchi.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRepositoryD3Test {

    private class MemoryBackupStore(initial: BackupData) : BackupStore {
        var data: BackupData = initial
        override suspend fun <T> inTransaction(block: suspend () -> T): T {
            val backup = data
            return try {
                block()
            } catch (error: Throwable) {
                data = backup
                throw error
            }
        }

        override suspend fun readSnapshot(): BackupData = data

        override suspend fun replaceAll(data: BackupData) {
            this.data = data
        }
    }

    private class MemorySnapshotStore(initial: Map<String, ByteArray> = emptyMap()) : SnapshotStore {
        val files = LinkedHashMap<String, ByteArray>().apply { putAll(initial) }
        override suspend fun writeSnapshot(bytes: ByteArray, timestampMs: Long): SnapshotInfo {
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
            files.entries.map { (name, bytes) ->
                val stamp = Regex("^pre-import-(\\d+)\\.json$").matchEntire(name)!!.groupValues[1].toLong()
                SnapshotInfo(name, stamp, bytes.size.toLong())
            }.sortedWith(compareByDescending<SnapshotInfo> { it.timestampMs }.thenByDescending { it.name })

        override suspend fun readSnapshot(name: String): ByteArray? = files[name]?.copyOf()

        override suspend fun prune(keep: Int) {
            listSnapshots().drop(keep).forEach { files.remove(it.name) }
        }
    }

    private val key1 = "1".repeat(64)

    private fun emptyData() = BackupData(
        accounts = listOf(
            BackupAccount(TransactionSource.VCB, 1_000_000L),
            BackupAccount(TransactionSource.BIDV, 0L),
            BackupAccount(TransactionSource.ZALOPAY, 0L),
        ),
        drafts = emptyList(),
        ledgerEntries = emptyList(),
        persons = emptyList(),
    )

    private fun d3Data() = BackupData(
        accounts = listOf(
            BackupAccount(TransactionSource.VCB, 2_000_000L),
            BackupAccount(TransactionSource.BIDV, 100_000L),
            BackupAccount(TransactionSource.ZALOPAY, 0L),
        ),
        drafts = listOf(
            BackupDraft(1L, TransactionSource.ZALOPAY, 30_000L, Direction.OUT, 1_000L, 90_000L, key1, "syn", DraftStatus.DRAFT),
        ),
        ledgerEntries = listOf(
            BackupLedgerEntry(10L, TransactionSource.VCB, 200_000L, Direction.OUT, 2_000L, "chuyển", null, null, LedgerKind.TRANSFER, transferId = 10L),
            BackupLedgerEntry(11L, TransactionSource.BIDV, 200_000L, Direction.IN, 2_000L, "chuyển", null, null, LedgerKind.TRANSFER, transferId = 10L),
            BackupLedgerEntry(12L, TransactionSource.VCB, 5_000L, Direction.OUT, 2_000L, "chuyển", null, null, LedgerKind.EXPENSE, transferId = 10L),
            BackupLedgerEntry(13L, TransactionSource.VCB, 300_000L, Direction.OUT, 3_000L, null, null, null, LedgerKind.DEBT_LENDING, personId = 1L),
            BackupLedgerEntry(14L, TransactionSource.VCB, 100_000L, Direction.IN, 4_000L, null, null, null, LedgerKind.DEBT_COLLECT, personId = 1L),
        ),
        persons = listOf(BackupPerson(1L, "Nguyễn Văn A")),
    )

    private fun v1Bytes(): ByteArray = """
        {"format":"so-thu-chi-backup","version":1,"exportedAtEpochMs":500,"accounts":[
        {"sourceKey":"VCB","openingBalanceVnd":300000},{"sourceKey":"BIDV","openingBalanceVnd":0},
        {"sourceKey":"ZALOPAY","openingBalanceVnd":0}],"drafts":[],"ledgerEntries":[
        {"id":1,"account":"VCB","amountVnd":5000,"direction":"OUT","occurredAtEpochMs":1000,"note":null,"category":null,"draftId":null}]}
    """.trimIndent().toByteArray(Charsets.UTF_8)

    @Test
    fun d3DataRoundTripsThroughRepositoryAndSnapshotsAreV2() = runBlocking {
        val sourceStore = MemoryBackupStore(d3Data())
        val sourceRepo = BackupRepository(sourceStore, MemorySnapshotStore(), { 100L })
        val exported = sourceRepo.buildExport() as ExportBackupResult.Success
        val validated = sourceRepo.validatePayload(exported.bytes) as BackupDecodeResult.Success
        assertEquals(2L, validated.validated.sourceVersion)
        assertEquals(d3Data(), validated.validated.data)
        assertEquals(1, validated.validated.counts.persons)
        assertEquals(5, validated.validated.counts.ledgerEntries)

        val targetSnapshots = MemorySnapshotStore()
        val targetStore = MemoryBackupStore(emptyData())
        val targetRepo = BackupRepository(targetStore, targetSnapshots, { 200L })
        assertEquals(ImportBackupResult.Imported, targetRepo.importReplace(validated.validated))
        assertEquals(d3Data(), targetStore.data)
        assertEquals(1, targetRepo.localCounts()?.persons)

        val snapshotBytes = targetSnapshots.files.getValue("pre-import-200.json")
        val decodedSnapshot = BackupCodec.decode(snapshotBytes) as BackupDecodeResult.Success
        assertEquals(BackupCodec.VERSION, decodedSnapshot.validated.sourceVersion)
        assertEquals(emptyData(), decodedSnapshot.validated.data)
    }

    @Test
    fun v1PayloadImportsUpgradedAndSubsequentExportWritesV2() = runBlocking {
        val store = MemoryBackupStore(d3Data())
        val repo = BackupRepository(store, MemorySnapshotStore(), { 10L })
        val validated = repo.validatePayload(v1Bytes()) as BackupDecodeResult.Success
        assertEquals(1L, validated.validated.sourceVersion)
        assertTrue(validated.validated.data.persons.isEmpty())
        assertEquals(0, validated.validated.counts.persons)
        assertEquals(LedgerKind.EXPENSE, validated.validated.data.ledgerEntries.single().kind)
        assertEquals(null, validated.validated.data.ledgerEntries.single().transferId)

        assertEquals(ImportBackupResult.Imported, repo.importReplace(validated.validated))
        assertEquals(300_000L, store.data.accounts.first { it.source == TransactionSource.VCB }.openingBalanceVnd)
        assertTrue(store.data.persons.isEmpty())
        val reencoded = repo.buildExport() as ExportBackupResult.Success
        assertTrue(String(reencoded.bytes, Charsets.UTF_8).contains("\"version\":2"))

        val backupAgain = repo.validatePayload(reencoded.bytes) as BackupDecodeResult.Success
        assertEquals(2L, backupAgain.validated.sourceVersion)
        assertEquals(store.data, backupAgain.validated.data)
    }

    @Test
    fun oldV1SnapshotIsRestorableAndWritesFreshV2SnapshotOfCurrentD3State() = runBlocking {
        val snapshots = MemorySnapshotStore(mapOf("pre-import-1.json" to v1Bytes()))
        val store = MemoryBackupStore(d3Data())
        val repo = BackupRepository(store, snapshots, { 7_000L })

        val validated = repo.validateSnapshot("pre-import-1.json") as BackupDecodeResult.Success
        assertEquals(1L, validated.validated.sourceVersion)
        assertEquals(0, validated.validated.counts.persons)

        assertEquals(ImportBackupResult.Imported, repo.importReplace(validated.validated))
        assertEquals(1, store.data.ledgerEntries.size)
        assertTrue(store.data.persons.isEmpty())

        val fresh = snapshots.files.getValue("pre-import-7000.json")
        val decodedFresh = BackupCodec.decode(fresh) as BackupDecodeResult.Success
        assertEquals(2L, decodedFresh.validated.sourceVersion)
        assertEquals(d3Data(), decodedFresh.validated.data)
        assertEquals(
            listOf("pre-import-7000.json", "pre-import-1.json"),
            snapshots.listSnapshots().map { it.name },
        )
    }

    @Test
    fun invalidD3PayloadIsRejectedBeforeAnySnapshotOrDbWrite() = runBlocking {
        val snapshots = MemorySnapshotStore()
        val store = MemoryBackupStore(d3Data())
        val repo = BackupRepository(store, snapshots, { 1L })
        val invalid = """
            {"format":"so-thu-chi-backup","version":2,"exportedAtEpochMs":0,"accounts":[
            {"sourceKey":"VCB","openingBalanceVnd":0},{"sourceKey":"BIDV","openingBalanceVnd":0},
            {"sourceKey":"ZALOPAY","openingBalanceVnd":0}],"persons":[{"id":1,"name":"A"}],"drafts":[],"ledgerEntries":[
            {"id":1,"account":"VCB","amountVnd":100,"direction":"IN","occurredAtEpochMs":1,"note":null,"category":null,
            "draftId":null,"kind":"DEBT_COLLECT","personId":1,"transferId":null}]}
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val result = repo.validatePayload(invalid)
        assertEquals(BackupDecodeResult.Failure(BackupError.INVALID_STRUCTURE), result)
        assertTrue(snapshots.files.isEmpty())
        assertEquals(d3Data(), store.data)
    }
}
