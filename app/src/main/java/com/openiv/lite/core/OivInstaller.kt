package com.openiv.lite.core

import com.openiv.lite.crypto.KeyStoreManager
import com.openiv.lite.storage.DeviceStorage
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.NodeList
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import javax.xml.xpath.XPathConstants
import javax.xml.xpath.XPathFactory

data class OivAddModFile(
    val source: String,
    val destination: String
)

data class OivArchiveTask(
    val path: String,
    val operationCount: Int,
    val element: Element
)

data class OivPackage(
    val name: String,
    val author: String,
    val description: String,
    val oivFile: File,
    val entryNames: List<String>,
    val modsAdds: List<OivAddModFile>,
    val archiveTasks: List<OivArchiveTask>
)

object OivInstaller {

    private val ALIASES = listOf(Regex("^x64", RegexOption.IGNORE_CASE) to "android")

    private fun aliasNames(name: String): List<String> {
        val out = mutableListOf(name)
        for ((re, replacement) in ALIASES) {
            if (re.containsMatchIn(name)) {
                out += name.replace(re, replacement)
            }
        }
        return out
    }

    private fun createIfNotExist(el: Element): Boolean {
        val attrs = el.attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            if (a.nodeName.equals("createIfNotExist", ignoreCase = true) &&
                a.nodeValue.trim().equals("true", ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    private fun isDlcCreationTask(relPath: String, el: Element): Boolean {
        if (createIfNotExist(el)) return true
        val norm = relPath.replace('\\', '/').lowercase()
        if (!norm.contains("dlcpacks/") || !norm.endsWith("/dlc.rpf")) return false
        val kids = el.childNodes
        for (i in 0 until kids.length) {
            val c = kids.item(i) as? Element ?: continue
            val t = c.tagName.lowercase()
            if (t == "xml" || t == "text" || t == "delete") return false
        }
        return true
    }

    /**
     * Membaca metadata dan assembly.xml langsung dari File ZIP di disk via ZipFile
     * tanpa memuat seluruh paket .OIV (yang bisa berukuran > 1-4 GB) ke dalam RAM.
     */
    fun parsePackage(oivFile: File): OivPackage {
        ZipFile(oivFile).use { zip ->
            val entryNames = mutableListOf<String>()
            var assemblyEntry: ZipEntry? = null
            val enumEntries = zip.entries()
            while (enumEntries.hasMoreElements()) {
                val ze = enumEntries.nextElement()
                if (!ze.isDirectory) {
                    val normalized = ze.name.replace('\\', '/')
                    entryNames += normalized
                    if (normalized.trimStart('/').equals("assembly.xml", ignoreCase = true)) {
                        assemblyEntry = ze
                    }
                }
            }
            val asm = assemblyEntry
                ?: throw IllegalArgumentException("assembly.xml tidak ditemukan di dalam paket .OIV.")
            val asmBytes = zip.getInputStream(asm).use { it.readBytes() }
            val xmlStr = BinaryUtils.textOf(asmBytes).trimStart()
            val doc = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
            }.newDocumentBuilder().parse(ByteArrayInputStream(xmlStr.toByteArray(StandardCharsets.UTF_8)))

            fun metaTag(tag: String): String {
                val metaNodes = doc.getElementsByTagName("metadata")
                if (metaNodes.length > 0) {
                    val meta = metaNodes.item(0) as? Element
                    val list = meta?.getElementsByTagName(tag)
                    if (list != null && list.length > 0) {
                        return list.item(0).textContent?.trim()?.ifEmpty { "-" } ?: "-"
                    }
                }
                return "-"
            }

            val adds = mutableListOf<OivAddModFile>()
            val tasks = mutableListOf<OivArchiveTask>()
            val contentList = doc.getElementsByTagName("content")
            for (cIdx in 0 until contentList.length) {
                val content = contentList.item(cIdx) as? Element ?: continue
                val children = content.childNodes
                for (i in 0 until children.length) {
                    val el = children.item(i) as? Element ?: continue
                    when (el.tagName.lowercase()) {
                        "add" -> {
                            val src = el.getAttribute("source").trim().takeIf { it.isNotBlank() }
                                ?: el.textContent.trim()
                            val dst = el.textContent.trim().replace('\\', '/').trimStart('/')
                            if (dst.isNotEmpty()) {
                                adds += OivAddModFile(src, dst)
                            }
                        }
                        "archive" -> {
                            val path = el.getAttribute("path").trim().ifBlank { "archive.rpf" }
                            var ops = 0
                            for (opTag in listOf("add", "delete", "xml", "text", "archive")) {
                                ops += el.getElementsByTagName(opTag).length
                            }
                            tasks += OivArchiveTask(path, ops, el)
                        }
                    }
                }
            }

            return OivPackage(
                name = metaTag("name"),
                author = metaTag("author"),
                description = metaTag("description"),
                oivFile = oivFile,
                entryNames = entryNames,
                modsAdds = adds,
                archiveTasks = tasks
            )
        }
    }

    class ZipEntryIndex(zip: ZipFile) {
        private val byExactLower = HashMap<String, ZipEntry>()
        private val allNormalized = mutableListOf<Pair<String, ZipEntry>>()

        init {
            val en = zip.entries()
            while (en.hasMoreElements()) {
                val ze = en.nextElement()
                if (!ze.isDirectory) {
                    val norm = ze.name.replace('\\', '/').trimStart('/').lowercase()
                    byExactLower[norm] = ze
                    allNormalized += norm to ze
                }
            }
        }

        fun find(src: String?): ZipEntry? {
            if (src.isNullOrBlank()) return null
            val clean = src.trim().replace('\\', '/').trimStart('/').lowercase()
            val primary = if (clean.startsWith("content/")) clean else "content/$clean"
            byExactLower[primary]?.let { return it }
            byExactLower[clean]?.let { return it }
            return allNormalized.firstOrNull { it.first.endsWith("/$clean") }?.second
        }
    }

    fun findContentZipEntry(zip: ZipFile, src: String?): ZipEntry? =
        ZipEntryIndex(zip).find(src)

    fun copyZipEntryToFile(zip: ZipFile, entry: ZipEntry, outFile: File) {
        zip.getInputStream(entry).use { input ->
            FileOutputStream(outFile).use { fos ->
                input.copyTo(fos, 262144)
                fos.flush()
            }
        }
    }

    private fun pickEntry(list: List<RpfEntry>, name: String, dirOnly: Boolean): RpfEntry? {
        val pool = if (dirOnly) list.filterIsInstance<RpfEntry.Directory>() else list
        val lo = name.lowercase()
        pool.firstOrNull { it.name.lowercase() == lo }?.let { return it }
        val aliases = aliasNames(name).drop(1)
        return pool.firstOrNull { cand -> aliases.any { it.equals(cand.name, ignoreCase = true) } }
    }

    private fun ensureDir(root: RpfEntry.Directory, parts: List<String>): RpfEntry.Directory {
        var cur = root
        for (p in parts) {
            var sub = pickEntry(cur.children, p, dirOnly = true) as? RpfEntry.Directory
            if (sub == null) {
                sub = RpfEntry.Directory(p)
                cur.children += sub
            }
            cur = sub
        }
        return cur
    }

    private fun findAt(root: RpfEntry.Directory, path: String): Pair<RpfEntry.Directory?, RpfEntry?> {
        val parts = path.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null to null
        var cur: RpfEntry.Directory = root
        for (i in 0 until parts.size - 1) {
            cur = pickEntry(cur.children, parts[i], dirOnly = true) as? RpfEntry.Directory ?: return null to null
        }
        val target = pickEntry(cur.children, parts.last(), dirOnly = false)
        return cur to target
    }

    private fun patchXml(xmlString: String, op: Element, log: (String) -> Unit): String {
        val cleanXml = xmlString.trimStart()
        val factory = DocumentBuilderFactory.newInstance()
        val doc = factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(cleanXml.toByteArray(StandardCharsets.UTF_8)))
        val xpath = XPathFactory.newInstance().newXPath()

        val children = op.childNodes
        for (i in 0 until children.length) {
            val o = children.item(i) as? Element ?: continue
            val tag = o.tagName.lowercase()
            val xp = o.getAttribute("xpath")
            if (xp.isBlank()) continue
            val nodes = xpath.evaluate(xp, doc, XPathConstants.NODESET) as NodeList
            if (nodes.length == 0) {
                log("⚠️ XPath tidak ketemu: $xp")
                continue
            }
            for (nIdx in 0 until nodes.length) {
                val n = nodes.item(nIdx) ?: continue
                when (tag) {
                    "add" -> {
                        val first = o.getAttribute("append").equals("first", ignoreCase = true)
                        val oKids = o.childNodes
                        for (k in 0 until oKids.length) {
                            val srcNode = oKids.item(k)
                            if (srcNode.nodeType == Node.ELEMENT_NODE) {
                                val srcElem = srcNode as Element
                                val txt = srcElem.textContent?.trim()
                                val dup = !txt.isNullOrEmpty() && (0 until n.childNodes.length).any { idx ->
                                    val ex = n.childNodes.item(idx) as? Element ?: return@any false
                                    ex.tagName == srcElem.tagName && ex.textContent?.trim().equals(txt, ignoreCase = true)
                                }
                                if (dup) continue
                            }
                            val imported = doc.importNode(srcNode, true)
                            if (first && n.firstChild != null) {
                                n.insertBefore(imported, n.firstChild)
                            } else {
                                n.appendChild(imported)
                            }
                        }
                    }
                    "remove" -> n.parentNode?.removeChild(n)
                    "replace" -> {
                        var hasChildElem = false
                        val oKids = o.childNodes
                        for (k in 0 until oKids.length) {
                            if (oKids.item(k).nodeType == Node.ELEMENT_NODE) {
                                hasChildElem = true
                                break
                            }
                        }
                        if (hasChildElem) {
                            val parent = n.parentNode
                            if (parent != null) {
                                for (k in 0 until oKids.length) {
                                    if (oKids.item(k).nodeType == Node.ELEMENT_NODE) {
                                        parent.insertBefore(doc.importNode(oKids.item(k), true), n)
                                    }
                                }
                                parent.removeChild(n)
                            }
                        } else {
                            n.textContent = o.textContent
                        }
                    }
                }
            }
            log("✔ XML <$tag> $xp")
        }

        val tf = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        }
        val sw = StringWriter()
        tf.transform(DOMSource(doc), StreamResult(sw))
        return sw.toString()
    }

