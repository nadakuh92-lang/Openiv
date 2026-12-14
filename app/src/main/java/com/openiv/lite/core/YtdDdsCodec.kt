package com.openiv.lite.core

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

class Rsc7Segments(
    val sys: ByteArray,
    val gfx: ByteArray
)

data class RscPtr(val isSys: Boolean, val offset: Int) {
    fun buf(r: Rsc7Segments): ByteArray = if (isSys) r.sys else r.gfx
}

data class TextureInfo(
    val name: String,
    val width: Int,
    val height: Int,
    val format: Int,
    val mipCount: Int,
    val gfxOffset: Int,
    val pixels: ByteArray
)

class YtdDocument(
    val name: String,
    var textures: List<TextureInfo>,
    val segments: Rsc7Segments,
    val version: Int,
    val sysFlags: Int,
    val gfxFlags: Int,
    val dictOffset: Int = 0
)

data class DdsDocument(
    val name: String,
    var bytes: ByteArray,
    val width: Int,
    val height: Int,
    val format: Int,
    val pixelOffset: Int
)

object YtdDdsCodec {

    private const val MAGIC_RSC7 = 0x37435352
    private const val MAGIC_DDS = 0x20534444
    private const val MAGIC_DX10 = 0x30315844

    private val FORMAT_LABELS = mapOf(
        21 to "A8R8G8B8",
        32 to "A8B8G8R8",
        28 to "A8",
        50 to "L8",
        0x31545844 to "DXT1",
        0x33545844 to "DXT3",
        0x35545844 to "DXT5",
        0x31495441 to "ATI1",
        0x32495441 to "ATI2",
        0x20374342 to "BC7"
    )

    private val ASTC_DIMS = listOf(
        4 to 4, 5 to 4, 5 to 5, 6 to 5, 6 to 6, 8 to 5, 8 to 6,
        8 to 8, 10 to 5, 10 to 6, 10 to 8, 10 to 10, 12 to 10, 12 to 12
    )

    fun flagSize(f: Int): Int {
        val base = 0x200 shl (f and 15)
        val count = ((f ushr 27) and 1) +
            ((f ushr 26) and 1) * 2 +
            ((f ushr 25) and 1) * 4 +
            ((f ushr 24) and 1) * 8 +
            ((f ushr 17) and 127) * 16 +
            ((f ushr 11) and 63) * 32 +
            ((f ushr 7) and 15) * 64 +
            ((f ushr 5) and 3) * 128 +
            ((f ushr 4) and 1) * 256
        return base * count
    }

    fun ptr(lo: Int, hi: Int): RscPtr? {
        if (hi != 0) return null
        val seg = lo ushr 28
        val off = lo and 0x0FFFFFFF
        return when (seg) {
            5 -> RscPtr(isSys = true, offset = off)
            6 -> RscPtr(isSys = false, offset = off)
            else -> null
        }
    }

    fun astcBlock(format: Int): Pair<Int, Int>? {
        if ((format and 0xFFFF) != 0x5341) return null
        fun digit(c: Int): Int = when (c) {
            in 48..57 -> c - 48
            65 -> 10
            67 -> 12
            else -> 0
        }
        val w = digit((format ushr 16) and 0xFF)
        val h = digit((format ushr 24) and 0xFF)
        return if (w > 0 && h > 0) w to h else null
    }

    fun formatLabel(format: Int): String =
        FORMAT_LABELS[format] ?: astcBlock(format)?.let { "ASTC ${it.first}x${it.second}" }
            ?: "0x${format.toUInt().toString(16).uppercase()}"

    fun mipSizeTotal(format: Int, w: Int, h: Int, mipCount: Int): Int {
        var total = 0
        var x = w
        var y = h
        for (i in 0 until mipCount) {
            val ab = astcBlock(format)
            if (ab != null) {
                total += ceil(x.toDouble() / ab.first).toInt() * ceil(y.toDouble() / ab.second).toInt() * 16
            } else {
                val bl = max(1, (x + 3) shr 2) * max(1, (y + 3) shr 2)
                total += when (format) {
                    0x31545844, 0x31495441 -> bl * 8
                    0x33545844, 0x35545844, 0x32495441, 0x20374342 -> bl * 16
                    28, 50 -> x * y
                    else -> x * y * 4
                }
            }
            x = max(1, x shr 1)
            y = max(1, y shr 1)
        }
        return total
    }

