package com.openiv.lite.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

interface ByteSource {
    val size: Long
    fun readSlice(offset: Long, length: Int): ByteArray
    fun copySliceTo(offset: Long, length: Long, out: java.io.OutputStream)
    fun subSource(offset: Long, length: Long): ByteSource
}

class MemoryByteSource(
    private val data: ByteArray,
    private val baseOffset: Int = 0,
    private val sliceLength: Int = data.size
) : ByteSource {
    override val size: Long get() = sliceLength.toLong()

    override fun readSlice(offset: Long, length: Int): ByteArray {
        val start = (baseOffset + offset).toInt().coerceIn(baseOffset, baseOffset + sliceLength)
        val avail = (baseOffset + sliceLength - start).coerceAtLeast(0)
        val len = length.coerceAtMost(avail)
        return data.copyOfRange(start, start + len)
    }

    override fun copySliceTo(offset: Long, length: Long, out: java.io.OutputStream) {
        val start = (baseOffset + offset).toInt().coerceIn(baseOffset, baseOffset + sliceLength)
        val avail = (baseOffset + sliceLength - start).coerceAtLeast(0).toLong()
        val len = length.coerceAtMost(avail).toInt()
        if (len > 0) out.write(data, start, len)
    }

    override fun subSource(offset: Long, length: Long): ByteSource {
        val start = (baseOffset + offset).toInt().coerceIn(baseOffset, baseOffset + sliceLength)
        val avail = (baseOffset + sliceLength - start).coerceAtLeast(0)
        val len = length.toInt().coerceAtMost(avail)
        return MemoryByteSource(data, start, len)
    }
}

class FileByteSource(
    val file: File,
    private val baseOffset: Long = 0L,
    private val sliceLength: Long = file.length()
) : ByteSource {
    override val size: Long get() = sliceLength

    override fun readSlice(offset: Long, length: Int): ByteArray {
        if (length <= 0 || offset >= sliceLength) return ByteArray(0)
        val avail = (sliceLength - offset).coerceAtLeast(0L)
        val toRead = length.toLong().coerceAtMost(avail).toInt()
        val out = ByteArray(toRead)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(baseOffset + offset)
            var total = 0
            while (total < toRead) {
                val n = raf.read(out, total, toRead - total)
                if (n < 0) break
                total += n
            }
            return if (total == toRead) out else out.copyOf(total)
        }
    }

    override fun copySliceTo(offset: Long, length: Long, out: java.io.OutputStream) {
        if (length <= 0 || offset >= sliceLength) return
        val avail = (sliceLength - offset).coerceAtLeast(0L)
        var left = length.coerceAtMost(avail)
        val buf = ByteArray(262144)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(baseOffset + offset)
            while (left > 0) {
                val r = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (r < 0) break
                out.write(buf, 0, r)
                left -= r
            }
        }
    }

    override fun subSource(offset: Long, length: Long): ByteSource {
        val start = baseOffset + offset.coerceIn(0L, sliceLength)
        val avail = (sliceLength - offset).coerceAtLeast(0L)
        return FileByteSource(file, start, length.coerceAtMost(avail))
    }
}

data class ZipItem(val path: String, val data: ByteArray)

enum class EntryKind {
    RPF, YTD, DDS, GXT, AWC, PSO, TXT, RSC, BIN
}

object BinaryUtils {

