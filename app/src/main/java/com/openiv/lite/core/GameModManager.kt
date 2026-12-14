package com.openiv.lite.core

import com.openiv.lite.crypto.KeyStoreManager
import com.openiv.lite.storage.DeviceStorage
import org.w3c.dom.Comment
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.File
import java.io.StringWriter
import java.nio.charset.StandardCharsets
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

data class DlcEntryItem(
    val path: String,
    val folderName: String,
    val enabled: Boolean,
    val isVanilla: Boolean,
    val installedOnDisk: Boolean,
    val diskSizeBytes: Long
)

data class BakBackupItem(
    val bakFile: File,
    val targetFile: File,
    val relativePath: String,
    val bakSizeBytes: Long,
    val targetExists: Boolean,
    val targetSizeBytes: Long,
    val lastModifiedMs: Long
)

data class GameWorkspaceScan(
    val gameRoot: File,
    val updateRpfFile: File?,
    val dlclistItems: List<DlcEntryItem>,
    val hasGameConfig: Boolean,
    val dlcListError: String? = null,
    val bakBackups: List<BakBackupItem>
)

object GameModManager {

    private val VANILLA_DLC_PREFIXES = listOf(
        "mpheist",
        "mppatchesng",
        "patchday",
        "mpchristmas",
        "mpluxe",
        "mpreplay",
        "mplowrider",
        "mphalloween",
        "mpapartment",
        "mpxmas",
        "mpjanuary",
        "mpvalentines",
        "mpexecutive",
        "mpstunt",
        "mpimportexport",
        "mpbiker",
        "mpspecialraces",
        "mpgunrunning",
        "mpairraces",
        "mpsmuggler",
        "mpassault",
        "mpbattle",
        "mpvinewood",
        "mpsum",
        "mptuner",
        "mpsecurity",
        "mpg9ec",
        "mp2023_",
        "mp2024_",
        "mp2025_",
        "mp2026_",
        "patch2023_",
        "patch2024_",
        "patch2025_",
        "patch2026_"
    )

    private val DISABLED_COMMENT_REGEX = Regex(
        """^(?:OPENIV_DISABLED|DISABLED)\s*:\s*(?:<Item>)?\s*([^<\s]+)\s*(?:</Item>)?$""",
        RegexOption.IGNORE_CASE
    )

    fun isVanillaDlc(folderName: String): Boolean {
        val lo = folderName.trim().lowercase()
        if (lo.isEmpty()) return false
        return VANILLA_DLC_PREFIXES.any { lo.startsWith(it) }
    }

    fun extractFolderName(dlcPath: String): String {
        val clean = dlcPath.trim().replace('\\', '/').trimEnd('/')
        return clean.substringAfterLast('/').ifEmpty { clean }
    }

    private fun isAndroidLayout(gameRoot: File): Boolean {
        if (File(gameRoot, "update/android").isDirectory || File(gameRoot, "android").isDirectory) return true
        val lo = gameRoot.absolutePath.lowercase()
        return lo.contains("com.thegwchr.fuzzy") || lo.contains("com.stefant.sttv")
    }

    fun detectCandidateGameFolders(): List<File> {
        val root = DeviceStorage.defaultRootDir()
        val rawCandidates = listOf(
            File(root, "com.thegwchr.fuzzy/files/game"),
            File(root, "com.stefant.sttv/files/game"),
            File(root, "Android/data/com.thegwchr.fuzzy/files/game"),
            File(root, "Android/data/com.stefant.sttv/files/game"),
            File(root, "com.thegwchr.fuzzy/files"),
            File(root, "com.stefant.sttv/files"),
            File(root, "GTA5")
        )
        val dedup = LinkedHashMap<String, File>()
        for (cand in rawCandidates) {
            val resolved = OivInstaller.normalizeGameRootOrNull(cand) ?: continue
            dedup.putIfAbsent(resolved.absolutePath, resolved)
        }
        return dedup.values.toList()
    }

    fun resolveUpdateRpf(gameRoot: File): File? {
        val effectiveRoot = OivInstaller.normalizeGameRootOrNull(gameRoot) ?: gameRoot
        val androidLayout = isAndroidLayout(effectiveRoot)
        val directCandidates = if (androidLayout) {
            listOf(
                File(effectiveRoot, "update/update.rpf"),
                File(effectiveRoot, "mods/update/update.rpf")
            )
        } else {
            listOf(
                File(effectiveRoot, "mods/update/update.rpf"),
                File(effectiveRoot, "update/update.rpf")
            )
        }
        directCandidates.firstOrNull { it.isFile }?.let { return it }

        // Cek apabila user memilih folder induk .../files (satu tingkat di atas game/)
        val subGameCandidates = listOf(
            File(effectiveRoot, "game/update/update.rpf"),
            File(effectiveRoot, "game/mods/update/update.rpf")
        )
        subGameCandidates.firstOrNull { it.isFile }?.let { return it }

        val updateDir = effectiveRoot.listFiles()?.firstOrNull { it.isDirectory && it.name.equals("update", ignoreCase = true) }
        return updateDir?.listFiles()?.firstOrNull { it.isFile && it.name.equals("update.rpf", ignoreCase = true) }
    }