    fun texList(r: Rsc7Segments, o0: Int = 0): List<TextureInfo> {
        if (r.sys.size < o0 + 0x40) return emptyList()
        val listPtr = ptr(BinaryUtils.i32le(r.sys, o0 + 0x30), BinaryUtils.i32le(r.sys, o0 + 0x34)) ?: return emptyList()
        val count = BinaryUtils.u16le(r.sys, o0 + 0x38)
        val listBuf = listPtr.buf(r)
        if (count <= 0 || count > 1024 || listPtr.offset + count * 8 > listBuf.size) return emptyList()

        val out = mutableListOf<TextureInfo>()
        for (i in 0 until count) {
            val tl = ptr(
                BinaryUtils.i32le(listBuf, listPtr.offset + i * 8),
                BinaryUtils.i32le(listBuf, listPtr.offset + i * 8 + 4)
            ) ?: continue
            val tb = tl.buf(r)
            val o = tl.offset
            if (o + 0x90 > tb.size) continue
            val namePtr = ptr(BinaryUtils.i32le(tb, o + 0x28), BinaryUtils.i32le(tb, o + 0x2C))
            val w = BinaryUtils.u16le(tb, o + 0x50)
            val h = BinaryUtils.u16le(tb, o + 0x52)
            val f = BinaryUtils.i32le(tb, o + 0x58)
            val mp = max(1, tb[o + 0x5D].toInt() and 0xFF)
            val gl = ptr(BinaryUtils.i32le(tb, o + 0x70), BinaryUtils.i32le(tb, o + 0x74)) ?: continue
            if (w <= 0 || h <= 0 || w > 16384 || h > 16384) continue
            val gb = gl.buf(r)
            val name = namePtr?.let { BinaryUtils.cstr(it.buf(r), it.offset) }?.ifEmpty { "tex_$i" } ?: "tex_$i"
            val end = min(gb.size, gl.offset + mipSizeTotal(f, w, h, mp))
            if (gl.offset >= gb.size) continue
            out += TextureInfo(
                name = name,
                width = w,
                height = h,
                format = f,
                mipCount = mp,
                gfxOffset = gl.offset,
                pixels = gb.copyOfRange(gl.offset, end)
            )
        }
        return out
    }

    fun openYtd(name: String, raw: ByteArray, dictOffset: Int = 0): YtdDocument {
        if (raw.size < 16 || BinaryUtils.i32le(raw, 0) != MAGIC_RSC7) {
            throw IllegalArgumentException("Bukan file RSC7 yang valid.")
        }
        val ver = BinaryUtils.i32le(raw, 4)
        val sf = BinaryUtils.i32le(raw, 8)
        val gf = BinaryUtils.i32le(raw, 12)
        val ss = flagSize(sf)
        val gs = flagSize(gf)
        val full = BinaryUtils.inflateRawOrPlain(raw.copyOfRange(16, raw.size))
        val sys = full.copyOfRange(0, min(full.size, ss))
        val gfx = if (ss < full.size) full.copyOfRange(ss, min(full.size, ss + gs)) else ByteArray(0)
        val segs = Rsc7Segments(sys, gfx)
        val list = texList(segs, dictOffset)
        return YtdDocument(name, list, segs, ver, sf, gf, dictOffset)
    }

