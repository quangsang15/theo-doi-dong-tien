package vn.sothuchi.domain

/**
 * Text slots extracted from a notification in memory. Deliberately not a data class and
 * without a custom toString, so raw notification text is never exposed accidentally.
 */
class NotificationContent(
    val title: String? = null,
    val text: String? = null,
    val bigText: String? = null,
    val textLines: List<String> = emptyList(),
    val subText: String? = null,
    val summaryText: String? = null,
    val infoText: String? = null,
    val tickerText: String? = null,
    val extraTexts: List<String> = emptyList(),
) {
    fun allTexts(): List<String> = buildList {
        title?.let(::add)
        text?.let(::add)
        bigText?.let(::add)
        addAll(textLines)
        subText?.let(::add)
        summaryText?.let(::add)
        infoText?.let(::add)
        tickerText?.let(::add)
        addAll(extraTexts)
    }.filter { it.isNotBlank() }

    fun combinedText(): String = allTexts().joinToString("\n")
}
