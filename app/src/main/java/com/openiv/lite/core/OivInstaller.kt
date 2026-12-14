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

enum class OivModGroup(
    val title: String,
    val subtitle: String
) {
    LOADING_UI(
        title = "Loading Screen, UI & Video",
        subtitle = "Layar loading, minimap, menu frontend, & video intro"
    ),
    VEGETATION_WEATHER(
        title = "Vegetasi, Alam & Cuaca",
        subtitle = "Pohon, rumput, palem, awan, langit, air & cuaca"
    ),
    WORLD_PROPS(
        title = "Bangunan, Properti & Peta",
        subtitle = "Objek kota, toko/apartemen, lampu jalan (lodlights) & rel kereta"
    ),
    WEAPONS_VFX(
        title = "Senjata, Ledakan & Efek",
        subtitle = "Senjata, peluru, api, ledakan, partikel (ptfx) & kaca"
    ),
    PEDS_AI_SCENARIO(
        title = "Ped, AI, Polisi & Scenario",
        subtitle = "Karakter pejalan kaki, perilaku AI, combat, crime & scenario"
    ),
    VEHICLES(
        title = "Kendaraan & Handling",
        subtitle = "Data kendaraan, handling, variasi & tekstur mobil"
    ),
    AUDIO(
        title = "Audio & Suara",
        subtitle = "Bank suara (.awc), efek senjata/tabrakan & konfigurasi audio"
    ),
    DLC_TEXT_SYSTEM(
        title = "DLC List, Bahasa & Sistem",
        subtitle = "Daftar dlclist.xml, file terjemahan (.gxt2), & konten patch"
    )
}

enum class OivOpCategory(
    val shortLabel: String,
    val title: String,
    val subtitle: String
) {
    RISKY_PC(
        shortLabel = "Risiko PC",
        title = "Risiko Tinggi Android (.ymt, .bik, .rel, PC UI)",
        subtitle = "Sering memicu force close saat loading di GTA Android"
    ),
    TEXTURES_UI(
        shortLabel = "Tekstur & UI",
        title = "Tekstur, Loading & UI (.ytd, .gfx, Scaleform)",
        subtitle = "Matikan sementara jika crash atau tekstur glitch saat loading"
    ),
    CONFIG_XML(
        shortLabel = "Data & XML",
        title = "Data & Konfigurasi (.meta, .dat, .xml, .gxt2)",
        subtitle = "File teks/XML gameplay & dlclist (umumnya aman)"
    ),
    MODELS_WORLD(
        shortLabel = "Model & RPF",
        title = "Model 3D, Efek & Sub-RPF (.ydr, .yft, .ytyp, .ypt)",
        subtitle = "Objek peta, vegetasi, efek partikel, dan arsip sub-RPF"
    ),
    AUDIO(
        shortLabel = "Audio",
        title = "Audio & SFX (.awc)",
        subtitle = "Bank suara senjata, ledakan, dan efek"
    )
}

data class OivSubOp(
    val index: Int,
    val tag: String,
    val path: String,
    val source: String?,
    val detail: String,
    val category: OivOpCategory,
    val modGroup: OivModGroup,
    val isAndroidRisky: Boolean,
    val nestedPreviewPaths: List<String>,
    val element: Element
)

data class OivAddModFile(
    val source: String,
    val destination: String,
    val category: OivOpCategory = OivOpCategory.MODELS_WORLD,
    val modGroup: OivModGroup = OivModGroup.WORLD_PROPS,
    val isAndroidRisky: Boolean = false
)

data class OivArchiveTask(
    val path: String,
    val operationCount: Int,
    val subOps: List<OivSubOp>,
    val element: Element
) {
    val isUnusedPcArchive: Boolean
        get() = path.replace('\\', '/').trim().lowercase().endsWith("update2.rpf")
}

data class OivPackage(
    val name: String,
    val author: String,
    val description: String,
    val oivFile: File,
    val entryNames: List<String>,
    val modsAdds: List<OivAddModFile>,
    val archiveTasks: List<OivArchiveTask>
)

data class OivInstallResult(
    val installedCount: Int,
    val failedCount: Int,
    val notFoundCount: Int,
    val skippedCount: Int,
    val errors: List<String> = emptyList()
) {
    val hasChanges: Boolean get() = installedCount > 0
    val isCleanSuccess: Boolean get() = installedCount > 0 && failedCount == 0
}

object OivInstaller {

    private data class OpStats(
        var applied: Int = 0,
        var missing: Int = 0,
        var skipped: Int = 0
    )

    private val ALIASES = listOf(Regex("^x64", RegexOption.IGNORE_CASE) to "android")
    private val OP_TAGS = setOf("add", "delete", "xml", "text", "archive")

    private fun aliasNames(name: String, exactSegmentOnly: Boolean = false): List<String> {
        val out = mutableListOf(name)
        if (exactSegmentOnly) {
            if (name.equals("x64", ignoreCase = true)) {
                out += "android"
            }
            return out
        }
        for ((re, replacement) in ALIASES) {
            if (re.containsMatchIn(name)) {
                out += name.replace(re, replacement)
            }
        }
        return out
    }

    private fun hasChildDirIgnoreCase(dir: File, name: String): Boolean =
        dir.listFiles()?.any { it.isDirectory && it.name.equals(name, ignoreCase = true) } == true

    private fun hasChildFileIgnoreCase(dir: File, name: String): Boolean =
        dir.listFiles()?.any { it.isFile && it.name.equals(name, ignoreCase = true) } == true

