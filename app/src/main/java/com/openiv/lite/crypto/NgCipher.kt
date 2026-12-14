package com.openiv.lite.crypto

/**
 * Implementasi cipher NG (Next-Gen TFIT 17-putaran berbasis LUT) untuk arsip RPF7 GTA V.
 *
 * Struktur:
 * - 101 subkey NG (masing-masing 272 byte = 17 putaran x 4 kata uint32)
 * - 17 tabel dekripsi NG [17][16][256] uint32 (total 278.528 byte)
 * - Tabel hash LUT 256 byte untuk GTA5Hash (Jenkins-family)
 */
class NgKeySet(
    val keys: Array<IntArray>,              // [101][68]
    val tables: Array<Array<IntArray>>,     // [17][16][256]
    val lut: ByteArray = defaultLut()       // [256]
) {
    init {
        require(keys.size == NG_KEY_COUNT) { "Jumlah kunci NG harus $NG_KEY_COUNT" }
        require(keys.all { it.size == NG_KEY_WORDS }) { "Setiap kunci NG harus 272 byte" }
        require(tables.size == NG_ROUNDS) { "Jumlah putaran tabel NG harus $NG_ROUNDS" }
        require(lut.size == 256) { "LUT hash harus 256 byte" }
    }

    fun getKey(name: String, length: Long): IntArray {
        val idx = NgCipher.getNgKeyIndex(name, length, lut)
        return keys[idx]
    }

    fun getKeyByIndex(index: Int): IntArray {
        val safe = ((index % NG_KEY_COUNT) + NG_KEY_COUNT) % NG_KEY_COUNT
        return keys[safe]
    }

    companion object {
        const val NG_KEY_COUNT = 101
        const val NG_KEY_BYTES = 272
        const val NG_KEY_WORDS = 68 // 17 * 4
        const val NG_KEYS_TOTAL_BYTES = NG_KEY_COUNT * NG_KEY_BYTES // 27,472
        const val NG_ROUNDS = 17
        const val NG_TABLES_PER_ROUND = 16
        const val NG_TABLE_ENTRIES = 256
        const val NG_TABLES_TOTAL_BYTES = NG_ROUNDS * NG_TABLES_PER_ROUND * NG_TABLE_ENTRIES * 4 // 278,528

        fun fromRawBytes(
            keysBytes: ByteArray,
            tablesBytes: ByteArray,
            lutBytes: ByteArray? = null
        ): NgKeySet {
            require(keysBytes.size == NG_KEYS_TOTAL_BYTES) {
                "Ukuran ng_keys harus $NG_KEYS_TOTAL_BYTES byte (ditemukan ${keysBytes.size} byte)."
            }
            require(tablesBytes.size == NG_TABLES_TOTAL_BYTES) {
                "Ukuran ng_decrypt_tables harus $NG_TABLES_TOTAL_BYTES byte (ditemukan ${tablesBytes.size} byte)."
            }
            val keys = Array(NG_KEY_COUNT) { kIdx ->
                val base = kIdx * NG_KEY_BYTES
                IntArray(NG_KEY_WORDS) { w ->
                    readLeInt(keysBytes, base + w * 4)
                }
            }
            val tables = Array(NG_ROUNDS) { r ->
                Array(NG_TABLES_PER_ROUND) { t ->
                    val base = ((r * NG_TABLES_PER_ROUND) + t) * NG_TABLE_ENTRIES * 4
                    IntArray(NG_TABLE_ENTRIES) { e ->
                        readLeInt(tablesBytes, base + e * 4)
                    }
                }
            }
            val lut = if (lutBytes != null && lutBytes.size == 256) lutBytes.copyOf() else defaultLut()
            return NgKeySet(keys, tables, lut)
        }

        fun defaultLut(): ByteArray = ByteArray(256) { i ->
            when (i) {
                in 'A'.code..'Z'.code -> (i + 32).toByte()
                '\\'.code -> '/'.code.toByte()
                else -> i.toByte()
            }
        }

        private fun readLeInt(b: ByteArray, o: Int): Int =
            (b[o].toInt() and 0xFF) or
                ((b[o + 1].toInt() and 0xFF) shl 8) or
                ((b[o + 2].toInt() and 0xFF) shl 16) or
                ((b[o + 3].toInt() and 0xFF) shl 24)
    }
}

object NgCipher {

    fun gta5Hash(text: String, lut: ByteArray): UInt {
        var result = 0u
        for (i in text.indices) {
            val ch = text[i].code and 0xFF
            val mapped = (lut[ch].toInt() and 0xFF).toUInt()
            val temp = 1025u * (mapped + result)
            result = (temp shr 6) xor temp
        }
        val nine = 9u * result
        return 32769u * ((nine shr 11) xor nine)
    }

