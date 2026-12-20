package vn.sothuchi.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupRepositoryD4Test {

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
    private val key2 = "2".repeat(64)
    private val key3 = "3".repeat(64)

    private fun emptyData() = BackupData(
        accounts = listOf(
            BackupAccount(TransactionSource.VCB, 0L),
            BackupAccount(TransactionSource.BIDV, 0L),
            BackupAccount(TransactionSource.ZALOPAY, 0L),
        ),
        drafts = emptyList(),
        ledgerEntries = emptyList(),
        persons = emptyList(),
    )

    private fun linkedData() = BackupData(
        accounts = listOf(
            BackupAccount(TransactionSource.VCB, 1_000_000L),
            BackupAccount(TransactionSource.BIDV, 0L),
            BackupAccount(TransactionSource.ZALOPAY, 0L),
        ),
        drafts = listOf(
            BackupDraft(1L, TransactionSource.VCB, 300_000L, Direction.OUT, 2_000L, null, key1, "cho vay", DraftStatus.CONFIRMED),
            BackupDraft(2L, TransactionSource.VCB, 50_000L, Direction.IN, 3_000L, null, key2, null, DraftStatus.CONFIRMED),
            BackupDraft(3L, TransactionSource.VCB, 10_000L, Direction.IN, 4_000L, null, key3, null, DraftStatus.SKIPPED),
        ),
        ledgerEntries = listOf(
            BackupLedgerEntry(10L, TransactionSource.VCB, 300_000L, Direction.OUT, 2_000L, "cho vay", null, 1L, LedgerKind.DEBT_LENDING, personId = 1L),
            BackupLedgerEntry(11L, TransactionSource.VCB, 50_000L, Direction.IN, 3_000L, null, null, 2L, LedgerKind.DEBT_COLLECT, personId = 1L),
        ),
        persons = listOf(BackupPerson(1L, "Nguyễn Văn A")),
    )

    @Test
    fun linkedDebtDataRoundTripsThroughRepositoryAndSnapshots() = runBlocking {
        val data = linkedData()
        val sourceStore = MemoryBackupStore(data)
        val sourceRepo = BackupRepository(sourceStore, MemorySnapshotStore(), { 100L })
        val exported = sourceRepo.buildExport() as ExportBackupResult.Success
        val validated = sourceRepo.validatePayload(exported.bytes) as BackupDecodeResult.Success
        assertEquals(2L, validated.validated.sourceVersion)
        assertEquals(data, validated.validated.data)
        assertEquals(1, validated.validated.counts.persons)
        assertEquals(3, validated.validated.counts.draftsTotal)
        assertEquals(2, validated.validated.counts.draftsConfirmed)
        assertEquals(2, validated.validated.counts.ledgerEntries)

        val targetSnapshots = MemorySnapshotStore()
        val targetStore = MemoryBackupStore(emptyData())
        var now = 200L
        val targetRepo = BackupRepository(targetStore, targetSnapshots, { now })
        assertEquals(ImportBackupResult.Imported, targetRepo.importReplace(validated.validated))
        assertEquals(data, targetStore.data)
        assertEquals(1, targetRepo.localCounts()?.persons)
        val snapshotBytes = targetSnapshots.files.getValue("pre-import-200.json")
        val decodedSnapshot = BackupCodec.decode(snapshotBytes) as BackupDecodeResult.Success
        assertEquals(2L, decodedSnapshot.validated.sourceVersion)
        assertEquals(emptyData(), decodedSnapshot.validated.data)

        now = 300L
        assertEquals(ImportBackupResult.Imported, targetRepo.importReplace(validated.validated))
        val secondSnapshot = BackupCodec.decode(targetSnapshots.files.getValue("pre-import-300.json"))
        assertEquals(data, (secondSnapshot as BackupDecodeResult.Success).validated.data)
    }
}