    fun rebuildYtd(doc: YtdDocument): ByteArray {
        val raw = ByteArray(doc.segments.sys.size + doc.segments.gfx.size)
        System.arraycopy(doc.segments.sys, 0, raw, 0, doc.segments.sys.size)
        System.arraycopy(doc.segments.gfx, 0, raw, doc.segments.sys.size, doc.segments.gfx.size)
        val compressed = BinaryUtils.deflateRaw(raw)
        val out = ByteArray(16 + compressed.size)
        BinaryUtils.putU32le(out, 0, MAGIC_RSC7.toLong())
        BinaryUtils.putU32le(out, 4, doc.version.toLong())
        BinaryUtils.putU32le(out, 8, doc.sysFlags.toLong())
        BinaryUtils.putU32le(out, 12, doc.gfxFlags.toLong())
        System.arraycopy(compressed, 0, out, 16, compressed.size)
        return out
    }

    fun replaceTextureInYtd(doc: YtdDocument, index: Int, replacementBytes: ByteArray): YtdDocument {
        val tex = doc.textures.getOrNull(index) ?: error("Tekstur tidak ditemukan.")
        val ab = astcBlock(tex.format)
        if (ab != null) {
            if (replacementBytes.size < 16) error("File ASTC/KTX tidak valid.")
            val magic = BinaryUtils.i32le(replacementBytes, 0)
            val levels = mutableListOf<ByteArray>()
            when (magic) {
                0x5CA1AB13 -> { // .astc
                    val bw = replacementBytes[4].toInt() and 0xFF
                    val bh = replacementBytes[5].toInt() and 0xFF
                    val w = (replacementBytes[7].toInt() and 0xFF) or
                        ((replacementBytes[8].toInt() and 0xFF) shl 8) or
                        ((replacementBytes[9].toInt() and 0xFF) shl 16)
                    val h = (replacementBytes[10].toInt() and 0xFF) or
                        ((replacementBytes[11].toInt() and 0xFF) shl 8) or
                        ((replacementBytes[12].toInt() and 0xFF) shl 16)
                    if (bw != ab.first || bh != ab.second || w != tex.width || h != tex.height) {
                        error("File .astc harus blok ${ab.first}x${ab.second} dan ${tex.width}×${tex.height}.")
                    }
                    levels += replacementBytes.copyOfRange(16, replacementBytes.size)
                }
                0x58544BAB -> { // .ktx
                    if (replacementBytes.size < 64) error("Header KTX tidak lengkap.")
                    val gi = BinaryUtils.i32le(replacementBytes, 28)
                    val idx = ASTC_DIMS.indexOfFirst { it.first == ab.first && it.second == ab.second }
                    val w = BinaryUtils.i32le(replacementBytes, 36)
                    val h = BinaryUtils.i32le(replacementBytes, 40)
                    if (idx < 0 || (gi != 0x93B0 + idx && gi != 0x93D0 + idx) || w != tex.width || h != tex.height) {
                        error("File .ktx harus ASTC ${ab.first}x${ab.second} dan ${tex.width}×${tex.height}.")
                    }
                    val ml = max(1, BinaryUtils.i32le(replacementBytes, 56))
                    var p = 64 + BinaryUtils.i32le(replacementBytes, 60)
                    for (i in 0 until ml) {
                        if (p + 4 > replacementBytes.size) break
                        val sz = BinaryUtils.i32le(replacementBytes, p)
                        levels += replacementBytes.copyOfRange(p + 4, min(replacementBytes.size, p + 4 + sz))
                        p += 4 + ((sz + 3) and 3.inv())
                    }
                }
                else -> error("Tekstur ASTC ${ab.first}x${ab.second} membutuhkan file .astc atau .ktx.")
            }
            var off = 0
            for (i in 0 until min(levels.size, tex.mipCount)) {
                val expected = mipSizeTotal(tex.format, tex.width, tex.height, i + 1) -
                    mipSizeTotal(tex.format, tex.width, tex.height, i)
                if (levels[i].size < expected) error("Ukuran mip level $i tidak cocok.")
                System.arraycopy(levels[i], 0, doc.segments.gfx, tex.gfxOffset + off, expected)
                off += expected
            }
        } else {
            if (replacementBytes.size < 128 || BinaryUtils.i32le(replacementBytes, 0) != MAGIC_DDS) {
                error("Bukan file DDS yang valid.")
            }
            val dx10 = BinaryUtils.i32le(replacementBytes, 84) == MAGIC_DX10
            val pStart = if (dx10) 148 else 128
            val pix = replacementBytes.copyOfRange(pStart, replacementBytes.size)
            if (pix.size != tex.pixels.size) {
                error("Ukuran/format/mipmap DDS tidak cocok (${pix.size} vs ${tex.pixels.size} byte).")
            }
            System.arraycopy(pix, 0, doc.segments.gfx, tex.gfxOffset, pix.size)
        }
        doc.textures = texList(doc.segments, doc.dictOffset)
        return doc
    }

