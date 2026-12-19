package vn.sothuchi.capture

import android.service.notification.NotificationListenerService as AndroidNotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.launch
import vn.sothuchi.SothuchiApp
import vn.sothuchi.domain.TransactionSource

class NotificationListenerService : AndroidNotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        try {
            val packageName = sbn.packageName ?: return
            if (TransactionSource.fromPackage(packageName) == null) return
            val notificationKey = sbn.key ?: return
            val postTime = sbn.postTime
            val container = (applicationContext as? SothuchiApp)?.container ?: return
            val draft = container.processor.process(packageName, notificationKey, postTime) {
                NotificationContentExtractor.extract(sbn.notification)
            } ?: return
            container.scope.launch {
                try {
                    container.draftRepository.insertIfAbsent(draft)
                } catch (_: Exception) {
                    // Fail closed: drop silently, never log notification content.
                }
            }
        } catch (_: Exception) {
            // Fail closed: drop silently, never log notification content.
        }
    }
}
