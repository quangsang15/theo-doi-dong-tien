package vn.sothuchi.data

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Test

class DraftSchemaTest {
    @Test
    fun draftEntityHasExactlyNineColumns() {
        val fields = DraftEntity::class.java.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }
            .map { it.name }
        assertEquals(
            listOf(
                "id",
                "source",
                "amountVnd",
                "direction",
                "occurredAtEpochMs",
                "balanceVnd",
                "dedupeKey",
                "note",
                "status",
            ),
            fields,
        )
    }
}
