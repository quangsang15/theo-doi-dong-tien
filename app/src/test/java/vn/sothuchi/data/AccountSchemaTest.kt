package vn.sothuchi.data

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountSchemaTest {
    @Test
    fun accountEntityHasExactlyThreeColumns() {
        val fields = AccountEntity::class.java.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }
            .map { it.name }
        assertEquals(
            listOf("id", "sourceKey", "openingBalanceVnd"),
            fields,
        )
    }
}
