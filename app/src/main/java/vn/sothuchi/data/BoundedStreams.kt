package vn.sothuchi.data

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Bounded stream reading for user-picked backup files: reads at most [maxBytes] bytes and returns
 * null as soon as the input exceeds the limit, so oversized files are rejected before parsing.
 */
object BoundedStreams {
    fun readBounded(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private const val DEFAULT_BUFFER = 8192
}
