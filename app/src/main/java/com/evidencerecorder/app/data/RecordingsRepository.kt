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
