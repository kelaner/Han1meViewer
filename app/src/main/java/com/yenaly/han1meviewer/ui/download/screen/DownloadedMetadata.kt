package com.yenaly.han1meviewer.ui.download.screen

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.yenaly.han1meviewer.logic.entity.download.VideoWithCategories
import com.yenaly.han1meviewer.logic.prefs.Preferences
import com.yenaly.han1meviewer.util.file.HFileManager
import com.yenaly.han1meviewer.util.file.SafFileManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlin.coroutines.coroutineContext

private const val INFO_FILE = "info.json"
private const val MAX_INFO_BYTES = 2 * 1024 * 1024

internal data class DownloadedMetadata(val author: String?, val genre: String?)

private data class DownloadLocation(val videoCode: String, val videoUri: String)

@Composable
internal fun rememberDownloadedMetadata(items: List<VideoWithCategories>): Map<Int, DownloadedMetadata> {
    val context = LocalContext.current
    val safTree = Preferences.safDownloadPath
    val privateStorage = Preferences.isUsePrivateStorage
    val locationsById = remember(items) {
        items.associate { item ->
            item.video.id to DownloadLocation(item.video.videoCode, item.video.videoUri)
        }
    }
    val locations = remember(locationsById) { locationsById.values.toSet() }
    var cache by remember(context, safTree, privateStorage) {
        mutableStateOf<Map<DownloadLocation, DownloadedMetadata?>>(emptyMap())
    }
    LaunchedEffect(context, safTree, privateStorage, locations) {
        val pending = locations - cache.keys
        cache = cache.filterKeys(locations::contains) + withContext(Dispatchers.IO) {
            loadDownloadedMetadata(context, pending)
        }
    }
    return remember(locationsById, cache) {
        buildMap {
            locationsById.forEach { (id, location) -> cache[location]?.let { put(id, it) } }
        }
    }
}

private suspend fun loadDownloadedMetadata(
    context: Context,
    locations: Set<DownloadLocation>,
): Map<DownloadLocation, DownloadedMetadata?> {
    val codes = locations.mapTo(mutableSetOf()) { it.videoCode }
    val safFolders by lazy {
        readMetadataOrNull {
            SafFileManager.getAppDownloadFolderSaf(context)
                ?.findFile(HFileManager.HANIME_DOWNLOAD_FOLDER)
                ?.listFiles()
                ?.mapNotNull { folder ->
                    folder.name?.takeIf(codes::contains)?.let { it to folder }
                }
                ?.toMap()
        }.orEmpty()
    }
    return locations.associateWith { location ->
        coroutineContext.ensureActive()
        val uri = location.videoUri.toUri()
        val file = when (uri.scheme) {
            null -> File(location.videoUri)
            "file" -> uri.path?.let(::File)
            else -> null
        }
        val direct = file?.takeIf { it.isAbsolute }?.parentFile?.let { folder ->
            readMetadataOrNull { File(folder, INFO_FILE).inputStream().use { readMetadata(it) } }
        }
        val code = location.videoCode
        if (direct != null || code.isBlank() || code == "." || code == ".." || '/' in code || '\\' in code) {
            direct
        } else if (uri.scheme == "content") {
            readMetadataOrNull {
                safFolders[code]?.findFile(INFO_FILE)?.uri?.let { infoUri ->
                    context.contentResolver.openInputStream(infoUri)?.use { readMetadata(it) }
                }
            }
        } else if (file != null) {
            readMetadataOrNull {
                File(HFileManager.getDownloadVideoFolder(context, code), INFO_FILE)
                    .inputStream().use { readMetadata(it) }
            }
        } else {
            null
        }
    }
}

private suspend fun readMetadata(input: InputStream): DownloadedMetadata? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        coroutineContext.ensureActive()
        val count = input.read(buffer)
        if (count < 0) break
        if (output.size() + count > MAX_INFO_BYTES) return null
        output.write(buffer, 0, count)
    }
    coroutineContext.ensureActive()
    return parseDownloadedMetadata(output.toString(Charsets.UTF_8.name()))
}

private inline fun <T> readMetadataOrNull(block: () -> T): T? = try {
    block()
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (_: Exception) {
    null
}

internal fun parseDownloadedMetadata(text: String): DownloadedMetadata? {
    val root = readMetadataOrNull { Json.parseToJsonElement(text) } as? JsonObject ?: return null
    val artist = root["artist"] as? JsonObject ?: return null
    fun field(key: String) = (artist[key] as? JsonPrimitive)?.takeIf { it.isString }
        ?.content?.trim()?.takeIf { it.isNotEmpty() }
    val author = field("name")
    val genre = field("genre")
    return if (author == null && genre == null) null else DownloadedMetadata(author, genre)
}
