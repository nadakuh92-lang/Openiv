package com.openiv.lite.core

import com.openiv.lite.crypto.AesCipher
import com.openiv.lite.crypto.KeyStoreManager
import com.openiv.lite.crypto.NgCipher
import com.openiv.lite.crypto.NgKeySet
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

enum class RpfEncryption(val tag: Int, val label: String) {
    NONE(0x00000000, "NONE"),
    OPEN(0x4E45504F, "OPEN"),
    AES(0x0FFFFFF9, "AES"),
    NG(0x0FEFFFFF, "NG");

    companion object {
        fun fromTag(tag: Int): RpfEncryption = when (tag) {
            0x00000000 -> NONE
            0x4E45504F -> OPEN
            0x0FFFFFF9 -> AES
            0x0FEFFFFF -> NG
            else -> NG // Tag NG varian lainnya diperlakukan sebagai NG
        }
    }
}

sealed interface RpfEntry {
    var name: String

    class Directory(
        override var name: String,
        var entryIndex: Int = 0,
        var entryCount: Int = 0,
        val children: MutableList<RpfEntry> = mutableListOf()
    ) : RpfEntry

    class Binary(
        override var name: String,
        var compressedSize: Int,
        var uncompressedSize: Int,
        var offsetBlocks: Int,
        var isEncrypted: Boolean,
        var flags: Int
    ) : RpfEntry

    class Resource(
        override var name: String,
        var fileSize: Int,
        var offsetBlocks: Int,
        var systemFlags: Int,
        var graphicsFlags: Int
    ) : RpfEntry
}

class RpfArchive(
    val name: String,
    val source: ByteSource,
    val encryption: RpfEncryption,
    val rawTag: Int,
    val root: RpfEntry.Directory,
    val ngTocKeyIndex: Int = -1
)

class RpfLayer(
    val archive: RpfArchive,
    val dirStack: MutableList<RpfEntry.Directory> = mutableListOf(),
    val modified: MutableMap<RpfEntry, ByteArray> = mutableMapOf(),
    val modifiedFiles: MutableMap<RpfEntry, File> = mutableMapOf(),
    val tempFiles: MutableList<File> = mutableListOf(),
    val parentEntry: RpfEntry? = null,
    val fileHandle: File? = null
) {
    val currentDir: RpfEntry.Directory
        get() = dirStack.lastOrNull() ?: archive.root

    fun cleanupTempFiles() {
        tempFiles.forEach { runCatching { it.delete() } }
        tempFiles.clear()
    }
}

class RpfEncryptionException(
    val encryption: RpfEncryption,
    message: String
) : IllegalStateException(message)

object Rpf7Engine {

    private const val MAGIC_RPF7 = 0x52504637
    private const val MAGIC_RSC7 = 0x37435352

    fun createEmpty(name: String, encryption: RpfEncryption = RpfEncryption.OPEN): RpfArchive =
        RpfArchive(
            name = name,
            source = MemoryByteSource(ByteArray(0)),
            encryption = encryption,
            rawTag = encryption.tag,
            root = RpfEntry.Directory("root")
        )

