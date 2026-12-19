package vn.sothuchi.data

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Test

class LedgerSchemaTest {
    @Test
    fun ledgerEntryEntityHasExactlyElevenColumns() {
        val fields = LedgerEntryEntity::class.java.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }
            .map { it.name }
        assertEquals(
            listOf(
                "id",
                "accountId",
                "amountVnd",
                "direction",
                "occurredAtEpochMs",
                "note",
                "draftId",
                "category",
                "kind",
                "personId",
                "transferId",
            ),
            fields,
        )
    }
}