    private fun isDirectGameRoot(dir: File): Boolean {
        if (!dir.isDirectory) return false
        return hasChildDirIgnoreCase(dir, "update") ||
            hasChildDirIgnoreCase(dir, "android") ||
            hasChildFileIgnoreCase(dir, "common.rpf") ||
            hasChildFileIgnoreCase(dir, "x64a.rpf")
    }

    fun normalizeGameRootOrNull(selectedDir: File?): File? {
        if (selectedDir == null || !selectedDir.isDirectory) return null
        if (isDirectGameRoot(selectedDir)) return selectedDir

        val subGame = selectedDir.listFiles()?.firstOrNull {
            it.isDirectory && it.name.equals("game", ignoreCase = true)
        }
        if (subGame != null && isDirectGameRoot(subGame)) return subGame

        val filesSub = selectedDir.listFiles()?.firstOrNull {
            it.isDirectory && it.name.equals("files", ignoreCase = true)
        }
        val filesGame = filesSub?.listFiles()?.firstOrNull {
            it.isDirectory && it.name.equals("game", ignoreCase = true)
        }
        if (filesGame != null && isDirectGameRoot(filesGame)) return filesGame

        val modsDir = selectedDir.listFiles()?.firstOrNull {
            it.isDirectory && it.name.equals("mods", ignoreCase = true)
        }
        if (modsDir != null && hasChildDirIgnoreCase(modsDir, "update")) return selectedDir

        return null
    }

    fun validateAndNormalizeGameRoot(selectedDir: File, log: (String) -> Unit): File {
        val resolved = normalizeGameRootOrNull(selectedDir)
            ?: throw IllegalStateException(
                "Folder '${selectedDir.name}' bukan folder game GTA V (tidak ditemukan folder 'update/' atau file game). Silakan pilih folder .../files/game."
            )
        if (resolved.absolutePath != selectedDir.absolutePath) {
            log("📁 Folder game disesuaikan otomatis: ${selectedDir.name} → ${resolved.absolutePath}")
        }
        return resolved
    }

