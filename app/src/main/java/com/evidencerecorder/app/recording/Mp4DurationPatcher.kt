/*
 * Copyright (C) 2025-2026 Jinsu (@jinsu-2005)
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.evidencerecorder.app.recording

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin ISO-BMFF (MP4 / M4A) header duration patcher & fragment duration estimator.
 *
 * Media3 FragmentedMp4Muxer streams crash-safe 2-second `moof`/`mdat` fragments after an initial
 * `moov` header whose `mvhd`, `tkhd`, and `mdhd` durations are zero. Patching those three header
 * duration fields in-place (< 1 ms, zero file copy) on clean close makes Android MediaStore,
 * Gallery, ExoPlayer seekbars, and BGAV Files show exact clip durations while preserving 100%
 * crash resilience.
 */
object Mp4DurationPatcher {

    private const val BOX_MOOV = 0x6D6F6F76 // "moov"
    private const val BOX_MVHD = 0x6D766864 // "mvhd"
    private const val BOX_TRAK = 0x7472616B // "trak"
    private const val BOX_TKHD = 0x746B6864 // "tkhd"
    private const val BOX_MDIA = 0x6D646961 // "mdia"
    private const val BOX_MDHD = 0x6D646864 // "mdhd"
    private const val BOX_MVEX = 0x6D766578 // "mvex"
    private const val BOX_TREX = 0x74726578 // "trex"
    private const val BOX_MOOF = 0x6D6F6F66 // "moof"
    private const val BOX_TRAF = 0x74726166 // "traf"
    private const val BOX_TFHD = 0x74666864 // "tfhd"
    private const val BOX_TRUN = 0x7472756E // "trun"