    fun buildDds(t: TextureInfo): ByteArray {
        val isDx10 = t.format == 0x20374342
        val headerSize = if (isDx10) 148 else 128
        val out = ByteArray(headerSize + t.pixels.size)
        BinaryUtils.putU32le(out, 0, MAGIC_DDS.toLong())
        BinaryUtils.putU32le(out, 4, 124L)
        BinaryUtils.putU32le(out, 8, (0x00021007 or if (t.mipCount > 1) 0x20000 else 0).toLong())
        BinaryUtils.putU32le(out, 12, t.height.toLong())
        BinaryUtils.putU32le(out, 16, t.width.toLong())
        BinaryUtils.putU32le(out, 20, mipSizeTotal(t.format, t.width, t.height, 1).toLong())
        BinaryUtils.putU32le(out, 24, 1L)
        BinaryUtils.putU32le(out, 28, t.mipCount.toLong())
        BinaryUtils.putU32le(out, 76, 32L)
        if (t.format >= 0x20000000) {
            BinaryUtils.putU32le(out, 80, 4L)
            BinaryUtils.putU32le(out, 84, (if (isDx10) MAGIC_DX10 else t.format).toLong())
        } else {
            BinaryUtils.putU32le(out, 80, 0x41L)
            BinaryUtils.putU32le(out, 88, 32L)
            BinaryUtils.putU32le(out, 92, 0xFF0000L)
            BinaryUtils.putU32le(out, 96, 0xFF00L)
            BinaryUtils.putU32le(out, 100, 0xFFL)
            BinaryUtils.putU32le(out, 104, 0xFF000000L)
        }
        BinaryUtils.putU32le(out, 108, (0x1000 or if (t.mipCount > 1) 0x400008 else 0).toLong())
        if (isDx10) {
            BinaryUtils.putU32le(out, 128, 98L)
            BinaryUtils.putU32le(out, 132, 3L)
            BinaryUtils.putU32le(out, 140, 1L)
        }
        System.arraycopy(t.pixels, 0, out, headerSize, t.pixels.size)
        return out
    }

    fun parseDds(name: String, raw: ByteArray): DdsDocument {
        if (raw.size < 128 || BinaryUtils.i32le(raw, 0) != MAGIC_DDS) {
            throw IllegalArgumentException("Bukan file DDS valid.")
        }
        val h = BinaryUtils.i32le(raw, 12)
        val w = BinaryUtils.i32le(raw, 16)
        val fc = BinaryUtils.i32le(raw, 84)
        val f = if (fc != 0) fc else 21
        val po = if (fc == MAGIC_DX10) 148 else 128
        return DdsDocument(name, raw, w, h, f, po)
    }

    fun decodeToBitmap(t: TextureInfo): Bitmap? =
        decodeRawToBitmap(t.width, t.height, t.format, t.pixels)

    fun decodeDdsToBitmap(d: DdsDocument): Bitmap? {
        val pix = if (d.pixelOffset < d.bytes.size) d.bytes.copyOfRange(d.pixelOffset, d.bytes.size) else return null
        return decodeRawToBitmap(d.width, d.height, d.format, pix)
    }

    fun bitmapToPngBytes(bmp: Bitmap): ByteArray {
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return baos.toByteArray()
    }