    private fun isAndroidRiskyPath(path: String): Boolean {
        val lo = path.trim().lowercase()
        return lo.endsWith(".ymt") ||
            lo.endsWith(".bik") ||
            lo.endsWith(".rel") ||
            lo.endsWith("scaleform_platform_pc.rpf")
    }

    fun runOps(
        layer: RpfLayer,
        el: Element,
        zip: ZipFile,
        keyStore: KeyStoreManager,
        zipIndex: ZipEntryIndex = ZipEntryIndex(zip),
        skipAndroidRiskyFiles: Boolean = false,
        log: (String) -> Unit
    ) {
        val children = el.childNodes
        for (i in 0 until children.length) {
            val op = children.item(i) as? Element ?: continue
            when (op.tagName.lowercase()) {
                "add" -> {
                    val src = op.getAttribute("source").trim().takeIf { it.isNotBlank() }
                        ?: op.textContent.trim()
                    val dst = op.textContent.trim().replace('\\', '/').trimStart('/')
                    if (skipAndroidRiskyFiles && isAndroidRiskyPath(dst)) {
                        log("⏭️ Dilewati (Mode Aman Android): $dst")
                        continue
                    }
                    val ze = zipIndex.find(src)
                    if (ze == null) {
                        log("⚠️ Sumber tidak ada: $src")
                        continue
                    }
                    val parts = dst.split('/').filter { it.isNotEmpty() }
                    if (parts.isEmpty()) continue
                    val fn = parts.last()
                    val dir = ensureDir(layer.archive.root, parts.dropLast(1))
                    val removed = dir.children.filter { it.name.equals(fn, ignoreCase = true) }
                    if (removed.isNotEmpty()) {
                        dir.children.removeAll(removed)
                        removed.forEach { old ->
                            layer.modified.remove(old)
                            layer.modifiedFiles.remove(old)
                        }
                    }

                    val useStreaming = fn.endsWith(".rpf", ignoreCase = true) ||
                        fn.endsWith(".awc", ignoreCase = true) ||
                        ze.size > 262_144L ||
                        ze.size < 0L

                    if (useStreaming) {
                        val stageTmp = File.createTempFile("oiv_add_", "_${fn.replace('/', '_')}")
                        if (ze.size > 4L * 1024L * 1024L) {
                            log("⏳ Mengekstrak $dst (%.1f MB)...".format(ze.size / 1048576.0))
                        }
                        copyZipEntryToFile(zip, ze, stageTmp)
                        val decResult = maybeDecryptRpfFile(stageTmp, fn, keyStore, log)
                        val finalFile = decResult.first
                        if (decResult.second) {
                            stageTmp.delete()
                        }
                        layer.tempFiles += finalFile
                        val newEntry = Rpf7Engine.entryFromFile(fn, finalFile)
                        dir.children += newEntry
                        layer.modifiedFiles[newEntry] = finalFile
                        if (finalFile.length() >= 1048576L) {
                            log("✔ <add> $dst (%.1f MB)".format(finalFile.length() / 1048576.0))
                        } else {
                            log("✔ <add> $dst (%,d byte)".format(finalFile.length()))
                        }
                    } else {
                        val b = zip.getInputStream(ze).use { it.readBytes() }
                        val finalData = maybeDecryptRpfBytes(fn, b, keyStore, log)
                        val newEntry = Rpf7Engine.entryFromBytes(fn, finalData)
                        dir.children += newEntry
                        layer.modified[newEntry] = finalData
                        log("✔ <add> $dst (%,d byte)".format(finalData.size))
                    }
                }
                "delete" -> {
                    val p = op.textContent.trim()
                    val (parent, entry) = findAt(layer.archive.root, p)
                    if (parent != null && entry != null) {
                        parent.children.remove(entry)
                        layer.modified.remove(entry)
                        layer.modifiedFiles.remove(entry)
                        log("✔ <delete> $p")
                    }
                }
                "xml" -> {
                    val p = op.getAttribute("path")
                    val (_, entry) = findAt(layer.archive.root, p)
                    if (entry == null) {
                        log("⚠️ XML tidak ada: $p")
                        continue
                    }
                    val orig = BinaryUtils.textOf(Rpf7Engine.readEntryBytes(layer, entry, keyStore))
                    val patched = patchXml(orig, op, log)
                    layer.modified[entry] = patched.toByteArray(StandardCharsets.UTF_8)
                }
                "text" -> {
                    val p = op.getAttribute("path")
                    val (_, entry) = findAt(layer.archive.root, p)
                    if (entry == null) {
                        log("⚠️ Teks tidak ada: $p")
                        continue
                    }
                    var t = BinaryUtils.textOf(Rpf7Engine.readEntryBytes(layer, entry, keyStore))
                    val subNodes = op.childNodes
                    for (k in 0 until subNodes.length) {
                        val s = subNodes.item(k) as? Element ?: continue
                        when (s.tagName.lowercase()) {
                            "add" -> t += "\n" + s.textContent
                            "replace" -> {
                                val oldStr = s.getAttribute("old").takeIf { it.isNotEmpty() }
                                    ?: s.getElementsByTagName("old").let { if (it.length > 0) it.item(0).textContent else "" }
                                val newStr = s.getAttribute("new").takeIf { it.isNotEmpty() }
                                    ?: s.getElementsByTagName("new").let { if (it.length > 0) it.item(0).textContent else s.textContent }
                                if (oldStr.isNotEmpty()) t = t.replace(oldStr, newStr)
                            }
                        }
                    }
                    layer.modified[entry] = t.toByteArray(StandardCharsets.UTF_8)
                    log("✔ <text> $p")
                }
                "archive" -> {
                    val p = op.getAttribute("path")
                    if (skipAndroidRiskyFiles && isAndroidRiskyPath(p)) {
                        log("⏭️ Dilewati (Mode Aman Android): $p")
                        continue
                    }
                    val (_, entry) = findAt(layer.archive.root, p)
                    val parts = p.replace('\\', '/').split('/').filter { it.isNotEmpty() }
                    val name = parts.lastOrNull() ?: "archive.rpf"
                    if (entry == null) {
                        if (!createIfNotExist(op)) {
                            log("⚠️ RPF bersarang tidak ada: $p")
                            continue
                        }
                        log("✨ Membuat RPF baru (createIfNotExist): $p")
                        val nestedOutTmp = File.createTempFile("oiv_nest_new_", ".rpf")
                        val nestedLayer = RpfLayer(Rpf7Engine.createEmpty(name))
                        try {
                            runOps(nestedLayer, op, zip, keyStore, zipIndex, skipAndroidRiskyFiles, log)
                            Rpf7Engine.rebuildToFile(nestedLayer, nestedOutTmp, keyStore)
                        } catch (t: Throwable) {
                            nestedOutTmp.delete()
                            throw t
                        } finally {
                            nestedLayer.cleanupTempFiles()
                        }
                        layer.tempFiles += nestedOutTmp
                        val dir = ensureDir(layer.archive.root, parts.dropLast(1))
                        dir.children.removeAll { it.name.equals(name, ignoreCase = true) }
                        val newEntry = Rpf7Engine.entryFromFile(name, nestedOutTmp)
                        dir.children += newEntry
                        layer.modifiedFiles[newEntry] = nestedOutTmp
                        log("✔ Dibuat: $p")
                    } else {
                        log("📦 Membuka RPF bersarang: $p")
                        val nestedInTmp = File.createTempFile("oiv_nest_in_", ".rpf")
                        val nestedOutTmp = File.createTempFile("oiv_nest_out_", ".rpf")
                        try {
                            Rpf7Engine.extractEntryToFile(layer, entry, nestedInTmp, keyStore)
                            val nestedArch = Rpf7Engine.parseRpf(FileByteSource(nestedInTmp), name, keyStore)
                            val nestedLayer = RpfLayer(nestedArch, fileHandle = nestedInTmp)
                            try {
                                runOps(nestedLayer, op, zip, keyStore, zipIndex, skipAndroidRiskyFiles, log)
                                Rpf7Engine.rebuildToFile(nestedLayer, nestedOutTmp, keyStore)
                            } finally {
                                nestedLayer.cleanupTempFiles()
                            }
                            layer.tempFiles += nestedOutTmp
                            layer.modifiedFiles[entry] = nestedOutTmp
                            log("✔ Dikemas: $p")
                        } catch (t: Throwable) {
                            nestedOutTmp.delete()
                            throw t
                        } finally {
                            nestedInTmp.delete()
                        }
                    }
                }
            }
        }
    }

