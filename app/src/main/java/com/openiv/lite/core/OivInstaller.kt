package com.openiv.lite.core

import com.openiv.lite.crypto.KeyStoreManager
import com.openiv.lite.storage.DeviceStorage
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.NodeList
import java.io.ByteArrayInputStream
import java.io.File
import java.io.StringWriter
import java.nio.charset.StandardCharsets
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
    val entries: List<ZipItem>,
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

    fun parsePackage(zipBytes: ByteArray): OivPackage {
        val entries = BinaryUtils.zipRead(ByteArrayInputStream(zipBytes))
        val assembly = entries.firstOrNull { it.path.equals("assembly.xml", ignoreCase = true) }
            ?: throw IllegalArgumentException("assembly.xml tidak ditemukan di dalam paket .OIV.")
        val xmlStr = BinaryUtils.textOf(assembly.data)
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
        if (contentList.length > 0) {
            val content = contentList.item(0) as Element
            val children = content.childNodes
            for (i in 0 until children.length) {
                val el = children.item(i) as? Element ?: continue
                when (el.tagName.lowercase()) {
                    "add" -> {
                        val src = el.getAttribute("source").takeIf { it.isNotBlank() } ?: el.textContent.trim()
                        val dst = el.textContent.trim().replace('\\', '/').trimStart('/')
                        adds += OivAddModFile(src, dst)
                    }
                    "archive" -> {
                        val path = el.getAttribute("path").ifBlank { "archive.rpf" }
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
            entries = entries,
            modsAdds = adds,
            archiveTasks = tasks
        )
    }

    fun findContent(entries: List<ZipItem>, src: String?): ByteArray? {
        if (src.isNullOrBlank()) return null
        val clean = src.replace('\\', '/').trimStart('/').lowercase()
        val candidates = listOf(if (clean.startsWith("content/")) clean else "content/$clean", clean)
        for (c in candidates) {
            entries.firstOrNull { it.path.lowercase() == c }?.let { return it.data }
        }
        return entries.firstOrNull { it.path.lowercase().endsWith("/$clean") }?.data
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
                sub = RpfEntry.Directory(aliasNames(p).last())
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
        val factory = DocumentBuilderFactory.newInstance()
        val doc = factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(xmlString.toByteArray(StandardCharsets.UTF_8)))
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
                            val imported = doc.importNode(oKids.item(k), true)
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
        }
        val sw = StringWriter()
        tf.transform(DOMSource(doc), StreamResult(sw))
        return sw.toString()
    }

    fun runOps(
        layer: RpfLayer,
        el: Element,
        entries: List<ZipItem>,
        keyStore: KeyStoreManager,
        log: (String) -> Unit
    ) {
        val children = el.childNodes
        for (i in 0 until children.length) {
            val op = children.item(i) as? Element ?: continue
            when (op.tagName.lowercase()) {
                "add" -> {
                    val src = op.getAttribute("source").takeIf { it.isNotBlank() } ?: op.textContent.trim()
                    val dst = op.textContent.trim().replace('\\', '/').trimStart('/')
                    val b = findContent(entries, src)
                    if (b == null) {
                        log("⚠️ Sumber tidak ada: $src")
                        continue
                    }
                    val parts = dst.split('/').filter { it.isNotEmpty() }
                    if (parts.isEmpty()) continue
                    val fn = parts.last()
                    val dir = ensureDir(layer.archive.root, parts.dropLast(1))
                    dir.children.removeAll { it.name.equals(fn, ignoreCase = true) }
                    val newEntry = Rpf7Engine.entryFromBytes(fn, b)
                    dir.children += newEntry
                    layer.modified[newEntry] = b
                    log("✔ <add> $dst (%,d byte)".format(b.size))
                }
                "delete" -> {
                    val p = op.textContent.trim()
                    val (parent, entry) = findAt(layer.archive.root, p)
                    if (parent != null && entry != null) {
                        parent.children.remove(entry)
                        layer.modified.remove(entry)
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
                    val (_, entry) = findAt(layer.archive.root, p)
                    val parts = p.replace('\\', '/').split('/').filter { it.isNotEmpty() }
                    val name = parts.lastOrNull() ?: "archive.rpf"
                    if (entry == null) {
                        if (!createIfNotExist(op)) {
                            log("⚠️ RPF bersarang tidak ada: $p")
                            continue
                        }
                        log("✨ Membuat RPF baru (createIfNotExist): $p")
                        val nestedLayer = RpfLayer(Rpf7Engine.createEmpty(name))
                        runOps(nestedLayer, op, entries, keyStore, log)
                        val rebuilt = Rpf7Engine.rebuildToBytes(nestedLayer, keyStore)
                        val dir = ensureDir(layer.archive.root, parts.dropLast(1))
                        dir.children.removeAll { it.name.equals(name, ignoreCase = true) }
                        val newEntry = Rpf7Engine.entryFromBytes(name, rebuilt)
                        dir.children += newEntry
                        layer.modified[newEntry] = rebuilt
                        log("✔ Dibuat: $p")
                    } else {
                        log("📦 Membuka RPF bersarang: $p")
                        val nestedBytes = Rpf7Engine.readEntryBytes(layer, entry, keyStore)
                        val nestedArch = Rpf7Engine.parseRpf(MemoryByteSource(nestedBytes), name, keyStore)
                        val nestedLayer = RpfLayer(nestedArch)
                        runOps(nestedLayer, op, entries, keyStore, log)
                        layer.modified[entry] = Rpf7Engine.rebuildToBytes(nestedLayer, keyStore)
                        log("✔ Dikemas: $p")
                    }
                }
            }
        }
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

    fun installToGameFolder(
        pkg: OivPackage,
        gameRoot: File,
        keyStore: KeyStoreManager,
        log: (String) -> Unit
    ): Int {
        var ok = 0
        log("▶ Folder game: ${gameRoot.absolutePath}")
        for (task in pkg.archiveTasks) {
            val rel = task.path.replace('\\', '/').trimStart('/')
            var target = resolveDevicePath(gameRoot, rel, mustExist = true, aliasNew = false)
            var made = false
            if (target == null) {
                if (!createIfNotExist(task.element)) {
                    log("⚠️ Tidak ditemukan di folder game: $rel")
                    continue
                }
                target = resolveDevicePath(gameRoot, rel, mustExist = false, aliasNew = true)!!
                made = true
            }
            val tail = target.absolutePath.removePrefix(gameRoot.absolutePath.trimEnd('/') + "/")
            if (!tail.equals(rel, ignoreCase = true)) {
                log("🔁 Nama disesuaikan: $rel → $tail")
            }
            try {
                if (made) {
                    log("✨ Membuat RPF baru (createIfNotExist): $tail")
                    val layer = RpfLayer(Rpf7Engine.createEmpty(target.name))
                    runOps(layer, task.element, pkg.entries, keyStore, log)
                    log("⏳ Membangun RPF...")
                    DeviceStorage.atomicWriteFile(target) { tmp ->
                        Rpf7Engine.rebuildToFile(layer, tmp, keyStore)
                    }
                    log("✅ Dibuat: $rel")
                    ok++
                } else {
                    log("▶ $rel (%.1f MB)".format(target.length() / 1048576.0))
                    val arch = Rpf7Engine.parseRpf(FileByteSource(target), target.name, keyStore)
                    if (arch.encryption != RpfEncryption.OPEN && arch.encryption != RpfEncryption.NONE) {
                        log("🔓 Mendekripsi arsip (${arch.encryption.label})...")
                    }
                    val layer = RpfLayer(arch, fileHandle = target)
                    runOps(layer, task.element, pkg.entries, keyStore, log)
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
                    log("✅ Terinstal: $rel")
                    ok++
                }
            } catch (e: Exception) {
                log("❌ $rel: ${e.message}")
            }
        }

        for (a in pkg.modsAdds) {
            val data = findContent(pkg.entries, a.source)
            if (data == null) {
                log("⚠️ Sumber tidak ada: ${a.source}")
                continue
            }
            val rel = "mods/" + a.destination.replace(Regex("^mods/", RegexOption.IGNORE_CASE), "")
            val target = resolveDevicePath(gameRoot, rel, mustExist = false, aliasNew = false) ?: continue
            try {
                if (target.exists()) {
                    val bak = File(target.parentFile, "${target.name}.bak")
                    if (DeviceStorage.copyBackupOnce(target, bak)) {
                        log("💾 Backup: ${bak.name}")
                    }
                }
                DeviceStorage.atomicWriteBytes(target, data)
                log("✅ Ditulis: $rel")
                ok++
            } catch (e: Exception) {
                log("❌ $rel: ${e.message}")
            }
        }

        log(
            if (ok > 0) "🎉 Selesai: $ok item terinstal. Backup asli: file .bak di samping tiap RPF."
            else "Tidak ada yang terinstal."
        )
        return ok
    }
}
