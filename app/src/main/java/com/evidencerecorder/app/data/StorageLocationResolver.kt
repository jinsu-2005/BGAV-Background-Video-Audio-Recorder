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