    fun decodeRawToBitmap(w: Int, h: Int, f: Int, s: ByteArray): Bitmap? {
        if (w <= 0 || h <= 0) return null
        astcBlock(f)?.let { ab ->
            return decodeAstcViaGles(w, h, ab, s)
        }
        val argb = IntArray(w * h)
        when (f) {
            0x31545844, 0x33545844, 0x35545844 -> { // DXT1, DXT3, DXT5
                val isDxt1 = f == 0x31545844
                val isDxt5 = f == 0x35545844
                val bw = (w + 3) shr 2
                val bh = (h + 3) shr 2
                val bs = if (isDxt1) 8 else 16
                val palR = IntArray(4)
                val palG = IntArray(4)
                val palB = IntArray(4)
                val palA = IntArray(4)
                val alphaPal = IntArray(8)

                for (by in 0 until bh) {
                    for (bx in 0 until bw) {
                        val o = (by * bw + bx) * bs
                        if (o + bs > s.size) break
                        var ab0 = 0
                        var ab1 = 0
                        if (isDxt5) {
                            val a0 = s[o].toInt() and 0xFF
                            val a1 = s[o + 1].toInt() and 0xFF
                            alphaPal[0] = a0
                            alphaPal[1] = a1
                            if (a0 > a1) {
                                for (i in 1..6) alphaPal[i + 1] = ((7 - i) * a0 + i * a1) / 7
                            } else {
                                for (i in 1..4) alphaPal[i + 1] = ((5 - i) * a0 + i * a1) / 5
                                alphaPal[6] = 0
                                alphaPal[7] = 255
                            }
                            ab0 = BinaryUtils.i32le(s, o + 2)
                            ab1 = BinaryUtils.i32le(s, o + 5)
                        }
                        val co = o + if (isDxt1) 0 else 8
                        val c0 = BinaryUtils.u16le(s, co)
                        val c1 = BinaryUtils.u16le(s, co + 2)
                        val ix = BinaryUtils.i32le(s, co + 4)

                        val r0 = ((c0 ushr 11) and 31) * 255 / 31
                        val g0 = ((c0 ushr 5) and 63) * 255 / 63
                        val b0 = (c0 and 31) * 255 / 31
                        val r1 = ((c1 ushr 11) and 31) * 255 / 31
                        val g1 = ((c1 ushr 5) and 63) * 255 / 63
                        val b1 = (c1 and 31) * 255 / 31

                        palR[0] = r0; palG[0] = g0; palB[0] = b0; palA[0] = 255
                        palR[1] = r1; palG[1] = g1; palB[1] = b1; palA[1] = 255
                        if (c0 > c1 || !isDxt1) {
                            palR[2] = (2 * r0 + r1) / 3; palG[2] = (2 * g0 + g1) / 3; palB[2] = (2 * b0 + b1) / 3; palA[2] = 255
                            palR[3] = (r0 + 2 * r1) / 3; palG[3] = (g0 + 2 * g1) / 3; palB[3] = (b0 + 2 * b1) / 3; palA[3] = 255
                        } else {
                            palR[2] = (r0 + r1) / 2; palG[2] = (g0 + g1) / 2; palB[2] = (b0 + b1) / 2; palA[2] = 255
                            palR[3] = 0; palG[3] = 0; palB[3] = 0; palA[3] = 0
                        }

                        for (py in 0 until 4) {
                            val y = by * 4 + py
                            if (y >= h) continue
                            for (px in 0 until 4) {
                                val x = bx * 4 + px
                                if (x >= w) continue
                                val p = py * 4 + px
                                val ci = (ix ushr (2 * p)) and 3
                                var a = palA[ci]
                                if (isDxt5) {
                                    val shift = if (p < 8) 3 * p else 3 * (p - 8)
                                    val src = if (p < 8) ab0 else ab1
                                    a = alphaPal[(src ushr shift) and 7]
                                } else if (!isDxt1) {
                                    val byteVal = s[o + (p shr 1)].toInt() and 0xFF
                                    val nib = if ((p and 1) != 0) byteVal ushr 4 else byteVal and 15
                                    a = nib * 17
                                }
                                argb[y * w + x] = (a shl 24) or (palR[ci] shl 16) or (palG[ci] shl 8) or palB[ci]
                            }
                        }
                    }
                }
                return Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888)
            }
            0x31495441 -> { // ATI1 / BC4 (grayscale)
                val bw = (w + 3) shr 2
                val bh = (h + 3) shr 2
                val pal = IntArray(8)
                for (by in 0 until bh) {
                    for (bx in 0 until bw) {
                        val o = (by * bw + bx) * 8
                        if (o + 8 > s.size) break
                        decodeBc4Block(s, o, pal)
                        val lo = BinaryUtils.i32le(s, o + 2)
                        val hi = BinaryUtils.i32le(s, o + 5)
                        for (py in 0 until 4) {
                            val y = by * 4 + py
                            if (y >= h) continue
                            for (px in 0 until 4) {
                                val x = bx * 4 + px
                                if (x >= w) continue
                                val p = py * 4 + px
                                val v = pal[((if (p < 8) lo ushr (3 * p) else hi ushr (3 * (p - 8))) and 7)]
                                argb[y * w + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                            }
                        }
                    }
                }
                return Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888)
            }
            0x32495441 -> { // ATI2 / BC5 (normal map R+G)
                val bw = (w + 3) shr 2
                val bh = (h + 3) shr 2
                val palR = IntArray(8)
                val palG = IntArray(8)
                for (by in 0 until bh) {
                    for (bx in 0 until bw) {
                        val o = (by * bw + bx) * 16
                        if (o + 16 > s.size) break
                        decodeBc4Block(s, o, palR)
                        decodeBc4Block(s, o + 8, palG)
                        val rLo = BinaryUtils.i32le(s, o + 2); val rHi = BinaryUtils.i32le(s, o + 5)
                        val gLo = BinaryUtils.i32le(s, o + 10); val gHi = BinaryUtils.i32le(s, o + 13)
                        for (py in 0 until 4) {
                            val y = by * 4 + py
                            if (y >= h) continue
                            for (px in 0 until 4) {
                                val x = bx * 4 + px
                                if (x >= w) continue
                                val p = py * 4 + px
                                val r = palR[((if (p < 8) rLo ushr (3 * p) else rHi ushr (3 * (p - 8))) and 7)]
                                val g = palG[((if (p < 8) gLo ushr (3 * p) else gHi ushr (3 * (p - 8))) and 7)]
                                argb[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or 128
                            }
                        }
                    }
                }
                return Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888)
            }
            21, 32 -> { // A8R8G8B8 / A8B8G8R8
                val isBgra = f == 21
                val n = min(w * h, s.size / 4)
                for (i in 0 until n) {
                    val o = i * 4
                    val r = (s[if (isBgra) o + 2 else o].toInt() and 0xFF)
                    val g = (s[o + 1].toInt() and 0xFF)
                    val b = (s[if (isBgra) o else o + 2].toInt() and 0xFF)
                    val a = (s[o + 3].toInt() and 0xFF)
                    argb[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
                return Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888)
            }
            28, 50 -> { // A8 / L8
                val n = min(w * h, s.size)
                for (i in 0 until n) {
                    val v = s[i].toInt() and 0xFF
                    argb[i] = if (f == 28) (v shl 24) or 0x00FFFFFF else (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                }
                return Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888)
            }
            else -> return null
        }
    }