    private fun findDlcRpfOnDisk(gameRoot: File, folderName: String): Pair<Boolean, Long> {
        if (folderName.isBlank()) return false to 0L
        val effectiveRoot = OivInstaller.normalizeGameRootOrNull(gameRoot) ?: gameRoot
        val dirsToCheck = if (isAndroidLayout(effectiveRoot)) {
            listOf(
                "update/android/dlcpacks",
                "update/x64/dlcpacks",
                "game/update/android/dlcpacks",
                "game/update/x64/dlcpacks",
                "mods/update/android/dlcpacks",
                "mods/update/x64/dlcpacks"
            )
        } else {
            listOf(
                "mods/update/android/dlcpacks",
                "mods/update/x64/dlcpacks",
                "update/android/dlcpacks",
                "update/x64/dlcpacks",
                "game/update/android/dlcpacks",
                "game/update/x64/dlcpacks"
            )
        }
        for (rel in dirsToCheck) {
            val base = File(effectiveRoot, rel)
            if (!base.isDirectory) continue
            val direct = File(base, "$folderName/dlc.rpf")
            if (direct.isFile) return true to direct.length()
            val matchFolder = base.listFiles()?.firstOrNull {
                it.isDirectory && it.name.equals(folderName, ignoreCase = true)
            }
            if (matchFolder != null) {
                val rpf = matchFolder.listFiles()?.firstOrNull {
                    it.isFile && it.name.equals("dlc.rpf", ignoreCase = true)
                }
                if (rpf != null) return true to rpf.length()
            }
        }
        return false to 0L
    }

    private fun findRpfEntryByPath(root: RpfEntry.Directory, path: String): RpfEntry? {
        val parts = path.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        var cur: RpfEntry.Directory = root
        for (i in 0 until parts.size - 1) {
            cur = cur.children.filterIsInstance<RpfEntry.Directory>()
                .firstOrNull { it.name.equals(parts[i], ignoreCase = true) } ?: return null
        }
        return cur.children.firstOrNull { it !is RpfEntry.Directory && it.name.equals(parts.last(), ignoreCase = true) }
    }

    fun parseDlcListXml(xmlText: String, gameRoot: File): List<DlcEntryItem> {
        val clean = xmlText.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
        }.newDocumentBuilder().parse(ByteArrayInputStream(clean.toByteArray(StandardCharsets.UTF_8)))

        val pathsNode = doc.getElementsByTagName("Paths").let {
            if (it.length > 0) it.item(0) as? Element else doc.documentElement
        } ?: return emptyList()

        val items = mutableListOf<DlcEntryItem>()
        val seenLower = HashSet<String>()

        fun addItem(rawPath: String, enabled: Boolean) {
            val p = rawPath.trim()
            if (p.isEmpty()) return
            val key = p.lowercase()
            if (!seenLower.add(key)) {
                if (enabled) {
                    val idx = items.indexOfFirst { it.path.lowercase() == key }
                    if (idx >= 0 && !items[idx].enabled) {
                        items[idx] = items[idx].copy(enabled = true)
                    }
                }
                return
            }
            val folderName = extractFolderName(p)
            val (exists, sizeBytes) = findDlcRpfOnDisk(gameRoot, folderName)
            items += DlcEntryItem(
                path = p,
                folderName = folderName,
                enabled = enabled,
                isVanilla = isVanillaDlc(folderName),
                installedOnDisk = exists,
                diskSizeBytes = sizeBytes
            )
        }

