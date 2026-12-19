package vn.sothuchi.domain

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface ExportBackupResult {
    data class Success(val bytes: ByteArray) : ExportBackupResult
    data object Failed : ExportBackupResult
}

sealed interface ImportBackupResult {
    data object Imported : ImportBackupResult
    data object Failed : ImportBackupResult
}

/**
 * Pure-Kotlin backup orchestration over small ports. Import is an atomic replace: inside one
 * transaction it reads the current data, writes an app-private snapshot of the pre-import state
 * first (failure aborts before any DB mutation), replaces all rows with count verification, and
 * only then prunes old snapshots best-effort. Any failure rolls the whole transaction back.
 */
class BackupRepository(
    private val store: BackupStore,
    private val snapshotStore: SnapshotStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val writeMutex: Mutex? = null,
) {
    suspend fun buildExport(): ExportBackupResult {
        return try {
            val data = store.inTransaction { store.readSnapshot() }
            val document = BackupDocument(exportedAtEpochMs = clock(), data = data)
            ExportBackupResult.Success(BackupCodec.encode(document))
        } catch (_: Exception) {
            ExportBackupResult.Failed
        }
    }

    fun validatePayload(bytes: ByteArray): BackupDecodeResult = BackupCodec.decode(bytes)

    suspend fun validateSnapshot(name: String): BackupDecodeResult {
        val bytes = try {
            snapshotStore.readSnapshot(name)
        } catch (_: Exception) {
            null
        } ?: return BackupDecodeResult.Failure(BackupError.INVALID_STRUCTURE)
        return validatePayload(bytes)
    }

    suspend fun listSnapshots(): List<SnapshotInfo> {
        return try {
            snapshotStore.listSnapshots()
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun localCounts(): BackupCounts? {
        return try {
            val data = store.inTransaction { store.readSnapshot() }
            BackupCounts.from(data)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun importReplace(validated: ValidatedBackup): ImportBackupResult = withWriteLock {
        try {
            store.inTransaction {
                val current = store.readSnapshot()
                val snapshot = BackupDocument(exportedAtEpochMs = clock(), data = current)
                snapshotStore.writeSnapshot(BackupCodec.encode(snapshot), snapshot.exportedAtEpochMs)
                store.replaceAll(validated.document.data)
            }
            try {
                snapshotStore.prune(SNAPSHOT_KEEP)
            } catch (_: Exception) {
                // Prune is best-effort and must never undo a committed import.
            }
            ImportBackupResult.Imported
        } catch (_: Exception) {
            ImportBackupResult.Failed
        }
    }

    private suspend fun <T> withWriteLock(block: suspend () -> T): T =
        if (writeMutex != null) writeMutex.withLock { block() } else block()

    companion object {
        const val SNAPSHOT_KEEP = 2
    }
}
