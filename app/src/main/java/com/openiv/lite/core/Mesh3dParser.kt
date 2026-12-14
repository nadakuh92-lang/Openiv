package com.openiv.lite.core

import java.nio.charset.StandardCharsets
import kotlin.math.pow

data class Vec3(val x: Float, val y: Float, val z: Float)

data class Mesh3d(
    val vertices: List<Vec3>,
    val triangles: List<Triple<Int, Int, Int>>
)

data class BoundingInfo(
    val center: Vec3,
    val radius: Float,
    val min: Vec3,
    val max: Vec3
)

data class BinDocument(
    val name: String,
    val kind: EntryKind,
    val raw: ByteArray,
    val rscVersion: Int?,
    val sysFlags: Int?,
    val gfxFlags: Int?,
    val segments: Rsc7Segments?,
    val embeddedDictOffset: Int?,
    val bounding: BoundingInfo?,
    var mesh: Mesh3d?,
    var payload: ByteArray,
    val sections: List<Pair<String, String>>
)

object Mesh3dParser {

    private fun halfToFloat(h: Int): Float {
        val s = (h ushr 15) and 1
        val e = (h ushr 10) and 31
        val f = h and 1023
        val sign = if (s != 0) -1f else 1f
        return when (e) {
            0 -> sign * 2f.pow(-14) * (f / 1024f)
            31 -> if (f != 0) 0f else sign * 1_000_000f
            else -> sign * 2f.pow(e - 15) * (1f + f / 1024f)
        }
    }

    private data class GeoSlice(
        val vc: Int,
        val ic: Int,
        val sd: Int,
        val vb: ByteArray,
        val vo: Int,
        val ib: ByteArray,
        val io: Int,
        val inf: Int
    )

    fun extractYdrMesh(r: Rsc7Segments): Mesh3d? {
        val sys = r.sys
        if (sys.size < 0xA8) return null
        fun p(o: Int): RscPtr? = if (o + 8 <= sys.size) {
            YtdDdsCodec.ptr(BinaryUtils.i32le(sys, o), BinaryUtils.i32le(sys, o + 4))
        } else null

        fun geo(go: Int): GeoSlice? {
            if (go < 0 || go + 0x98 > sys.size) return null
            val vb = p(go + 0x18)
            val ib = p(go + 0x38)
            val ic = BinaryUtils.i32le(sys, go + 0x58)
            val vc = BinaryUtils.u16le(sys, go + 0x60)
            val sd = BinaryUtils.u16le(sys, go + 0x70)
            if (vb == null || ib == null || !vb.isSys || !ib.isSys) return null
            if (vb.offset + 0x80 > sys.size || ib.offset + 0x60 > sys.size) return null
            if (vc <= 0 || ic < 3 || ic > 800_000 || sd < 8 || sd > 256) return null
            val vo = vb.offset
            val io = ib.offset
            if (BinaryUtils.u16le(sys, vo + 8) != sd || BinaryUtils.i32le(sys, io + 8) != ic) return null
            val vd = p(vo + 0x10) ?: p(vo + 0x20) ?: p(go + 0x78) ?: return null
            val id = p(io + 0x10) ?: return null
            val inf = p(vo + 0x30)
            val vdBuf = vd.buf(r)
            val idBuf = id.buf(r)
            if (vd.offset + vc * sd > vdBuf.size || id.offset + ic * 2 > idBuf.size) return null
            return GeoSlice(
                vc, ic, sd, vdBuf, vd.offset, idBuf, id.offset,
                if (inf != null && inf.isSys) inf.offset else -1
            )
        }

        fun model(mo: Int): List<GeoSlice>? {
            if (mo < 0 || mo + 0x30 > sys.size) return null
            val ga = p(mo + 8) ?: return null
            val gc = BinaryUtils.u16le(sys, mo + 0x10)
            if (!ga.isSys || gc <= 0 || gc > 512 || ga.offset + gc * 8 > sys.size) return null
            val list = mutableListOf<GeoSlice>()
            for (i in 0 until gc) {
                val l = p(ga.offset + i * 8) ?: return null
                if (!l.isSys) return null
                val g = geo(l.offset) ?: return null
                list += g
            }
            return list
        }

        fun lod(lo: Int): List<GeoSlice>? {
            val l = p(lo) ?: return null
            if (!l.isSys || l.offset + 12 > sys.size) return null
            val a = p(l.offset) ?: return null
            val c = BinaryUtils.u16le(sys, l.offset + 8)
            if (!a.isSys || c <= 0 || c > 128 || a.offset + c * 8 > sys.size) return null
            val all = mutableListOf<GeoSlice>()
            for (m in 0 until c) {
                val ml = p(a.offset + m * 8) ?: return null
                if (!ml.isSys) return null
                all += model(ml.offset) ?: return null
            }
            return all.ifEmpty { null }
        }

        var geos: List<GeoSlice>? = null
        for (lo in intArrayOf(0x50, 0x58, 0x60, 0x68, 0xA0)) {
            geos = lod(lo)
            if (geos != null) break
        }
        if (geos == null) {
            val seen = HashSet<Int>()
            val scan = mutableListOf<GeoSlice>()
            var o = 0x40
            while (o + 0x98 <= sys.size) {
                val g = geo(o)
                if (g != null && seen.add(g.vo)) scan += g
                o += 8
            }
            if (scan.isNotEmpty()) geos = scan
        }
        if (geos == null) return null

        val verts = mutableListOf<Vec3>()
        val tris = mutableListOf<Triple<Int, Int, Int>>()
        for (g in geos) {
            val base = verts.size
            var pt = 6
            if (g.inf >= 0 && g.inf + 16 <= sys.size) {
                val fl = BinaryUtils.i32le(sys, g.inf)
                val ty = BinaryUtils.u64le(sys, g.inf + 8)
                if ((fl and 1) != 0) pt = (ty and 15L).toInt()
            }
            for (i in 0 until g.vc) {
                val o = g.vo + i * g.sd
                val v = if (pt == 2 || pt == 3) {
                    Vec3(
                        halfToFloat(BinaryUtils.u16le(g.vb, o)),
                        halfToFloat(BinaryUtils.u16le(g.vb, o + 2)),
                        halfToFloat(BinaryUtils.u16le(g.vb, o + 4))
                    )
                } else {
                    Vec3(
                        BinaryUtils.f32le(g.vb, o),
                        BinaryUtils.f32le(g.vb, o + 4),
                        BinaryUtils.f32le(g.vb, o + 8)
                    )
                }
                verts += v
            }
            var i = 0
            while (i + 2 < g.ic) {
                val a = base + BinaryUtils.u16le(g.ib, g.io + i * 2)
                val b = base + BinaryUtils.u16le(g.ib, g.io + i * 2 + 2)
                val c = base + BinaryUtils.u16le(g.ib, g.io + i * 2 + 4)
                if (a < verts.size && b < verts.size && c < verts.size) {
                    tris += Triple(a, b, c)
                }
                i += 3
            }
        }
        return if (verts.isNotEmpty() && tris.isNotEmpty()) Mesh3d(verts, tris) else null
    }

