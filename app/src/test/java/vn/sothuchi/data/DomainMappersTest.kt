package vn.sothuchi.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import vn.sothuchi.domain.BasicCategory
import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.DraftStatus
import vn.sothuchi.domain.LedgerKind
import vn.sothuchi.domain.TransactionSource

class DomainMappersTest {

    private fun draftEntity(
        source: String = "VCB",
        direction: String = "OUT",
        status: String = "DRAFT",
    ) = DraftEntity(
        id = 3L,
        source = source,
        amountVnd = 120_000L,
        direction = direction,
        occurredAtEpochMs = 1_700_000_000_000L,
        balanceVnd = 1_000_000L,
        dedupeKey = "syn-dedupe",
        note = "syn note",
        status = status,
    )

    @Test
    fun draftEntityMapsValidRow() {
        val record = draftEntity().toRecord()
        assertNotNull(record)
        assertEquals(3L, record!!.id)
        assertEquals(TransactionSource.VCB, record.source)
        assertEquals(Direction.OUT, record.direction)
        assertEquals(DraftStatus.DRAFT, record.status)
        assertEquals("syn note", record.note)
        assertEquals(1_000_000L, record.balanceVnd)
    }

    @Test
    fun draftEntityDropsUnknownStatus() {
        assertNull(draftEntity(status = "UNKNOWN").toRecord())
        assertNull(draftEntity(status = "").toRecord())
    }

    @Test
    fun draftEntityDropsUnknownSource() {
        assertNull(draftEntity(source = "SYN_BANK").toRecord())
    }

    @Test
    fun draftEntityDropsUnknownDirection() {
        assertNull(draftEntity(direction = "SIDEWAYS").toRecord())
    }

    @Test
    fun accountEntityMapsValidRowAndDropsInvalid() {
        val valid = AccountEntity(id = 1L, sourceKey = "BIDV", openingBalanceVnd = 500_000L).toDomain()
        assertNotNull(valid)
        assertEquals(TransactionSource.BIDV, valid!!.source)
        assertEquals(500_000L, valid.openingBalanceVnd)

        assertNull(AccountEntity(id = 2L, sourceKey = "UNKNOWN", openingBalanceVnd = 0L).toDomain())
        assertNull(AccountEntity(id = 3L, sourceKey = "VCB", openingBalanceVnd = -1L).toDomain())
    }

    @Test
    fun ledgerRowMapsValidRowAndDropsInvalid() {
        val row = LedgerRow(
            id = 9L,
            sourceKey = "ZALOPAY",
            amountVnd = 90_000L,
            direction = "IN",
            occurredAtEpochMs = 1_700_000_000_000L,
            note = "syn",
        )
        val entry = row.toDomain()
        assertNotNull(entry)
        assertEquals(9L, entry!!.id)
        assertEquals(TransactionSource.ZALOPAY, entry.source)
        assertEquals(Direction.IN, entry.direction)
        assertEquals(90_000L, entry.amountVnd)
        assertEquals("syn", entry.note)

        assertNull(row.copy(sourceKey = "UNKNOWN").toDomain())
        assertNull(row.copy(direction = "UNKNOWN").toDomain())
        assertNull(row.copy(amountVnd = 0L).toDomain())
        assertNull(row.copy(amountVnd = -10L).toDomain())
    }

    @Test
    fun ledgerRowMapsKnownCategoryAndDegradesUnknownCategoryToNullKeepingRow() {
        val row = LedgerRow(
            id = 9L,
            sourceKey = "ZALOPAY",
            amountVnd = 90_000L,
            direction = "IN",
            occurredAtEpochMs = 1_700_000_000_000L,
            note = null,
            category = "FOOD",
        )
        assertEquals(BasicCategory.FOOD, row.toDomain()!!.category)
        assertNull(row.copy(category = null).toDomain()!!.category)
        val unknown = row.copy(category = "SYN_UNKNOWN_CATEGORY").toDomain()
        assertNotNull(unknown)
        assertEquals(9L, unknown!!.id)
        assertEquals(90_000L, unknown.amountVnd)
        assertNull(unknown.category)
    }

