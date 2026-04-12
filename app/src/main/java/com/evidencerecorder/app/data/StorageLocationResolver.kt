package com.evidencerecorder.app.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import com.evidencerecorder.app.config.AppBranding
import com.evidencerecorder.app.config.RecorderSettings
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