    fun parseRpf(
        source: ByteSource,
        name: String,
        keyStore: KeyStoreManager? = null
    ): RpfArchive {
        if (source.size < 16L) throw IllegalArgumentException("File terlalu kecil untuk RPF7.")
        val hdr = source.readSlice(0L, 16)
        if (BinaryUtils.i32le(hdr, 0) != MAGIC_RPF7) {
            throw IllegalArgumentException("Bukan file RPF7 (GTA V) yang valid.")
        }
        val entryCount = BinaryUtils.i32le(hdr, 4)
        val namesLength = BinaryUtils.i32le(hdr, 8)
        val rawTag = BinaryUtils.i32le(hdr, 12)
        if (entryCount <= 0 || entryCount > 2_000_000 || namesLength < 0 || namesLength > 64_000_000) {
            throw IllegalStateException("Header RPF7 korup (entri=$entryCount, names=$namesLength).")
        }

        val enc = RpfEncryption.fromTag(rawTag)
        val tocBytesLen = entryCount * 16
        val rawToc = source.readSlice(16L, tocBytesLen)
        val rawNames = source.readSlice(16L + tocBytesLen.toLong(), namesLength)
        if (rawToc.size < tocBytesLen || rawNames.size < namesLength) {
            throw IllegalStateException("TOC / tabel nama RPF7 tidak lengkap.")
        }

        var toc = rawToc
        var names = rawNames
        var discoveredNgIdx = -1

        when (enc) {
            RpfEncryption.NONE, RpfEncryption.OPEN -> Unit
            RpfEncryption.AES -> {
                val aesKey = keyStore?.aesKey ?: throw RpfEncryptionException(
                    RpfEncryption.AES,
                    "Arsip terenkripsi AES (0x0FFFFFF9). Impor Kunci AES terlebih dahulu di menu Kunci AES/NG."
                )
                val preferredRounds = keyStore.aesRounds
                val decTocPreferred = AesCipher.decryptAesEcb(rawToc, aesKey, preferredRounds)
                if (isValidToc(decTocPreferred, entryCount, namesLength)) {
                    toc = decTocPreferred
                    names = AesCipher.decryptAesEcb(rawNames, aesKey, preferredRounds)
                } else {
                    val altRounds = if (preferredRounds == 16) 1 else 16
                    val decTocAlt = AesCipher.decryptAesEcb(rawToc, aesKey, altRounds)
                    if (isValidToc(decTocAlt, entryCount, namesLength)) {
                        toc = decTocAlt
                        names = AesCipher.decryptAesEcb(rawNames, aesKey, altRounds)
                    } else {
                        throw RpfEncryptionException(
                            RpfEncryption.AES,
                            "Dekripsi AES gagal (kunci AES tidak cocok dengan arsip ini)."
                        )
                    }
                }
            }
            RpfEncryption.NG -> {
                val ng = keyStore?.ngKeySet ?: throw RpfEncryptionException(
                    RpfEncryption.NG,
                    "Arsip terenkripsi NG (0x0FEFFFFF). Impor Kunci & Tabel NG (magic.dat / ng_keys + ng_decrypt_tables) di menu Kunci AES/NG."
                )
                // 1. Coba kunci NG berdasarkan nama arsip & ukuran file
                val primaryIdx = NgCipher.getNgKeyIndex(name, source.size, ng.lut)
                val primaryToc = NgCipher.decryptData(rawToc, ng.getKeyByIndex(primaryIdx), ng.tables)
                if (isValidToc(primaryToc, entryCount, namesLength)) {
                    toc = primaryToc
                    names = NgCipher.decryptData(rawNames, ng.getKeyByIndex(primaryIdx), ng.tables)
                    discoveredNgIdx = primaryIdx
                } else {
                    // 2. Jika file RPF pernah diganti namanya di HP, pindai seluruh 101 kunci NG untuk TOC
                    var matched = false
                    for (idx in 0 until NgKeySet.NG_KEY_COUNT) {
                        if (idx == primaryIdx) continue
                        val candToc = NgCipher.decryptData(rawToc, ng.getKeyByIndex(idx), ng.tables)
                        if (isValidToc(candToc, entryCount, namesLength)) {
                            toc = candToc
                            names = NgCipher.decryptData(rawNames, ng.getKeyByIndex(idx), ng.tables)
                            discoveredNgIdx = idx
                            matched = true
                            break
                        }
                    }
                    if (!matched) {
                        throw RpfEncryptionException(
                            RpfEncryption.NG,
                            "Dekripsi NG gagal. Kunci/tabel NG tidak cocok dengan arsip ini."
                        )
                    }
                }
            }
        }

        val entries = ArrayList<RpfEntry>(entryCount)
        for (i in 0 until entryCount) {
            val o = i * 16
            val w0 = BinaryUtils.i32le(toc, o)
            val w1 = BinaryUtils.i32le(toc, o + 4)
            val w2 = BinaryUtils.i32le(toc, o + 8)
            val w3 = BinaryUtils.i32le(toc, o + 12)
            if (w1 == 0x7FFFFF00) {
                val dName = BinaryUtils.cstr(names, w0).ifEmpty { if (i == 0) "root" else "dir$i" }
                entries += RpfEntry.Directory(dName, w2, w3)
            } else {
                val nameOff = (toc[o].toInt() and 0xFF) or ((toc[o + 1].toInt() and 0xFF) shl 8)
                val sz = (toc[o + 2].toInt() and 0xFF) or
                    ((toc[o + 3].toInt() and 0xFF) shl 8) or
                    ((toc[o + 4].toInt() and 0xFF) shl 16)
                val ob = (toc[o + 5].toInt() and 0xFF) or
                    ((toc[o + 6].toInt() and 0xFF) shl 8) or
                    ((toc[o + 7].toInt() and 0xFF) shl 16)
                val nm = BinaryUtils.cstr(names, nameOff).ifEmpty { "entry_$i" }
                if ((w1 ushr 31) == 0) {
                    entries += RpfEntry.Binary(
                        name = nm,
                        compressedSize = sz,
                        uncompressedSize = w2,
                        offsetBlocks = ob,
                        isEncrypted = w3 == 1,
                        flags = w3
                    )
                } else {
                    entries += RpfEntry.Resource(
                        name = nm,
                        fileSize = sz,
                        offsetBlocks = ob and 0x7FFFFF,
                        systemFlags = w2,
                        graphicsFlags = w3
                    )
                }
            }
        }

        val root = entries[0] as? RpfEntry.Directory
            ?: throw IllegalStateException("Entri root RPF7 tidak valid.")

        fun buildTree(dir: RpfEntry.Directory) {
            val end = minOf(entries.size, dir.entryIndex + dir.entryCount)
            for (idx in dir.entryIndex until end) {
                val child = entries[idx]
                dir.children += child
                if (child is RpfEntry.Directory) buildTree(child)
            }
        }
        buildTree(root)

        return RpfArchive(
            name = name,
            source = source,
            encryption = enc,
            rawTag = rawTag,
            root = root,
            ngTocKeyIndex = discoveredNgIdx
        )
    }

    private fun isValidToc(toc: ByteArray, entryCount: Int, namesLength: Int): Boolean {
        if (toc.size < 16) return false
        val w0 = BinaryUtils.i32le(toc, 0)
        val w1 = BinaryUtils.i32le(toc, 4)
        val w2 = BinaryUtils.i32le(toc, 8)
        val w3 = BinaryUtils.i32le(toc, 12)
        return w1 == 0x7FFFFF00 && w0 in 0 until maxOf(1, namesLength) && w2 in 0..entryCount && w3 in 0..entryCount
    }

    fun readEntryBytes(
        layer: RpfLayer,
        entry: RpfEntry,
        keyStore: KeyStoreManager? = null
    ): ByteArray {
        layer.modified[entry]?.let { return it }
        layer.modifiedFiles[entry]?.let { return it.readBytes() }
        val src = layer.archive.source
        return when (entry) {
            is RpfEntry.Directory -> ByteArray(0)
            is RpfEntry.Binary -> readBinaryEntryBytes(layer, entry, keyStore)
            is RpfEntry.Resource -> {
                val offset = entry.offsetBlocks.toLong() * 512L
                var sz = entry.fileSize
                if (sz == 0xFFFFFF) {
                    val hdr = src.readSlice(offset, 16)
                    if (hdr.size >= 16) {
                        sz = (hdr[7].toInt() and 0xFF) or
                            ((hdr[14].toInt() and 0xFF) shl 8) or
                            ((hdr[5].toInt() and 0xFF) shl 16) or
                            ((hdr[2].toInt() and 0xFF) shl 24)
                    }
                }
                src.readSlice(offset, sz)
            }
        }
    }