    private fun decodeBc4Block(s: ByteArray, o: Int, pal: IntArray) {
        val a0 = s[o].toInt() and 0xFF
        val a1 = s[o + 1].toInt() and 0xFF
        pal[0] = a0
        pal[1] = a1
        if (a0 > a1) {
            for (i in 1..6) pal[i + 1] = ((7 - i) * a0 + i * a1) / 7
        } else {
            for (i in 1..4) pal[i + 1] = ((5 - i) * a0 + i * a1) / 5
            pal[6] = 0
            pal[7] = 255
        }
    }

    /**
     * Dekode ASTC menggunakan hardware GPU OpenGL ES via EGL Pbuffer offscreen.
     */
    private fun decodeAstcViaGles(w: Int, h: Int, ab: Pair<Int, Int>, pixels: ByteArray): Bitmap? {
        val idx = ASTC_DIMS.indexOfFirst { it.first == ab.first && it.second == ab.second }
        if (idx < 0) return null
        val glFormat = 0x93B0 + idx // GL_COMPRESSED_RGBA_ASTC_4x4_KHR + idx
        val need = ceil(w.toDouble() / ab.first).toInt() * ceil(h.toDouble() / ab.second).toInt() * 16
        if (pixels.size < need) return null

        var dpy: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var ctx: EGLContext = EGL14.EGL_NO_CONTEXT
        var surf: EGLSurface = EGL14.EGL_NO_SURFACE
        return try {
            dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val vers = IntArray(2)
            if (!EGL14.eglInitialize(dpy, vers, 0, vers, 1)) return null
            val cfgAttr = intArrayOf(
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val cfgs = arrayOfNulls<EGLConfig>(1)
            val num = IntArray(1)
            if (!EGL14.eglChooseConfig(dpy, cfgAttr, 0, cfgs, 0, 1, num, 0) || num[0] == 0) return null
            val ctxAttr = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            ctx = EGL14.eglCreateContext(dpy, cfgs[0], EGL14.EGL_NO_CONTEXT, ctxAttr, 0)
            val surfAttr = intArrayOf(EGL14.EGL_WIDTH, w, EGL14.EGL_HEIGHT, h, EGL14.EGL_NONE)
            surf = EGL14.eglCreatePbufferSurface(dpy, cfgs[0], surfAttr, 0)
            if (!EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) return null

            val ext = GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: ""
            if (!ext.contains("GL_KHR_texture_compression_astc_ldr")) return null

            val texIds = IntArray(1)
            GLES20.glGenTextures(1, texIds, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texIds[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            val texBuf = ByteBuffer.allocateDirect(need).apply {
                put(pixels, 0, need)
                position(0)
            }
            GLES20.glCompressedTexImage2D(GLES20.GL_TEXTURE_2D, 0, glFormat, w, h, 0, need, texBuf)
            if (GLES20.glGetError() != GLES20.GL_NO_ERROR) {
                GLES20.glDeleteTextures(1, texIds, 0)
                return null
            }

            val vsh = compileShader(
                GLES20.GL_VERTEX_SHADER,
                "attribute vec2 a;varying vec2 v;void main(){v=(a+1.0)*0.5;gl_Position=vec4(a,0.0,1.0);}"
            )
            val fsh = compileShader(
                GLES20.GL_FRAGMENT_SHADER,
                "precision mediump float;varying vec2 v;uniform sampler2D s;void main(){gl_FragColor=texture2D(s,v);}"
            )
            val prog = GLES20.glCreateProgram()
            GLES20.glAttachShader(prog, vsh)
            GLES20.glAttachShader(prog, fsh)
            GLES20.glLinkProgram(prog)
            GLES20.glUseProgram(prog)
            GLES20.glViewport(0, 0, w, h)

            val quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
                position(0)
            }
            val loc = GLES20.glGetAttribLocation(prog, "a")
            GLES20.glEnableVertexAttribArray(loc)
            GLES20.glVertexAttribPointer(loc, 2, GLES20.GL_FLOAT, false, 0, quad)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            val readBuf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, readBuf)
            readBuf.position(0)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(readBuf)
            GLES20.glDeleteTextures(1, texIds, 0)
            GLES20.glDeleteProgram(prog)
            bmp
        } catch (_: Throwable) {
            null
        } finally {
            if (dpy != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, surf)
                if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx)
                EGL14.eglTerminate(dpy)
            }
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        val sh = GLES20.glCreateShader(type)
        GLES20.glShaderSource(sh, src)
        GLES20.glCompileShader(sh)
        return sh
    }
}
