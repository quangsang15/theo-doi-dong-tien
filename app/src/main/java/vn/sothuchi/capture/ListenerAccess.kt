package vn.sothuchi.capture

/**
 * Parses the enabled_notification_listeners setting value to check whether this app's
 * listener component is granted.
 */
object ListenerAccess {
    const val PACKAGE_NAME = "vn.sothuchi"
    const val SERVICE_CLASS = "vn.sothuchi.capture.NotificationListenerService"
    const val COMPONENT = "$PACKAGE_NAME/$SERVICE_CLASS"

    fun isGranted(enabledListeners: String?): Boolean {
        if (enabledListeners.isNullOrBlank()) return false
        return enabledListeners.split(':').any { rawEntry ->
            val entry = rawEntry.trim()
            val slash = entry.indexOf('/')
            if (slash <= 0) return@any false
            val packageName = entry.substring(0, slash)
            val className = entry.substring(slash + 1)
            packageName == PACKAGE_NAME &&
                (className == SERVICE_CLASS || className == ".capture.NotificationListenerService")
        }
    }
}
