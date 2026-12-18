/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import com.evidencerecorder.app.BuildConfig
import com.evidencerecorder.app.config.AppBranding
import com.evidencerecorder.app.config.RecorderSettings
import com.evidencerecorder.app.recording.Mp4DurationPatcher
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure, JVM-testable path builder for:
 * `<BaseFolder>/<YYYY-MM-DD>/Audio/AUD_HH-mm-ss.m4a`
 * `<BaseFolder>/<YYYY-MM-DD>/Video/VID_HH-mm-ss_<tag>.mp4`
 */
object FolderLayoutSpec {
    const val AUDIO_SUBDIR = "Audio"
    const val VIDEO_SUBDIR = "Video"

    fun dateFolderName(timestampMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestampMs))

    fun timeStampPart(timestampMs: Long): String =
        SimpleDateFormat("HH-mm-ss", Locale.US).format(Date(timestampMs))

    fun buildBaseFileName(isVideo: Boolean, qualityTag: String, timestampMs: Long): String {
        val timePart = timeStampPart(timestampMs)
        val prefix = if (isVideo) "VID" else "AUD"
        val cleanTag = qualityTag.replace(Regex("[^A-Za-z0-9]"), "")
        return if (cleanTag.isNotEmpty()) "${prefix}_${timePart}_$cleanTag" else "${prefix}_$timePart"
    }

    fun resolveTargetDirectory(baseAppFolder: File, isVideo: Boolean, timestampMs: Long): File {
        val dateDir = File(baseAppFolder, dateFolderName(timestampMs))
        val mediaDir = File(dateDir, if (isVideo) VIDEO_SUBDIR else AUDIO_SUBDIR)
        mediaDir.mkdirs()
        return mediaDir
    }

    fun allocateUniqueFile(
        baseAppFolder: File,
        isVideo: Boolean,
        qualityTag: String = "",
        timestampMs: Long = System.currentTimeMillis()
    ): File {
        val dir = resolveTargetDirectory(baseAppFolder, isVideo, timestampMs)
        val ext = if (isVideo) "mp4" else "m4a"
        val baseName = buildBaseFileName(isVideo, qualityTag, timestampMs)

        var candidate = File(dir, "$baseName.$ext")
        var counter = 2
        while (candidate.exists()) {
            candidate = File(dir, "${baseName}_$counter.$ext")
            counter++
        }
        return candidate
    }
}

/**
 * Pure, JVM-testable mapper from Android Storage Access Framework (`OpenDocumentTree`)
 * document IDs to POSIX filesystem paths and human-readable labels.
 */
object SafTreePathMapper {

    fun mapTreeDocumentIdToPath(
        documentId: String,
        primaryExternalRootPath: String = "/storage/emulated/0"
    ): String? {
        val trimmed = documentId.trim()
        if (trimmed.isEmpty() || trimmed.contains("..")) return null
        val rootClean = primaryExternalRootPath.trimEnd('/', '\\')

        val colonIdx = trimmed.indexOf(':')
        val volume = if (colonIdx >= 0) trimmed.substring(0, colonIdx) else trimmed
        val relRaw = if (colonIdx >= 0) trimmed.substring(colonIdx + 1) else ""
        val relClean = relRaw.trim('/', '\\')

        return when {
            volume.equals("primary", ignoreCase = true) -> {
                if (relClean.isEmpty()) rootClean else "$rootClean/$relClean"
            }
            volume.equals("home", ignoreCase = true) -> {
                if (relClean.isEmpty()) "$rootClean/Documents" else "$rootClean/Documents/$relClean"
            }
            volume.matches(Regex("[A-Za-z0-9_\\-]+")) && !volume.equals("raw", ignoreCase = true) -> {
                if (relClean.isEmpty()) "/storage/$volume" else "/storage/$volume/$relClean"
            }
            volume.equals("raw", ignoreCase = true) && relRaw.startsWith("/") -> {
                relRaw.trimEnd('/')
            }
            else -> null
        }
    }

    fun formatReadablePath(
        dirPath: String,
        primaryExternalRootPath: String = "/storage/emulated/0"
    ): String {
        val normalized = dirPath.replace('\\', '/').trimEnd('/')
        val rootNorm = primaryExternalRootPath.replace('\\', '/').trimEnd('/')
        return if (normalized.equals(rootNorm, ignoreCase = true)) {
            "Internal storage"
        } else if (normalized.startsWith("$rootNorm/", ignoreCase = true)) {
            val sub = normalized.substring(rootNorm.length + 1).split('/').filter { it.isNotBlank() }
            "Internal storage / " + sub.joinToString(" / ")
        } else if (normalized.startsWith("/storage/", ignoreCase = true)) {
            val parts = normalized.removePrefix("/storage/").split('/').filter { it.isNotBlank() }
            if (parts.isNotEmpty()) {
                val vol = parts.first()
                val rest = parts.drop(1)
                if (rest.isEmpty()) "Storage ($vol)" else "Storage ($vol) / ${rest.joinToString(" / ")}"
            } else {
                normalized
            }
        } else {
            normalized
        }
    }
}

