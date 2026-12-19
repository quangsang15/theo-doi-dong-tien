package vn.sothuchi.domain

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

enum class BackupError {
    TOO_LARGE,
    INVALID_UTF8,
    INVALID_JSON,
    UNSUPPORTED_VERSION,
    INVALID_STRUCTURE,
}

sealed interface BackupDecodeResult {
    data class Success(val validated: ValidatedBackup) : BackupDecodeResult
    data class Failure(val error: BackupError) : BackupDecodeResult
}

/**
 * Pure-Kotlin strict writer/parser for the versioned plaintext JSON backup (format
 * `so-thu-chi-backup`, current version 2). Encoding always writes v2; decoding accepts strict
 * v1 (upgraded in memory) and strict v2. No JSON library is used. Output is deterministic
 * (fixed key order, UTF-8). Errors carry only a safe category, never payload content.
 */
object BackupCodec {
    const val FORMAT = "so-thu-chi-backup"
    const val VERSION = 2L
    const val LEGACY_VERSION_V1 = 1L
    const val MAX_BACKUP_BYTES = 10 * 1024 * 1024
    const val MAX_RECORD_COUNT = 50_000
    const val MAX_DEPTH = 32

    private val DEDUPE_KEY = Regex("^[0-9a-f]{64}$")

    internal fun isValidDedupeKey(key: String): Boolean = DEDUPE_KEY.matches(key)

    internal fun isNormalizedNote(note: String?): Boolean {
        if (note == null) return true
        val normalized = NoteNormalizer.normalize(note)
        return normalized is NoteNormalization.Accepted && normalized.note == note
    }

    fun encode(document: BackupDocument): ByteArray {
        val sb = StringBuilder()
        sb.append("{\"format\":")
        JsonWriter.appendQuoted(sb, FORMAT)
        sb.append(",\"version\":").append(VERSION)
        sb.append(",\"exportedAtEpochMs\":").append(document.exportedAtEpochMs)
        sb.append(",\"accounts\":[")
        document.data.accounts.forEachIndexed { index, account ->
            if (index > 0) sb.append(',')
            sb.append("{\"sourceKey\":")
            JsonWriter.appendQuoted(sb, account.source.storageKey)
            sb.append(",\"openingBalanceVnd\":").append(account.openingBalanceVnd)
            sb.append('}')
        }
        sb.append("],\"persons\":[")
        document.data.persons.forEachIndexed { index, person ->
            if (index > 0) sb.append(',')
            sb.append("{\"id\":").append(person.id)
            sb.append(",\"name\":")
            JsonWriter.appendQuoted(sb, person.name)
            sb.append('}')
        }
        sb.append("],\"drafts\":[")
        document.data.drafts.forEachIndexed { index, draft ->
            if (index > 0) sb.append(',')
            sb.append("{\"id\":").append(draft.id)
            sb.append(",\"source\":")
            JsonWriter.appendQuoted(sb, draft.source.storageKey)
            sb.append(",\"amountVnd\":").append(draft.amountVnd)
            sb.append(",\"direction\":")
            JsonWriter.appendQuoted(sb, draft.direction.name)
            sb.append(",\"occurredAtEpochMs\":").append(draft.occurredAtEpochMs)
            sb.append(",\"balanceVnd\":")
            if (draft.balanceVnd == null) sb.append("null") else sb.append(draft.balanceVnd)
            sb.append(",\"dedupeKey\":")
            JsonWriter.appendQuoted(sb, draft.dedupeKey)
            sb.append(",\"note\":")
            JsonWriter.appendNullableString(sb, draft.note)
            sb.append(",\"status\":")
            JsonWriter.appendQuoted(sb, draft.status.name)
            sb.append('}')
        }
        sb.append("],\"ledgerEntries\":[")
        document.data.ledgerEntries.forEachIndexed { index, entry ->
            if (index > 0) sb.append(',')
            sb.append("{\"id\":").append(entry.id)
            sb.append(",\"account\":")
            JsonWriter.appendQuoted(sb, entry.account.storageKey)
            sb.append(",\"amountVnd\":").append(entry.amountVnd)
            sb.append(",\"direction\":")
            JsonWriter.appendQuoted(sb, entry.direction.name)
            sb.append(",\"occurredAtEpochMs\":").append(entry.occurredAtEpochMs)
            sb.append(",\"note\":")
            JsonWriter.appendNullableString(sb, entry.note)
            sb.append(",\"category\":")
            if (entry.category == null) sb.append("null") else JsonWriter.appendQuoted(sb, entry.category.storageKey)
            sb.append(",\"draftId\":")
            if (entry.draftId == null) sb.append("null") else sb.append(entry.draftId)
            sb.append(",\"kind\":")
            JsonWriter.appendQuoted(sb, entry.kind.storageKey)
            sb.append(",\"personId\":")
            if (entry.personId == null) sb.append("null") else sb.append(entry.personId)
            sb.append(",\"transferId\":")
            if (entry.transferId == null) sb.append("null") else sb.append(entry.transferId)
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun decode(bytes: ByteArray): BackupDecodeResult {
        if (bytes.size > MAX_BACKUP_BYTES) return BackupDecodeResult.Failure(BackupError.TOO_LARGE)
        val text = decodeStrictUtf8(bytes)
            ?: return BackupDecodeResult.Failure(BackupError.INVALID_UTF8)
        val root = JsonParser(text).parse()
            ?: return BackupDecodeResult.Failure(BackupError.INVALID_JSON)
        return BackupValidator.validate(root)
    }

    private fun decodeStrictUtf8(bytes: ByteArray): String? = try {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        decoder.decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        null
    }
}
