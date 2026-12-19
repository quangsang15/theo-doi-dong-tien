package vn.sothuchi.domain.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.sothuchi.domain.TransactionSource

class ParserRegistryTest {

    @Test
    fun defaultRegistryHasParserForEveryAllowedSource() {
        val registry = ParserRegistry.default()
        for (source in TransactionSource.entries) {
            val parser = registry.parserFor(source)
            assertTrue("missing parser for $source", parser != null)
            assertEquals(source, parser!!.source)
        }
        assertEquals(TransactionSource.VCB, registry.parserFor(TransactionSource.VCB)!!.source)
        assertEquals(TransactionSource.BIDV, registry.parserFor(TransactionSource.BIDV)!!.source)
        assertEquals(TransactionSource.ZALOPAY, registry.parserFor(TransactionSource.ZALOPAY)!!.source)
    }

    @Test
    fun registryWithoutParserReturnsNull() {
        val registry = ParserRegistry(emptyList())
        for (source in TransactionSource.entries) {
            assertNull(registry.parserFor(source))
        }
    }
}
