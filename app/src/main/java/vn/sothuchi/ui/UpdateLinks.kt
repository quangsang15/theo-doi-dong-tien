package vn.sothuchi.ui

object UpdateLinks {
    const val RELEASES_URL: String =
        "https://github.com/quangsang15/theo-doi-dong-tien/releases/latest"
}

fun formatVersionLabel(versionName: String, versionCode: Long): String {
    val name = versionName.trim().ifEmpty { "?" }
    return "$name ($versionCode)"
}