    fun embeddedTexDictOffset(r: Rsc7Segments): Int? {
        if (r.sys.size < 0x50) return null
        val sg = YtdDdsCodec.ptr(BinaryUtils.i32le(r.sys, 0x10), BinaryUtils.i32le(r.sys, 0x14)) ?: return null
        val sgBuf = sg.buf(r)
        for (o in 8..0x38 step 8) {
            if (sg.offset + o + 8 > sgBuf.size) break
            val td = YtdDdsCodec.ptr(
                BinaryUtils.i32le(sgBuf, sg.offset + o),
                BinaryUtils.i32le(sgBuf, sg.offset + o + 4)
            ) ?: continue
            val tdBuf = td.buf(r)
            if (!td.isSys || td.offset + 0x40 > tdBuf.size) continue
            val h = BinaryUtils.u16le(tdBuf, td.offset + 0x28)
            val c = BinaryUtils.u16le(tdBuf, td.offset + 0x38)
            if (c in 1..512 && h == c) {
                val list = YtdDdsCodec.texList(r, td.offset)
                if (list.isNotEmpty()) return td.offset
            }
        }
        return null
    }

    fun openBinaryDocument(name: String, kind: EntryKind, raw: ByteArray): BinDocument {
        val secs = mutableListOf<Pair<String, String>>()
        var ver: Int? = null
        var sf: Int? = null
        var gf: Int? = null
        var segs: Rsc7Segments? = null
        var ed: Int? = null
        var bd: BoundingInfo? = null
        var mesh: Mesh3d? = null
        var pay = raw

        if (kind == EntryKind.RSC && raw.size >= 16) {
            ver = BinaryUtils.i32le(raw, 4)
            sf = BinaryUtils.i32le(raw, 8)
            gf = BinaryUtils.i32le(raw, 12)
            val ss = YtdDdsCodec.flagSize(sf)
            val gs = YtdDdsCodec.flagSize(gf)
            pay = BinaryUtils.inflateRawOrPlain(raw.copyOfRange(16, raw.size))
            val sys = pay.copyOfRange(0, minOf(pay.size, ss))
            val gfx = if (ss < pay.size) pay.copyOfRange(ss, minOf(pay.size, ss + gs)) else ByteArray(0)
            segs = Rsc7Segments(sys, gfx)
            secs += "System Segment" to "%,d byte".format(ss)
            secs += "Graphics Segment" to "%,d byte".format(maxOf(0, pay.size - ss))

            if (Regex("\\.(ydr|ydd|yft)$", RegexOption.IGNORE_CASE).containsMatchIn(name) && sys.size >= 0x50) {
                val cx = BinaryUtils.f32le(sys, 0x20)
                val cy = BinaryUtils.f32le(sys, 0x24)
                val cz = BinaryUtils.f32le(sys, 0x28)
                val rd = BinaryUtils.f32le(sys, 0x2C)
                val mn = Vec3(BinaryUtils.f32le(sys, 0x30), BinaryUtils.f32le(sys, 0x34), BinaryUtils.f32le(sys, 0x38))
                val mx = Vec3(BinaryUtils.f32le(sys, 0x40), BinaryUtils.f32le(sys, 0x44), BinaryUtils.f32le(sys, 0x48))
                val rSafe = if (rd.isFinite() && rd > 0f) rd else 1f
                val okBounds = mn.x.isFinite() && mx.x.isFinite() && mx.x > mn.x && mx.y > mn.y
                bd = BoundingInfo(
                    center = Vec3(
                        if (cx.isFinite()) cx else 0f,
                        if (cy.isFinite()) cy else 0f,
                        if (cz.isFinite()) cz else 0f
                    ),
                    radius = rSafe,
                    min = if (okBounds) mn else Vec3(-rSafe, -rSafe, -rSafe),
                    max = if (okBounds) mx else Vec3(rSafe, rSafe, rSafe)
                )
                mesh = extractYdrMesh(segs)
                if (mesh != null) {
                    secs += "Mesh 3D terdeteksi" to "%,d vertex • %,d segitiga".format(mesh.vertices.size, mesh.triangles.size)
                }
                secs += "Bounding sphere" to "Radius %.2f".format(rSafe)
                ed = embeddedTexDictOffset(segs)
                if (ed != null) {
                    secs += "Tekstur embedded ditemukan" to "${YtdDdsCodec.texList(segs, ed).size} tekstur"
                }
            }
        } else if (kind == EntryKind.PSO) {
            var p = 0
            while (p + 8 <= raw.size) {
                val tg = String(raw, p, 4, StandardCharsets.US_ASCII)
                val ln = BinaryUtils.i32be(raw, p + 4)
                if (ln < 8 || p + ln > raw.size) break
                secs += "Section '$tg'" to "Offset 0x${p.toString(16)} • $ln byte"
                p += ln
            }
        }

        return BinDocument(
            name = name,
            kind = kind,
            raw = raw,
            rscVersion = ver,
            sysFlags = sf,
            gfxFlags = gf,
            segments = segs,
            embeddedDictOffset = ed,
            bounding = bd,
            mesh = mesh,
            payload = pay.copyOf(),
            sections = secs
        )
    }