    fun u16le(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    fun i32le(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or
            ((b[o + 3].toInt() and 0xFF) shl 24)

    fun u32le(b: ByteArray, o: Int): Long = i32le(b, o).toLong() and 0xFFFFFFFFL

    fun i32be(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or
            ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or
            (b[o + 3].toInt() and 0xFF)

    fun u64le(b: ByteArray, o: Int): Long =
        (u32le(b, o)) or (u32le(b, o + 4) shl 32)

    fun f32le(b: ByteArray, o: Int): Float = Float.fromBits(i32le(b, o))

    fun putU16le(b: ByteArray, o: Int, v: Int) {
        b[o] = (v and 0xFF).toByte()
        b[o + 1] = ((v ushr 8) and 0xFF).toByte()
    }

    fun putU32le(b: ByteArray, o: Int, v: Long) {
        b[o] = (v and 0xFF).toByte()
        b[o + 1] = ((v ushr 8) and 0xFF).toByte()
        b[o + 2] = ((v ushr 16) and 0xFF).toByte()
        b[o + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    fun putU64le(b: ByteArray, o: Int, v: Long) {
        putU32le(b, o, v)
        putU32le(b, o + 4, v ushr 32)
    }

    fun cstr(b: ByteArray, o: Int): String {
        if (o < 0 || o >= b.size) return ""
        var e = o
        while (e < b.size && b[e].toInt() != 0) e++
        return String(b, o, e - o, StandardCharsets.UTF_8)
    }

    fun textOf(u: ByteArray): String {
        var e = u.size
        while (e > 0 && u[e - 1].toInt() == 0) e--
        if (e >= 2 && u[0] == 0xFF.toByte() && u[1] == 0xFE.toByte()) {
            return String(u, 2, e - 2, Charset.forName("UTF-16LE"))
        }
        if (e >= 3 && u[0] == 0xEF.toByte() && u[1] == 0xBB.toByte() && u[2] == 0xBF.toByte()) {
            return String(u, 3, e - 3, StandardCharsets.UTF_8)
        }
        return String(u, 0, e, StandardCharsets.UTF_8)
    }

    fun deflateRaw(data: ByteArray): ByteArray {
        val baos = ByteArrayOutputStream()
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        try {
            DeflaterOutputStream(baos, deflater).use { it.write(data) }
        } finally {
            deflater.end()
        }
        return baos.toByteArray()
    }

    fun looksLikePlainText(u: ByteArray, expectedSize: Int = -1): Boolean {
        if (u.isEmpty()) return true
        // UTF-16LE / UTF-16BE BOM
        if (u.size >= 2 && ((u[0] == 0xFF.toByte() && u[1] == 0xFE.toByte()) ||
                (u[0] == 0xFE.toByte() && u[1] == 0xFF.toByte()))) {
            return true
        }
        var idx = 0
        if (u.size >= 3 && u[0] == 0xEF.toByte() && u[1] == 0xBB.toByte() && u[2] == 0xBF.toByte()) {
            idx = 3
        }
        val checkLen = minOf(u.size, 512)
        for (i in idx until checkLen) {
            val v = u[i].toInt() and 0xFF
            if (v == 0 || (v < 32 && v != 9 && v != 10 && v != 13)) return false
        }
        while (idx < checkLen) {
            val v = u[idx].toInt() and 0xFF
            if (v == 32 || v == 9 || v == 10 || v == 13) idx++ else break
        }
        if (idx < checkLen && u[idx] == 0x3C.toByte()) {
            // XML / tag: pastikan byte berikutnya karakter tag yang valid
            if (idx + 1 < checkLen) {
                val nxt = u[idx + 1].toInt() and 0xFF
                if (nxt in 'a'.code..'z'.code || nxt in 'A'.code..'Z'.code || nxt == '?'.code || nxt == '!'.code) {
                    return true
                }
            }
        }
        return expectedSize > 0 && u.size == expectedSize
    }

    private fun tryRawInflate(u: ByteArray, start: Int, expectedUncompressedSize: Int): ByteArray? {
        if (start >= u.size) return null
        val inflater = Inflater(true)
        return try {
            inflater.setInput(u, start, u.size - start)
            val baos = ByteArrayOutputStream(if (expectedUncompressedSize > 0) expectedUncompressedSize else u.size * 2)
            val buf = ByteArray(16384)
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n > 0) {
                    baos.write(buf, 0, n)
                    if (expectedUncompressedSize > 0 && baos.size() > expectedUncompressedSize + 65536) {
                        return null
                    }
                } else {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                }
            }
            if (inflater.finished() || (expectedUncompressedSize > 0 && baos.size() == expectedUncompressedSize)) {
                baos.toByteArray()
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    fun tryInflateRawOrPlain(u: ByteArray, expectedUncompressedSize: Int = -1): ByteArray? {
        if (u.isEmpty()) return u
        if (looksLikePlainText(u, expectedUncompressedSize)) return u
        val hasZlibHeader = u.size > 2 && u[0] == 0x78.toByte() &&
            (u[1] == 0x01.toByte() || u[1] == 0x5E.toByte() || u[1] == 0x9C.toByte() || u[1] == 0xDA.toByte())
        if (hasZlibHeader) {
            tryRawInflate(u, 2, expectedUncompressedSize)?.let { return it }
        }
        tryRawInflate(u, 0, expectedUncompressedSize)?.let { return it }
        return null
    }

    fun inflateRawOrPlain(u: ByteArray, expectedUncompressedSize: Int = -1): ByteArray {
        return tryInflateRawOrPlain(u, expectedUncompressedSize)
            ?: throw IllegalStateException("Data tidak bisa didekompresi (mungkin terenkripsi atau kunci salah).")
    }

    fun zipBuild(items: List<ZipItem>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for (item in items) {
                val entry = ZipEntry(item.path.replace('\\', '/').trimStart('/'))
                zos.putNextEntry(entry)
                zos.write(item.data)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    fun zipRead(input: InputStream): List<ZipItem> {
        val out = mutableListOf<ZipItem>()
        ZipInputStream(input).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                if (!e.isDirectory) {
                    out += ZipItem(e.name.replace('\\', '/'), zis.readBytes())
                }
                e = zis.nextEntry
            }
        }
        return out
    }

    fun joaat(s: String): UInt {
        var h = 0u
        for (ch in s.lowercase()) {
            h += (ch.code and 0xFF).toUInt()
            h += (h shl 10)
            h = h xor (h shr 6)
        }
        h += (h shl 3)
        h = h xor (h shr 11)
        return h + (h shl 15)
    }

    fun detectEntryKind(name: String, u: ByteArray): EntryKind {
        if (u.size >= 4) {
            val m = i32le(u, 0)
            when (m) {
                0x52504637 -> return EntryKind.RPF
                0x37435352 -> return if (name.endsWith(".ytd", ignoreCase = true)) EntryKind.YTD else EntryKind.RSC
                0x20534444 -> return EntryKind.DDS
                0x32545847, 0x47585432 -> return EntryKind.GXT
                0x54414441 -> return EntryKind.AWC
                0x4E495350, 0x5053494E -> return EntryKind.PSO
            }
        }
        if (u.size >= 2 && u[0] == 0xFF.toByte() && u[1] == 0xFE.toByte()) return EntryKind.TXT
        var n = minOf(u.size, 4096)
        while (n > 0 && u[n - 1].toInt() == 0) n--
        var bad = 0
        for (i in 0 until n) {
            val v = u[i].toInt() and 0xFF
            if (v == 0) return EntryKind.BIN
            if (v < 32 && v != 9 && v != 10 && v != 13) bad++
        }
        return if (n == 0 || bad.toFloat() / n < 0.03f) EntryKind.TXT else EntryKind.BIN
    }
}