    fun maybeDecryptRpfBytes(
        fileName: String,
        bytes: ByteArray,
        keyStore: KeyStoreManager,
        log: (String) -> Unit
    ): ByteArray {
        if (!fileName.endsWith(".rpf", ignoreCase = true) || bytes.size < 16) return bytes
        if (BinaryUtils.i32le(bytes, 0) != 0x52504637) return bytes
        return try {
            val arch = Rpf7Engine.parseRpf(MemoryByteSource(bytes), fileName, keyStore)
            if (arch.encryption == RpfEncryption.OPEN || arch.encryption == RpfEncryption.NONE) {
                bytes
            } else {
                log("🔓 Mengonversi $fileName (${arch.encryption.label}) → OPEN...")
                val layer = RpfLayer(arch)
                val out = File.createTempFile("oiv_dec_", ".rpf")
                try {
                    Rpf7Engine.decryptArchiveToOpen(layer, decryptNestedRpfs = true, keyStore = keyStore, outputFile = out)
                    out.readBytes()
                } finally {
                    out.delete()
                }
            }
        } catch (e: RpfEncryptionException) {
            log("⚠️ $fileName terenkripsi ${e.encryption.label} dan kuncinya belum dimuat. Disalin apa adanya.")
            bytes
        } catch (_: Throwable) {
            bytes
        }
    }