    private fun readBinaryEntryBytes(
        layer: RpfLayer,
        entry: RpfEntry.Binary,
        keyStore: KeyStoreManager?
    ): ByteArray {
        val src = layer.archive.source
        val offset = entry.offsetBlocks.toLong() * 512L
        val rawLen = if (entry.compressedSize > 0) entry.compressedSize else entry.uncompressedSize
        val raw = src.readSlice(offset, rawLen)
        val archEnc = layer.archive.encryption

        if (entry.compressedSize > 0) {
            val candidates = buildDecryptCandidates(
                raw = raw,
                entryName = entry.name,
                uncompressedSize = entry.uncompressedSize.toLong(),
                compressedSize = entry.compressedSize.toLong(),
                isEncrypted = entry.isEncrypted,
                archiveEncryption = archEnc,
                keyStore = keyStore
            )
            for (cand in candidates) {
                BinaryUtils.tryInflateRawOrPlain(cand, entry.uncompressedSize)?.let { return it }
            }
            if (entry.isEncrypted) {
                if (archEnc == RpfEncryption.AES && keyStore?.aesKey == null) {
                    throw RpfEncryptionException(
                        RpfEncryption.AES,
                        "'${entry.name}' terenkripsi AES. Impor Kunci AES di menu Kunci AES/NG."
                    )
                }
                if (archEnc == RpfEncryption.NG && keyStore?.ngKeySet == null) {
                    throw RpfEncryptionException(
                        RpfEncryption.NG,
                        "'${entry.name}' terenkripsi NG. Impor Kunci & Tabel NG di menu Kunci AES/NG."
                    )
                }
                if ((archEnc == RpfEncryption.OPEN || archEnc == RpfEncryption.NONE) &&
                    keyStore?.aesKey == null && keyStore?.ngKeySet == null
                ) {
                    throw RpfEncryptionException(
                        RpfEncryption.NG,
                        "'${entry.name}' terenkripsi. Muat kunci AES atau NG di menu Kunci AES/NG."
                    )
                }
            }
            throw IllegalStateException(
                "Entri '${entry.name}' (${archEnc.label}, enc=${entry.isEncrypted}, comp=${entry.compressedSize}, uncomp=${entry.uncompressedSize}) tidak bisa didekompresi/didekripsi."
            )
        }

        if (!entry.isEncrypted) return raw

        if (archEnc == RpfEncryption.OPEN || archEnc == RpfEncryption.NONE) {
            val candidates = buildDecryptCandidates(
                raw = raw,
                entryName = entry.name,
                uncompressedSize = entry.uncompressedSize.toLong(),
                compressedSize = 0L,
                isEncrypted = true,
                archiveEncryption = archEnc,
                keyStore = keyStore
            )
            if (entry.name.endsWith(".rpf", ignoreCase = true)) {
                candidates.firstOrNull { it.size >= 16 && BinaryUtils.i32le(it, 0) == MAGIC_RPF7 }?.let { return it }
            }
            val lower = entry.name.lowercase()
            if (lower.endsWith(".xml") || lower.endsWith(".meta") || lower.endsWith(".txt") ||
                lower.endsWith(".dat") || lower.endsWith(".cfg") || lower.endsWith(".ini") ||
                lower.endsWith(".json")
            ) {
                candidates.firstOrNull { BinaryUtils.looksLikePlainText(it, entry.uncompressedSize) }?.let { return it }
            }
        }

        return decryptEntryBytes(
            raw = raw,
            entryName = entry.name,
            uncompressedSize = entry.uncompressedSize.toLong(),
            archiveEncryption = archEnc,
            keyStore = keyStore
        )
    }

    private fun buildDecryptCandidates(
        raw: ByteArray,
        entryName: String,
        uncompressedSize: Long,
        compressedSize: Long,
        isEncrypted: Boolean,
        archiveEncryption: RpfEncryption,
        keyStore: KeyStoreManager?
    ): List<ByteArray> {
        val list = mutableListOf<ByteArray>()
        val aesKey = keyStore?.aesKey
        val ng = keyStore?.ngKeySet
        val rounds = keyStore?.aesRounds ?: 16
        val altRounds = if (rounds == 16) 1 else 16

        fun addNg(len: Long) {
            if (ng != null) {
                list += NgCipher.decryptData(raw, ng.getKey(entryName, len), ng.tables)
            }
        }

        fun addAes(r: Int) {
            if (aesKey != null) {
                list += AesCipher.decryptAesEcb(raw, aesKey, r)
            }
        }

        if (!isEncrypted) {
            list += raw
            addNg(uncompressedSize)
            addAes(rounds)
            addAes(altRounds)
            return list
        }

        when (archiveEncryption) {
            RpfEncryption.NG -> {
                addNg(uncompressedSize)
                if (compressedSize > 0L && compressedSize != uncompressedSize) addNg(compressedSize)
                list += raw
                addAes(rounds)
                addAes(altRounds)
            }
            RpfEncryption.AES -> {
                addAes(rounds)
                addAes(altRounds)
                list += raw
                addNg(uncompressedSize)
            }
            RpfEncryption.OPEN, RpfEncryption.NONE -> {
                addNg(uncompressedSize)
                addAes(rounds)
                addAes(altRounds)
                list += raw
                if (compressedSize > 0L && compressedSize != uncompressedSize) addNg(compressedSize)
            }
        }
        return list
    }

    private fun decryptEntryBytes(
        raw: ByteArray,
        entryName: String,
        uncompressedSize: Long,
        archiveEncryption: RpfEncryption,
        keyStore: KeyStoreManager?
    ): ByteArray {
        return when (archiveEncryption) {
            RpfEncryption.AES -> {
                val aesKey = keyStore?.aesKey ?: throw RpfEncryptionException(
                    RpfEncryption.AES,
                    "'${entryName}' terenkripsi AES. Impor Kunci AES di menu Kunci AES/NG."
                )
                AesCipher.decryptAesEcb(raw, aesKey, keyStore.aesRounds)
            }
            RpfEncryption.NG -> {
                val ng = keyStore?.ngKeySet ?: throw RpfEncryptionException(
                    RpfEncryption.NG,
                    "'${entryName}' terenkripsi NG. Impor Kunci & Tabel NG di menu Kunci AES/NG."
                )
                val keyWords = ng.getKey(entryName, uncompressedSize)
                NgCipher.decryptData(raw, keyWords, ng.tables)
            }
            else -> {
                val ng = keyStore?.ngKeySet
                val aesKey = keyStore?.aesKey
                when {
                    ng != null -> NgCipher.decryptData(raw, ng.getKey(entryName, uncompressedSize), ng.tables)
                    aesKey != null -> AesCipher.decryptAesEcb(raw, aesKey, keyStore.aesRounds)
                    else -> throw RpfEncryptionException(
                        RpfEncryption.NG,
                        "'$entryName' terenkripsi. Muat kunci AES atau NG di menu Kunci AES/NG."
                    )
                }
            }
        }
    }

