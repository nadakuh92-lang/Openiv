package com.openiv.lite.core

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

data class GxtEntry(
    val hash: UInt,
    val text: String
)

data class Gxt2Document(
    val name: String,
    val entries: MutableList<GxtEntry>
)

object Gxt2Codec {

    fun formatHash(h: UInt): String =
        "0x" + h.toString(16).uppercase().padStart(8, '0')

    fun parseHashInput(keyInput: String): UInt? {
        val k = keyInput.trim()
        if (k.isEmpty()) return null
        return if (k.startsWith("0x", ignoreCase = true)) {
            k.substring(2).toULongOrNull(16)?.toUInt()
        } else {
            BinaryUtils.joaat(k)
        }
    }

    fun parse(name: String, b: ByteArray): Gxt2Document {
        if (b.size < 8) throw IllegalArgumentException("File GXT2 tidak valid.")
        val count = BinaryUtils.i32le(b, 4)
        val entries = mutableListOf<GxtEntry>()
        var i = 0
        while (i < count && 16 + i * 8 <= b.size) {
            val h = BinaryUtils.u32le(b, 8 + i * 8).toUInt()
            val off = BinaryUtils.i32le(b, 12 + i * 8)
            if (off in 0 until b.size) {
                entries += GxtEntry(h, BinaryUtils.cstr(b, off))
            }
            i++
        }
        return Gxt2Document(name, entries)
    }

    fun build(entries: List<GxtEntry>): ByteArray {
        val sorted = entries.sortedBy { it.hash }
        val ks = 8 + sorted.size * 8
        val strStream = ByteArrayOutputStream()
        val cache = HashMap<String, Int>()
        val offsets = IntArray(sorted.size)
        for (i in sorted.indices) {
            val txt = sorted[i].text
            val cached = cache[txt]
            if (cached != null) {
                offsets[i] = cached
            } else {
                val off = ks + 8 + strStream.size()
                strStream.write(txt.toByteArray(StandardCharsets.UTF_8))
                strStream.write(0)
                cache[txt] = off
                offsets[i] = off
            }
        }
        val strBytes = strStream.toByteArray()
        val total = ks + 8 + strBytes.size
        val out = ByteArray(total)
        val magic = "2TXG".toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(magic, 0, out, 0, 4)
        BinaryUtils.putU32le(out, 4, sorted.size.toLong())
        for (i in sorted.indices) {
            BinaryUtils.putU32le(out, 8 + i * 8, sorted[i].hash.toLong())
            BinaryUtils.putU32le(out, 12 + i * 8, offsets[i].toLong())
        }
        System.arraycopy(magic, 0, out, ks, 4)
        BinaryUtils.putU32le(out, ks + 4, total.toLong())
        System.arraycopy(strBytes, 0, out, ks + 8, strBytes.size)
        return out
    }

    fun toCsv(entries: List<GxtEntry>): String {
        val sb = StringBuilder("Hash,Text\n")
        for (e in entries) {
            sb.append(formatHash(e.hash))
                .append(",\"")
                .append(e.text.replace("\"", "\"\""))
                .append("\"\n")
        }
        return sb.toString()
    }
}