    /**
     * Patches `mvhd`, `tkhd`, and `mdhd` durations in-place inside a local MP4/M4A file.
     * Returns true if `moov -> mvhd` was found and updated cleanly.
     */
    fun patchDurationInPlace(file: File, durationUs: Long): Boolean {
        if (durationUs <= 0L || !file.exists() || !file.canWrite()) return false
        return try {
            RandomAccessFile(file, "rw").use { raf ->
                val fileLen = raf.length()
                val header = ByteArray(8)
                var pos = 0L
                while (pos + 8L <= fileLen) {
                    raf.seek(pos)
                    if (raf.read(header) != 8) break
                    val boxSize = readUInt32(header, 0)
                    val boxType = readInt32(header, 4)
                    if (boxSize < 8L || pos + boxSize > fileLen) break
                    if (boxType == BOX_MOOV) {
                        if (boxSize > 2L * 1024L * 1024L) return false
                        val moovBytes = ByteArray(boxSize.toInt())
                        raf.seek(pos)
                        raf.readFully(moovBytes)
                        if (patchMoovBuffer(moovBytes, durationUs)) {
                            raf.seek(pos)
                            raf.write(moovBytes)
                            raf.fd.sync()
                            return true
                        }
                        return false
                    }
                    pos += boxSize
                }
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Patches `mvhd`, `tkhd`, and `mdhd` durations in-place on a SAF `content://` document URI
     * when the provider supports random-access `"rw"` descriptors.
     */
    fun patchDurationInPlace(context: Context, uri: Uri, durationUs: Long): Boolean {
        if (durationUs <= 0L) return false
        return try {
            context.contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                java.io.FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                    val fileLen = channel.size()
                    val hdrBuf = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
                    var pos = 0L
                    while (pos + 8L <= fileLen) {
                        hdrBuf.clear()
                        channel.position(pos)
                        if (channel.read(hdrBuf) != 8) break
                        val boxSize = hdrBuf.getInt(0).toLong() and 0xFFFFFFFFL
                        val boxType = hdrBuf.getInt(4)
                        if (boxSize < 8L || pos + boxSize > fileLen) break
                        if (boxType == BOX_MOOV && boxSize <= 2L * 1024L * 1024L) {
                            val moovBuf = ByteBuffer.allocate(boxSize.toInt())
                            channel.position(pos)
                            while (moovBuf.hasRemaining()) {
                                if (channel.read(moovBuf) <= 0) break
                            }
                            val arr = moovBuf.array()
                            if (patchMoovBuffer(arr, durationUs)) {
                                channel.position(pos)
                                val outBuf = ByteBuffer.wrap(arr)
                                while (outBuf.hasRemaining()) {
                                    channel.write(outBuf)
                                }
                                channel.force(false)
                                return true
                            }
                            return false
                        }
                        pos += boxSize
                    }
                    false
                }
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Pure-byte patcher (JVM unit-testable) operating on a complete `moov` box array.
     */
    internal fun patchMoovBuffer(moov: ByteArray, durationUs: Long): Boolean {
        if (moov.size < 16 || readInt32(moov, 4) != BOX_MOOV || durationUs <= 0L) return false

        var mvhdTimescale = 10_000L
        var patchedMvhd = false

        // Pass 1: find & patch mvhd so we have the authoritative movie timescale for tkhd
        var offset = 8
        while (offset + 8 <= moov.size) {
            val sz = readUInt32(moov, offset).toInt()
            val typ = readInt32(moov, offset + 4)
            if (sz < 8 || offset + sz > moov.size) break
            if (typ == BOX_MVHD && sz >= 28) {
                val version = moov[offset + 8].toInt() and 0xFF
                if (version == 0 && sz >= 28) {
                    val ts = readUInt32(moov, offset + 20)
                    if (ts > 0L) {
                        mvhdTimescale = ts
                        val ticks = ((durationUs * ts) / 1_000_000L).coerceAtLeast(1L).coerceAtMost(0xFFFFFFFEL)
                        writeUInt32(moov, offset + 24, ticks)
                        patchedMvhd = true
                    }
                } else if (version == 1 && sz >= 40) {
                    val ts = readUInt32(moov, offset + 28)
                    if (ts > 0L) {
                        mvhdTimescale = ts
                        val ticks = ((durationUs * ts) / 1_000_000L).coerceAtLeast(1L)
                        writeUInt64(moov, offset + 32, ticks)
                        patchedMvhd = true
                    }
                }
            }
            offset += sz
        }

        if (!patchedMvhd) return false

        // Pass 2: patch every trak -> tkhd and trak -> mdia -> mdhd
        offset = 8
        while (offset + 8 <= moov.size) {
            val sz = readUInt32(moov, offset).toInt()
            val typ = readInt32(moov, offset + 4)
            if (sz < 8 || offset + sz > moov.size) break
            if (typ == BOX_TRAK) {
                patchTrakSubtree(moov, offset + 8, offset + sz, mvhdTimescale, durationUs)
            }
            offset += sz
        }

        return true
    }

    private fun patchTrakSubtree(
        buf: ByteArray,
        start: Int,
        end: Int,
        movieTimescale: Long,
        durationUs: Long
    ) {
        var pos = start
        while (pos + 8 <= end) {
            val sz = readUInt32(buf, pos).toInt()
            val typ = readInt32(buf, pos + 4)
            if (sz < 8 || pos + sz > end) break

            when (typ) {
                BOX_TKHD -> {
                    val version = buf[pos + 8].toInt() and 0xFF
                    if (version == 0 && sz >= 32) {
                        val ticks = ((durationUs * movieTimescale) / 1_000_000L)
                            .coerceAtLeast(1L)
                            .coerceAtMost(0xFFFFFFFEL)
                        writeUInt32(buf, pos + 28, ticks)
                    } else if (version == 1 && sz >= 44) {
                        val ticks = ((durationUs * movieTimescale) / 1_000_000L).coerceAtLeast(1L)
                        writeUInt64(buf, pos + 36, ticks)
                    }
                }
                BOX_MDIA -> {
                    var mPos = pos + 8
                    val mEnd = pos + sz
                    while (mPos + 8 <= mEnd) {
                        val mSz = readUInt32(buf, mPos).toInt()
                        val mTyp = readInt32(buf, mPos + 4)
                        if (mSz < 8 || mPos + mSz > mEnd) break
                        if (mTyp == BOX_MDHD) {
                            val version = buf[mPos + 8].toInt() and 0xFF
                            if (version == 0 && mSz >= 28) {
                                val ts = readUInt32(buf, mPos + 20)
                                if (ts > 0L) {
                                    val ticks = ((durationUs * ts) / 1_000_000L)
                                        .coerceAtLeast(1L)
                                        .coerceAtMost(0xFFFFFFFEL)
                                    writeUInt32(buf, mPos + 24, ticks)
                                }
                            } else if (version == 1 && mSz >= 40) {
                                val ts = readUInt32(buf, mPos + 28)
                                if (ts > 0L) {
                                    val ticks = ((durationUs * ts) / 1_000_000L).coerceAtLeast(1L)
                                    writeUInt64(buf, mPos + 32, ticks)
                                }
                            }
                        }
                        mPos += mSz
                    }
                }
            }
            pos += sz
        }
    }

    /**
     * Fallback duration scanner for legacy or crash-recovered fragmented MP4/M4A files whose
     * `mvhd.duration == 0`. Sums `moof -> traf -> trun` sample durations while skipping `mdat`
     * bytes completely so scanning a 100 MB file completes in just a few milliseconds.
     */
    fun estimateFmp4DurationMs(file: File): Long? {
        if (!file.exists() || !file.canRead() || file.length() < 32L) return null
        return try {
            val trackTimescales = HashMap<Int, Long>()
            val trexDefaultDur = HashMap<Int, Long>()
            val trackAccumTicks = HashMap<Int, Long>()

            BufferedInputStream(FileInputStream(file), 32_768).use { stream ->
                val hdr = ByteArray(8)
                while (readFully(stream, hdr, 8)) {
                    val boxSize = readUInt32(hdr, 0)
                    val boxType = readInt32(hdr, 4)
                    if (boxSize < 8L) break
                    val payloadSize = boxSize - 8L

                    when {
                        boxType == BOX_MOOV && payloadSize <= 2L * 1024L * 1024L -> {
                            val payload = ByteArray(payloadSize.toInt())
                            if (!readFully(stream, payload, payload.size)) break
                            parseMoovTrackTimescales(payload, trackTimescales, trexDefaultDur)
                        }
                        boxType == BOX_MOOF && payloadSize <= 1L * 1024L * 1024L -> {
                            val payload = ByteArray(payloadSize.toInt())
                            if (!readFully(stream, payload, payload.size)) break
                            accumulateMoofDurations(payload, trexDefaultDur, trackAccumTicks)
                        }
                        else -> {
                            skipExact(stream, payloadSize)
                        }
                    }
                }
            }

            var maxDurationMs = 0L
            for ((trackId, ticks) in trackAccumTicks) {
                val ts = trackTimescales[trackId] ?: continue
                if (ts > 0L && ticks > 0L) {
                    val ms = (ticks * 1000L) / ts
                    if (ms > maxDurationMs) maxDurationMs = ms
                }
            }
            maxDurationMs.takeIf { it > 0L }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseMoovTrackTimescales(
        moovPayload: ByteArray,
        outTimescales: MutableMap<Int, Long>,
        outTrexDefaultDur: MutableMap<Int, Long>
    ) {
        var pos = 0
        while (pos + 8 <= moovPayload.size) {
            val sz = readUInt32(moovPayload, pos).toInt()
            val typ = readInt32(moovPayload, pos + 4)
            if (sz < 8 || pos + sz > moovPayload.size) break
            when (typ) {
                BOX_TRAK -> {
                    var trackId = -1
                    var timescale = 0L
                    var tPos = pos + 8
                    val tEnd = pos + sz
                    while (tPos + 8 <= tEnd) {
                        val tSz = readUInt32(moovPayload, tPos).toInt()
                        val tTyp = readInt32(moovPayload, tPos + 4)
                        if (tSz < 8 || tPos + tSz > tEnd) break
                        if (tTyp == BOX_TKHD && tSz >= 24) {
                            val ver = moovPayload[tPos + 8].toInt() and 0xFF
                            trackId = if (ver == 0) readInt32(moovPayload, tPos + 20) else readInt32(moovPayload, tPos + 28)
                        } else if (tTyp == BOX_MDIA) {
                            var mPos = tPos + 8
                            val mEnd = tPos + tSz
                            while (mPos + 8 <= mEnd) {
                                val mSz = readUInt32(moovPayload, mPos).toInt()
                                val mTyp = readInt32(moovPayload, mPos + 4)
                                if (mSz < 8 || mPos + mSz > mEnd) break
                                if (mTyp == BOX_MDHD && mSz >= 24) {
                                    val ver = moovPayload[mPos + 8].toInt() and 0xFF
                                    timescale = if (ver == 0) {
                                        readUInt32(moovPayload, mPos + 20)
                                    } else if (mSz >= 32) {
                                        readUInt32(moovPayload, mPos + 28)
                                    } else 0L
                                }
                                mPos += mSz
                            }
                        }
                        tPos += tSz
                    }
                    if (trackId > 0 && timescale > 0L) {
                        outTimescales[trackId] = timescale
                    }
                }
                BOX_MVEX -> {
                    var vPos = pos + 8
                    val vEnd = pos + sz
                    while (vPos + 8 <= vEnd) {
                        val vSz = readUInt32(moovPayload, vPos).toInt()
                        val vTyp = readInt32(moovPayload, vPos + 4)
                        if (vSz < 8 || vPos + vSz > vEnd) break
                        if (vTyp == BOX_TREX && vSz >= 24) {
                            val tId = readInt32(moovPayload, vPos + 12)
                            val defDur = readUInt32(moovPayload, vPos + 20)
                            if (tId > 0) outTrexDefaultDur[tId] = defDur
                        }
                        vPos += vSz
                    }
                }
            }
            pos += sz
        }
    }

    private fun accumulateMoofDurations(
        moofPayload: ByteArray,
        trexDefaultDur: Map<Int, Long>,
        accum: MutableMap<Int, Long>
    ) {
        var pos = 0
        while (pos + 8 <= moofPayload.size) {
            val sz = readUInt32(moofPayload, pos).toInt()
            val typ = readInt32(moofPayload, pos + 4)
            if (sz < 8 || pos + sz > moofPayload.size) break
            if (typ == BOX_TRAF) {
                var trackId = -1
                var defaultSampleDuration = 0L
                var tPos = pos + 8
                val tEnd = pos + sz
                while (tPos + 8 <= tEnd) {
                    val tSz = readUInt32(moofPayload, tPos).toInt()
                    val tTyp = readInt32(moofPayload, tPos + 4)
                    if (tSz < 8 || tPos + tSz > tEnd) break
                    if (tTyp == BOX_TFHD && tSz >= 16) {
                        val flags = readUInt24(moofPayload, tPos + 9)
                        trackId = readInt32(moofPayload, tPos + 12)
                        defaultSampleDuration = trexDefaultDur[trackId] ?: 0L
                        var cursor = tPos + 16
                        if ((flags and 0x000001) != 0) cursor += 8 // base_data_offset
                        if ((flags and 0x000002) != 0) cursor += 4 // sample_description_index
                        if ((flags and 0x000008) != 0 && cursor + 4 <= tPos + tSz) {
                            defaultSampleDuration = readUInt32(moofPayload, cursor)
                        }
                    } else if (tTyp == BOX_TRUN && tSz >= 16 && trackId > 0) {
                        val flags = readUInt24(moofPayload, tPos + 9)
                        val sampleCount = readUInt32(moofPayload, tPos + 12).toInt().coerceAtLeast(0)
                        var cursor = tPos + 16
                        if ((flags and 0x000001) != 0) cursor += 4 // data_offset
                        if ((flags and 0x000004) != 0) cursor += 4 // first_sample_flags
                        val hasDur = (flags and 0x000100) != 0
                        val hasSize = (flags and 0x000200) != 0
                        val hasFlags = (flags and 0x000400) != 0
                        val hasCto = (flags and 0x000800) != 0
                        val entryStride =
                            (if (hasDur) 4 else 0) +
                                (if (hasSize) 4 else 0) +
                                (if (hasFlags) 4 else 0) +
                                (if (hasCto) 4 else 0)

                        var sum = 0L
                        if (hasDur && entryStride > 0) {
                            for (i in 0 until sampleCount) {
                                if (cursor + 4 > tPos + tSz) break
                                sum += readUInt32(moofPayload, cursor)
                                cursor += entryStride
                            }
                        } else if (defaultSampleDuration > 0L) {
                            sum = defaultSampleDuration * sampleCount.toLong()
                        }
                        if (sum > 0L) {
                            accum[trackId] = (accum[trackId] ?: 0L) + sum
                        }
                    }
                    tPos += tSz
                }
            }
            pos += sz
        }
    }

    private fun readFully(stream: BufferedInputStream, dst: ByteArray, len: Int): Boolean {
        var total = 0
        while (total < len) {
            val r = stream.read(dst, total, len - total)
            if (r <= 0) return false
            total += r
        }
        return true
    }

    private fun skipExact(stream: BufferedInputStream, bytes: Long) {
        var remaining = bytes
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped <= 0L) {
                if (stream.read() < 0) break
                remaining--
            } else {
                remaining -= skipped
            }
        }
    }

    private fun readInt32(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun readUInt32(b: ByteArray, off: Int): Long = readInt32(b, off).toLong() and 0xFFFFFFFFL

    private fun readUInt24(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 16) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            (b[off + 2].toInt() and 0xFF)

    private fun writeUInt32(b: ByteArray, off: Int, value: Long) {
        b[off] = ((value shr 24) and 0xFF).toByte()
        b[off + 1] = ((value shr 16) and 0xFF).toByte()
        b[off + 2] = ((value shr 8) and 0xFF).toByte()
        b[off + 3] = (value and 0xFF).toByte()
    }

    private fun writeUInt64(b: ByteArray, off: Int, value: Long) {
        for (i in 0..7) {
            b[off + i] = ((value shr ((7 - i) * 8)) and 0xFF).toByte()
        }
    }
}