    fun entryFromBytes(name: String, data: ByteArray): RpfEntry {
        if (data.size >= 16 && BinaryUtils.i32le(data, 0) == MAGIC_RSC7) {
            return RpfEntry.Resource(
                name = name,
                fileSize = minOf(0xFFFFFF, data.size),
                offsetBlocks = 0,
                systemFlags = BinaryUtils.i32le(data, 8),
                graphicsFlags = BinaryUtils.i32le(data, 12)
            )
        }
        return RpfEntry.Binary(
            name = name,
            compressedSize = 0,
            uncompressedSize = data.size,
            offsetBlocks = 0,
            isEncrypted = false,
            flags = 0
        )
    }

    fun entryFromFile(name: String, file: File): RpfEntry {
        val len = file.length()
        if (len >= 16L) {
            val hdr = FileByteSource(file).readSlice(0L, 16)
            if (hdr.size >= 16 && BinaryUtils.i32le(hdr, 0) == MAGIC_RSC7) {
                return RpfEntry.Resource(
                    name = name,
                    fileSize = minOf(0xFFFFFFL, len).toInt(),
                    offsetBlocks = 0,
                    systemFlags = BinaryUtils.i32le(hdr, 8),
                    graphicsFlags = BinaryUtils.i32le(hdr, 12)
                )
            }
        }
        return RpfEntry.Binary(
            name = name,
            compressedSize = 0,
            uncompressedSize = len.toInt(),
            offsetBlocks = 0,
            isEncrypted = false,
            flags = 0
        )
    }

    /**
     * Mengekstrak entri RPF7 ke File di disk secara streaming agar file besar (> 100 MB, mis. RPF bersarang)
     * tidak memakan RAM.
     */
    fun extractEntryToFile(
        layer: RpfLayer,
        entry: RpfEntry,
        outFile: File,
        keyStore: KeyStoreManager? = null
    ) {
        layer.modifiedFiles[entry]?.let { srcFile ->
            FileInputStream(srcFile).use { fis ->
                FileOutputStream(outFile).use { fos ->
                    fis.copyTo(fos, 262144)
                    fos.flush()
                }
            }
            return
        }
        layer.modified[entry]?.let { bytes ->
            FileOutputStream(outFile).use { it.write(bytes) }
            return
        }
        val src = layer.archive.source
        when (entry) {
            is RpfEntry.Directory -> FileOutputStream(outFile).use { }
            is RpfEntry.Resource -> {
                val offset = entry.offsetBlocks.toLong() * 512L
                var sz = entry.fileSize
                if (sz == 0xFFFFFF) {
                    val hdr = src.readSlice(offset, 16)
                    if (hdr.size >= 16) {
                        sz = (hdr[7].toInt() and 0xFF) or
                            ((hdr[14].toInt() and 0xFF) shl 8) or
                            ((hdr[5].toInt() and 0xFF) shl 16) or
                            ((hdr[2].toInt() and 0xFF) shl 24)
                    }
                }
                FileOutputStream(outFile).use { fos ->
                    src.copySliceTo(offset, sz.toLong(), fos)
                    fos.flush()
                }
            }
            is RpfEntry.Binary -> {
                if (entry.compressedSize > 0) {
                    val bytes = readBinaryEntryBytes(layer, entry, keyStore)
                    FileOutputStream(outFile).use { it.write(bytes) }
                    return
                }
                val offset = entry.offsetBlocks.toLong() * 512L
                val totalLen = entry.uncompressedSize.toLong() and 0xFFFFFFFFL
                if (!entry.isEncrypted || totalLen == 0L) {
                    FileOutputStream(outFile).use { fos ->
                        src.copySliceTo(offset, totalLen, fos)
                        fos.flush()
                    }
                    return
                }

                // Tentukan mode dekripsi blok 16-byte dari 16-byte pertama, lalu stream per 256 KB
                val hdr = src.readSlice(offset, minOf(512L, totalLen).toInt())
                val archEnc = layer.archive.encryption
                val aesKey = keyStore?.aesKey
                val ng = keyStore?.ngKeySet
                val rounds = keyStore?.aesRounds ?: 16
                val altRounds = if (rounds == 16) 1 else 16

                // 0=plain, 1=NG, 2=AES(rounds), 3=AES(altRounds)
                var chosenMode = when (archEnc) {
                    RpfEncryption.NG -> {
                        if (ng == null) {
                            throw RpfEncryptionException(
                                RpfEncryption.NG,
                                "'${entry.name}' terenkripsi NG. Impor Kunci & Tabel NG di menu Kunci AES/NG."
                            )
                        }
                        1
                    }
                    RpfEncryption.AES -> {
                        if (aesKey == null) {
                            throw RpfEncryptionException(
                                RpfEncryption.AES,
                                "'${entry.name}' terenkripsi AES. Impor Kunci AES di menu Kunci AES/NG."
                            )
                        }
                        2
                    }
                    else -> when {
                        ng != null -> 1
                        aesKey != null -> 2
                        else -> throw RpfEncryptionException(
                            RpfEncryption.NG,
                            "'${entry.name}' terenkripsi. Muat kunci AES atau NG di menu Kunci AES/NG."
                        )
                    }
                }

                if ((archEnc == RpfEncryption.OPEN || archEnc == RpfEncryption.NONE) &&
                    entry.name.endsWith(".rpf", ignoreCase = true) && hdr.size >= 16
                ) {
                    val tryModes = listOfNotNull(
                        if (ng != null) 1 else null,
                        if (aesKey != null) 2 else null,
                        if (aesKey != null) 3 else null,
                        0
                    )
                    for (m in tryModes) {
                        val decHdr = when (m) {
                            1 -> NgCipher.decryptData(hdr, ng!!.getKey(entry.name, totalLen), ng.tables)
                            2 -> AesCipher.decryptAesEcb(hdr, aesKey!!, rounds)
                            3 -> AesCipher.decryptAesEcb(hdr, aesKey!!, altRounds)
                            else -> hdr
                        }
                        if (BinaryUtils.i32le(decHdr, 0) == MAGIC_RPF7) {
                            chosenMode = m
                            break
                        }
                    }
                }

                val ngKeyWords = if (chosenMode == 1) ng!!.getKey(entry.name, totalLen) else null
                val chunkBytes = 262144 // Kelipatan 16 byte
                var pos = 0L
                BufferedOutputStream(FileOutputStream(outFile), chunkBytes).use { bos ->
                    while (pos < totalLen) {
                        val step = minOf(chunkBytes.toLong(), totalLen - pos).toInt()
                        val slice = src.readSlice(offset + pos, step)
                        if (slice.isEmpty()) break
                        val dec = when (chosenMode) {
                            1 -> NgCipher.decryptData(slice, ngKeyWords!!, ng!!.tables)
                            2 -> AesCipher.decryptAesEcb(slice, aesKey!!, rounds)
                            3 -> AesCipher.decryptAesEcb(slice, aesKey!!, altRounds)
                            else -> slice
                        }
                        bos.write(dec)
                        pos += slice.size
                    }
                    bos.flush()
                }
            }
        }
    }

