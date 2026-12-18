/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app

import com.evidencerecorder.app.config.AppBranding
import com.evidencerecorder.app.config.RecorderSettings
import com.evidencerecorder.app.data.FolderLayoutSpec
import com.evidencerecorder.app.data.SafTreePathMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Calendar
import java.util.TimeZone

class StoragePathStructureTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun createsSeparateAudioAndVideoFoldersUnderUniversalDefaultBgavDirectory() {
        val baseDir = File(tempFolder.root, AppBranding.APP_FOLDER_NAME)
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            set(2026, Calendar.DECEMBER, 18, 10, 30, 45)
            set(Calendar.MILLISECOND, 0)
        }
        val ts = cal.timeInMillis

        val audioFile = FolderLayoutSpec.allocateUniqueFile(baseDir, isVideo = false, timestampMs = ts)
        val videoFile = FolderLayoutSpec.allocateUniqueFile(baseDir, isVideo = true, qualityTag = "1080p30", timestampMs = ts)

        assertEquals("BGAV Recorder", baseDir.name)
        assertEquals("Audio", audioFile.parentFile?.name)
        assertEquals("2026-12-18", audioFile.parentFile?.parentFile?.name)
        assertTrue(audioFile.name.startsWith("AUD_") && audioFile.name.endsWith(".m4a"))

        assertEquals("Video", videoFile.parentFile?.name)
        assertEquals("2026-12-18", videoFile.parentFile?.parentFile?.name)
        assertTrue(videoFile.name.startsWith("VID_") && videoFile.name.endsWith("_1080p30.mp4"))
    }

    @Test
    fun collisionAppendsIncrementalSuffixInsteadOfOverwriting() {
        val baseDir = File(tempFolder.root, AppBranding.APP_FOLDER_NAME)
        val ts = 1_797_570_000_000L

        val first = FolderLayoutSpec.allocateUniqueFile(baseDir, isVideo = false, timestampMs = ts)
        first.writeText("sample-1")
        val second = FolderLayoutSpec.allocateUniqueFile(baseDir, isVideo = false, timestampMs = ts)
        second.writeText("sample-2")
        val third = FolderLayoutSpec.allocateUniqueFile(baseDir, isVideo = false, timestampMs = ts)

        assertTrue(second.name.endsWith("_2.m4a"))
        assertTrue(third.name.endsWith("_3.m4a"))
    }

    @Test
    fun safTreeMapperResolvesPrimaryHomeAndExternalVolumesCleanly() {
        assertEquals(
            "/storage/emulated/0/Movies/BGAV",
            SafTreePathMapper.mapTreeDocumentIdToPath("primary:Movies/BGAV", "/storage/emulated/0")
        )
        assertEquals(
            "/storage/emulated/0/Documents/Clips",
            SafTreePathMapper.mapTreeDocumentIdToPath("home:Clips", "/storage/emulated/0")
        )
        assertEquals(
            "/storage/1A2B-3C4D/Recordings",
            SafTreePathMapper.mapTreeDocumentIdToPath("1A2B-3C4D:Recordings", "/storage/emulated/0")
        )
        assertNull(SafTreePathMapper.mapTreeDocumentIdToPath("primary:../etc", "/storage/emulated/0"))

        assertEquals(
            "Internal storage / Movies / BGAV",
            SafTreePathMapper.formatReadablePath("/storage/emulated/0/Movies/BGAV", "/storage/emulated/0")
        )
    }

    @Test
    fun defaultRecorderSettingsAlwaysUsesUniversalDefaultSavePath() {
        val defaults = RecorderSettings()
        assertFalse(defaults.hasCustomSavePath)

        val customized = defaults.copy(
            customSaveTreeUri = "content://com.android.externalstorage.documents/tree/primary%3AMovies",
            customSaveDirPath = "/storage/emulated/0/Movies"
        )
        assertTrue(customized.hasCustomSavePath)
    }
}