    /**
     * Versi streaming berbasis File untuk file .rpf berukuran besar (mis. dlc.rpf > 500 MB - 2 GB)
     * agar tidak memakan RAM. MengembalikanPair(resultFile, shouldDeleteResultFile).
     */
    fun maybeDecryptRpfFile(
        srcFile: File,
        fileName: String,
        keyStore: KeyStoreManager,
        log: (String) -> Unit
    ): Pair<File, Boolean> {
        if (!fileName.endsWith(".rpf", ignoreCase = true) || srcFile.length() < 16L) return srcFile to false
        val magicHdr = FileByteSource(srcFile).readSlice(0L, 16)
        if (magicHdr.size < 16 || BinaryUtils.i32le(magicHdr, 0) != 0x52504637) return srcFile to false
        return try {
            val arch = Rpf7Engine.parseRpf(FileByteSource(srcFile), fileName, keyStore)
            if (arch.encryption == RpfEncryption.OPEN || arch.encryption == RpfEncryption.NONE) {
                srcFile to false
            } else {
                log("🔓 Mengonversi $fileName (${arch.encryption.label}) → OPEN...")
                val layer = RpfLayer(arch, fileHandle = srcFile)
                val out = File.createTempFile("oiv_dec_stream_", ".rpf", srcFile.parentFile)
                try {
                    Rpf7Engine.decryptArchiveToOpen(
                        layer = layer,
                        decryptNestedRpfs = true,
                        keyStore = keyStore,
                        outputFile = out,
                        onProgress = log
                    )
                    out to true
                } catch (t: Throwable) {
                    out.delete()
                    throw t
                }
            }
        } catch (e: RpfEncryptionException) {
            log("⚠️ $fileName terenkripsi ${e.encryption.label} dan kuncinya belum dimuat. Disalin apa adanya.")
            srcFile to false
        } catch (_: Throwable) {
            srcFile to false
        }
    }