        val children = pathsNode.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            when (node.nodeType) {
                Node.ELEMENT_NODE -> {
                    val el = node as Element
                    if (el.tagName.equals("Item", ignoreCase = true)) {
                        addItem(el.textContent ?: "", enabled = true)
                    }
                }
                Node.COMMENT_NODE -> {
                    val text = (node as Comment).data?.trim() ?: ""
                    val match = DISABLED_COMMENT_REGEX.find(text)
                    if (match != null) {
                        addItem(match.groupValues[1], enabled = false)
                    }
                }
            }
        }
        return items
    }

    fun rebuildDlcListXml(originalXmlText: String, items: List<DlcEntryItem>): String {
        val clean = originalXmlText.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
        }.newDocumentBuilder().parse(ByteArrayInputStream(clean.toByteArray(StandardCharsets.UTF_8)))

        val pathsNode = doc.getElementsByTagName("Paths").let {
            if (it.length > 0) it.item(0) as? Element else doc.documentElement
        } ?: throw IllegalStateException("Tag <Paths> tidak ditemukan di dlclist.xml.")

        val toRemove = mutableListOf<Node>()
        val children = pathsNode.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            when (node.nodeType) {
                Node.ELEMENT_NODE -> {
                    if ((node as Element).tagName.equals("Item", ignoreCase = true)) {
                        toRemove += node
                    }
                }
                Node.COMMENT_NODE -> {
                    val text = (node as Comment).data?.trim() ?: ""
                    if (DISABLED_COMMENT_REGEX.containsMatchIn(text)) {
                        toRemove += node
                    }
                }
                Node.TEXT_NODE -> {
                    if (node.nodeValue.isNullOrBlank()) {
                        toRemove += node
                    }
                }
            }
        }
        toRemove.forEach { pathsNode.removeChild(it) }

        for (item in items) {
            pathsNode.appendChild(doc.createTextNode("\n    "))
            if (item.enabled) {
                val el = doc.createElement("Item")
                el.textContent = item.path
                pathsNode.appendChild(el)
            } else {
                val safePath = item.path.replace("--", "-")
                pathsNode.appendChild(doc.createComment(" OPENIV_DISABLED: $safePath "))
            }
        }
        pathsNode.appendChild(doc.createTextNode("\n  "))

        val tf = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no")
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        }
        val sw = StringWriter()
        tf.transform(DOMSource(doc), StreamResult(sw))
        return sw.toString()
    }

    fun scanBakFiles(gameRoot: File): List<BakBackupItem> {
        if (!gameRoot.isDirectory) return emptyList()
        val rootPrefix = gameRoot.absolutePath.trimEnd('/') + "/"
        val results = mutableListOf<BakBackupItem>()

        fun walk(dir: File, depth: Int) {
            if (depth > 6) return
            val children = dir.listFiles() ?: return
            for (f in children) {
                if (f.isDirectory) {
                    if (!f.name.startsWith(".")) {
                        walk(f, depth + 1)
                    }
                } else if (f.isFile && f.name.endsWith(".bak", ignoreCase = true) &&
                    !f.name.endsWith(".oivbak", ignoreCase = true)
                ) {
                    val originalName = f.name.substring(0, f.name.length - 4)
                    if (originalName.isEmpty()) continue
                    val target = File(f.parentFile, originalName)
                    val rel = target.absolutePath.removePrefix(rootPrefix)
                    results += BakBackupItem(
                        bakFile = f,
                        targetFile = target,
                        relativePath = rel,
                        bakSizeBytes = f.length(),
                        targetExists = target.isFile,
                        targetSizeBytes = if (target.isFile) target.length() else 0L,
                        lastModifiedMs = f.lastModified()
                    )
                }
            }
        }

        walk(gameRoot, 0)
        return results.sortedWith(
            compareBy<BakBackupItem> { !it.relativePath.endsWith("update.rpf", ignoreCase = true) }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.relativePath }
        )
    }

    fun scanWorkspace(gameRoot: File, keyStore: KeyStoreManager): GameWorkspaceScan {
        val effectiveRoot = OivInstaller.normalizeGameRootOrNull(gameRoot) ?: gameRoot
        val updateRpf = resolveUpdateRpf(effectiveRoot)
        val baks = scanBakFiles(effectiveRoot)
        if (updateRpf == null) {
            return GameWorkspaceScan(
                gameRoot = effectiveRoot,
                updateRpfFile = null,
                dlclistItems = emptyList(),
                hasGameConfig = false,
                dlcListError = "update/update.rpf tidak ditemukan di folder ini.",
                bakBackups = baks
            )
        }
        return try {
            val arch = Rpf7Engine.parseRpf(FileByteSource(updateRpf), updateRpf.name, keyStore)
            val layer = RpfLayer(arch, fileHandle = updateRpf)
            val dlcEntry = findRpfEntryByPath(arch.root, "common/data/dlclist.xml")
            val hasGameConfig = findRpfEntryByPath(arch.root, "common/data/gameconfig.xml") != null
            if (dlcEntry == null) {
                GameWorkspaceScan(
                    gameRoot = gameRoot,
                    updateRpfFile = updateRpf,
                    dlclistItems = emptyList(),
                    hasGameConfig = hasGameConfig,
                    dlcListError = "common/data/dlclist.xml tidak ditemukan di update.rpf.",
                    bakBackups = baks
                )
            } else {
                val xmlBytes = Rpf7Engine.readEntryBytes(layer, dlcEntry, keyStore)
                val xmlText = BinaryUtils.textOf(xmlBytes)
                val items = parseDlcListXml(xmlText, effectiveRoot)
                GameWorkspaceScan(
                    gameRoot = effectiveRoot,
                    updateRpfFile = updateRpf,
                    dlclistItems = items,
                    hasGameConfig = hasGameConfig,
                    dlcListError = null,
                    bakBackups = baks
                )
            }
        } catch (t: Throwable) {
            GameWorkspaceScan(
                gameRoot = effectiveRoot,
                updateRpfFile = updateRpf,
                dlclistItems = emptyList(),
                hasGameConfig = false,
                dlcListError = t.message ?: t.javaClass.simpleName,
                bakBackups = baks
            )
        }
    }

    fun saveDlcListToUpdateRpf(
        updateRpf: File,
        items: List<DlcEntryItem>,
        keyStore: KeyStoreManager
    ): Boolean {
        val arch = Rpf7Engine.parseRpf(FileByteSource(updateRpf), updateRpf.name, keyStore)
        val layer = RpfLayer(arch, fileHandle = updateRpf)
        try {
            val dlcEntry = findRpfEntryByPath(arch.root, "common/data/dlclist.xml")
                ?: throw IllegalStateException("common/data/dlclist.xml tidak ditemukan di ${updateRpf.name}.")
            val origBytes = Rpf7Engine.readEntryBytes(layer, dlcEntry, keyStore)
            val updatedXml = rebuildDlcListXml(BinaryUtils.textOf(origBytes), items)
            layer.modified[dlcEntry] = updatedXml.toByteArray(StandardCharsets.UTF_8)

            val bak = File(updateRpf.parentFile, "${updateRpf.name}.bak")
            val createdBackup = DeviceStorage.copyBackupOnce(updateRpf, bak)
            DeviceStorage.atomicWriteFile(updateRpf) { tmp ->
                Rpf7Engine.rebuildToFile(layer, tmp, keyStore)
            }
            return createdBackup
        } finally {
            layer.cleanupTempFiles()
        }
    }

    fun replaceGameConfigInUpdateRpf(
        updateRpf: File,
        newGameConfigBytes: ByteArray,
        keyStore: KeyStoreManager
    ): Boolean {
        val arch = Rpf7Engine.parseRpf(FileByteSource(updateRpf), updateRpf.name, keyStore)
        val layer = RpfLayer(arch, fileHandle = updateRpf)
        try {
            val dataDir = arch.root.children.filterIsInstance<RpfEntry.Directory>()
                .firstOrNull { it.name.equals("common", ignoreCase = true) }
                ?.children?.filterIsInstance<RpfEntry.Directory>()
                ?.firstOrNull { it.name.equals("data", ignoreCase = true) }
                ?: throw IllegalStateException("Folder common/data tidak ditemukan di ${updateRpf.name}.")

            val existing = dataDir.children.firstOrNull {
                it !is RpfEntry.Directory && it.name.equals("gameconfig.xml", ignoreCase = true)
            }
            if (existing != null) {
                layer.modified[existing] = newGameConfigBytes
            } else {
                val newEntry = Rpf7Engine.entryFromBytes("gameconfig.xml", newGameConfigBytes)
                dataDir.children += newEntry
                layer.modified[newEntry] = newGameConfigBytes
            }

            val bak = File(updateRpf.parentFile, "${updateRpf.name}.bak")
            val createdBackup = DeviceStorage.copyBackupOnce(updateRpf, bak)
            DeviceStorage.atomicWriteFile(updateRpf) { tmp ->
                Rpf7Engine.rebuildToFile(layer, tmp, keyStore)
            }
            return createdBackup
        } finally {
            layer.cleanupTempFiles()
        }
    }

    fun restoreBackup(item: BakBackupItem) {
        if (!item.bakFile.isFile) {
            throw IllegalStateException("File backup ${item.bakFile.name} tidak ditemukan.")
        }
        DeviceStorage.atomicWriteFromFile(item.targetFile, item.bakFile)
    }

    fun deleteBackupFile(item: BakBackupItem): Boolean {
        return item.bakFile.delete()
    }
}
