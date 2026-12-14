package com.openiv.lite.crypto

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipInputStream
import kotlin.math.abs

data class KeyStatus(
    val hasAesKey: Boolean = false,
    val aesKeyLengthBits: Int = 0,
    val aesFingerprint: String = "",
    val aesRounds: Int = 16,
    val hasNgKeys: Boolean = false,
    val hasNgTables: Boolean = false,
    val hasCustomLut: Boolean = false
) {
    val isNgReady: Boolean get() = hasNgKeys && hasNgTables
}

@Serializable
data class JsonKeyBundle(
    val aesKey: String? = null,
    val ngKeys: String? = null,
    val ngDecryptTables: String? = null,
    val lut: String? = null,
    val aesRounds: Int? = null
)

/**
 * Mengelola kunci dekripsi AES & NG secara persisten di penyimpanan privat aplikasi,
 * termasuk impor dari hex/bin, JSON bundle, ZIP keypack, dan CodeWalker magic.dat.
 */
class KeyStoreManager(private val context: Context) {

    private val keysDir = File(context.filesDir, "keys").apply { mkdirs() }
    private val aesFile = File(keysDir, "pc_aes_key.bin")
    private val ngKeysFile = File(keysDir, "pc_ng_keys.bin")
    private val ngTablesFile = File(keysDir, "pc_ng_decrypt_tables.bin")
    private val lutFile = File(keysDir, "pc_lut.bin")
    private val prefs = context.getSharedPreferences("openiv_crypto_prefs", Context.MODE_PRIVATE)

    @Volatile
    var aesKey: ByteArray? = null
        private set

    @Volatile
    var ngKeySet: NgKeySet? = null
        private set

    @Volatile
    var aesRounds: Int = 16
        private set

