package vn.sothuchi.data

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Test

class PersonSchemaTest {
    @Test
    fun personEntityHasExactlyTwoColumns() {
        val fields = PersonEntity::class.java.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic }
            .map { it.name }
        assertEquals(listOf("id", "name"), fields)
    }
}
