/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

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
import com.evidencerecorder.app.recording.Mp4DurationPatcher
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
                if (dateMime != DocumentsContract.Document.MIME_TYPE_DIR) continue
                for ((subDocId, subName, subMime) in querySafChildren(treeUri, dateDocId)) {
                    if (subMime != DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val isVideoDir = when {
                        subName.equals(FolderLayoutSpec.VIDEO_SUBDIR, ignoreCase = true) -> true
                        subName.equals(FolderLayoutSpec.AUDIO_SUBDIR, ignoreCase = true) -> false
                        else -> continue
                    }
                    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, subDocId)
                    resolver.query(
                        childrenUri,
                        arrayOf(
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_SIZE,
                            DocumentsContract.Document.COLUMN_LAST_MODIFIED
                        ),
                        null,
                        null,
                        null
                    )?.use { c ->
                        while (c.moveToNext()) {
                            val docId = c.getString(0) ?: continue
                            val name = c.getString(1) ?: continue
                            val size = c.getLong(2)
                            val lastMod = c.getLong(3).takeIf { it > 0L } ?: System.currentTimeMillis()
                            if (size <= 0L) continue
                            val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
                            if (ext !in setOf("m4a", "mp4", "aac", "mp3", "wav", "3gp")) continue
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()
                            if (!seenKeys.add(docUri)) continue
                            out.add(
                                RecordedFileItem(
                                    path = docUri,
                                    name = name,
                                    dateFolder = dateName,
                                    isVideo = isVideoDir || ext == "mp4",
                                    sizeBytes = size,
                                    lastModifiedMs = lastMod,
                                    mimeType = if (isVideoDir || ext == "mp4") "video/mp4" else "audio/mp4",
                                    contentUri = docUri
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun querySafChildren(treeUri: Uri, parentDocId: String): List<Triple<String, String, String>> {
        val list = mutableListOf<Triple<String, String, String>>()
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        context.contentResolver.query(
            uri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ),
            null,
            null,
            null
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                val mime = c.getString(2) ?: ""
                list.add(Triple(id, name, mime))
            }
        }
        return list
    }

    suspend fun getClipMetadata(item: RecordedFileItem): MediaClipMetadata = withContext(Dispatchers.IO) {
        val cacheKey = "${item.path}:${item.lastModifiedMs}"
        metadataCache[cacheKey]?.let { return@withContext it }

        val extracted = retrieverSemaphore.withPermit {
            metadataCache[cacheKey]?.let { return@withPermit it }
            try {
                val mmr = MediaMetadataRetriever()
                try {
                    bindDataSource(mmr, item)
                    val rawDur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                    val dur = if (rawDur != null && rawDur > 0L) {
                        rawDur
                    } else if (item.file.exists() && item.file.canRead()) {
                        Mp4DurationPatcher.estimateFmp4DurationMs(item.file)
                    } else null
                    val resBadge = if (item.isVideo) {
                        val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                        val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                        val shortEdge = min(w, h)
                        when {
                            shortEdge >= 2000 -> "4K"
                            shortEdge >= 1000 -> "1080p"
                            shortEdge >= 700 -> "720p"
                            shortEdge > 0 -> "${shortEdge}p"
                            else -> null
                        }
                    } else null
                    MediaClipMetadata(durationMs = dur, resolutionBadge = resBadge)
                } finally {
                    mmr.release()
                }
            } catch (_: Exception) {
                MediaClipMetadata(null, null)
            }
        }
        metadataCache[cacheKey] = extracted
        extracted
    }

    suspend fun getDurationMs(item: RecordedFileItem): Long? = getClipMetadata(item).durationMs

    suspend fun getVideoThumbnail(item: RecordedFileItem): Bitmap? = withContext(Dispatchers.IO) {
        if (!item.isVideo) return@withContext null
        val cacheKey = "${item.path}:${item.lastModifiedMs}"
        synchronized(thumbnailCache) {
            thumbnailCache.get(cacheKey)?.let { return@withContext it }
        }

        val bmp = retrieverSemaphore.withPermit {
            synchronized(thumbnailCache) {
                thumbnailCache.get(cacheKey)?.let { return@withPermit it }
            }
            try {
                val mmr = MediaMetadataRetriever()
                try {
                    bindDataSource(mmr, item)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        mmr.getScaledFrameAtTime(
                            150_000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            360,
                            360
                        ) ?: mmr.getScaledFrameAtTime(
                            0L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            360,
                            360
                        )
                    } else {
                        mmr.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }
                } finally {
                    mmr.release()
                }
            } catch (_: Exception) {
                null
            }
        }

        if (bmp != null) {
            synchronized(thumbnailCache) {
                thumbnailCache.put(cacheKey, bmp)
            }
        }
        bmp
    }

    private fun bindDataSource(mmr: MediaMetadataRetriever, item: RecordedFileItem) {
        if (item.contentUri != null && !item.file.canRead()) {
            mmr.setDataSource(context, Uri.parse(item.contentUri))
        } else {
            mmr.setDataSource(item.path)
        }
    }

    suspend fun renameRecording(item: RecordedFileItem, newBaseName: String): Boolean = withContext(Dispatchers.IO) {
        val cleaned = newBaseName.trim().replace(Regex("[^A-Za-z0-9_\\- ]"), "_")
        if (cleaned.isEmpty()) return@withContext false
        val ext = item.name.substringAfterLast('.', if (item.isVideo) "mp4" else "m4a")
        val targetName = "$cleaned.$ext"

        if (item.contentUri != null && !item.file.canWrite()) {
            val renamedUri = runCatching {
                DocumentsContract.renameDocument(
                    context.contentResolver,
                    Uri.parse(item.contentUri),
                    targetName
                )
            }.getOrNull()
            if (renamedUri != null) {
                refresh()
                return@withContext true
            }
            return@withContext false
        }

        val oldFile = item.file
        if (!oldFile.exists()) return@withContext false
        val target = File(oldFile.parentFile, targetName)
        if (target.exists() && target.absolutePath != oldFile.absolutePath) return@withContext false
        val ok = oldFile.renameTo(target)
        if (ok) {
            notifyMediaScanner(target, item.mimeType)
            refresh()
        }
        ok
    }

    suspend fun deleteRecording(item: RecordedFileItem): Boolean = withContext(Dispatchers.IO) {
        if (item.contentUri != null && !item.file.canWrite()) {
            val deleted = runCatching {
                DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(item.contentUri))
            }.getOrDefault(false)
            if (deleted) refresh()
            return@withContext deleted
        }

        val f = item.file
        val parentMedia = f.parentFile
        val parentDate = parentMedia?.parentFile
        val ok = !f.exists() || f.delete()
        if (ok) {
            if (parentMedia != null && parentMedia.listFiles().isNullOrEmpty()) {
                parentMedia.delete()
            }
            if (parentDate != null && parentDate.listFiles().isNullOrEmpty()) {
                parentDate.delete()
            }
            refresh()
        }
        ok
    }

    suspend fun deleteRecordings(items: List<RecordedFileItem>): Int = withContext(Dispatchers.IO) {
        var deletedCount = 0
        for (item in items) {
            val ok = if (item.contentUri != null && !item.file.canWrite()) {
                runCatching {
                    DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(item.contentUri))
                }.getOrDefault(false)
            } else {
                val f = item.file
                val parentMedia = f.parentFile
                val parentDate = parentMedia?.parentFile
                val removed = !f.exists() || f.delete()
                if (removed) {
                    if (parentMedia != null && parentMedia.listFiles().isNullOrEmpty()) parentMedia.delete()
                    if (parentDate != null && parentDate.listFiles().isNullOrEmpty()) parentDate.delete()
                }
                removed
            }
            if (ok) deletedCount++
        }
        if (deletedCount > 0) refresh()
        deletedCount
    }

    fun notifyMediaScanner(file: File, mimeType: String) {
        try {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(file.absolutePath),
                arrayOf(mimeType),
                null
            )
        } catch (_: Exception) {
        }
    }
}
