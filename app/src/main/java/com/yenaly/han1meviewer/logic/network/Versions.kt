package com.yenaly.han1meviewer.logic.network

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.yenaly.han1meviewer.BuildConfig
import com.yenaly.han1meviewer.constant.FILE_PROVIDER_AUTHORITY
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.logic.model.github.Latest
import com.yenaly.han1meviewer.util.net.requestInstallPermission
import java.io.File

val Context.updateFile: File get() = File(applicationContext.cacheDir, "update.apk")

fun checkNeedUpdate(versionName: String): Boolean {
    val latestVersionCode = versionName.substringAfter("+", "").toIntOrNull()
    if (latestVersionCode != null) return BuildConfig.VERSION_CODE < latestVersionCode

    val latest = versionName.removePrefix("v").split('.').map { it.toIntOrNull() ?: return false }
    val current = BuildConfig.VERSION_NAME.substringBefore('-').split('.')
        .map { it.toIntOrNull() ?: return BuildConfig.DEBUG }
    for (index in 0 until maxOf(current.size, latest.size)) {
        val localPart = current.getOrElse(index) { 0 }
        val remotePart = latest.getOrElse(index) { 0 }
        if (localPart != remotePart) return localPart < remotePart
    }
    return false
}

internal fun Context.getUpdateIfExists(latest: Latest): File? {
    val nodeId = Preferences.updateNodeId
    return updateFile.takeIf { file ->
        !BuildConfig.DEBUG && file.exists() && nodeId.isNotEmpty() && nodeId == latest.nodeId
    }
}

suspend fun Context.installApkPackage(file: File) {
    val canInstall = requestInstallPermission()
    if (canInstall) {
        val uri = FileProvider.getUriForFile(this.applicationContext, FILE_PROVIDER_AUTHORITY, file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            setDataAndType(uri, "application/vnd.android.package-archive")
        }
        startActivity(intent)
    }
}
