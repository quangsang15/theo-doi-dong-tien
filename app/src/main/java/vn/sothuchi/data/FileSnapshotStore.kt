package vn.sothuchi.data

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import vn.sothuchi.domain.BackupCodec
import vn.sothuchi.domain.SnapshotInfo
import vn.sothuchi.domain.SnapshotStore

/**
 * App-private pre-import snapshot storage under `filesDir/backups` (already excluded from OS
 * backups by the existing backup/data-extraction rules). Only files matching
 * `pre-import-<digits>.json` are ever listed, read or pruned. File writes are small, synchronous
 * and avoid leaving partial snapshot names behind (temp file + rename).
 */
class FileSnapshotStore(private val directory: File) : SnapshotStore {

    override suspend fun writeSnapshot(bytes: ByteArray, timestampMs: Long): SnapshotInfo {
        if (!directory.exists() && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("snapshot directory unavailable")
        }
        var stamp = if (timestampMs < 0L) 0L else timestampMs
        var target = File(directory, fileName(stamp))
        while (target.exists()) {
            stamp++
            target = File(directory, fileName(stamp))
        }
        val temp = File(directory, target.name + ".tmp")
        try {
            FileOutputStream(temp).use { stream ->
                stream.write(bytes)
                stream.flush()
            }
            if (!temp.renameTo(target)) throw IOException("snapshot rename failed")
        } catch (error: Exception) {
            temp.delete()
            throw error
        }
        return SnapshotInfo(name = target.name, timestampMs = stamp, sizeBytes = bytes.size.toLong())
    }

    override suspend fun listSnapshots(): List<SnapshotInfo> =
        snapshotFiles()
            .map { file ->
                val stamp = timestampOf(file.name) ?: 0L
                SnapshotInfo(name = file.name, timestampMs = stamp, sizeBytes = file.length())
            }
            .sortedWith(compareByDescending<SnapshotInfo> { it.timestampMs }.thenByDescending { it.name })

    override suspend fun readSnapshot(name: String): ByteArray? {
        if (!SNAPSHOT_NAME.matches(name)) return null
        val file = File(directory, name)
        if (!file.isFile) return null
        return FileInputStream(file).use { input ->
            BoundedStreams.readBounded(input, BackupCodec.MAX_BACKUP_BYTES + 1)
        }
    }

    override suspend fun prune(keep: Int) {
        val keepCount = if (keep < 0) 0 else keep
        val ordered = snapshotFiles()
            .mapNotNull { file -> timestampOf(file.name)?.let { stamp -> stamp to file } }
            .sortedWith(compareByDescending<Pair<Long, File>> { it.first }.thenByDescending { it.second.name })
        ordered.drop(keepCount).forEach { (_, file) -> file.delete() }
    }

    private fun snapshotFiles(): List<File> {
        val files = directory.listFiles() ?: return emptyList()
        return files.filter { it.isFile && SNAPSHOT_NAME.matches(it.name) }
    }

    private fun fileName(stamp: Long): String = "pre-import-$stamp.json"

    private fun timestampOf(name: String): Long? =
        SNAPSHOT_NAME.matchEntire(name)?.groupValues?.get(1)?.toLongOrNull()

    companion object {
        const val DIRECTORY_NAME = "backups"
        val SNAPSHOT_NAME = Regex("^pre-import-(\\d+)\\.json$")
    }
}