    fun extractStrings(u: ByteArray, limit: Int = 1500): List<String> {
        val out = LinkedHashSet<String>()
        val sb = StringBuilder()
        for (b in u) {
            val v = b.toInt() and 0xFF
            if (v in 32..126) {
                sb.append(v.toChar())
            } else {
                if (sb.length >= 4) {
                    out += sb.toString()
                    if (out.size >= limit) break
                }
                sb.clear()
            }
        }
        if (sb.length >= 4 && out.size < limit) out += sb.toString()
        return out.toList()
    }

    fun parseObj(text: String): Mesh3d {
        val v = mutableListOf<Vec3>()
        val t = mutableListOf<Triple<Int, Int, Int>>()
        for (line in text.lineSequence()) {
            val s = line.trim()
            if (s.startsWith("v ")) {
                val p = s.split(Regex("\\s+"))
                if (p.size >= 4) {
                    v += Vec3(
                        p[1].toFloatOrNull() ?: 0f,
                        p[2].toFloatOrNull() ?: 0f,
                        p[3].toFloatOrNull() ?: 0f
                    )
                }
            } else if (s.startsWith("f ")) {
                val idxs = s.substring(2).trim().split(Regex("\\s+"))
                    .mapNotNull { tok -> tok.substringBefore('/').toIntOrNull()?.minus(1) }
                    .filter { it >= 0 }
                for (i in 1 until idxs.size - 1) {
                    t += Triple(idxs[0], idxs[i], idxs[i + 1])
                }
            }
        }
        return Mesh3d(v, t)
    }

    fun toObjText(m: Mesh3d): String = buildString {
        appendLine("# OpenIV Lite")
        for (v in m.vertices) {
            appendLine("v %.6f %.6f %.6f".format(v.x, v.y, v.z))
        }
        for (tri in m.triangles) {
            appendLine("f ${tri.first + 1} ${tri.second + 1} ${tri.third + 1}")
        }
    }

    fun rebuildRsc7Payload(doc: BinDocument): ByteArray {
        val ver = doc.rscVersion ?: return doc.payload
        val sf = doc.sysFlags ?: return doc.payload
        val gf = doc.gfxFlags ?: return doc.payload
        val c = BinaryUtils.deflateRaw(doc.payload)
        val out = ByteArray(16 + c.size)
        BinaryUtils.putU32le(out, 0, 0x37435352L)
        BinaryUtils.putU32le(out, 4, ver.toLong())
        BinaryUtils.putU32le(out, 8, sf.toLong())
        BinaryUtils.putU32le(out, 12, gf.toLong())
        System.arraycopy(c, 0, out, 16, c.size)
        return out
    }
}