    private fun createIfNotExist(el: Element): Boolean? {
        val attrs = el.attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            if (a.nodeName.equals("createIfNotExist", ignoreCase = true)) {
                return a.nodeValue.trim().equals("true", ignoreCase = true)
            }
        }
        return null
    }

    private fun isDlcCreationTask(relPath: String, el: Element): Boolean {
        val norm = relPath.replace('\\', '/').lowercase()
        if (!norm.contains("dlcpacks/")) return false
        val explicit = createIfNotExist(el)
        if (explicit == false) return false
        if (explicit == true) return true
        if (!norm.endsWith("/dlc.rpf")) return false
        val kids = el.childNodes
        for (i in 0 until kids.length) {
            val c = kids.item(i) as? Element ?: continue
            val t = c.tagName.lowercase()
            if (t == "xml" || t == "text" || t == "delete") return false
        }
        return true
    }

    private fun collectNestedPreviewPaths(el: Element, out: MutableList<String>, limit: Int = 60) {
        val kids = el.childNodes
        for (i in 0 until kids.length) {
            if (out.size >= limit) return
            val c = kids.item(i) as? Element ?: continue
            when (c.tagName.lowercase()) {
                "add" -> {
                    val dst = c.textContent.trim().replace('\\', '/').trimStart('/')
                    if (dst.isNotEmpty()) out += dst
                }
                "xml", "text" -> {
                    val p = c.getAttribute("path").trim().replace('\\', '/').trimStart('/')
                    if (p.isNotEmpty()) out += p
                }
                "delete" -> {
                    val p = c.textContent.trim().replace('\\', '/').trimStart('/')
                    if (p.isNotEmpty()) out += p
                }
                "archive" -> {
                    val p = c.getAttribute("path").trim().replace('\\', '/').trimStart('/')
                    if (p.isNotEmpty()) out += p
                    collectNestedPreviewPaths(c, out, limit)
                }
            }
        }
    }

    private fun classifyModGroup(
        parentArchivePath: String,
        itemPath: String,
        tag: String,
        nestedPaths: List<String> = emptyList()
    ): OivModGroup {
        val parentLo = parentArchivePath.replace('\\', '/').trim().lowercase()
        val lo = itemPath.replace('\\', '/').trim().lowercase()
        val combined = if (nestedPaths.isEmpty()) lo else "$lo ${nestedPaths.take(8).joinToString(" ").lowercase()}"

        if (lo.contains("dlclist.xml") || lo.endsWith(".gxt2") || lo.contains("data/lang/") ||
            lo.endsWith("content.xml") || lo.endsWith("setup2.xml") ||
            (nestedPaths.isNotEmpty() && nestedPaths.all { it.lowercase().endsWith(".gxt2") })
        ) {
            return OivModGroup.DLC_TEXT_SYSTEM
        }
        if (parentLo.contains("audio/") || lo.contains("audio/") || lo.endsWith(".awc") || lo.endsWith(".rel")) {
            return OivModGroup.AUDIO
        }
        if (lo.contains("loadingscreen") || lo.contains("scaleform") || lo.contains("frontend.") ||
            lo.endsWith("graphics.ytd") || lo.endsWith(".bik") || lo.contains("movies/") ||
            lo.contains("minimap") || lo.contains("hud")
        ) {
            return OivModGroup.LOADING_UI
        }
        if (lo.contains("vegetation") || lo.contains("procedural/") || lo.contains("v_proc1") ||
            lo.contains("v_bush") || lo.contains("v_crops") || lo.contains("v_trees") ||
            lo.contains("v_palm") || lo.contains("v_fanpalm") || lo.contains("cloudhats") ||
            lo.contains("v_clouds") || lo.contains("skydome") || lo.contains("water.ytd") ||
            lo.contains("water.xml") || lo.contains("fxweather") || lo.contains("weather") ||
            lo.contains("timecycle")
        ) {
            return OivModGroup.VEGETATION_WEATHER
        }
        if (lo.contains("ped") || lo.contains("scenario") || lo.contains("combat") ||
            lo.contains("crime") || lo.contains("dispatch") || lo.contains("relationship") ||
            lo.contains("behaviour") || lo.contains("responsetasks") || lo.contains("servicetasks") ||
            lo.contains("tacticalanalysis") || lo.contains("movementevents") || lo.contains("randomevents") ||
            lo.contains("generalevents") || lo.contains("conditionalanims") || lo.contains("playerinfo") ||
            lo.contains("physicstasks") || lo.contains("propsets")
        ) {
            return OivModGroup.PEDS_AI_SCENARIO
        }
        if (lo.contains("effects/") || lo.contains("vfx") || lo.contains("weapon") ||
            lo.contains("explosion") || lo.contains("firefx") || lo.contains("ptfx") ||
            lo.contains("decal") || lo.contains("damages.meta") || lo.contains("pickups.meta") ||
            lo.contains("loadouts.meta") || lo.contains("breakableglass") || lo.contains("rope.ytd") ||
            lo.contains("materials.dat") || lo.contains("procedural.meta")
        ) {
            return OivModGroup.WEAPONS_VFX
        }
        if (lo.contains("vehicle") || lo.contains("handling") || lo.contains("carcols") ||
            lo.contains("carvariations") || lo.contains("vehshare")
        ) {
            return OivModGroup.VEHICLES
        }
        if (combined.contains("script_txds") || combined.contains("procobj") ||
            combined.contains("lodlights") || combined.contains("train") ||
            lo.contains("props/") || lo.contains("levels/") || lo.contains("dlcpacks/") ||
            lo.contains("airport") || lo.contains("koreatown") || lo.contains("casino") ||
            lo.endsWith(".ymap") || lo.endsWith(".ytyp")
        ) {
            return OivModGroup.WORLD_PROPS
        }
        if (parentLo.contains("update2") || tag == "xml" || tag == "text") {
            return OivModGroup.DLC_TEXT_SYSTEM
        }
        return OivModGroup.WORLD_PROPS
    }

    private fun classifyPath(
        path: String,
        tag: String,
        nestedPaths: List<String> = emptyList()
    ): Pair<OivOpCategory, Boolean> {
        val lo = path.replace('\\', '/').trim().lowercase()
        val riskySelf = isAndroidRiskyPath(lo)
        val riskyNested = tag == "archive" && nestedPaths.isNotEmpty() && nestedPaths.all { isAndroidRiskyPath(it) }
        if (riskySelf || riskyNested) {
            return OivOpCategory.RISKY_PC to true
        }
        if (tag == "xml" || tag == "text" ||
            lo.endsWith(".meta") || lo.endsWith(".dat") || lo.endsWith(".xml") ||
            lo.endsWith(".gxt2") || lo.endsWith(".ini") || lo.endsWith(".cfg")
        ) {
            return OivOpCategory.CONFIG_XML to false
        }
        if (lo.endsWith(".awc") || lo.contains("audio/sfx") ||
            (tag == "archive" && nestedPaths.isNotEmpty() && nestedPaths.all { it.lowercase().endsWith(".awc") })
        ) {
            return OivOpCategory.AUDIO to false
        }
        val nestedAllConfig = tag == "archive" && nestedPaths.isNotEmpty() && nestedPaths.all { np ->
            val nlo = np.lowercase()
            nlo.endsWith(".meta") || nlo.endsWith(".dat") || nlo.endsWith(".xml") || nlo.endsWith(".gxt2")
        }
        if (nestedAllConfig) {
            return OivOpCategory.CONFIG_XML to false
        }
        val nestedMostlyTextures = tag == "archive" && nestedPaths.isNotEmpty() && nestedPaths.all { np ->
            val nlo = np.lowercase()
            nlo.endsWith(".ytd") || nlo.endsWith(".gfx")
        }
        if (lo.endsWith(".ytd") || lo.endsWith(".gfx") ||
            lo.contains("scaleform") || lo.contains("script_txds") ||
            nestedMostlyTextures
        ) {
            return OivOpCategory.TEXTURES_UI to false
        }
        return OivOpCategory.MODELS_WORLD to false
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
            val xmlStr = BinaryUtils.textOf(asmBytes).trimStart('\uFEFF', ' ', '\t', '\r', '\n')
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
                                val (cat, risky) = classifyPath(dst, "add")
                                val group = classifyModGroup("", dst, "add")
                                adds += OivAddModFile(src, dst, cat, group, risky)
                            }
                        }
                        "archive" -> {
                            val path = el.getAttribute("path").trim().ifBlank { "archive.rpf" }
                            var ops = 0
                            for (opTag in listOf("add", "delete", "xml", "text", "archive")) {
                                ops += el.getElementsByTagName(opTag).length
                            }
                            val subOps = mutableListOf<OivSubOp>()
                            var subIdx = 0
                            val taskChildren = el.childNodes
                            for (k in 0 until taskChildren.length) {
                                val child = taskChildren.item(k) as? Element ?: continue
                                val tag = child.tagName.lowercase()
                                if (tag !in OP_TAGS) continue
                                val opIndex = subIdx++
                                val subOp = when (tag) {
                                    "add" -> {
                                        val src = child.getAttribute("source").trim().takeIf { it.isNotBlank() }
                                            ?: child.textContent.trim()
                                        val dst = child.textContent.trim().replace('\\', '/').trimStart('/')
                                        val (cat, risky) = classifyPath(dst, "add")
                                        val group = classifyModGroup(path, dst, "add")
                                        OivSubOp(
                                            index = opIndex,
                                            tag = tag,
                                            path = dst,
                                            source = src,
                                            detail = if (src.equals(dst, ignoreCase = true)) "Salin file" else "Sumber: $src",
                                            category = cat,
                                            modGroup = group,
                                            isAndroidRisky = risky,
                                            nestedPreviewPaths = emptyList(),
                                            element = child
                                        )
                                    }
                                    "archive" -> {
                                        val nestedPath = child.getAttribute("path").trim().replace('\\', '/').ifBlank { "nested.rpf" }
                                        val nestedPreview = mutableListOf<String>()
                                        collectNestedPreviewPaths(child, nestedPreview)
                                        var nestedOps = 0
                                        for (opTag in OP_TAGS) {
                                            nestedOps += child.getElementsByTagName(opTag).length
                                        }
                                        val (cat, risky) = classifyPath(nestedPath, "archive", nestedPreview)
                                        val group = classifyModGroup(path, nestedPath, "archive", nestedPreview)
                                        OivSubOp(
                                            index = opIndex,
                                            tag = tag,
                                            path = nestedPath,
                                            source = null,
                                            detail = "RPF bersarang ($nestedOps item)",
                                            category = cat,
                                            modGroup = group,
                                            isAndroidRisky = risky,
                                            nestedPreviewPaths = nestedPreview,
                                            element = child
                                        )
                                    }
                                    "xml" -> {
                                        val xmlPath = child.getAttribute("path").trim().replace('\\', '/')
                                        val (cat, risky) = classifyPath(xmlPath, "xml")
                                        val group = classifyModGroup(path, xmlPath, "xml")
                                        OivSubOp(
                                            index = opIndex,
                                            tag = tag,
                                            path = xmlPath,
                                            source = null,
                                            detail = "Patch XML",
                                            category = cat,
                                            modGroup = group,
                                            isAndroidRisky = risky,
                                            nestedPreviewPaths = emptyList(),
                                            element = child
                                        )
                                    }
                                    "text" -> {
                                        val txtPath = child.getAttribute("path").trim().replace('\\', '/')
                                        val (cat, risky) = classifyPath(txtPath, "text")
                                        val group = classifyModGroup(path, txtPath, "text")
                                        OivSubOp(
                                            index = opIndex,
                                            tag = tag,
                                            path = txtPath,
                                            source = null,
                                            detail = "Edit teks",
                                            category = cat,
                                            modGroup = group,
                                            isAndroidRisky = risky,
                                            nestedPreviewPaths = emptyList(),
                                            element = child
                                        )
                                    }
                                    else -> {
                                        val delPath = child.textContent.trim().replace('\\', '/')
                                        val (cat, risky) = classifyPath(delPath, "delete")
                                        val group = classifyModGroup(path, delPath, "delete")
                                        OivSubOp(
                                            index = opIndex,
                                            tag = tag,
                                            path = delPath,
                                            source = null,
                                            detail = "Hapus file",
                                            category = cat,
                                            modGroup = group,
                                            isAndroidRisky = risky,
                                            nestedPreviewPaths = emptyList(),
                                            element = child
                                        )
                                    }
                                }
                                subOps += subOp
                            }
                            tasks += OivArchiveTask(path, ops, subOps, el)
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
            val clean = src.trim()
                .replace('\\', '/')
                .replace(Regex("/+"), "/")
                .removePrefix("./")
                .trimStart('/')
                .lowercase()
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

    private fun pickEntry(
        list: List<RpfEntry>,
        name: String,
        dirOnly: Boolean,
        preferAndroid: Boolean = false
    ): RpfEntry? {
        val pool = if (dirOnly) list.filterIsInstance<RpfEntry.Directory>() else list
        if (preferAndroid && name.equals("x64", ignoreCase = true)) {
            pool.firstOrNull { it.name.equals("android", ignoreCase = true) }?.let { return it }
        }
        val lo = name.lowercase()
        pool.firstOrNull { it.name.lowercase() == lo }?.let { return it }
        val aliases = aliasNames(name).drop(1)
        return pool.firstOrNull { cand -> aliases.any { it.equals(cand.name, ignoreCase = true) } }
    }

    private fun ensureDir(
        root: RpfEntry.Directory,
        parts: List<String>,
        preferAndroid: Boolean = false
    ): RpfEntry.Directory {
        var cur = root
        for (p in parts) {
            var sub = pickEntry(cur.children, p, dirOnly = true, preferAndroid = preferAndroid) as? RpfEntry.Directory
            if (sub == null) {
                val targetName = if (preferAndroid && p.equals("x64", ignoreCase = true)) "android" else p
                sub = RpfEntry.Directory(targetName)
                cur.children += sub
            }
            cur = sub
        }
        return cur
    }

    private fun findAt(
        root: RpfEntry.Directory,
        path: String,
        preferAndroid: Boolean = false
    ): Pair<RpfEntry.Directory?, RpfEntry?> {
        val parts = path.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null to null

        fun search(cur: RpfEntry.Directory, idx: Int): Pair<RpfEntry.Directory?, RpfEntry?>? {
            val part = parts[idx]
            val isLast = idx == parts.lastIndex
            val pool = if (isLast) cur.children else cur.children.filterIsInstance<RpfEntry.Directory>()
            val exactMatches = pool.filter { it.name.equals(part, ignoreCase = true) }
            val aliasList = aliasNames(part).drop(1)
            val aliasMatches = pool.filter { cand ->
                aliasList.any { it.equals(cand.name, ignoreCase = true) }
            }
            val ordered = if (preferAndroid && part.equals("x64", ignoreCase = true)) {
                aliasMatches + exactMatches
            } else {
                exactMatches + aliasMatches
            }
            for (cand in ordered) {
                if (isLast) {
                    return cur to cand
                } else if (cand is RpfEntry.Directory) {
                    val found = search(cand, idx + 1)
                    if (found != null) return found
                }
            }
            return null
        }

        return search(root, 0) ?: (null to null)
    }

    private fun patchXmlWithCount(xmlString: String, op: Element, log: (String) -> Unit): Pair<String, Int> {
        val cleanXml = xmlString.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        val factory = DocumentBuilderFactory.newInstance()
        val doc = factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(cleanXml.toByteArray(StandardCharsets.UTF_8)))
        val xpath = XPathFactory.newInstance().newXPath()

        var matchedOps = 0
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
            matchedOps++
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
        return sw.toString() to matchedOps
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
        selectedSubOpIndices: Set<Int>? = null,
        preferAndroid: Boolean = false,
        log: (String) -> Unit
    ) {
        runOpsInternal(
            layer = layer,
            el = el,
            zip = zip,
            keyStore = keyStore,
            zipIndex = zipIndex,
            skipAndroidRiskyFiles = skipAndroidRiskyFiles,
            selectedSubOpIndices = selectedSubOpIndices,
            preferAndroid = preferAndroid,
            stats = null,
            log = log
        )
    }

    private fun runOpsInternal(
        layer: RpfLayer,
        el: Element,
        zip: ZipFile,
        keyStore: KeyStoreManager,
        zipIndex: ZipEntryIndex,
        skipAndroidRiskyFiles: Boolean,
        selectedSubOpIndices: Set<Int>?,
        preferAndroid: Boolean,
        stats: OpStats?,
        log: (String) -> Unit
    ) {
        var subIdx = 0
        val children = el.childNodes
        for (i in 0 until children.length) {
            val op = children.item(i) as? Element ?: continue
            val tag = op.tagName.lowercase()
            if (tag !in OP_TAGS) continue
            val currentSubIdx = subIdx++
            if (selectedSubOpIndices != null && currentSubIdx !in selectedSubOpIndices) {
                stats?.let { it.skipped++ }
                continue
            }
            when (tag) {
                "add" -> {
                    val src = op.getAttribute("source").trim().takeIf { it.isNotBlank() }
                        ?: op.textContent.trim()
                    val dst = op.textContent.trim().replace('\\', '/').trimStart('/')
                    if (skipAndroidRiskyFiles && isAndroidRiskyPath(dst)) {
                        log("⏭️ Dilewati (Mode Aman Android): $dst")
                        stats?.let { it.skipped++ }
                        continue
                    }
                    val ze = zipIndex.find(src)
                    if (ze == null) {
                        log("⚠️ Sumber tidak ada: $src")
                        stats?.let { it.missing++ }
                        continue
                    }
                    val parts = dst.split('/').filter { it.isNotEmpty() }
                    if (parts.isEmpty()) continue
                    val fn = parts.last()
                    val dir = ensureDir(layer.archive.root, parts.dropLast(1), preferAndroid = preferAndroid)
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
                    stats?.let { it.applied++ }
                }
                "delete" -> {
                    val p = op.textContent.trim()
                    val (parent, entry) = findAt(layer.archive.root, p, preferAndroid = preferAndroid)
                    if (parent != null && entry != null) {
                        parent.children.remove(entry)
                        layer.modified.remove(entry)
                        layer.modifiedFiles.remove(entry)
                        log("✔ <delete> $p")
                        stats?.let { it.applied++ }
                    } else {
                        stats?.let { it.missing++ }
                    }
                }
                "xml" -> {
                    val p = op.getAttribute("path")
                    val (_, entry) = findAt(layer.archive.root, p, preferAndroid = preferAndroid)
                    if (entry == null) {
                        log("⚠️ XML tidak ada: $p")
                        stats?.let { it.missing++ }
                        continue
                    }
                    val orig = BinaryUtils.textOf(Rpf7Engine.readEntryBytes(layer, entry, keyStore))
                    val (patched, matchedOps) = patchXmlWithCount(orig, op, log)
                    if (matchedOps > 0) {
                        layer.modified[entry] = patched.toByteArray(StandardCharsets.UTF_8)
                        stats?.let { it.applied++ }
                    } else {
                        stats?.let { it.missing++ }
                    }
                }
                "text" -> {
                    val p = op.getAttribute("path")
                    val (_, entry) = findAt(layer.archive.root, p, preferAndroid = preferAndroid)
                    if (entry == null) {
                        log("⚠️ Teks tidak ada: $p")
                        stats?.let { it.missing++ }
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
                    stats?.let { it.applied++ }
                }
                "archive" -> {
                    val p = op.getAttribute("path")
                    if (skipAndroidRiskyFiles && isAndroidRiskyPath(p)) {
                        log("⏭️ Dilewati (Mode Aman Android): $p")
                        stats?.let { it.skipped++ }
                        continue
                    }
                    val (_, entry) = findAt(layer.archive.root, p, preferAndroid = preferAndroid)
                    val parts = p.replace('\\', '/').split('/').filter { it.isNotEmpty() }
                    val name = parts.lastOrNull() ?: "archive.rpf"
                    if (entry == null) {
                        if (createIfNotExist(op) != true) {
                            log("⚠️ RPF bersarang tidak ada: $p")
                            stats?.let { it.missing++ }
                            continue
                        }
                        log("✨ Membuat RPF baru (createIfNotExist): $p")
                        val nestedOutTmp = File.createTempFile("oiv_nest_new_", ".rpf")
                        val nestedLayer = RpfLayer(Rpf7Engine.createEmpty(name))
                        val nestedStats = OpStats()
                        try {
                            runOpsInternal(
                                layer = nestedLayer,
                                el = op,
                                zip = zip,
                                keyStore = keyStore,
                                zipIndex = zipIndex,
                                skipAndroidRiskyFiles = skipAndroidRiskyFiles,
                                selectedSubOpIndices = null,
                                preferAndroid = preferAndroid,
                                stats = nestedStats,
                                log = log
                            )
                            Rpf7Engine.rebuildToFile(nestedLayer, nestedOutTmp, keyStore)
                        } catch (t: Throwable) {
                            nestedOutTmp.delete()
                            throw t
                        } finally {
                            nestedLayer.cleanupTempFiles()
                        }
                        layer.tempFiles += nestedOutTmp
                        val dir = ensureDir(layer.archive.root, parts.dropLast(1), preferAndroid = preferAndroid)
                        dir.children.removeAll { it.name.equals(name, ignoreCase = true) }
                        val newEntry = Rpf7Engine.entryFromFile(name, nestedOutTmp)
                        dir.children += newEntry
                        layer.modifiedFiles[newEntry] = nestedOutTmp
                        log("✔ Dibuat: $p")
                        stats?.let { it.applied++ }
                    } else {
                        log("📦 Membuka RPF bersarang: $p")
                        val nestedInTmp = File.createTempFile("oiv_nest_in_", ".rpf")
                        val nestedOutTmp = File.createTempFile("oiv_nest_out_", ".rpf")
                        val nestedStats = OpStats()
                        try {
                            Rpf7Engine.extractEntryToFile(layer, entry, nestedInTmp, keyStore)
                            val nestedArch = Rpf7Engine.parseRpf(FileByteSource(nestedInTmp), name, keyStore)
                            val nestedLayer = RpfLayer(nestedArch, fileHandle = nestedInTmp)
                            try {
                                runOpsInternal(
                                    layer = nestedLayer,
                                    el = op,
                                    zip = zip,
                                    keyStore = keyStore,
                                    zipIndex = zipIndex,
                                    skipAndroidRiskyFiles = skipAndroidRiskyFiles,
                                    selectedSubOpIndices = null,
                                    preferAndroid = preferAndroid,
                                    stats = nestedStats,
                                    log = log
                                )
                                if (nestedLayer.modified.isNotEmpty() || nestedLayer.modifiedFiles.isNotEmpty()) {
                                    Rpf7Engine.rebuildToFile(nestedLayer, nestedOutTmp, keyStore)
                                    layer.tempFiles += nestedOutTmp
                                    layer.modifiedFiles[entry] = nestedOutTmp
                                    log("✔ Dikemas: $p")
                                    stats?.let { it.applied++ }
                                } else {
                                    nestedOutTmp.delete()
                                    if (nestedStats.missing > 0 && nestedStats.applied == 0) {
                                        stats?.let { it.missing++ }
                                    } else {
                                        stats?.let { it.skipped++ }
                                    }
                                }
                            } finally {
                                nestedLayer.cleanupTempFiles()
                            }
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
        if (hasChildDirIgnoreCase(gameRoot, "android")) return true
        val upd = gameRoot.listFiles()?.firstOrNull { it.isDirectory && it.name.equals("update", ignoreCase = true) }
        if (upd != null && hasChildDirIgnoreCase(upd, "android")) return true
        val pathLo = gameRoot.absolutePath.lowercase()
        return pathLo.contains("com.thegwchr.fuzzy") || pathLo.contains("com.stefant.sttv")
    }

    private fun resolveDevicePath(
        root: File,
        rel: String,
        mustExist: Boolean,
        preferAndroid: Boolean
    ): File? {
        val parts = rel.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null

        if (mustExist) {
            fun findExisting(cur: File, idx: Int): File? {
                if (idx == parts.size) return if (cur.exists()) cur else null
                val part = parts[idx]
                val children = cur.listFiles() ?: return null
                val isLast = idx == parts.lastIndex

                val exactMatches = children.filter {
                    it.name.equals(part, ignoreCase = true) && (isLast || it.isDirectory)
                }
                val aliasList = aliasNames(part).drop(1)
                val aliasMatches = children.filter { f ->
                    (isLast || f.isDirectory) && aliasList.any { it.equals(f.name, ignoreCase = true) }
                }
                val ordered = if (preferAndroid && part.equals("x64", ignoreCase = true)) {
                    aliasMatches + exactMatches
                } else {
                    exactMatches + aliasMatches
                }
                for (cand in ordered) {
                    val found = findExisting(cand, idx + 1)
                    if (found != null) return found
                }
                return null
            }

            findExisting(root, 0)?.let { return it }
            if (preferAndroid) {
                val androidDir = root.listFiles()?.firstOrNull {
                    it.isDirectory && it.name.equals("android", ignoreCase = true)
                }
                if (androidDir != null) {
                    findExisting(androidDir, 0)?.let { return it }
                }
            }
            return null
        }

        var cur = root
        for (i in parts.indices) {
            val part = parts[i]
            val isLast = i == parts.lastIndex
            val children = cur.listFiles()
            if (children == null) {
                val tail = parts.drop(i).joinToString("/") { seg ->
                    if (preferAndroid) aliasNames(seg, exactSegmentOnly = true).last() else seg
                }
                return File(cur, tail)
            }
            val match = if (preferAndroid && part.equals("x64", ignoreCase = true)) {
                children.firstOrNull { (isLast || it.isDirectory) && it.name.equals("android", ignoreCase = true) }
                    ?: children.firstOrNull { (isLast || it.isDirectory) && it.name.equals("x64", ignoreCase = true) }
            } else {
                children.firstOrNull { (isLast || it.isDirectory) && it.name.equals(part, ignoreCase = true) }
                    ?: children.firstOrNull { f ->
                        (isLast || f.isDirectory) &&
                            aliasNames(part, exactSegmentOnly = true).drop(1).any { it.equals(f.name, ignoreCase = true) }
                    }
            }
            if (match == null) {
                val tail = parts.drop(i).joinToString("/") { seg ->
                    if (preferAndroid) aliasNames(seg, exactSegmentOnly = true).last() else seg
                }
                return File(cur, tail)
            }
            cur = match
        }
        return cur
    }

    private fun resolveGameRelative(
        gameRoot: File,
        rawRel: String,
        mustExist: Boolean,
        preferAndroid: Boolean,
        onModsBypassed: (() -> Unit)? = null
    ): File? {
        val clean = rawRel.replace('\\', '/').trimStart('/')
        val strippedMods = clean.replace(Regex("^mods/", RegexOption.IGNORE_CASE), "")
        val hasModsPrefix = clean.startsWith("mods/", ignoreCase = true)

        if (preferAndroid) {
            // GTA V Android (GTA5Fuel / com.thegwchr.fuzzy) membaca file game langsung, bukan folder mods/.
            if (hasModsPrefix) {
                onModsBypassed?.invoke()
            }
            return resolveDevicePath(gameRoot, strippedMods, mustExist = mustExist, preferAndroid = true)
        }

        val hasModsDir = hasChildDirIgnoreCase(gameRoot, "mods")
        if (hasModsPrefix) {
            if (hasModsDir) {
                val inMods = resolveDevicePath(gameRoot, clean, mustExist = true, preferAndroid = false)
                if (inMods != null) return inMods
            }
            val directExisting = resolveDevicePath(gameRoot, strippedMods, mustExist = true, preferAndroid = false)
            if (directExisting != null) return directExisting
            return if (mustExist) {
                null
            } else {
                val useRel = if (hasModsDir) clean else strippedMods
                resolveDevicePath(gameRoot, useRel, mustExist = false, preferAndroid = false)
            }
        }
        return resolveDevicePath(gameRoot, clean, mustExist = mustExist, preferAndroid = false)
    }

    fun installToGameFolder(
        pkg: OivPackage,
        gameRoot: File,
        keyStore: KeyStoreManager,
        selectedTaskIndices: Set<Int>? = null,
        selectedAddIndices: Set<Int>? = null,
        selectedSubOpsByTask: Map<Int, Set<Int>>? = null,
        skipAndroidRiskyFiles: Boolean = false,
        log: (String) -> Unit
    ): OivInstallResult {
        val effectiveRoot = validateAndNormalizeGameRoot(gameRoot, log)
        var ok = 0
        var failed = 0
        var notFound = 0
        var skipped = 0
        val errors = mutableListOf<String>()
        var loggedModsBypass = false

        val useAndroidAlias = prefersAndroidAlias(effectiveRoot)
        log("▶ Folder game: ${effectiveRoot.absolutePath}")
        if (useAndroidAlias) {
            log("📱 Mode GTA V Android aktif: memetakan x64 → android & melewati folder mods/.")
        }
        if (skipAndroidRiskyFiles) {
            log("🛡️ Mode Aman Android aktif: melewati .ymt, .bik, .rel, & scaleform_platform_pc.rpf")
        }

        val warnModsBypass: () -> Unit = {
            if (!loggedModsBypass) {
                loggedModsBypass = true
                log("ℹ️ Folder mods/ tidak dipakai di GTA V Android; memasang langsung ke file game (backup .bak tetap dibuat).")
            }
        }

        ZipFile(pkg.oivFile).use { zip ->
            val zipIndex = ZipEntryIndex(zip)
            for ((taskIdx, task) in pkg.archiveTasks.withIndex()) {
                if (selectedTaskIndices != null && taskIdx !in selectedTaskIndices) {
                    log("⏭️ Dilewati (tidak dicentang): ${task.path}")
                    skipped++
                    continue
                }
                val taskSubOps = selectedSubOpsByTask?.get(taskIdx)
                if (taskSubOps != null && taskSubOps.isEmpty()) {
                    log("⏭️ Dilewati (semua isi tidak dicentang): ${task.path}")
                    skipped++
                    continue
                }
                if (skipAndroidRiskyFiles && task.subOps.isNotEmpty()) {
                    val activeOps = task.subOps.filter { sub ->
                        (taskSubOps == null || sub.index in taskSubOps) && !sub.isAndroidRisky
                    }
                    if (activeOps.isEmpty()) {
                        log("⏭️ Dilewati (semua isi terkena Mode Aman Android): ${task.path}")
                        skipped++
                        continue
                    }
                }
                val rel = task.path.replace('\\', '/').trimStart('/')
                var target = resolveGameRelative(
                    effectiveRoot,
                    rel,
                    mustExist = true,
                    preferAndroid = useAndroidAlias,
                    onModsBypassed = warnModsBypass
                )
                var made = false
                if (target == null) {
                    if (skipAndroidRiskyFiles && task.isUnusedPcArchive) {
                        log("⏭️ Dilewati (arsip PC tidak dipakai di Android): ${task.path}")
                        skipped++
                        continue
                    }
                    if (!isDlcCreationTask(rel, task.element)) {
                        log("⚠️ Tidak ditemukan di folder game: $rel")
                        notFound++
                        continue
                    }
                    target = resolveGameRelative(
                        effectiveRoot,
                        rel,
                        mustExist = false,
                        preferAndroid = useAndroidAlias,
                        onModsBypassed = warnModsBypass
                    )
                    if (target == null) {
                        log("⚠️ Path target tidak valid: $rel")
                        notFound++
                        continue
                    }
                    made = true
                }
                val tail = target.absolutePath.removePrefix(effectiveRoot.absolutePath.trimEnd('/') + "/")
                if (!tail.equals(rel, ignoreCase = true)) {
                    log("🔁 Path disesuaikan: $rel → $tail")
                }
                try {
                    if (made) {
                        log("✨ Membuat RPF baru: $tail")
                        val layer = RpfLayer(Rpf7Engine.createEmpty(target.name))
                        val opStats = OpStats()
                        try {
                            runOpsInternal(
                                layer = layer,
                                el = task.element,
                                zip = zip,
                                keyStore = keyStore,
                                zipIndex = zipIndex,
                                skipAndroidRiskyFiles = skipAndroidRiskyFiles,
                                selectedSubOpIndices = taskSubOps,
                                preferAndroid = useAndroidAlias,
                                stats = opStats,
                                log = log
                            )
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
                        val opStats = OpStats()
                        var changed = false
                        try {
                            runOpsInternal(
                                layer = layer,
                                el = task.element,
                                zip = zip,
                                keyStore = keyStore,
                                zipIndex = zipIndex,
                                skipAndroidRiskyFiles = skipAndroidRiskyFiles,
                                selectedSubOpIndices = taskSubOps,
                                preferAndroid = useAndroidAlias,
                                stats = opStats,
                                log = log
                            )
                            if (layer.modified.isNotEmpty() || layer.modifiedFiles.isNotEmpty()) {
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
                                changed = true
                            }
                        } finally {
                            layer.cleanupTempFiles()
                        }
                        if (changed) {
                            log("✅ Terinstal: $tail")
                            ok++
                        } else if (opStats.missing > 0 && opStats.applied == 0) {
                            log("⚠️ $tail: tidak ada sub-operasi yang berhasil diterapkan (${opStats.missing} target/sumber tidak ada)")
                            notFound++
                        } else {
                            log("⏭️ $tail: dilewati (tidak ada perubahan untuk diterapkan)")
                            skipped++
                        }
                    }
                } catch (t: Throwable) {
                    val msg = "$rel: ${t.message ?: t.javaClass.simpleName}"
                    log("❌ $msg")
                    errors += msg
                    failed++
                }
            }

            for ((addIdx, a) in pkg.modsAdds.withIndex()) {
                if (selectedAddIndices != null && addIdx !in selectedAddIndices) {
                    log("⏭️ Dilewati (tidak dicentang): ${a.destination}")
                    skipped++
                    continue
                }
                val ze = zipIndex.find(a.source)
                if (ze == null) {
                    log("⚠️ Sumber tidak ada: ${a.source}")
                    notFound++
                    continue
                }
                val dstClean = a.destination.replace('\\', '/').trimStart('/')
                if (skipAndroidRiskyFiles && isAndroidRiskyPath(dstClean)) {
                    log("⏭️ Dilewati (Mode Aman Android): $dstClean")
                    skipped++
                    continue
                }
                val target = resolveGameRelative(
                    effectiveRoot,
                    dstClean,
                    mustExist = false,
                    preferAndroid = useAndroidAlias,
                    onModsBypassed = warnModsBypass
                )
                if (target == null) {
                    log("⚠️ Path tujuan tidak valid: $dstClean")
                    notFound++
                    continue
                }
                val tail = target.absolutePath.removePrefix(effectiveRoot.absolutePath.trimEnd('/') + "/")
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
                    val msg = "$dstClean: ${t.message ?: t.javaClass.simpleName}"
                    log("❌ $msg")
                    errors += msg
                    failed++
                } finally {
                    if (decResult != null && decResult.second) decResult.first.delete()
                    stageTmp.delete()
                }
            }
        }

        val summaryLine = when {
            ok > 0 && failed == 0 && notFound == 0 ->
                "🎉 Selesai: $ok item terinstal. Backup asli: file .bak di samping tiap file."
            ok > 0 ->
                "⚠️ Selesai sebagian: $ok terinstal, $failed gagal, $notFound tidak ditemukan."
            failed > 0 ->
                "❌ Gagal: $failed error, 0 item terinstal. Cek log di atas."
            notFound > 0 ->
                "⚠️ Tidak ada yang terinstal ($notFound target/arsip tidak ditemukan di folder game)."
            else ->
                "ℹ️ Tidak ada item yang terinstal ($skipped dilewati)."
        }
        log(summaryLine)
        return OivInstallResult(
            installedCount = ok,
            failedCount = failed,
            notFoundCount = notFound,
            skippedCount = skipped,
            errors = errors
        )
    }
}
