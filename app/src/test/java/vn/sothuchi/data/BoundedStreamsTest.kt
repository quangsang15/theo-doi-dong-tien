package vn.sothuchi.data

import java.io.ByteArrayInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoundedStreamsTest {

    @Test
    fun readsWholeInputWithinLimit() {
        val bytes = ByteArray(1024) { (it % 251).toByte() }
        val read = BoundedStreams.readBounded(ByteArrayInputStream(bytes), 2048)
        assertArrayEquals(bytes, read)
    }

    @Test
    fun readsExactlyAtLimit() {
        val bytes = ByteArray(100) { it.toByte() }
        assertArrayEquals(bytes, BoundedStreams.readBounded(ByteArrayInputStream(bytes), 100))
    }

    @Test
    fun returnsNullWhenInputExceedsLimitByOne() {
        val bytes = ByteArray(101) { it.toByte() }
        assertNull(BoundedStreams.readBounded(ByteArrayInputStream(bytes), 100))
    }

    @Test
    fun readsEmptyInputAndRejectsTinyLimitOverflow() {
        assertArrayEquals(ByteArray(0), BoundedStreams.readBounded(ByteArrayInputStream(ByteArray(0)), 10))
        assertNull(BoundedStreams.readBounded(ByteArrayInputStream(byteArrayOf(1, 2, 3)), 2))
        assertEquals(0, BoundedStreams.readBounded(ByteArrayInputStream(ByteArray(0)), 0)!!.size)
    }
}
