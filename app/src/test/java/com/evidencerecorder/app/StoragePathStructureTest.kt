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