    private fun prefersAndroidAlias(gameRoot: File): Boolean {
        if (File(gameRoot, "android").isDirectory) return true
        val upd = File(gameRoot, "update")
        if (upd.isDirectory && File(upd, "android").isDirectory && !File(upd, "x64").isDirectory) return true
        return false
    }

    private fun resolveDevicePath(root: File, rel: String, mustExist: Boolean, aliasNew: Boolean): File? {
        var cur = root
        val parts = rel.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        for (i in parts.indices) {
            val part = parts[i]
            val children = cur.listFiles()
            if (children == null) {
                return if (mustExist) null else {
                    val tail = parts.drop(i).joinToString("/") { if (aliasNew) aliasNames(it).last() else it }
                    File(cur, tail)
                }
            }
            val exact = children.firstOrNull { it.name.equals(part, ignoreCase = true) }
            val match = exact ?: children.firstOrNull { f ->
                aliasNames(part).drop(1).any { it.equals(f.name, ignoreCase = true) }
            }
            if (match == null) {
                return if (mustExist) null else {
                    val tail = parts.drop(i).joinToString("/") { if (aliasNew) aliasNames(it).last() else it }
                    File(cur, tail)
                }
            }
            cur = match
        }
        return cur
    }

    private fun resolveGameRelative(
        gameRoot: File,
        rawRel: String,
        mustExist: Boolean,
        aliasNew: Boolean
    ): File? {
        val clean = rawRel.replace('\\', '/').trimStart('/')
        val hasModsDir = File(gameRoot, "mods").isDirectory
        val strippedMods = clean.replace(Regex("^mods/", RegexOption.IGNORE_CASE), "")

        if (clean.startsWith("mods/", ignoreCase = true)) {
            if (hasModsDir) {
                val inMods = resolveDevicePath(gameRoot, clean, mustExist = true, aliasNew = aliasNew)
                if (inMods != null) return inMods
            }
            val directExisting = resolveDevicePath(gameRoot, strippedMods, mustExist = true, aliasNew = aliasNew)
            if (directExisting != null) return directExisting
            return if (mustExist) {
                null
            } else {
                val useRel = if (hasModsDir) clean else strippedMods
                resolveDevicePath(gameRoot, useRel, mustExist = false, aliasNew = aliasNew)
            }
        }
        return resolveDevicePath(gameRoot, clean, mustExist = mustExist, aliasNew = aliasNew)
    }

