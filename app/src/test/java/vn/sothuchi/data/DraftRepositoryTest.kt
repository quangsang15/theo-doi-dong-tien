package vn.sothuchi.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.Draft
import vn.sothuchi.domain.DraftStatus
import vn.sothuchi.domain.NotificationContent
import vn.sothuchi.domain.NotificationProcessor
import vn.sothuchi.domain.TransactionSource
import vn.sothuchi.domain.parse.ParserRegistry

class DraftRepositoryTest {

    private class FakeDraftDao : DraftDao {
        private val rows = ArrayList<DraftEntity>()
        private val state = MutableStateFlow<List<DraftEntity>>(emptyList())
        private var nextId = 1L

        private fun publish() {
            state.value = rows.sortedWith(
                compareByDescending<DraftEntity> { it.occurredAtEpochMs }.thenByDescending { it.id },
            )
        }

        override suspend fun insert(draft: DraftEntity): Long {
            if (rows.any { it.dedupeKey == draft.dedupeKey }) return -1L
            val entity = if (draft.id == 0L) draft.copy(id = nextId++) else draft
            rows.add(entity)
            publish()
            return entity.id
        }

        override fun observeInbox(): Flow<List<DraftEntity>> =
            state.map { list -> list.filter { it.status == DraftStatus.DRAFT.name } }

        override suspend fun findById(id: Long): DraftEntity? = rows.firstOrNull { it.id == id }

        override suspend fun markConfirmed(id: Long, direction: String, note: String?): Int {
            val index = rows.indexOfFirst { it.id == id && it.status == DraftStatus.DRAFT.name }
            if (index < 0) return 0
            rows[index] = rows[index].copy(
                direction = direction,
                note = note,
                status = DraftStatus.CONFIRMED.name,
            )
            publish()
            return 1
        }

        override suspend fun markSkipped(id: Long): Int {
            val index = rows.indexOfFirst { it.id == id && it.status == DraftStatus.DRAFT.name }
            if (index < 0) return 0
            rows[index] = rows[index].copy(status = DraftStatus.SKIPPED.name)
            publish()
            return 1
        }

        override suspend fun insertExact(draft: DraftEntity): Long {
            if (rows.any { it.id == draft.id || it.dedupeKey == draft.dedupeKey }) {
                throw IllegalStateException("synthetic unique conflict")
            }
            rows.add(draft)
            publish()
            return draft.id
        }

        override suspend fun insertAllExact(drafts: List<DraftEntity>): List<Long> = drafts.map {
            insertExact(it)
        }

        override fun observeSkipped(): Flow<List<DraftEntity>> =
            state.map { list -> list.filter { it.status == DraftStatus.SKIPPED.name } }

        override suspend fun readAll(): List<DraftEntity> = rows.sortedBy { it.id }

        override suspend fun deleteAll(): Int {
            val count = rows.size
            rows.clear()
            publish()
            return count
        }

        override suspend fun markSkippedFromConfirmed(id: Long): Int = transition(id, DraftStatus.CONFIRMED, DraftStatus.SKIPPED)

        override suspend fun markConfirmedFromSkipped(id: Long): Int = transition(id, DraftStatus.SKIPPED, DraftStatus.CONFIRMED)

        override suspend fun restoreSkippedToDraft(id: Long): Int = transition(id, DraftStatus.SKIPPED, DraftStatus.DRAFT)

        override suspend fun updateDraftFields(
            id: Long,
            amountVnd: Long,
            direction: String,
            note: String?,
        ): Int {
            val index = rows.indexOfFirst { it.id == id && it.status == DraftStatus.DRAFT.name }
            if (index < 0) return 0
            rows[index] = rows[index].copy(amountVnd = amountVnd, direction = direction, note = note)
            publish()
            return 1
        }

        override suspend fun deleteDraft(id: Long): Int {
            val index = rows.indexOfFirst { it.id == id && it.status == DraftStatus.DRAFT.name }
            if (index < 0) return 0
            rows.removeAt(index)
            publish()
            return 1
        }

        private fun transition(id: Long, from: DraftStatus, to: DraftStatus): Int {
            val index = rows.indexOfFirst { it.id == id && it.status == from.name }
            if (index < 0) return 0
            rows[index] = rows[index].copy(status = to.name)
            publish()
            return 1
        }

        override fun observeReportedCandidates(): Flow<List<DraftEntity>> =
            state.map { list -> list.filter { it.balanceVnd != null } }
    }

    private fun draft(
        postTime: Long = 1_700_000_000_000L,
        key: String = "tag:syn-1",
        amountVnd: Long = 120_000L,
    ) = Draft(
        source = TransactionSource.VCB,
        amountVnd = amountVnd,
        direction = Direction.OUT,
        occurredAtEpochMs = postTime,
        balanceVnd = 1_000_000L,
        dedupeKey = vn.sothuchi.domain.DedupeKey.compute("com.VCB", key, postTime),
    )