    @Test
    fun ledgerRowMapsD3KindsAndRejectsInvalidShapesFailClosed() {
        val legacy = LedgerRow(1L, "VCB", 10L, "OUT", 1_000L, null).toDomain()
        assertNotNull(legacy)
        assertEquals(LedgerKind.EXPENSE, legacy!!.kind)

        val debt = LedgerRow(
            id = 2L,
            sourceKey = "VCB",
            amountVnd = 50_000L,
            direction = "OUT",
            occurredAtEpochMs = 1_000L,
            note = null,
            kind = "DEBT_LENDING",
            personId = 4L,
        ).toDomain()
        assertNotNull(debt)
        assertEquals(LedgerKind.DEBT_LENDING, debt!!.kind)
        assertEquals(4L, debt.personId)
        assertNull(debt.transferId)

        val transferLeg = LedgerRow(
            id = 3L,
            sourceKey = "BIDV",
            amountVnd = 70_000L,
            direction = "IN",
            occurredAtEpochMs = 1_000L,
            note = null,
            kind = "TRANSFER",
            transferId = 10L,
        ).toDomain()
        assertNotNull(transferLeg)
        assertEquals(LedgerKind.TRANSFER, transferLeg!!.kind)
        assertEquals(10L, transferLeg.transferId)

        val fee = LedgerRow(
            id = 4L,
            sourceKey = "VCB",
            amountVnd = 2_000L,
            direction = "OUT",
            occurredAtEpochMs = 1_000L,
            note = null,
            kind = "EXPENSE",
            transferId = 10L,
        ).toDomain()
        assertNotNull(fee)
        assertEquals(LedgerKind.EXPENSE, fee!!.kind)
        assertEquals(10L, fee.transferId)

        val base = LedgerRow(
            id = 5L,
            sourceKey = "VCB",
            amountVnd = 50_000L,
            direction = "OUT",
            occurredAtEpochMs = 1_000L,
            note = null,
            kind = "DEBT_LENDING",
            personId = 4L,
        )
        assertNull(base.copy(kind = "UNKNOWN").toDomain())
        assertNull(base.copy(direction = "IN").toDomain())
        assertNull(base.copy(personId = null).toDomain())
        assertNull(base.copy(transferId = 1L).toDomain())
        assertNull(base.copy(direction = "OUT", kind = "INCOME", personId = null).toDomain())
        assertNotNull(base.copy(direction = "IN", kind = "INCOME", personId = null).toDomain())
        assertNull(base.copy(direction = "OUT", kind = "TRANSFER", personId = null, transferId = null).toDomain())
        assertNull(base.copy(direction = "OUT", kind = "EXPENSE", personId = 4L).toDomain())
        assertNull(base.copy(category = "FOOD").toDomain())
        // Unknown category still degrades on a plain INCOME/EXPENSE row.
        val plain = LedgerRow(6L, "VCB", 10L, "OUT", 1_000L, null, category = "UNKNOWN", kind = "EXPENSE").toDomain()
        assertNotNull(plain)
        assertNull(plain!!.category)
        // Fee row with a stored category is rejected (raw category must be null for D3 rows).
        val feeWithCategory = LedgerRow(
            id = 7L,
            sourceKey = "VCB",
            amountVnd = 2_000L,
            direction = "OUT",
            occurredAtEpochMs = 1_000L,
            note = null,
            category = "OTHER",
            kind = "EXPENSE",
            transferId = 10L,
        )
        assertNull(feeWithCategory.toDomain())
    }

    @Test
    fun personEntityMapsValidNormalizedNameAndDropsInvalid() {
        assertEquals(
            vn.sothuchi.domain.Person(3L, "Nguyễn Văn A"),
            PersonEntity(id = 3L, name = "Nguyễn Văn A").toDomain(),
        )
        assertNull(PersonEntity(id = 0L, name = "A").toDomain())
        assertNull(PersonEntity(id = 1L, name = "  A  ").toDomain())
        assertNull(PersonEntity(id = 2L, name = "").toDomain())
        assertNull(PersonEntity(id = 3L, name = "a".repeat(81)).toDomain())
        assertNull(PersonEntity(id = 4L, name = "bad\u0000").toDomain())
    }

    @Test
    fun storedEntityMappingIsFailClosedOnKindAndD3Shape() {
        val debtEntity = LedgerEntryEntity(
            id = 10L,
            accountId = 1L,
            amountVnd = 50_000L,
            direction = "OUT",
            occurredAtEpochMs = 1_000L,
            note = null,
            draftId = null,
            category = null,
            kind = "DEBT_LENDING",
            personId = 3L,
            transferId = null,
        )
        val stored = debtEntity.toStoredOrNull(TransactionSource.VCB)
        assertNotNull(stored)
        assertEquals(LedgerKind.DEBT_LENDING, stored!!.kind)
        assertEquals(3L, stored.personId)

        assertNull(debtEntity.copy(kind = "UNKNOWN").toStoredOrNull(TransactionSource.VCB))
        assertNull(debtEntity.copy(direction = "IN").toStoredOrNull(TransactionSource.VCB))
        assertNull(debtEntity.copy(personId = null).toStoredOrNull(TransactionSource.VCB))
        val linkedDebt = debtEntity.copy(draftId = 5L).toStoredOrNull(TransactionSource.VCB)
        assertNotNull(linkedDebt)
        assertEquals(5L, linkedDebt!!.draftId)
        assertEquals(LedgerKind.DEBT_LENDING, linkedDebt.kind)
        assertNull(debtEntity.copy(transferId = 10L).toStoredOrNull(TransactionSource.VCB))
        assertNull(debtEntity.copy(category = "FOOD").toStoredOrNull(TransactionSource.VCB))

        val plain = debtEntity.copy(kind = "EXPENSE", personId = null).toStoredOrNull(TransactionSource.VCB)
        assertNotNull(plain)
        assertNull(plain!!.personId)

        val transfer = debtEntity.copy(
            kind = "TRANSFER",
            personId = null,
            transferId = 10L,
            category = null,
            direction = "OUT",
        ).toStoredOrNull(TransactionSource.VCB)
        assertNotNull(transfer)
        assertEquals(10L, transfer!!.transferId)
        assertNull(transfer.draftId)
        assertNull(
            debtEntity.copy(
                kind = "TRANSFER",
                personId = null,
                transferId = 10L,
                category = null,
                direction = "OUT",
                draftId = 5L,
            ).toStoredOrNull(TransactionSource.VCB),
        )
        assertNull(
            debtEntity.copy(
                kind = "EXPENSE",
                personId = null,
                transferId = 10L,
                category = null,
                direction = "OUT",
                draftId = 5L,
            ).toStoredOrNull(TransactionSource.VCB),
        )
    }
}