    fun installToGameFolder(
        pkg: OivPackage,
        gameRoot: File,
        keyStore: KeyStoreManager,
        selectedTaskIndices: Set<Int>? = null,
        selectedAddIndices: Set<Int>? = null,
        skipAndroidRiskyFiles: Boolean = false,
        log: (String) -> Unit
    ): Int {
        var ok = 0
        val useAndroidAlias = prefersAndroidAlias(gameRoot)
        log("▶ Folder game: ${gameRoot.absolutePath}")
        if (skipAndroidRiskyFiles) {
            log("🛡️ Mode Aman Android aktif: melewati .ymt, .bik, .rel, & scaleform_platform_pc.rpf")
        }

        ZipFile(pkg.oivFile).use { zip ->
            val zipIndex = ZipEntryIndex(zip)
            for ((taskIdx, task) in pkg.archiveTasks.withIndex()) {
                if (selectedTaskIndices != null && taskIdx !in selectedTaskIndices) {
                    log("⏭️ Dilewati (tidak dicentang): ${task.path}")
                    continue
                }
                val rel = task.path.replace('\\', '/').trimStart('/')
                var target = resolveGameRelative(gameRoot, rel, mustExist = true, aliasNew = false)
                var made = false
                if (target == null) {
                    if (!isDlcCreationTask(rel, task.element)) {
                        log("⚠️ Tidak ditemukan di folder game: $rel")
                        continue
                    }
                    target = resolveGameRelative(gameRoot, rel, mustExist = false, aliasNew = useAndroidAlias)
                    if (target == null) {
                        log("⚠️ Path target tidak valid: $rel")
                        continue
                    }
                    made = true
                }
                val tail = target.absolutePath.removePrefix(gameRoot.absolutePath.trimEnd('/') + "/")
                if (!tail.equals(rel, ignoreCase = true)) {
                    log("🔁 Path disesuaikan: $rel → $tail")
                }
                try {
                    if (made) {
                        log("✨ Membuat RPF baru: $tail")
                        val layer = RpfLayer(Rpf7Engine.createEmpty(target.name))
                        try {
                            runOps(layer, task.element, zip, keyStore, zipIndex, skipAndroidRiskyFiles, log)
                            log("⏳ Membangun RPF...")
                            DeviceStorage.atomicWriteFile(target) { tmp ->
                                Rpf7Engine.rebuildToFile(layer, tmp, keyStore)
                            }
                        } finally {
                            layer.cleanupTempFiles()
                        }
                        log("✅ Dibuat: $tail")
                        ok++
                    } else {
                        log("▶ $tail (%.1f MB)".format(target.length() / 1048576.0))
                        val arch = Rpf7Engine.parseRpf(FileByteSource(target), target.name, keyStore)
                        if (arch.encryption != RpfEncryption.OPEN && arch.encryption != RpfEncryption.NONE) {
                            log("🔓 Mendekripsi arsip (${arch.encryption.label})...")
                        }
                        val layer = RpfLayer(arch, fileHandle = target)
                        try {
                            runOps(layer, task.element, zip, keyStore, zipIndex, skipAndroidRiskyFiles, log)
                            log("⏳ Membangun ulang RPF...")
                            val bak = File(target.parentFile, "${target.name}.bak")
                            if (DeviceStorage.copyBackupOnce(target, bak)) {
                                log("💾 Backup: ${bak.name}")
                            } else {
                                log("💾 Backup sudah ada, dipertahankan: ${bak.name}")
                            }
                            DeviceStorage.atomicWriteFile(target) { tmp ->
                                Rpf7Engine.rebuildToFile(layer, tmp, keyStore)
                            }
                        } finally {
                            layer.cleanupTempFiles()
                        }
                        log("✅ Terinstal: $tail")
                        ok++
                    }
                } catch (t: Throwable) {
                    log("❌ $rel: ${t.message ?: t.javaClass.simpleName}")
                }
            }

            for ((addIdx, a) in pkg.modsAdds.withIndex()) {
                if (selectedAddIndices != null && addIdx !in selectedAddIndices) {
                    log("⏭️ Dilewati (tidak dicentang): ${a.destination}")
                    continue
                }
                val ze = zipIndex.find(a.source)
                if (ze == null) {
                    log("⚠️ Sumber tidak ada: ${a.source}")
                    continue
                }
                val dstClean = a.destination.replace('\\', '/').trimStart('/')
                if (skipAndroidRiskyFiles && isAndroidRiskyPath(dstClean)) {
                    log("⏭️ Dilewati (Mode Aman Android): $dstClean")
                    continue
                }
                val target = resolveGameRelative(gameRoot, dstClean, mustExist = false, aliasNew = useAndroidAlias) ?: continue
                val tail = target.absolutePath.removePrefix(gameRoot.absolutePath.trimEnd('/') + "/")
                if (!tail.equals(dstClean, ignoreCase = true)) {
                    log("🔁 Path disesuaikan: $dstClean → $tail")
                }
                val stageTmp = File.createTempFile("oiv_stage_", "_" + target.name.replace('/', '_'))
                var decResult: Pair<File, Boolean>? = null
                try {
                    log("⏳ Mengekstrak $tail (%.1f MB)...".format((ze.size.coerceAtLeast(0L)) / 1048576.0))
                    copyZipEntryToFile(zip, ze, stageTmp)
                    decResult = maybeDecryptRpfFile(stageTmp, target.name, keyStore, log)
                    val outFile = decResult.first
                    if (target.exists()) {
                        val bak = File(target.parentFile, "${target.name}.bak")
                        if (DeviceStorage.copyBackupOnce(target, bak)) {
                            log("💾 Backup: ${bak.name}")
                        }
                    }
                    DeviceStorage.atomicWriteFromFile(target, outFile)
                    log("✅ Ditulis: $tail (%.1f MB)".format(outFile.length() / 1048576.0))
                    ok++
                } catch (t: Throwable) {
                    log("❌ $dstClean: ${t.message ?: t.javaClass.simpleName}")
                } finally {
                    if (decResult != null && decResult.second) decResult.first.delete()
                    stageTmp.delete()
                }
            }
        }

        log(
            if (ok > 0) "🎉 Selesai: $ok item terinstal. Backup asli: file .bak di samping tiap file."
            else "Tidak ada yang terinstal."
        )
        return ok
    }
}
