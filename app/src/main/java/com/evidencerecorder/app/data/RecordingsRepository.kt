package com.evidencerecorder.app.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.DocumentsContract
import android.util.LruCache
import com.evidencerecorder.app.config.RecorderSettings
import com.evidencerecorder.app.config.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

data class RecordedFileItem(
    val path: String,
    val name: String,
    val dateFolder: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val mimeType: String,
    val contentUri: String? = null
) {
    val file: File get() = File(path)
}

data class MediaClipMetadata(
    val durationMs: Long?,
    val resolutionBadge: String?
)

data class DeviceStorageSnapshot(
    val freeBytes: Long,
    val totalBytes: Long,
    val appRecordingsBytes: Long,
    val folderDisplayPath: String,
    val isCustomPath: Boolean = false
)

class RecordingsRepository(
    private val context: Context,
    val storageResolver: StorageLocationResolver,
    private val settingsRepository: SettingsRepository
) {
    private val _recordings = MutableStateFlow<List<RecordedFileItem>>(emptyList())
    val recordings: StateFlow<List<RecordedFileItem>> = _recordings.asStateFlow()

    private val _storageSnapshot = MutableStateFlow(
        DeviceStorageSnapshot(0L, 1L, 0L, storageResolver.readableFolderPath())
    )
    val storageSnapshot: StateFlow<DeviceStorageSnapshot> = _storageSnapshot.asStateFlow()

    private val metadataCache = ConcurrentHashMap<String, MediaClipMetadata>()

    // Bounded 12 MB LRU bitmap cache for instant 120Hz scrolling video previews
    private val thumbnailCache = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    // Cap parallel MediaMetadataRetriever decodes to 2 threads so UI scrolling stays silky
    private val retrieverSemaphore = Semaphore(2)

    suspend fun refresh() = withContext(Dispatchers.IO) {
        val currentSettings = runCatching { settingsRepository.getSnapshot() }.getOrElse { RecorderSettings() }
        val found = mutableListOf<RecordedFileItem>()
        val seenKeys = HashSet<String>()
        var totalRecBytes = 0L

        // 1. Scan all readable POSIX folders (custom folder + universal default + legacy folder)
        for (baseDir in storageResolver.allScannableBaseFolders(currentSettings)) {
            val dateDirs = baseDir.listFiles { f -> f.isDirectory } ?: continue
            for (dateDir in dateDirs) {
                scanMediaSubdir(dateDir, FolderLayoutSpec.AUDIO_SUBDIR, isVideo = false, seenKeys, found)
                scanMediaSubdir(dateDir, FolderLayoutSpec.VIDEO_SUBDIR, isVideo = true, seenKeys, found)
            }
        }

        // 2. If a SAF custom folder is active and was not readable via java.io.File, scan its SAF tree too
        if (currentSettings.customSaveTreeUri.isNotBlank()) {
            val customDirReadable = currentSettings.customSaveDirPath.isNotBlank() &&
                File(currentSettings.customSaveDirPath).canRead()
            if (!customDirReadable) {
                scanSafCustomTree(Uri.parse(currentSettings.customSaveTreeUri), seenKeys, found)
            }
        }

        found.sortByDescending { it.lastModifiedMs }
        for (item in found) totalRecBytes += item.sizeBytes
        _recordings.value = found

        val base = storageResolver.activeBaseFolder(currentSettings)
        val stat = try {
            StatFs(base.absolutePath)
        } catch (_: Exception) {
            StatFs(context.filesDir.absolutePath)
        }
        _storageSnapshot.value = DeviceStorageSnapshot(
            freeBytes = stat.availableBytes,
            totalBytes = stat.totalBytes,
            appRecordingsBytes = totalRecBytes,
            folderDisplayPath = storageResolver.readableFolderPath(currentSettings),
            isCustomPath = currentSettings.hasCustomSavePath
        )
    }

    private fun scanMediaSubdir(
        dateDir: File,
        subName: String,
        isVideo: Boolean,
        seenKeys: MutableSet<String>,
        out: MutableList<RecordedFileItem>
    ) {
        val subDir = File(dateDir, subName)
        if (!subDir.exists() || !subDir.isDirectory) return
        val files = subDir.listFiles { f -> f.isFile && f.length() > 0L } ?: return
        for (f in files) {
            val ext = f.extension.lowercase(Locale.US)
            if (ext !in setOf("m4a", "mp4", "aac", "mp3", "wav", "3gp")) continue
            val canonical = f.absolutePath
            if (!seenKeys.add(canonical)) continue
            out.add(
                RecordedFileItem(
                    path = canonical,
                    name = f.name,
                    dateFolder = dateDir.name,
                    isVideo = isVideo || ext == "mp4",
                    sizeBytes = f.length(),
                    lastModifiedMs = f.lastModified(),
                    mimeType = if (isVideo || ext == "mp4") "video/mp4" else "audio/mp4"
                )
            )
        }
    }

    private fun scanSafCustomTree(
        treeUri: Uri,
        seenKeys: MutableSet<String>,
        out: MutableList<RecordedFileItem>
    ) {
        runCatching {
            val resolver = context.contentResolver
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            for ((dateDocId, dateName, dateMime) in querySafChildren(treeUri, rootDocId)) {