    fun getNgKeyIndex(name: String, length: Long, lut: ByteArray): Int {
        val hash = gta5Hash(name, lut).toLong() and 0xFFFFFFFFL
        val unsignedLen = length and 0xFFFFFFFFL
        val sum = (hash + unsignedLen + 61L) and 0xFFFFFFFFL
        return (sum % 101L).toInt()
    }

    fun decryptData(
        data: ByteArray,
        keyWords: IntArray,
        tables: Array<Array<IntArray>>
    ): ByteArray {
        val out = data.copyOf()
        val blockCount = out.size / 16
        val buf = ByteArray(16)
        for (i in 0 until blockCount) {
            val offset = i * 16
            System.arraycopy(out, offset, buf, 0, 16)
            decryptBlockInPlace(buf, keyWords, tables)
            System.arraycopy(buf, 0, out, offset, 16)
        }
        return out
    }

    fun decryptBlockInPlace(
        block: ByteArray,
        keyWords: IntArray,
        tables: Array<Array<IntArray>>
    ) {
        // Putaran 0 & 1: DecryptRoundA
        decryptRoundA(block, keyWords, 0, tables[0])
        decryptRoundA(block, keyWords, 4, tables[1])
        // Putaran 2..15: DecryptRoundB
        for (r in 2..15) {
            decryptRoundB(block, keyWords, r * 4, tables[r])
        }
        // Putaran 16: DecryptRoundA
        decryptRoundA(block, keyWords, 64, tables[16])
    }

    private fun decryptRoundA(
        b: ByteArray,
        key: IntArray,
        keyOff: Int,
        t: Array<IntArray>
    ) {
        val x1 = t[0][b[0].toInt() and 0xFF] xor
            t[1][b[1].toInt() and 0xFF] xor
            t[2][b[2].toInt() and 0xFF] xor
            t[3][b[3].toInt() and 0xFF] xor
            key[keyOff]
        val x2 = t[4][b[4].toInt() and 0xFF] xor
            t[5][b[5].toInt() and 0xFF] xor
            t[6][b[6].toInt() and 0xFF] xor
            t[7][b[7].toInt() and 0xFF] xor
            key[keyOff + 1]
        val x3 = t[8][b[8].toInt() and 0xFF] xor
            t[9][b[9].toInt() and 0xFF] xor
            t[10][b[10].toInt() and 0xFF] xor
            t[11][b[11].toInt() and 0xFF] xor
            key[keyOff + 2]
        val x4 = t[12][b[12].toInt() and 0xFF] xor
            t[13][b[13].toInt() and 0xFF] xor
            t[14][b[14].toInt() and 0xFF] xor
            t[15][b[15].toInt() and 0xFF] xor
            key[keyOff + 3]

        writeLeInt(b, 0, x1)
        writeLeInt(b, 4, x2)
        writeLeInt(b, 8, x3)
        writeLeInt(b, 12, x4)
    }

    private fun decryptRoundB(
        b: ByteArray,
        key: IntArray,
        keyOff: Int,
        t: Array<IntArray>
    ) {
        val x1 = t[0][b[0].toInt() and 0xFF] xor
            t[7][b[7].toInt() and 0xFF] xor
            t[10][b[10].toInt() and 0xFF] xor
            t[13][b[13].toInt() and 0xFF] xor
            key[keyOff]
        val x2 = t[1][b[1].toInt() and 0xFF] xor
            t[4][b[4].toInt() and 0xFF] xor
            t[11][b[11].toInt() and 0xFF] xor
            t[14][b[14].toInt() and 0xFF] xor
            key[keyOff + 1]
        val x3 = t[2][b[2].toInt() and 0xFF] xor
            t[5][b[5].toInt() and 0xFF] xor
            t[8][b[8].toInt() and 0xFF] xor
            t[15][b[15].toInt() and 0xFF] xor
            key[keyOff + 2]
        val x4 = t[3][b[3].toInt() and 0xFF] xor
            t[6][b[6].toInt() and 0xFF] xor
            t[9][b[9].toInt() and 0xFF] xor
            t[12][b[12].toInt() and 0xFF] xor
            key[keyOff + 3]

        writeLeInt(b, 0, x1)
        writeLeInt(b, 4, x2)
        writeLeInt(b, 8, x3)
        writeLeInt(b, 12, x4)
    }

    private fun writeLeInt(b: ByteArray, o: Int, v: Int) {
        b[o] = (v and 0xFF).toByte()
        b[o + 1] = ((v ushr 8) and 0xFF).toByte()
        b[o + 2] = ((v ushr 16) and 0xFF).toByte()
        b[o + 3] = ((v ushr 24) and 0xFF).toByte()
    }
}
