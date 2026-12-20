package vn.sothuchi.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

data class AppVersionInfo(
    val versionName: String,
    val versionCode: Long,
)

/** Reads the installed version from PackageManager; fail-soft without logging. */
fun readAppVersion(context: Context): AppVersionInfo = try {
    val packageManager = context.packageManager
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(context.packageName, 0)
    }
    AppVersionInfo(
        versionName = info.versionName.orEmpty(),
        versionCode = info.longVersionCode,
    )
} catch (_: Exception) {
    AppVersionInfo(versionName = "", versionCode = 0L)
}

/** Opens the fixed GitHub Releases URL in the browser; returns false when no browser handles it. */
fun openReleasesPage(context: Context): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(UpdateLinks.RELEASES_URL))
    return try {
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}