    /**
     * Mengubah arsip RPF (termasuk AES/NG) menjadi OPEN dan opsional mendekripsi semua RPF bersarang di dalamnya.
     */
    fun decryptArchiveToOpen(
        layer: RpfLayer,
        decryptNestedRpfs: Boolean,
        keyStore: KeyStoreManager,
        outputFile: File,
        onProgress: (String) -> Unit = {}
    ): RpfArchive {
        try {
            if (decryptNestedRpfs) {
                suspendWalkDecrypt(layer, keyStore, onProgress)
            }
            rebuildToFile(
                layer = layer,
                outputFile = outputFile,
                keyStore = keyStore,
                targetEncryption = RpfEncryption.OPEN
            )
            return parseRpf(FileByteSource(outputFile), layer.archive.name, keyStore)
        } finally {
            layer.cleanupTempFiles()
        }
    }

    private fun suspendWalkDecrypt(
        layer: RpfLayer,
        keyStore: KeyStoreManager,
        onProgress: (String) -> Unit
    ) {
        fun visitDir(dir: RpfEntry.Directory) {
            for (child in dir.children) {
                when (child) {
                    is RpfEntry.Directory -> visitDir(child)
                    is RpfEntry.Binary -> {
                        if (child.name.endsWith(".rpf", ignoreCase = true)) {
                            onProgress("Memeriksa RPF bersarang: ${child.name}...")
                            val nestedInTmp = File.createTempFile("rpf_nest_in_", ".rpf")
                            var keepOut = false
                            val nestedOutTmp = File.createTempFile("rpf_nest_out_", ".rpf")
                            try {
                                extractEntryToFile(layer, child, nestedInTmp, keyStore)
                                val nestedArch = parseRpf(FileByteSource(nestedInTmp), child.name, keyStore)
                                if (nestedArch.encryption == RpfEncryption.AES || nestedArch.encryption == RpfEncryption.NG || hasEncryptedBinary(nestedArch.root)) {
                                    val nestedLayer = RpfLayer(nestedArch, fileHandle = nestedInTmp)
                                    try {
                                        suspendWalkDecrypt(nestedLayer, keyStore, onProgress)
                                        rebuildToFile(nestedLayer, nestedOutTmp, keyStore, RpfEncryption.OPEN)
                                    } finally {
                                        nestedLayer.cleanupTempFiles()
                                    }
                                    layer.modifiedFiles[child] = nestedOutTmp
                                    layer.tempFiles += nestedOutTmp
                                    keepOut = true
                                    onProgress("✔ RPF bersarang didekripsi: ${child.name}")
                                }
                            } finally {
                                nestedInTmp.delete()
                                if (!keepOut) nestedOutTmp.delete()
                            }
                        }
                    }
                    is RpfEntry.Resource -> Unit
                }
            }
        }
        visitDir(layer.archive.root)
    }

    private fun hasEncryptedBinary(dir: RpfEntry.Directory): Boolean {
        for (c in dir.children) {
            when (c) {
                is RpfEntry.Directory -> if (hasEncryptedBinary(c)) return true
                is RpfEntry.Binary -> if (c.isEncrypted) return true
                is RpfEntry.Resource -> Unit
            }
        }
        return false
    }

    private class FlatNode(
        val kind: Int, // 0=dir, 1=bin, 2=res
        val name: String,
        val children: MutableList<FlatNode> = mutableListOf(),
        var entryIndex: Int = 0,
        var nameOffset: Int = 0,
        var offsetBlocks: Int = 0,
        // binary
        var rawKeepSourceFile: File? = null,
        var rawKeepSourceOffset: Long = -1L,
        var rawKeepLength: Int = 0,
        var pendingSourceFile: File? = null,
        var payloadBytes: ByteArray? = null,
        val storeOnly: Boolean = false,
        var compressedSize: Int = 0,
        var uncompressedSize: Int = 0,
        var flags: Int = 0,
        // resource
        var fileSize: Int = 0,
        var systemFlags: Int = 0,
        var graphicsFlags: Int = 0,
        var writtenBytes: ByteArray? = null
    )