data class RecordingOutputTarget(
    val displayName: String,
    val directFile: File?,
    val contentUri: Uri?,
    val isVideo: Boolean,
    val openStream: () -> OutputStream,
    val syncDescriptor: () -> Unit,
    val patchDurationUs: (Long) -> Unit,
    val deleteOutput: () -> Unit
) {
    companion object {
        fun forFile(file: File, isVideo: Boolean): RecordingOutputTarget {
            var activeFos: FileOutputStream? = null
            return RecordingOutputTarget(
                displayName = file.name,
                directFile = file,
                contentUri = null,
                isVideo = isVideo,
                openStream = {
                    file.parentFile?.mkdirs()
                    FileOutputStream(file).also { activeFos = it }
                },
                syncDescriptor = {
                    try {
                        activeFos?.fd?.sync()
                    } catch (_: Exception) {
                    }
                },
                patchDurationUs = { durationUs ->
                    Mp4DurationPatcher.patchDurationInPlace(file, durationUs)
                },
                deleteOutput = {
                    try {
                        file.delete()
                    } catch (_: Exception) {
                    }
                }
            )
        }
    }
}

class StorageLocationResolver(private val context: Context) {

    fun hasAllFilesAccess(): Boolean {
        if (!BuildConfig.ALLOW_ALL_FILES_ACCESS) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun resolveTreeUriToFilePath(treeUri: Uri): String? {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val extRoot = Environment.getExternalStorageDirectory().absolutePath
            SafTreePathMapper.mapTreeDocumentIdToPath(docId, extRoot)
        }.getOrNull()
    }