    @Test
    fun samePostingIsInsertedOnlyOnce() = runBlocking {
        val repository = DraftRepository(FakeDraftDao())
        val candidate = draft()
        assertTrue(repository.insertIfAbsent(candidate))
        assertFalse(repository.insertIfAbsent(candidate))
        assertEquals(1, repository.observeInbox().first().size)
    }

    @Test
    fun sameKeyDifferentPostTimeCreatesSecondRow() = runBlocking {
        val repository = DraftRepository(FakeDraftDao())
        assertTrue(repository.insertIfAbsent(draft(postTime = 1_000L, key = "tag:syn-1")))
        assertTrue(repository.insertIfAbsent(draft(postTime = 2_000L, key = "tag:syn-1")))
        assertEquals(2, repository.observeInbox().first().size)
    }

    @Test
    fun differentKeySamePostTimeCreatesSecondRow() = runBlocking {
        val repository = DraftRepository(FakeDraftDao())
        assertTrue(repository.insertIfAbsent(draft(postTime = 1_000L, key = "tag:syn-1")))
        assertTrue(repository.insertIfAbsent(draft(postTime = 1_000L, key = "tag:syn-2")))
        assertEquals(2, repository.observeInbox().first().size)
    }

    @Test
    fun processorDraftsFollowDedupeRulesThroughRepository() = runBlocking {
        val repository = DraftRepository(FakeDraftDao())
        val processor = NotificationProcessor(ParserRegistry.default())
        val content = NotificationContent(
            title = "Vietcombank",
            text = "VCB: TK ****0001 ghi no -120.000 VND. So du: 1.000.000 VND",
        )
        val first = processor.process("com.VCB", "tag:syn-1", 1_000L) { content }!!
        val duplicate = processor.process("com.VCB", "tag:syn-1", 1_000L) { content }!!
        val otherTime = processor.process("com.VCB", "tag:syn-1", 2_000L) { content }!!
        val otherKey = processor.process("com.VCB", "tag:syn-2", 1_000L) { content }!!

        assertTrue(repository.insertIfAbsent(first))
        assertFalse(repository.insertIfAbsent(duplicate))
        assertTrue(repository.insertIfAbsent(otherTime))
        assertTrue(repository.insertIfAbsent(otherKey))
        assertEquals(3, repository.observeInbox().first().size)
    }

    @Test
    fun nonPositiveAmountIsNotInserted() = runBlocking {
        val repository = DraftRepository(FakeDraftDao())
        assertFalse(repository.insertIfAbsent(draft(amountVnd = 0L)))
        assertFalse(repository.insertIfAbsent(draft(amountVnd = -10L)))
        assertEquals(0, repository.observeInbox().first().size)
    }

    @Test
    fun observeSkippedMapsSkippedDraftsAndRemovesThemFromInbox() = runBlocking {
        val dao = FakeDraftDao()
        val repository = DraftRepository(dao)
        assertTrue(repository.insertIfAbsent(draft(postTime = 1_000L, key = "tag:skip")))
        val id = repository.observeInbox().first().single().id
        assertEquals(1, dao.markSkipped(id))
        assertTrue(repository.observeInbox().first().isEmpty())
        val skipped = repository.observeSkipped().first()
        assertEquals(1, skipped.size)
        assertEquals(id, skipped.single().id)
        assertEquals(DraftStatus.SKIPPED, skipped.single().status)
    }

    @Test
    fun insertIfAbsentWaitsForSharedWriteMutex() = runBlocking {
        val mutex = Mutex()
        val repository = DraftRepository(FakeDraftDao(), mutex)
        mutex.lock()
        var inserted: Boolean? = null
        val job = launch { inserted = repository.insertIfAbsent(draft()) }
        yield()
        assertEquals(null, inserted)
        mutex.unlock()
        job.join()
        assertEquals(true, inserted)
        assertEquals(1, repository.observeInbox().first().size)
    }

    @Test
    fun observeAllMapsEntitiesToDomainNewestFirst() = runBlocking {
        val repository = DraftRepository(FakeDraftDao())
        repository.insertIfAbsent(draft(postTime = 1_000L, key = "tag:old"))
        repository.insertIfAbsent(draft(postTime = 3_000L, key = "tag:new"))
        repository.insertIfAbsent(draft(postTime = 2_000L, key = "tag:mid"))

        val drafts = repository.observeInbox().first()
        assertEquals(listOf(3_000L, 2_000L, 1_000L), drafts.map { it.occurredAtEpochMs })
        val newest = drafts.first()
        assertNotNull(newest)
        assertEquals(TransactionSource.VCB, newest.source)
        assertEquals(Direction.OUT, newest.direction)
        assertEquals(120_000L, newest.amountVnd)
        assertEquals(1_000_000L, newest.balanceVnd)
        assertEquals(DraftStatus.DRAFT, newest.status)
        assertNull(newest.note)
    }
}