    private val _status = MutableStateFlow(KeyStatus())
    val status: StateFlow<KeyStatus> = _status.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true }

    fun loadFromDisk() {
        aesRounds = prefs.getInt("aes_rounds", 16).coerceIn(1, 32)
        aesKey = if (aesFile.isFile) aesFile.readBytes().takeIf { it.size == 16 || it.size == 24 || it.size == 32 } else null
        ngKeySet = try {
            if (ngKeysFile.isFile && ngTablesFile.isFile) {
                val k = ngKeysFile.readBytes()
                val t = ngTablesFile.readBytes()
                val l = if (lutFile.isFile) lutFile.readBytes() else null
                NgKeySet.fromRawBytes(k, t, l)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
        publishStatus()
    }

    fun setAesRounds(rounds: Int) {
        aesRounds = rounds.coerceIn(1, 32)
        prefs.edit().putInt("aes_rounds", aesRounds).apply()
        publishStatus()
    }

    fun importAesKeyText(input: String): Result<String> = runCatching {
        val parsed = AesCipher.parseKeyInput(input)
            ?: error("Format kunci AES tidak valid. Masukkan 64 karakter hex (256-bit) atau Base64.")
        saveAesKey(parsed)
        "Kunci AES (${parsed.size * 8}-bit) tersimpan. SHA-1: ${AesCipher.sha1Hex(parsed).take(12)}..."
    }

    fun importBytesAuto(fileName: String, bytes: ByteArray): Result<String> = runCatching {
        val lower = fileName.lowercase()
        val isZipMagic = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()
        when {
            lower.endsWith(".zip") || isZipMagic -> {
                return importZipBundle(bytes)
            }
            lower.endsWith(".json") -> {
                val bundle = json.decodeFromString<JsonKeyBundle>(bytes.decodeToString())
                return importJsonBundle(bundle)
            }
            bytes.size == 32 || bytes.size == 16 -> {
                saveAesKey(bytes)
                "Kunci AES (${bytes.size * 8}-bit) dari $fileName tersimpan. SHA-1: ${AesCipher.sha1Hex(bytes).take(12).uppercase()}..."
            }
            bytes.size == NgKeySet.NG_KEYS_TOTAL_BYTES -> {
                saveNgParts(keysBytes = bytes)
                "101 kunci NG (27.472 byte) tersimpan. ${if (ngTablesFile.isFile) "Sistem NG aktif." else "Sekarang impor ng_decrypt_tables (278.528 byte)."}"
            }
            bytes.size == NgKeySet.NG_TABLES_TOTAL_BYTES -> {
                saveNgParts(tablesBytes = bytes)
                "Tabel dekripsi NG (278.528 byte) tersimpan. ${if (ngKeysFile.isFile) "Sistem NG aktif." else "Sekarang impor ng_keys (27.472 byte)."}"
            }
            bytes.size == 256 -> {
                saveNgParts(lutBytes = bytes)
                "Hash LUT (256 byte) tersimpan."
            }
            bytes.size == NgKeySet.NG_KEYS_TOTAL_BYTES + NgKeySet.NG_TABLES_TOTAL_BYTES -> {
                val k = bytes.copyOfRange(0, NgKeySet.NG_KEYS_TOTAL_BYTES)
                val t = bytes.copyOfRange(NgKeySet.NG_KEYS_TOTAL_BYTES, bytes.size)
                saveNgParts(keysBytes = k, tablesBytes = t)
                "Paket kunci + tabel NG (306.000 byte) aktif!"
            }
            bytes.size == 32 + NgKeySet.NG_KEYS_TOTAL_BYTES + NgKeySet.NG_TABLES_TOTAL_BYTES -> {
                val a = bytes.copyOfRange(0, 32)
                val k = bytes.copyOfRange(32, 32 + NgKeySet.NG_KEYS_TOTAL_BYTES)
                val t = bytes.copyOfRange(32 + NgKeySet.NG_KEYS_TOTAL_BYTES, bytes.size)
                saveAesKey(a)
                saveNgParts(keysBytes = k, tablesBytes = t)
                "Kunci AES-256 + paket kunci & tabel NG aktif!"
            }
            bytes.size in 306256..306336 -> {
                unpackRawPayload(bytes)
            }
            else -> {
                // Cek apakah file teks (.txt / .dat / lainnya) berisi JSON atau hex/Base64 AES
                if (bytes.size <= 16384) {
                    val txt = runCatching { bytes.decodeToString().trim() }.getOrNull()
                    if (!txt.isNullOrEmpty()) {
                        if (txt.startsWith("{")) {
                            val bundle = json.decodeFromString<JsonKeyBundle>(txt)
                            return importJsonBundle(bundle)
                        }
                        val hexParsed = AesCipher.parseKeyInput(txt)
                        if (hexParsed != null) {
                            saveAesKey(hexParsed)
                            return@runCatching "Kunci AES (${hexParsed.size * 8}-bit) dari $fileName tersimpan."
                        }
                        val hexToken = Regex("(?:0x)?([0-9a-fA-F]{64})").find(txt)?.groupValues?.getOrNull(1)
                        if (hexToken != null) {
                            val parsedToken = AesCipher.parseKeyInput(hexToken)
                            if (parsedToken != null) {
                                saveAesKey(parsedToken)
                                return@runCatching "Kunci AES (256-bit) diekstrak dari teks $fileName."
                            }
                        }
                    }
                }
                if (lower == "magic.dat" || lower.endsWith(".dat")) {
                    return importMagicDat(bytes)
                }
                error("Ukuran/format file tidak dikenali (${bytes.size} byte). Gunakan kunci AES (32 B / hex), ng_keys (27.472 B), ng_decrypt_tables (278.528 B), magic.dat, JSON, atau ZIP.")
            }
        }
    }

    fun importJsonBundle(bundle: JsonKeyBundle): Result<String> = runCatching {
        val loaded = mutableListOf<String>()
        bundle.aesRounds?.let { setAesRounds(it) }
        bundle.aesKey?.let {
            val k = decodeFlexible(it)
            require(k.size == 16 || k.size == 24 || k.size == 32) { "Panjang aesKey JSON tidak valid." }
            saveAesKey(k)
            loaded += "AES"
        }
        val ngK = bundle.ngKeys?.let { decodeFlexible(it) }
        val ngT = bundle.ngDecryptTables?.let { decodeFlexible(it) }
        val lut = bundle.lut?.let { decodeFlexible(it) }
        if (ngK != null || ngT != null || lut != null) {
            saveNgParts(keysBytes = ngK, tablesBytes = ngT, lutBytes = lut)
            if (ngK != null) loaded += "NG Keys"
            if (ngT != null) loaded += "NG Tables"
            if (lut != null) loaded += "LUT"
        }
        require(loaded.isNotEmpty()) { "JSON tidak berisi kunci AES atau NG yang valid." }
        "Berhasil mengimpor: ${loaded.joinToString(", ")}."
    }

    fun importZipBundle(zipBytes: ByteArray): Result<String> = runCatching {
        var foundAes: ByteArray? = null
        var foundNgKeys: ByteArray? = null
        var foundNgTables: ByteArray? = null
        var foundLut: ByteArray? = null
        var foundMagic: ByteArray? = null
        var foundJson: ByteArray? = null

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name.substringAfterLast('/').lowercase()
                    val data = zis.readBytes()
                    when {
                        name == "magic.dat" -> foundMagic = data
                        name.endsWith(".json") -> foundJson = data
                        data.size == 32 || name.contains("aes") && (data.size == 16 || data.size == 32) -> foundAes = data
                        data.size == NgKeySet.NG_KEYS_TOTAL_BYTES -> foundNgKeys = data
                        data.size == NgKeySet.NG_TABLES_TOTAL_BYTES -> foundNgTables = data
                        data.size == 256 && name.contains("lut") -> foundLut = data
                    }
                }
                entry = zis.nextEntry
            }
        }

        val items = mutableListOf<String>()
        foundAes?.let { saveAesKey(it); items += "AES" }
        foundJson?.let {
            val res = importJsonBundle(json.decodeFromString<JsonKeyBundle>(it.decodeToString()))
            if (res.isSuccess) items += "JSON"
        }
        if (foundNgKeys != null || foundNgTables != null || foundLut != null) {
            saveNgParts(foundNgKeys, foundNgTables, foundLut)
            if (foundNgKeys != null) items += "NG Keys"
            if (foundNgTables != null) items += "NG Tables"
            if (foundLut != null) items += "LUT"
        }
        foundMagic?.let {
            importMagicDat(it).getOrThrow()
            items += "magic.dat"
        }
        require(items.isNotEmpty()) { "ZIP tidak berisi file kunci AES/NG yang dikenali." }
        "Berhasil memuat dari ZIP: ${items.joinToString(", ")}."
    }

    /**
     * Membongkar file CodeWalker magic.dat.
     * Format standar CodeWalker:
     * 1. Unmask 4 stream DotNetRandom(JenkHash(PC_AES_KEY)) dengan pengurangan byte
     * 2. AES-256-ECB decrypt (menggunakan PC_AES_KEY)
     * 3. Raw Deflate inflate -> ~306 KB payload (PC_LUT / PC_NG_KEYS / PC_NG_DECRYPT_TABLES)
     */
    fun importMagicDat(raw: ByteArray): Result<String> = runCatching {
        if (raw.size in 306256..306336) {
            return@runCatching unpackRawPayload(raw)
        }
        val aes = aesKey ?: error(
            "File .dat ini tampak terenkripsi (seperti magic.dat, ukuran ${raw.size} byte). " +
                "Impor kunci AES 256-bit (hex / gtav_aes_key.dat) terlebih dahulu untuk membukanya."
        )
        val candidates = mutableListOf<ByteArray>()

        // Jalur utama CodeWalker: unmask 4 stream DotNetRandom(JenkHash(aes)) -> AES-ECB -> rawInflate
        val jenkSeed = jenkHashRaw(aes)
        for (rounds in listOf(1, aesRounds).distinct()) {
            runCatching {
                val unmasked = unmaskCodeWalkerMagic(raw, jenkSeed)
                val dec = AesCipher.decryptAesEcb(unmasked, aes, rounds = rounds)
                candidates += rawInflate(dec)
            }
            runCatching {
                val dec = AesCipher.decryptAesEcb(raw, aes, rounds = rounds)
                val inf = rawInflate(dec)
                candidates += inf
                candidates += unmaskCodeWalkerMagic(inf, jenkSeed)
            }
        }

        // Jalur cadangan (variasi XOR DotNetRandom)
        val seed31 = dotnetByteArrayHashSeed(aes)
        for (s in listOf(jenkSeed, seed31).distinct()) {
            runCatching {
                val xored = xorWithDotNetRandom(raw, s)
                val dec = AesCipher.decryptAesEcb(xored, aes, rounds = 1)
                candidates += dec
                candidates += rawInflate(dec)
            }
            runCatching {
                val inf = rawInflate(raw)
                val dec = AesCipher.decryptAesEcb(inf, aes, rounds = 1)
                candidates += dec
                candidates += xorWithDotNetRandom(dec, s)
            }
        }

        val valid = candidates.firstOrNull { it.size >= 306256 }
            ?: error("Gagal membongkar magic.dat. Pastikan kunci AES (PC_AES_KEY) cocok dengan file .dat ini.")
        unpackRawPayload(valid)
    }

    /**
     * Memindai file executable (GTA5.exe / GTA5_Enhanced.exe) untuk menemukan PC_LUT (tabel lowercase 256 byte)
     * dan blok tabel/kunci NG yang berdekatan jika tidak terenkripsi.
     */
    suspend fun scanExecutable(
        inputStreamProvider: () -> InputStream?,
        onProgress: (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = inputStreamProvider() ?: error("Gagal membuka file executable.")
            onProgress("Membaca executable untuk memindai LUT & tabel NG...")
            val defaultLut = NgKeySet.defaultLut()
            // Di GTA5.exe, PC_LUT memiliki pola karakteristik 'A'..'Z' -> 'a'..'z' di offset 65..90
            val chunkSize = 4 * 1024 * 1024
            val overlap = 320 * 1024
            var buf = ByteArray(0)
            var foundLut: ByteArray? = null
            var totalRead = 0L

            stream.use { input ->
                val readBuf = ByteArray(chunkSize)
                while (true) {
                    val n = input.read(readBuf)
                    if (n <= 0) break
                    totalRead += n
                    onProgress("Memindai ${(totalRead / (1024 * 1024))} MB...")
                    val combined = ByteArray(buf.size + n)
                    System.arraycopy(buf, 0, combined, 0, buf.size)
                    System.arraycopy(readBuf, 0, combined, buf.size, n)

                    val idx = findSubarray(combined, defaultLut, 65, 26)
                    if (idx >= 65 && idx - 65 + 256 <= combined.size) {
                        val cand = combined.copyOfRange(idx - 65, idx - 65 + 256)
                        if (cand[0].toInt() == 0 && cand['a'.code] == 'a'.code.toByte()) {
                            foundLut = cand
                            break
                        }
                    }
                    buf = if (combined.size > overlap) {
                        combined.copyOfRange(combined.size - overlap, combined.size)
                    } else {
                        combined
                    }
                }
            }

            if (foundLut != null) {
                saveNgParts(lutBytes = foundLut)
                "Hash LUT (256 byte) terdeteksi dari executable! Untuk kunci AES & tabel NG lengkap, impor juga magic.dat / keys.json / ng_keys & ng_decrypt_tables."
            } else {
                error("Pola LUT tidak ditemukan di executable (GTA5.exe mungkin diproteksi/dikompresi). Gunakan impor magic.dat, keys.json, atau file .bin kunci.")
            }
        }
    }

    fun clearAllKeys() {
        aesFile.delete()
        ngKeysFile.delete()
        ngTablesFile.delete()
        lutFile.delete()
        aesKey = null
        ngKeySet = null
        publishStatus()
    }

    private fun unpackRawPayload(payload: ByteArray): String {
        val kLen = NgKeySet.NG_KEYS_TOTAL_BYTES
        val tLen = NgKeySet.NG_TABLES_TOTAL_BYTES

        fun hasLutAt(off: Int): Boolean =
            off + 256 <= payload.size &&
                payload[off + 'A'.code].toInt() == 'a'.code &&
                payload[off + 'Z'.code].toInt() == 'z'.code

        var extractedAes: ByteArray? = null
        val lut: ByteArray
        val keys: ByteArray
        val tables: ByteArray

        when {
            hasLutAt(32) && 32 + 256 + kLen + tLen <= payload.size -> {
                extractedAes = payload.copyOfRange(0, 32)
                lut = payload.copyOfRange(32, 32 + 256)
                keys = payload.copyOfRange(32 + 256, 32 + 256 + kLen)
                tables = payload.copyOfRange(32 + 256 + kLen, 32 + 256 + kLen + tLen)
            }
            hasLutAt(16) && 16 + 256 + kLen + tLen <= payload.size -> {
                lut = payload.copyOfRange(16, 16 + 256)
                keys = payload.copyOfRange(16 + 256, 16 + 256 + kLen)
                tables = payload.copyOfRange(16 + 256 + kLen, 16 + 256 + kLen + tLen)
            }
            hasLutAt(0) && 256 + kLen + tLen <= payload.size -> {
                lut = payload.copyOfRange(0, 256)
                keys = payload.copyOfRange(256, 256 + kLen)
                tables = payload.copyOfRange(256 + kLen, 256 + kLen + tLen)
            }
            payload.size >= 32 + kLen + tLen + 256 && hasLutAt(32 + kLen + tLen) -> {
                extractedAes = payload.copyOfRange(0, 32)
                keys = payload.copyOfRange(32, 32 + kLen)
                tables = payload.copyOfRange(32 + kLen, 32 + kLen + tLen)
                lut = payload.copyOfRange(32 + kLen + tLen, 32 + kLen + tLen + 256)
            }
            else -> {
                val baseOff = if (payload.size >= 306272) 16 else 0
                keys = payload.copyOfRange(baseOff, baseOff + kLen)
                tables = payload.copyOfRange(baseOff + kLen, baseOff + kLen + tLen)
                lut = if (baseOff + kLen + tLen + 256 <= payload.size) {
                    payload.copyOfRange(baseOff + kLen + tLen, baseOff + kLen + tLen + 256)
                } else {
                    NgKeySet.defaultLut()
                }
            }
        }
        extractedAes?.let { saveAesKey(it) }
        saveNgParts(keysBytes = keys, tablesBytes = tables, lutBytes = lut)
        return if (extractedAes != null) {
            "Berhasil membongkar AES-256 + 101 kunci NG + tabel dekripsi!"
        } else {
            "Berhasil membongkar & mengaktifkan 101 kunci NG + tabel dekripsi (306 KB)!"
        }
    }

    private fun saveAesKey(bytes: ByteArray) {
        aesFile.writeBytes(bytes)
        aesKey = bytes.copyOf()
        publishStatus()
    }

    private fun saveNgParts(
        keysBytes: ByteArray? = null,
        tablesBytes: ByteArray? = null,
        lutBytes: ByteArray? = null
    ) {
        keysBytes?.let {
            require(it.size == NgKeySet.NG_KEYS_TOTAL_BYTES) {
                "Ukuran ng_keys harus ${NgKeySet.NG_KEYS_TOTAL_BYTES} byte."
            }
            ngKeysFile.writeBytes(it)
        }
        tablesBytes?.let {
            require(it.size == NgKeySet.NG_TABLES_TOTAL_BYTES) {
                "Ukuran ng_decrypt_tables harus ${NgKeySet.NG_TABLES_TOTAL_BYTES} byte."
            }
            ngTablesFile.writeBytes(it)
        }
        lutBytes?.let {
            require(it.size == 256) { "Ukuran LUT harus 256 byte." }
            lutFile.writeBytes(it)
        }
        if (ngKeysFile.isFile && ngTablesFile.isFile) {
            val l = if (lutFile.isFile) lutFile.readBytes() else null
            ngKeySet = NgKeySet.fromRawBytes(ngKeysFile.readBytes(), ngTablesFile.readBytes(), l)
        }
        publishStatus()
    }

    private fun publishStatus() {
        val aes = aesKey
        _status.value = KeyStatus(
            hasAesKey = aes != null,
            aesKeyLengthBits = (aes?.size ?: 0) * 8,
            aesFingerprint = aes?.let { AesCipher.sha1Hex(it).take(12).uppercase() } ?: "",
            aesRounds = aesRounds,
            hasNgKeys = ngKeysFile.isFile,
            hasNgTables = ngTablesFile.isFile,
            hasCustomLut = lutFile.isFile
        )
    }

    private fun decodeFlexible(s: String): ByteArray {
        val clean = s.trim()
        if (clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } && clean.length % 2 == 0) {
            return ByteArray(clean.length / 2) { idx ->
                clean.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        }
        return Base64.decode(clean, Base64.DEFAULT)
    }

    private fun rawInflate(data: ByteArray): ByteArray {
        val inflater = Inflater(true)
        return try {
            InflaterInputStream(ByteArrayInputStream(data), inflater).use { it.readBytes() }
        } finally {
            inflater.end()
        }
    }

    private fun jenkHashRaw(data: ByteArray): Int {
        var h = 0u
        for (b in data) {
            h += (b.toInt() and 0xFF).toUInt()
            h += (h shl 10)
            h = h xor (h shr 6)
        }
        h += (h shl 3)
        h = h xor (h shr 11)
        h += (h shl 15)
        return h.toInt()
    }

    private fun unmaskCodeWalkerMagic(data: ByteArray, seed: Int): ByteArray {
        val rng = DotNetRandom(seed)
        val rb1 = ByteArray(data.size)
        val rb2 = ByteArray(data.size)
        val rb3 = ByteArray(data.size)
        val rb4 = ByteArray(data.size)
        rng.nextBytes(rb1)
        rng.nextBytes(rb2)
        rng.nextBytes(rb3)
        rng.nextBytes(rb4)
        return ByteArray(data.size) { i ->
            val v = (data[i].toInt() and 0xFF) -
                (rb1[i].toInt() and 0xFF) -
                (rb2[i].toInt() and 0xFF) -
                (rb3[i].toInt() and 0xFF) -
                (rb4[i].toInt() and 0xFF)
            (v and 0xFF).toByte()
        }
    }

    private fun dotnetByteArrayHashSeed(data: ByteArray): Int {
        var h = 0
        for (b in data) {
            h = (h * 31) + (b.toInt() and 0xFF)
        }
        return h
    }

    private fun xorWithDotNetRandom(data: ByteArray, seed: Int): ByteArray {
        val rng = DotNetRandom(seed)
        val out = ByteArray(data.size)
        val rnd = ByteArray(data.size)
        rng.nextBytes(rnd)
        for (i in data.indices) {
            out[i] = (data[i].toInt() xor rnd[i].toInt()).toByte()
        }
        return out
    }

    private fun findSubarray(haystack: ByteArray, needle: ByteArray, needleStart: Int, needleLen: Int): Int {
        outer@ for (i in 0..(haystack.size - needleLen)) {
            for (j in 0 until needleLen) {
                if (haystack[i + j] != needle[needleStart + j]) continue@outer
            }
            return i
        }
        return -1
    }

    /** Implementasi kompatibel .NET System.Random (Knuth subtractive generator). */
    private class DotNetRandom(seed: Int) {
        private val seedArray = IntArray(56)
        private var inext = 0
        private var inextp = 21

        init {
            val subtraction = if (seed == Int.MIN_VALUE) Int.MAX_VALUE else abs(seed)
            var mj = 161803398 - subtraction
            seedArray[55] = mj
            var mk = 1
            for (i in 1 until 55) {
                val ii = (21 * i) % 55
                seedArray[ii] = mk
                mk = mj - mk
                if (mk < 0) mk += Int.MAX_VALUE
                mj = seedArray[ii]
            }
            for (k in 1..4) {
                for (i in 1..55) {
                    seedArray[i] -= seedArray[1 + (i + 30) % 55]
                    if (seedArray[i] < 0) seedArray[i] += Int.MAX_VALUE
                }
            }
        }

        private fun internalSample(): Int {
            var locINext = inext + 1
            var locINextp = inextp + 1
            if (locINext >= 56) locINext = 1
            if (locINextp >= 56) locINextp = 1
            var retVal = seedArray[locINext] - seedArray[locINextp]
            if (retVal == Int.MAX_VALUE) retVal--
            if (retVal < 0) retVal += Int.MAX_VALUE
            seedArray[locINext] = retVal
            inext = locINext
            inextp = locINextp
            return retVal
        }

        fun nextBytes(buffer: ByteArray) {
            for (i in buffer.indices) {
                buffer[i] = (internalSample() % 256).toByte()
            }
        }
    }
}
