/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app

import com.evidencerecorder.app.recording.Mp4DurationPatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer

class Mp4DurationPatcherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun patchesMvhdTkhdAndMdhdDurationsInPlaceWithoutCorruptingMoov() {
        val sampleFile = File(tempFolder.root, "sample_clip.mp4")
        sampleFile.writeBytes(buildMinimalFragmentedMp4(audioSampleCount = 50, sampleDurTicks = 1024))

        // 12.5 seconds = 12_500_000 microseconds
        val ok = Mp4DurationPatcher.patchDurationInPlace(sampleFile, 12_500_000L)
        assertTrue("Expected in-place patch to succeed", ok)

        val bytes = sampleFile.readBytes()
        val buf = ByteBuffer.wrap(bytes)

        // Locate mvhd (starts after 28-byte ftyp + 8-byte moov header = offset 36)
        assertEquals("mvhd", String(bytes, 40, 4))
        val mvhdTimescale = buf.getInt(36 + 20)
        val mvhdDuration = buf.getInt(36 + 24)
        assertEquals(10_000, mvhdTimescale)
        assertEquals(125_000, mvhdDuration) // 12.5s * 10,000

        // Locate trak -> tkhd (36 + 108 = 144; tkhd at 144 + 8 = 152)
        assertEquals("tkhd", String(bytes, 156, 4))
        val tkhdDuration = buf.getInt(152 + 28)
        assertEquals(125_000, tkhdDuration)

        // Locate mdia -> mdhd (152 + 92 = 244; mdhd at 244 + 8 = 252)
        assertEquals("mdhd", String(bytes, 256, 4))
        val mdhdTimescale = buf.getInt(252 + 20)
        val mdhdDuration = buf.getInt(252 + 24)
        assertEquals(48_000, mdhdTimescale)
        assertEquals(600_000, mdhdDuration) // 12.5s * 48,000
    }

    @Test
    fun estimatesDurationFromMoofTrunWhenMvhdDurationIsZero() {
        val legacyFile = File(tempFolder.root, "legacy_zero_mvhd.m4a")
        // 150 AAC frames * 1024 ticks / 48,000 Hz = 3.2 seconds = 3200 ms
        legacyFile.writeBytes(buildMinimalFragmentedMp4(audioSampleCount = 150, sampleDurTicks = 1024))

        val estimatedMs = Mp4DurationPatcher.estimateFmp4DurationMs(legacyFile)
        assertNotNull(estimatedMs)
        assertEquals(3_200L, estimatedMs)
    }

    private fun buildMinimalFragmentedMp4(audioSampleCount: Int, sampleDurTicks: Int): ByteArray {
        val ftyp = box("ftyp", ByteArray(20))

        val mvhdPayload = ByteArray(100).also { b ->
            val bb = ByteBuffer.wrap(b)
            bb.putInt(0, 0) // ver=0, flags=0
            bb.putInt(12, 10_000) // timescale = 10,000
            bb.putInt(16, 0) // duration = 0
        }
        val mvhd = box("mvhd", mvhdPayload)

        val tkhdPayload = ByteArray(84).also { b ->
            val bb = ByteBuffer.wrap(b)
            bb.putInt(0, 0) // ver=0, flags=0
            bb.putInt(12, 1) // trackId = 1
            bb.putInt(20, 0) // duration = 0
        }
        val tkhd = box("tkhd", tkhdPayload)

        val mdhdPayload = ByteArray(24).also { b ->
            val bb = ByteBuffer.wrap(b)
            bb.putInt(0, 0) // ver=0, flags=0
            bb.putInt(12, 48_000) // timescale = 48,000
            bb.putInt(16, 0) // duration = 0
        }
        val mdhd = box("mdhd", mdhdPayload)
        val mdia = box("mdia", mdhd)
        val trak = box("trak", concat(tkhd, mdia))
        val moov = box("moov", concat(mvhd, trak))

        val tfhdPayload = ByteArray(12).also { b ->
            val bb = ByteBuffer.wrap(b)
            bb.putInt(0, 0) // ver=0, flags=0
            bb.putInt(4, 1) // trackId = 1
            bb.putInt(8, 0)
        }
        val tfhd = box("tfhd", tfhdPayload)

        val trunOut = ByteArrayOutputStream()
        val trunData = DataOutputStream(trunOut)
        trunData.writeInt(0x00000100) // ver=0, flags=sample_duration_present (0x100)
        trunData.writeInt(audioSampleCount)
        repeat(audioSampleCount) {
            trunData.writeInt(sampleDurTicks)
        }
        val trun = box("trun", trunOut.toByteArray())
        val traf = box("traf", concat(tfhd, trun))
        val moof = box("moof", traf)
        val mdat = box("mdat", ByteArray(64))

        return concat(ftyp, moov, moof, mdat)
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val d = DataOutputStream(out)
        d.writeInt(8 + payload.size)
        d.writeBytes(type)
        d.write(payload)
        return out.toByteArray()
    }

    private fun concat(vararg chunks: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (c in chunks) out.write(c)
        return out.toByteArray()
    }
}