    /**
     * Always resolves our universal default folder:
     * 1. `/storage/emulated/0/BGAV Recorder` when All Files Access is granted
     * 2. `/storage/emulated/0/Documents/BGAV Recorder` zero-permission fallback
     * 3. App external files directory safety net
     */
    fun universalDefaultFolder(): File {
        if (hasAllFilesAccess()) {
            val rootDir = File(Environment.getExternalStorageDirectory(), AppBranding.APP_FOLDER_NAME)
            if (isDirectoryWritable(rootDir)) {
                return rootDir
            }
        }
        val docsDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            AppBranding.APP_FOLDER_NAME
        )
        if (isDirectoryWritable(docsDir)) {
            return docsDir
        }
        val fallback = File(context.getExternalFilesDir(null) ?: context.filesDir, AppBranding.APP_FOLDER_NAME)
        fallback.mkdirs()
        return fallback
    }

    fun activeBaseFolder(settings: RecorderSettings? = null): File {
        val customPath = settings?.customSaveDirPath.orEmpty()
        if (customPath.isNotBlank()) {
            val customDir = File(customPath)
            if (isDirectoryWritable(customDir)) {
                return customDir
            }
        }
        return universalDefaultFolder()
    }

    fun allScannableBaseFolders(settings: RecorderSettings? = null): List<File> {
        val candidates = linkedSetOf<File>()
        val customPath = settings?.customSaveDirPath.orEmpty()
        if (customPath.isNotBlank()) {
            candidates.add(File(customPath))
        }
        if (hasAllFilesAccess()) {
            val extRoot = Environment.getExternalStorageDirectory()
            candidates.add(File(extRoot, AppBranding.APP_FOLDER_NAME))
            candidates.add(File(extRoot, AppBranding.LEGACY_APP_FOLDER_NAME))
        }
        val docsRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        candidates.add(File(docsRoot, AppBranding.APP_FOLDER_NAME))
        candidates.add(File(docsRoot, AppBranding.LEGACY_APP_FOLDER_NAME))
        context.getExternalFilesDir(null)?.let { extFiles ->
            candidates.add(File(extFiles, AppBranding.APP_FOLDER_NAME))
            candidates.add(File(extFiles, AppBranding.LEGACY_APP_FOLDER_NAME))
        }
        return candidates.filter { it.exists() && it.isDirectory && it.canRead() }
    }

    fun createOutputTarget(
        settings: RecorderSettings,
        isVideo: Boolean,
        qualityTag: String = ""
    ): RecordingOutputTarget {
        val nowMs = System.currentTimeMillis()
        // 1. If custom path is writable directly via java.io.File, prefer zero-IPC direct file stream
        if (settings.customSaveDirPath.isNotBlank()) {
            val customDir = File(settings.customSaveDirPath)
            if (isDirectoryWritable(customDir)) {
                val outFile = FolderLayoutSpec.allocateUniqueFile(customDir, isVideo, qualityTag, nowMs)
                return RecordingOutputTarget.forFile(outFile, isVideo)
            }
        }

        // 2. If user selected a SAF tree URI (e.g. without All Files Access or on SD/USB storage), stream via SAF
        if (settings.customSaveTreeUri.isNotBlank()) {
            createSafOutputTarget(Uri.parse(settings.customSaveTreeUri), settings.customSaveDirPath, isVideo, qualityTag, nowMs)
                ?.let { return it }
        }

        // 3. Universal default folder
        val defaultFile = FolderLayoutSpec.allocateUniqueFile(universalDefaultFolder(), isVideo, qualityTag, nowMs)
        return RecordingOutputTarget.forFile(defaultFile, isVideo)
    }

    private fun createSafOutputTarget(
        treeUri: Uri,
        mappedBaseDirPath: String,
        isVideo: Boolean,
        qualityTag: String,
        timestampMs: Long
    ): RecordingOutputTarget? {
        return runCatching {
            val resolver = context.contentResolver
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val dateFolder = FolderLayoutSpec.dateFolderName(timestampMs)
            val mediaFolder = if (isVideo) FolderLayoutSpec.VIDEO_SUBDIR else FolderLayoutSpec.AUDIO_SUBDIR

            val dateDocId = findOrCreateSafSubdir(resolver, treeUri, rootDocId, dateFolder) ?: return null
            val mediaDocId = findOrCreateSafSubdir(resolver, treeUri, dateDocId, mediaFolder) ?: return null

            val ext = if (isVideo) "mp4" else "m4a"
            val mime = if (isVideo) "video/mp4" else "audio/mp4"
            val fileName = "${FolderLayoutSpec.buildBaseFileName(isVideo, qualityTag, timestampMs)}.$ext"
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, mediaDocId)
            val createdUri = DocumentsContract.createDocument(resolver, parentDocUri, mime, fileName) ?: return null

            val mappedFile = if (mappedBaseDirPath.isNotBlank()) {
                File(File(File(mappedBaseDirPath, dateFolder), mediaFolder), fileName)
            } else null

            RecordingOutputTarget(
                displayName = fileName,
                directFile = mappedFile?.takeIf { it.exists() },
                contentUri = createdUri,
                isVideo = isVideo,
                openStream = {
                    resolver.openOutputStream(createdUri, "w")
                        ?: throw IllegalStateException("Could not open custom folder stream")
                },
                syncDescriptor = {},
                patchDurationUs = { durationUs ->
                    if (mappedFile != null && mappedFile.exists() && mappedFile.canWrite()) {
                        Mp4DurationPatcher.patchDurationInPlace(mappedFile, durationUs)
                    } else {
                        Mp4DurationPatcher.patchDurationInPlace(context, createdUri, durationUs)
                    }
                },
                deleteOutput = {
                    try {
                        DocumentsContract.deleteDocument(resolver, createdUri)
                    } catch (_: Exception) {
                    }
                }
            )
        }.getOrNull()
    }

    fun findOrCreateSafSubdir(
        resolver: ContentResolver,
        treeUri: Uri,
        parentDocId: String,
        folderName: String
    ): String? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ),
            null,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                val mime = cursor.getString(2) ?: ""
                if (name.equals(folderName, ignoreCase = true) &&
                    mime == DocumentsContract.Document.MIME_TYPE_DIR
                ) {
                    return id
                }
            }
        }
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val created = DocumentsContract.createDocument(
            resolver,
            parentUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            folderName
        ) ?: return null
        return DocumentsContract.getDocumentId(created)
    }

    fun readableFolderPath(settings: RecorderSettings? = null): String {
        val extRoot = Environment.getExternalStorageDirectory().absolutePath
        if (settings != null && settings.hasCustomSavePath) {
            if (settings.customSaveDirPath.isNotBlank()) {
                return SafTreePathMapper.formatReadablePath(settings.customSaveDirPath, extRoot)
            }
            val mapped = runCatching { resolveTreeUriToFilePath(Uri.parse(settings.customSaveTreeUri)) }.getOrNull()
            if (!mapped.isNullOrBlank()) {
                return SafTreePathMapper.formatReadablePath(mapped, extRoot)
            }
            return "Custom Folder"
        }
        return if (hasAllFilesAccess()) {
            "Internal storage / ${AppBranding.APP_FOLDER_NAME}"
        } else {
            "Internal storage / Documents / ${AppBranding.APP_FOLDER_NAME}"
        }
    }

    private fun isDirectoryWritable(dir: File): Boolean {
        return try {
            if (!dir.exists() && !dir.mkdirs()) return false
            if (!dir.isDirectory || !dir.canWrite()) return false
            val probe = File(dir, ".bgav_write_probe")
            val created = probe.exists() || probe.createNewFile()
            if (created) probe.delete()
            created
        } catch (_: Exception) {
            false
        }
    }
}
