package vn.sothuchi.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import vn.sothuchi.domain.Draft
import vn.sothuchi.domain.DraftRecord
import vn.sothuchi.domain.DraftStatus

class DraftRepository(
    private val dao: DraftDao,
    private val writeMutex: Mutex? = null,
) {

    suspend fun insertIfAbsent(draft: Draft): Boolean {
        if (draft.amountVnd <= 0) return false
        val action: suspend () -> Boolean = {
            val rowId = dao.insert(
                DraftEntity(
                    source = draft.source.storageKey,
                    amountVnd = draft.amountVnd,
                    direction = draft.direction.name,
                    occurredAtEpochMs = draft.occurredAtEpochMs,
                    balanceVnd = draft.balanceVnd,
                    dedupeKey = draft.dedupeKey,
                    note = null,
                    status = DraftStatus.DRAFT.name,
                ),
            )
            rowId != -1L
        }
        return if (writeMutex != null) writeMutex.withLock { action() } else action()
    }

    fun observeInbox(): Flow<List<DraftRecord>> = dao.observeInbox().map { entities ->
        entities.mapNotNull { it.toRecord() }
    }

    fun observeSkipped(): Flow<List<DraftRecord>> = dao.observeSkipped().map { entities ->
        entities.mapNotNull { it.toRecord() }
    }
}