    fun rebuildToFile(
        layer: RpfLayer,
        outputFile: File,
        keyStore: KeyStoreManager? = null,
        targetEncryption: RpfEncryption? = null
    ) {
        val outEnc = targetEncryption ?: when (layer.archive.encryption) {
            RpfEncryption.NG -> RpfEncryption.OPEN // NG tidak punya tabel enkripsi publik -> simpan sebagai OPEN
            else -> layer.archive.encryption
        }
        val tmp = File(outputFile.parentFile ?: outputFile.absoluteFile.parentFile, "${outputFile.name}.oivbuild")
        try {
            BufferedOutputStream(FileOutputStream(tmp), 262144).use { bos ->
                rebuildToStream(layer, bos, keyStore, outEnc)
                bos.flush()
            }
            // Validasi hasil RPF dengan parser sebelum mengganti target
            val check = parseRpf(FileByteSource(tmp), layer.archive.name, keyStore)
            val expectedCount = countEntries(layer.archive.root)
            val actualCount = countEntries(check.root)
            if (actualCount != expectedCount) {
                throw IllegalStateException("Validasi RPF gagal: entri $actualCount/$expectedCount")
            }
            if (outputFile.exists() && !outputFile.delete()) {
                throw IllegalStateException("Gagal menimpa file tujuan.")
            }
            if (!tmp.renameTo(outputFile)) {
                throw IllegalStateException("Gagal memindahkan file hasil repack.")
            }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    fun rebuildToBytes(
        layer: RpfLayer,
        keyStore: KeyStoreManager? = null,
        targetEncryption: RpfEncryption? = null
    ): ByteArray {
        val outEnc = targetEncryption ?: when (layer.archive.encryption) {
            RpfEncryption.NG -> RpfEncryption.OPEN
            else -> layer.archive.encryption
        }
        val baos = ByteArrayOutputStream()
        rebuildToStream(layer, baos, keyStore, outEnc)
        val result = baos.toByteArray()
        val check = parseRpf(MemoryByteSource(result), layer.archive.name, keyStore)
        val expectedCount = countEntries(layer.archive.root)
        val actualCount = countEntries(check.root)
        if (actualCount != expectedCount) {
            throw IllegalStateException("Validasi RPF gagal: entri $actualCount/$expectedCount")
        }
        return result
    }

    private fun countEntries(dir: RpfEntry.Directory): Int {
        var count = 1
        for (c in dir.children) {
            count += if (c is RpfEntry.Directory) countEntries(c) else 1
        }
        return count
    }

    private fun rebuildToStream(
        layer: RpfLayer,
        out: OutputStream,
        keyStore: KeyStoreManager?,
        outEnc: RpfEncryption
    ) {
        val forceDecryptUntouched = layer.archive.encryption != outEnc ||
            layer.archive.encryption == RpfEncryption.NG

        fun cloneDir(dir: RpfEntry.Directory, isRoot: Boolean): FlatNode {
            val node = FlatNode(kind = 0, name = if (isRoot) "" else dir.name)
            val sortedChildren = dir.children.sortedBy { it.name.lowercase() }
            for (c in sortedChildren) {
                when (c) {
                    is RpfEntry.Directory -> node.children += cloneDir(c, false)
                    is RpfEntry.Binary -> {
                        val modifiedBytes = layer.modified[c]
                        val modifiedFile = layer.modifiedFiles[c]
                        val storeOnly = c.name.endsWith(".rpf", ignoreCase = true) ||
                            c.name.endsWith(".awc", ignoreCase = true)
                        if (modifiedFile != null) {
                            val fileLen = modifiedFile.length()
                            if (outEnc != RpfEncryption.AES && (storeOnly || fileLen > 4L * 1024L * 1024L)) {
                                node.children += FlatNode(
                                    kind = 1,
                                    name = c.name,
                                    rawKeepSourceFile = modifiedFile,
                                    rawKeepSourceOffset = 0L,
                                    rawKeepLength = fileLen.toInt(),
                                    compressedSize = 0,
                                    uncompressedSize = fileLen.toInt(),
                                    storeOnly = true,
                                    flags = 0
                                )
                            } else if (fileLen <= 16L * 1024L * 1024L) {
                                node.children += FlatNode(
                                    kind = 1,
                                    name = c.name,
                                    pendingSourceFile = modifiedFile,
                                    storeOnly = storeOnly,
                                    flags = 0
                                )
                            } else {
                                // File besar > 16 MB untuk arsip AES: enkripsi streaming ke file sementara
                                val aesKey = keyStore?.aesKey
                                    ?: throw RpfEncryptionException(RpfEncryption.AES, "Kunci AES belum tersedia untuk mengenkripsi arsip.")
                                val encTmp = File.createTempFile("rpf_enc_", ".bin")
                                layer.tempFiles += encTmp
                                val chunk = 262144
                                FileInputStream(modifiedFile).use { fis ->
                                    BufferedOutputStream(FileOutputStream(encTmp), chunk).use { bos ->
                                        val buf = ByteArray(chunk)
                                        while (true) {
                                            val r = fis.read(buf)
                                            if (r <= 0) break
                                            val slice = if (r == buf.size) buf else buf.copyOf(r)
                                            bos.write(AesCipher.encryptAesEcb(slice, aesKey, keyStore.aesRounds))
                                        }
                                        bos.flush()
                                    }
                                }
                                node.children += FlatNode(
                                    kind = 1,
                                    name = c.name,
                                    rawKeepSourceFile = encTmp,
                                    rawKeepSourceOffset = 0L,
                                    rawKeepLength = encTmp.length().toInt(),
                                    compressedSize = 0,
                                    uncompressedSize = fileLen.toInt(),
                                    storeOnly = true,
                                    flags = 1
                                )
                            }
                        } else if (modifiedBytes == null && (!c.isEncrypted || !forceDecryptUntouched)) {
                            // Pertahankan entri binary yang tidak diubah secara byte-per-byte beserta flags TOC aslinya
                            val rawLen = if (c.compressedSize > 0) c.compressedSize else c.uncompressedSize
                            val s0 = c.offsetBlocks.toLong() * 512L
                            node.children += FlatNode(
                                kind = 1,
                                name = c.name,
                                rawKeepSourceOffset = s0,
                                rawKeepLength = rawLen,
                                compressedSize = c.compressedSize,
                                uncompressedSize = c.uncompressedSize,
                                flags = c.flags
                            )
                        } else if (modifiedBytes == null && c.isEncrypted && forceDecryptUntouched &&
                            c.compressedSize == 0 && (c.uncompressedSize > 4 * 1024 * 1024 || storeOnly)
                        ) {
                            // Dekripsi entri besar secara streaming ke file sementara agar tidak memakan RAM
                            val decTmp = File.createTempFile("rpf_dec_", ".bin")
                            layer.tempFiles += decTmp
                            extractEntryToFile(layer, c, decTmp, keyStore)
                            node.children += FlatNode(
                                kind = 1,
                                name = c.name,
                                rawKeepSourceFile = decTmp,
                                rawKeepSourceOffset = 0L,
                                rawKeepLength = decTmp.length().toInt(),
                                compressedSize = 0,
                                uncompressedSize = decTmp.length().toInt(),
                                storeOnly = true,
                                flags = 0
                            )
                        } else {
                            // Entri dimodifikasi atau entri kecil perlu didekripsi dari NG/AES -> OPEN
                            val plainBytes = readEntryBytes(layer, c, keyStore)
                            node.children += FlatNode(
                                kind = 1,
                                name = c.name,
                                payloadBytes = plainBytes,
                                storeOnly = storeOnly,
                                flags = 0
                            )
                        }
                    }
                    is RpfEntry.Resource -> {
                        val modifiedBytes = layer.modified[c]
                        val modifiedFile = layer.modifiedFiles[c]
                        if (modifiedFile != null) {
                            val fileLen = modifiedFile.length()
                            val hdr = FileByteSource(modifiedFile).readSlice(0L, 16)
                            val isPlainRsc = hdr.size >= 16 && BinaryUtils.i32le(hdr, 0) == MAGIC_RSC7
                            val sf = if (isPlainRsc) BinaryUtils.i32le(hdr, 8) else c.systemFlags
                            val gf = if (isPlainRsc) BinaryUtils.i32le(hdr, 12) else c.graphicsFlags
                            node.children += FlatNode(
                                kind = 2,
                                name = c.name,
                                rawKeepSourceFile = modifiedFile,
                                rawKeepSourceOffset = 0L,
                                rawKeepLength = fileLen.toInt(),
                                fileSize = minOf(0xFFFFFFL, fileLen).toInt(),
                                systemFlags = sf,
                                graphicsFlags = gf
                            )
                        } else if (modifiedBytes == null) {
                            val offset = c.offsetBlocks.toLong() * 512L
                            var sz = c.fileSize
                            if (sz == 0xFFFFFF) {
                                val hdr = layer.archive.source.readSlice(offset, 16)
                                if (hdr.size >= 16) {
                                    sz = (hdr[7].toInt() and 0xFF) or
                                        ((hdr[14].toInt() and 0xFF) shl 8) or
                                        ((hdr[5].toInt() and 0xFF) shl 16) or
                                        ((hdr[2].toInt() and 0xFF) shl 24)
                                }
                            }
                            node.children += FlatNode(
                                kind = 2,
                                name = c.name,
                                rawKeepSourceOffset = offset,
                                rawKeepLength = sz,
                                fileSize = c.fileSize,
                                systemFlags = c.systemFlags,
                                graphicsFlags = c.graphicsFlags
                            )
                        } else {
                            val isPlainRsc = modifiedBytes.size >= 16 && BinaryUtils.i32le(modifiedBytes, 0) == MAGIC_RSC7
                            val sf = if (isPlainRsc) BinaryUtils.i32le(modifiedBytes, 8) else c.systemFlags
                            val gf = if (isPlainRsc) BinaryUtils.i32le(modifiedBytes, 12) else c.graphicsFlags
                            node.children += FlatNode(
                                kind = 2,
                                name = c.name,
                                payloadBytes = modifiedBytes,
                                fileSize = minOf(0xFFFFFF, modifiedBytes.size),
                                systemFlags = sf,
                                graphicsFlags = gf
                            )
                        }
                    }
                }
            }
            return node
        }

        val rootNode = cloneDir(layer.archive.root, true)
        val flat = mutableListOf<FlatNode>(rootNode)
        val queue = ArrayDeque<FlatNode>()
        queue.addLast(rootNode)
        while (queue.isNotEmpty()) {
            val d = queue.removeFirst()
            d.entryIndex = flat.size
            for (c in d.children) {
                flat += c
                if (c.kind == 0) queue.addLast(c)
            }
        }

        val namesStream = ByteArrayOutputStream()
        val nameOffsets = HashMap<String, Int>()
        for (node in flat) {
            val existing = nameOffsets[node.name]
            if (existing != null) {
                node.nameOffset = existing
            } else {
                val off = namesStream.size()
                nameOffsets[node.name] = off
                namesStream.write(node.name.toByteArray(StandardCharsets.UTF_8))
                namesStream.write(0)
                node.nameOffset = off
            }
        }
        val namesBytes = namesStream.toByteArray()
        val tocEnd = 16 + flat.size * 16 + namesBytes.size
        val dataStart = ((tocEnd + 2047) / 2048) * 2048

        // Siapkan ukuran & offset tiap entri sebelum menulis header
        var cur = dataStart.toLong()
        for (node in flat) {
            if (node.kind == 0) continue
            val align = if (node.storeOnly) 2048L else 512L
            val rem = cur % align
            if (rem != 0L) cur += (align - rem)
            node.offsetBlocks = (cur / 512L).toInt()

            if (node.kind == 1) {
                if (node.rawKeepSourceFile != null || node.rawKeepSourceOffset >= 0L) {
                    cur += node.rawKeepLength.toLong()
                } else {
                    val data = node.pendingSourceFile?.readBytes() ?: node.payloadBytes ?: ByteArray(0)
                    node.pendingSourceFile = null
                    node.payloadBytes = null
                    node.uncompressedSize = data.size
                    node.compressedSize = 0
                    var writeBuf = data
                    if (!node.storeOnly && data.isNotEmpty()) {
                        val deflated = BinaryUtils.deflateRaw(data)
                        if (deflated.size < data.size) {
                            writeBuf = deflated
                            node.compressedSize = deflated.size
                        }
                    }
                    if (outEnc == RpfEncryption.AES) {
                        val aesKey = keyStore?.aesKey
                            ?: throw RpfEncryptionException(RpfEncryption.AES, "Kunci AES belum tersedia untuk mengenkripsi arsip.")
                        writeBuf = AesCipher.encryptAesEcb(writeBuf, aesKey, keyStore.aesRounds)
                        node.flags = 1
                    }
                    if (writeBuf.size > 131_072) {
                        val spillTmp = File.createTempFile("rpf_spill_", ".bin")
                        layer.tempFiles += spillTmp
                        FileOutputStream(spillTmp).use { it.write(writeBuf) }
                        node.rawKeepSourceFile = spillTmp
                        node.rawKeepSourceOffset = 0L
                        node.rawKeepLength = writeBuf.size
                        node.writtenBytes = null
                    } else {
                        node.writtenBytes = writeBuf
                    }
                    cur += writeBuf.size.toLong()
                }
            } else {
                if (node.rawKeepSourceFile != null || node.rawKeepSourceOffset >= 0L) {
                    cur += node.rawKeepLength.toLong()
                } else {
                    val data = node.payloadBytes ?: ByteArray(0)
                    node.payloadBytes = null
                    node.fileSize = minOf(0xFFFFFF, data.size)
                    if (data.size > 131_072) {
                        val spillTmp = File.createTempFile("rpf_spill_", ".bin")
                        layer.tempFiles += spillTmp
                        FileOutputStream(spillTmp).use { it.write(data) }
                        node.rawKeepSourceFile = spillTmp
                        node.rawKeepSourceOffset = 0L
                        node.rawKeepLength = data.size
                        node.writtenBytes = null
                    } else {
                        node.writtenBytes = data
                    }
                    cur += data.size.toLong()
                }
            }
        }

        // Susun header + TOC + names
        val rawToc = ByteArray(flat.size * 16)
        fun writeEntry24(o: Int, no: Int, sz: Int, ob: Int, isRes: Boolean) {
            rawToc[o] = (no and 0xFF).toByte()
            rawToc[o + 1] = ((no ushr 8) and 0xFF).toByte()
            rawToc[o + 2] = (sz and 0xFF).toByte()
            rawToc[o + 3] = ((sz ushr 8) and 0xFF).toByte()
            rawToc[o + 4] = ((sz ushr 16) and 0xFF).toByte()
            rawToc[o + 5] = (ob and 0xFF).toByte()
            rawToc[o + 6] = ((ob ushr 8) and 0xFF).toByte()
            rawToc[o + 7] = (((ob ushr 16) and 0x7F) or (if (isRes) 0x80 else 0)).toByte()
        }

        flat.forEachIndexed { idx, n ->
            val o = idx * 16
            when (n.kind) {
                0 -> {
                    BinaryUtils.putU32le(rawToc, o, n.nameOffset.toLong())
                    BinaryUtils.putU32le(rawToc, o + 4, 0x7FFFFF00L)
                    BinaryUtils.putU32le(rawToc, o + 8, n.entryIndex.toLong())
                    BinaryUtils.putU32le(rawToc, o + 12, n.children.size.toLong())
                }
                1 -> {
                    writeEntry24(o, n.nameOffset, n.compressedSize, n.offsetBlocks, false)
                    BinaryUtils.putU32le(rawToc, o + 8, n.uncompressedSize.toLong())
                    BinaryUtils.putU32le(rawToc, o + 12, n.flags.toLong())
                }
                else -> {
                    writeEntry24(o, n.nameOffset, n.fileSize, n.offsetBlocks, true)
                    BinaryUtils.putU32le(rawToc, o + 8, n.systemFlags.toLong())
                    BinaryUtils.putU32le(rawToc, o + 12, n.graphicsFlags.toLong())
                }
            }
        }

        val outTag = if (outEnc == layer.archive.encryption && layer.archive.encryption != RpfEncryption.NG) {
            layer.archive.rawTag
        } else {
            outEnc.tag
        }

        val finalToc: ByteArray
        val finalNames: ByteArray
        if (outEnc == RpfEncryption.AES) {
            val aesKey = keyStore?.aesKey
                ?: throw RpfEncryptionException(RpfEncryption.AES, "Kunci AES belum tersedia untuk menulis arsip AES.")
            finalToc = AesCipher.encryptAesEcb(rawToc, aesKey, keyStore.aesRounds)
            finalNames = AesCipher.encryptAesEcb(namesBytes, aesKey, keyStore.aesRounds)
        } else {
            finalToc = rawToc
            finalNames = namesBytes
        }

        val header = ByteArray(16)
        BinaryUtils.putU32le(header, 0, MAGIC_RPF7.toLong())
        BinaryUtils.putU32le(header, 4, flat.size.toLong())
        BinaryUtils.putU32le(header, 8, namesBytes.size.toLong())
        BinaryUtils.putU32le(header, 12, outTag.toLong())

        out.write(header)
        out.write(finalToc)
        out.write(finalNames)
        if (dataStart > tocEnd) {
            out.write(ByteArray(dataStart - tocEnd))
        }

        var writePos = dataStart.toLong()
        val zeroBuf = ByteArray(2048)
        for (node in flat) {
            if (node.kind == 0) continue
            val targetPos = node.offsetBlocks.toLong() * 512L
            if (targetPos > writePos) {
                var pad = targetPos - writePos
                while (pad > 0) {
                    val step = minOf(pad, zeroBuf.size.toLong()).toInt()
                    out.write(zeroBuf, 0, step)
                    pad -= step
                }
                writePos = targetPos
            }
            if (node.rawKeepSourceFile != null) {
                FileInputStream(node.rawKeepSourceFile).use { fis ->
                    val buf = ByteArray(262144)
                    var left = node.rawKeepLength.toLong()
                    while (left > 0L) {
                        val r = fis.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (r <= 0) break
                        out.write(buf, 0, r)
                        left -= r
                    }
                }
                writePos += node.rawKeepLength.toLong()
            } else if (node.rawKeepSourceOffset >= 0L) {
                layer.archive.source.copySliceTo(node.rawKeepSourceOffset, node.rawKeepLength.toLong(), out)
                writePos += node.rawKeepLength.toLong()
            } else {
                val wb = node.writtenBytes ?: ByteArray(0)
                out.write(wb)
                node.writtenBytes = null
                writePos += wb.size.toLong()
            }
        }
        val tailPad = (512L - (writePos % 512L)) % 512L
        if (tailPad > 0) {
            out.write(ByteArray(tailPad.toInt()))
        }
    }
}
