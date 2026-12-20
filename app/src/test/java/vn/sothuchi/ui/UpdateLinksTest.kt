package vn.sothuchi.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateLinksTest {

    @Test
    fun releasesUrlIsExact() {
        assertEquals(
            "https://github.com/quangsang15/theo-doi-dong-tien/releases/latest",
            UpdateLinks.RELEASES_URL,
        )
    }

    @Test
    fun versionLabelFormatsNameAndCode() {
        assertEquals("d4-5 (5)", formatVersionLabel("d4-5", 5L))
        assertEquals("d4-5 (5)", formatVersionLabel("  d4-5  ", 5L))
        assertEquals("? (0)", formatVersionLabel("", 0L))
        assertEquals("? (7)", formatVersionLabel("   ", 7L))
    }
}
