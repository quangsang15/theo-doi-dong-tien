package vn.sothuchi.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenerAccessTest {

    @Test
    fun exactComponentIsGranted() {
        assertTrue(ListenerAccess.isGranted("vn.sothuchi/vn.sothuchi.capture.NotificationListenerService"))
        assertTrue(
            ListenerAccess.isGranted(
                "com.other.app/com.other.Listener:vn.sothuchi/vn.sothuchi.capture.NotificationListenerService",
            ),
        )
    }

    @Test
    fun shorthandClassIsGranted() {
        assertTrue(ListenerAccess.isGranted("vn.sothuchi/.capture.NotificationListenerService"))
    }

    @Test
    fun otherOrPartialEntriesAreDenied() {
        assertFalse(ListenerAccess.isGranted(null))
        assertFalse(ListenerAccess.isGranted(""))
        assertFalse(ListenerAccess.isGranted("   "))
        assertFalse(ListenerAccess.isGranted("com.other.app/com.other.Listener"))
        assertFalse(ListenerAccess.isGranted("vn.sothuchi.evil/vn.sothuchi.capture.NotificationListenerService"))
        assertFalse(ListenerAccess.isGranted("vn.sothuchi/vn.sothuchi.capture.NotificationListenerServiceExtra"))
        assertFalse(ListenerAccess.isGranted("vn.sothuchi/vn.sothuchi.OtherService"))
    }
}
