package vn.sothuchi.capture

import android.app.Notification
import android.os.Bundle
import vn.sothuchi.domain.NotificationContent

/**
 * Extracts only CharSequence text slots from a notification, in memory. Never calls
 * toString() on the notification, its extras bundle, or non-text extra values.
 */
object NotificationContentExtractor {

    fun extract(notification: Notification?): NotificationContent {
        val extras: Bundle = notification?.extras ?: return NotificationContent()
        return NotificationContent(
            title = extras.safeCharSequence(Notification.EXTRA_TITLE),
            text = extras.safeCharSequence(Notification.EXTRA_TEXT),
            bigText = extras.safeCharSequence(Notification.EXTRA_BIG_TEXT),
            textLines = extras.safeCharSequenceArray(Notification.EXTRA_TEXT_LINES),
            subText = extras.safeCharSequence(Notification.EXTRA_SUB_TEXT),
            summaryText = extras.safeCharSequence(Notification.EXTRA_SUMMARY_TEXT),
            infoText = extras.safeCharSequence(Notification.EXTRA_INFO_TEXT),
            tickerText = notification.tickerText?.toString(),
            extraTexts = extras.allTextLikeValues(),
        )
    }

    private fun Bundle.safeCharSequence(key: String): String? {
        val value: CharSequence? = try {
            getCharSequence(key)
        } catch (_: Exception) {
            null
        }
        return value?.toString()
    }

    private fun Bundle.safeCharSequenceArray(key: String): List<String> {
        val value: Array<CharSequence>? = try {
            getCharSequenceArray(key)
        } catch (_: Exception) {
            null
        }
        if (value == null) return emptyList()
        return value.mapNotNull { item -> item?.toString() }
    }

    @Suppress("DEPRECATION")
    private fun Bundle.allTextLikeValues(): List<String> {
        val keys: Set<String> = try {
            keySet()
        } catch (_: Exception) {
            return emptyList()
        }
        val result = ArrayList<String>()
        for (key in keys) {
            val value: Any? = try {
                get(key)
            } catch (_: Exception) {
                null
            }
            when (value) {
                is CharSequence -> result.add(value.toString())
                is Array<*> -> {
                    for (item in value) {
                        if (item is CharSequence) result.add(item.toString())
                    }
                }
            }
        }
        return result
    }
}
