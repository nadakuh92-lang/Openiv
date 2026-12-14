package com.openiv.lite.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openiv.lite.OpenIvApp
import com.openiv.lite.core.AwcCodec
import com.openiv.lite.core.AwcDocument
import com.openiv.lite.core.AwcStream
import com.openiv.lite.core.BakBackupItem
import com.openiv.lite.core.BinDocument
import com.openiv.lite.core.BinaryUtils
import com.openiv.lite.core.DdsDocument
import com.openiv.lite.core.DlcEntryItem
import com.openiv.lite.core.EntryKind
import com.openiv.lite.core.FileByteSource
import com.openiv.lite.core.GameModManager
import com.openiv.lite.core.Gxt2Codec
import com.openiv.lite.core.Gxt2Document
import com.openiv.lite.core.MemoryByteSource
import com.openiv.lite.core.Mesh3dParser
import com.openiv.lite.core.OivAddModFile
import com.openiv.lite.core.OivArchiveTask
import com.openiv.lite.core.OivInstaller
import com.openiv.lite.core.OivModGroup
import com.openiv.lite.core.OivOpCategory
import com.openiv.lite.core.OivPackage
import com.openiv.lite.core.Rpf7Engine
import com.openiv.lite.core.RpfEncryption
import com.openiv.lite.core.RpfEncryptionException
import com.openiv.lite.core.RpfEntry
import com.openiv.lite.core.RpfLayer
import com.openiv.lite.core.TextureInfo
import com.openiv.lite.core.YtdDdsCodec
import com.openiv.lite.core.YtdDocument
import com.openiv.lite.core.ZipItem
import com.openiv.lite.crypto.KeyStatus
import com.openiv.lite.storage.DeviceStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

enum class AppTab { RPF, OIV, MANAGER }

enum class FileBrowserMode { RPF, YTD, GAME_DIR, MANAGER_GAME_DIR, OIV_BATCH_DIR, BATCH_GAME_DIR }

enum class OivSelectionPreset { ALL, ANDROID_SAFE, CONFIG_DLC, NONE }

enum class OivBatchStatus { PENDING, INSTALLING, DONE, FAILED, SKIPPED }

data class OivBatchItem(
    val id: String,
    val fileName: String,
    val pkg: OivPackage,
    val isTempCopy: Boolean,
    val checked: Boolean = true,
    val status: OivBatchStatus = OivBatchStatus.PENDING,
    val resultMessage: String = "",
    val customSelectedAdds: Set<Int>? = null,
    val customSelectedTasks: Set<Int>? = null,
    val customSelectedSubOps: Map<Int, Set<Int>>? = null
)

data class OivBatchProgress(
    val currentIndex: Int,
    val totalCount: Int,
    val currentName: String
)

data class TextEditorState(
    val name: String,
    val content: String,
    val onSave: ((String) -> Unit)?
)

data class YtdViewerState(
    val doc: YtdDocument,
    val selectedIndex: Int = 0,
    val previewBitmap: Bitmap? = null,
    val onSave: ((ByteArray) -> Unit)?
)

data class DdsViewerState(
    val doc: DdsDocument,
    val previewBitmap: Bitmap? = null,
    val onSave: ((ByteArray) -> Unit)?
)

data class GxtEditorState(
    val doc: Gxt2Document,
    val query: String = "",
    val onSave: ((ByteArray) -> Unit)?
)

data class AwcEditorState(
    val doc: AwcDocument,
    val playingStreamId: Int? = null,
    val onSave: ((ByteArray) -> Unit)?
)

data class BinInspectorState(
    val doc: BinDocument,
    val activeTab: Int = 0, // 0=Info, 1=3D, 2=Strings, 3=Hex
    val wireframe: Boolean = false,
    val yaw: Float = 0.6f,
    val pitch: Float = 0.45f,
    val zoom: Float = 1f,
    val hexPage: Int = 0,
    val onSave: ((ByteArray) -> Unit)?
)

data class OpenIvUiState(
    val activeTab: AppTab = AppTab.RPF,
    val editMode: Boolean = false,
    val hasStorageAccess: Boolean = false,
    val statusMessage: String = "Siap. Buka atau buat .RPF, buka .YTD, atau jalankan paket .OIV.",
    val isBusy: Boolean = false,
    val stackVersion: Int = 0,
    val hasArchive: Boolean = false,
    val entries: List<RpfEntry> = emptyList(),
    val selectedEntries: Set<RpfEntry> = emptySet(),
    val modifiedSet: Set<RpfEntry> = emptySet(),
    val breadcrumbs: String = "",
    val canGoBack: Boolean = false,
    val isNested: Boolean = false,
    val modifiedCount: Int = 0,
    val rootEncryption: RpfEncryption? = null,
    val currentEncryption: RpfEncryption? = null,
    val hasDirectHandle: Boolean = false,
    val repackEncryptionChoice: RpfEncryption? = null,
    val showKeyManager: Boolean = false,
    val missingKeyPrompt: RpfEncryption? = null,
    val fileBrowserMode: FileBrowserMode? = null,
    val fileBrowserPath: File = DeviceStorage.defaultRootDir(),
    val fileBrowserItems: List<File> = emptyList(),
    val oivPackage: OivPackage? = null,
    val oivSelectedTasks: Set<Int> = emptySet(),
    val oivSelectedAdds: Set<Int> = emptySet(),
    val oivSelectedSubOps: Map<Int, Set<Int>> = emptyMap(),
    val oivSkipAndroidRisky: Boolean = false,
    val oivLog: String = "Log instalasi: siap.",
    val oivBatchQueue: List<OivBatchItem> = emptyList(),
    val oivShowBatchView: Boolean = false,
    val oivInspectingBatchId: String? = null,
    val oivBatchProgress: OivBatchProgress? = null,
    val savedGameDir: File? = null,
    val managerGameRoot: File? = null,
    val managerUpdateRpf: File? = null,
    val candidateGameFolders: List<File> = emptyList(),
    val dlcItems: List<DlcEntryItem> = emptyList(),
    val dlcListDirty: Boolean = false,
    val dlcListError: String? = null,
    val bakBackups: List<BakBackupItem> = emptyList(),
    val textEditor: TextEditorState? = null,
    val ytdViewer: YtdViewerState? = null,
    val ddsViewer: DdsViewerState? = null,
    val gxtEditor: GxtEditorState? = null,
    val awcEditor: AwcEditorState? = null,
    val binInspector: BinInspectorState? = null
)

class OpenIvViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as OpenIvApp
    val keyStore = app.keyStore
    val keyStatus: StateFlow<KeyStatus> = keyStore.status

    private val _uiState = MutableStateFlow(
        OpenIvUiState(hasStorageAccess = DeviceStorage.hasStorageAccess(application))
    )
    val uiState: StateFlow<OpenIvUiState> = _uiState.asStateFlow()

    private val prefs = application.getSharedPreferences("openiv_prefs", Context.MODE_PRIVATE)
    private val rpfStack = mutableListOf<RpfLayer>()
    private var pendingReplaceEntry: RpfEntry? = null
    private var pendingYtdReplaceIndex: Int = -1
    private var pendingAwcReplaceStream: AwcStream? = null
    private var pendingOivTask: OivArchiveTask? = null

    init {
        refreshManagerCandidatesAndSaved()
    }

    fun refreshPermissions() {
        _uiState.update { it.copy(hasStorageAccess = DeviceStorage.hasStorageAccess(app)) }
        refreshManagerCandidatesAndSaved()
    }

    fun setTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == AppTab.MANAGER) {
            refreshManagerCandidatesAndSaved()
        }
    }

    fun setEditMode(enabled: Boolean) {
        _uiState.update { it.copy(editMode = enabled) }
    }

    fun setStatus(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    fun openKeyManager(open: Boolean) {
        _uiState.update { it.copy(showKeyManager = open, missingKeyPrompt = if (open) null else it.missingKeyPrompt) }
    }

    fun dismissMissingKeyPrompt() {
        _uiState.update { it.copy(missingKeyPrompt = null) }
    }

    fun setRepackEncryption(enc: RpfEncryption) {
        _uiState.update { it.copy(repackEncryptionChoice = enc) }
    }

    /* ---------- File Browser Internal ---------- */

    fun openFileBrowser(mode: FileBrowserMode) {
        val dir = _uiState.value.fileBrowserPath
        val items = DeviceStorage.listDirectory(dir)
        if (items == null) {
            val fallback = DeviceStorage.defaultRootDir()
            val fallbackItems = DeviceStorage.listDirectory(fallback)
            if (fallbackItems == null) {
                setStatus("Izin akses semua file belum aktif. Aktifkan izin atau gunakan tombol Sistem (SAF).")
                return
            }
            _uiState.update {
                it.copy(fileBrowserMode = mode, fileBrowserPath = fallback, fileBrowserItems = fallbackItems)
            }
        } else {
            _uiState.update { it.copy(fileBrowserMode = mode, fileBrowserItems = items) }
        }
    }

    fun navigateBrowserTo(dir: File) {
        val items = DeviceStorage.listDirectory(dir)
        if (items == null) {
            setStatus("Folder dibatasi Android atau izin akses semua file belum aktif.")
            return
        }
        _uiState.update { it.copy(fileBrowserPath = dir, fileBrowserItems = items) }
    }

    fun navigateBrowserUp() {
        val parent = _uiState.value.fileBrowserPath.parentFile ?: return
        navigateBrowserTo(parent)
    }

    fun closeFileBrowser() {
        _uiState.update { it.copy(fileBrowserMode = null) }
    }

    fun selectBrowserFile(file: File) {
        val mode = _uiState.value.fileBrowserMode ?: return
        closeFileBrowser()
        when (mode) {
            FileBrowserMode.RPF -> openRpfFromFile(file)
            FileBrowserMode.YTD -> openStandaloneResourceFile(file)
            FileBrowserMode.OIV_BATCH_DIR -> addOivFilesToBatch(listOf(file to false))
            FileBrowserMode.GAME_DIR, FileBrowserMode.MANAGER_GAME_DIR, FileBrowserMode.BATCH_GAME_DIR -> Unit
        }
    }

    fun confirmGameFolderSelection() {
        val mode = _uiState.value.fileBrowserMode
        val dir = _uiState.value.fileBrowserPath
        closeFileBrowser()
        when (mode) {
            FileBrowserMode.MANAGER_GAME_DIR -> loadGameWorkspace(dir)
            FileBrowserMode.OIV_BATCH_DIR -> loadOivFolderIntoBatch(dir)
            FileBrowserMode.BATCH_GAME_DIR -> installOivBatchToFolder(dir)
            else -> installOivToFolder(dir)
        }
    }

    /* ---------- Key Management ---------- */

    fun importAesKeyText(input: String) {
        val res = keyStore.importAesKeyText(input)
        setStatus(res.getOrElse { "❌ ${it.message}" })
    }

    fun importKeyUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Memproses file kunci...") }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val name = DeviceStorage.getFileName(app, uri)
                    val bytes = DeviceStorage.readUriBytes(app, uri)
                    keyStore.importBytesAuto(name, bytes).getOrThrow()
                }
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = result.getOrElse { e -> "❌ ${e.message}" }
                )
            }
        }
    }

    fun scanExecutableUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Memindai executable GTA5...") }
            val res = keyStore.scanExecutable(
                inputStreamProvider = { app.contentResolver.openInputStream(uri) },
                onProgress = { msg -> _uiState.update { it.copy(statusMessage = msg) } }
            )
            _uiState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = res.getOrElse { e -> "❌ ${e.message}" }
                )
            }
        }
    }

    fun setAesRounds(rounds: Int) {
        keyStore.setAesRounds(rounds)
        setStatus("Putaran dekripsi AES disetel ke $rounds putaran.")
    }

    fun clearAllKeys() {
        keyStore.clearAllKeys()
        setStatus("Semua kunci AES & NG telah dihapus dari perangkat.")
    }

    /* ---------- RPF7 Operations ---------- */

    fun openRpfFromFile(file: File) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Membuka ${file.name}...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val arch = Rpf7Engine.parseRpf(FileByteSource(file), file.name, keyStore)
                    RpfLayer(arch, fileHandle = file)
                }
            }
            res.onSuccess { layer ->
                rpfStack.clear()
                rpfStack += layer
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        repackEncryptionChoice = if (layer.archive.encryption == RpfEncryption.AES) RpfEncryption.AES else RpfEncryption.OPEN
                    )
                }
                syncExplorerState(
                    "RPF dimuat (${layer.archive.encryption.label}) • ${layer.archive.root.children.size} item • Repack akan menimpa file asli"
                )
            }.onFailure { err ->
                val encPrompt = (err as? RpfEncryptionException)?.encryption
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        missingKeyPrompt = encPrompt,
                        statusMessage = "Gagal: ${err.message}"
                    )
                }
            }
        }
    }

    fun openRpfFromUri(uri: Uri) {
        viewModelScope.launch {
            val name = DeviceStorage.getFileName(app, uri)
            _uiState.update { it.copy(isBusy = true, statusMessage = "Menyalin & membaca $name...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val tempFile = DeviceStorage.copyUriToTempFile(app, uri, name)
                    val arch = Rpf7Engine.parseRpf(FileByteSource(tempFile), name, keyStore)
                    RpfLayer(arch, fileHandle = null)
                }
            }
            res.onSuccess { layer ->
                rpfStack.clear()
                rpfStack += layer
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        repackEncryptionChoice = if (layer.archive.encryption == RpfEncryption.AES) RpfEncryption.AES else RpfEncryption.OPEN
                    )
                }
                syncExplorerState(
                    "RPF dimuat (${layer.archive.encryption.label}) • ${layer.archive.root.children.size} item • Repack akan mengekspor .zip"
                )
            }.onFailure { err ->
                val encPrompt = (err as? RpfEncryptionException)?.encryption
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        missingKeyPrompt = encPrompt,
                        statusMessage = "Gagal: ${err.message}"
                    )
                }
            }
        }
    }

    fun createNewRpf(rawName: String) {
        var name = rawName.trim().ifEmpty { "custom_mod.rpf" }
        if (!name.endsWith(".rpf", ignoreCase = true)) name += ".rpf"
        rpfStack.clear()
        rpfStack += RpfLayer(Rpf7Engine.createEmpty(name))
        _uiState.update { it.copy(editMode = true, repackEncryptionChoice = RpfEncryption.OPEN) }
        syncExplorerState("Arsip kosong dibuat: $name")
    }

    fun decryptCurrentRpfToOpen(decryptNested: Boolean) {
        val rootLayer = rpfStack.firstOrNull() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Mendekripsi arsip ke format OPEN...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val fh = rootLayer.fileHandle
                    if (fh != null) {
                        val bak = File(fh.parentFile, "${fh.name}.bak")
                        DeviceStorage.copyBackupOnce(fh, bak)
                        DeviceStorage.atomicWriteFile(fh) { tmp ->
                            Rpf7Engine.decryptArchiveToOpen(
                                layer = rootLayer,
                                decryptNestedRpfs = decryptNested,
                                keyStore = keyStore,
                                outputFile = tmp,
                                onProgress = { msg -> _uiState.update { it.copy(statusMessage = msg) } }
                            )
                        }
                        val arch = Rpf7Engine.parseRpf(FileByteSource(fh), fh.name, keyStore)
                        RpfLayer(arch, fileHandle = fh) to fh.absolutePath
                    } else {
                        val tmpOut = File(app.cacheDir, "dec_${rootLayer.archive.name}")
                        Rpf7Engine.decryptArchiveToOpen(
                            layer = rootLayer,
                            decryptNestedRpfs = decryptNested,
                            keyStore = keyStore,
                            outputFile = tmpOut,
                            onProgress = { msg -> _uiState.update { it.copy(statusMessage = msg) } }
                        )
                        val zipBytes = BinaryUtils.zipBuild(
                            listOf(ZipItem("open_${rootLayer.archive.name}", tmpOut.readBytes()))
                        )
                        val savedPath = DeviceStorage.saveExport(
                            app,
                            rootLayer.archive.name.replace(Regex("\\.rpf$", RegexOption.IGNORE_CASE), "") + "_open_rpf.zip",
                            zipBytes
                        )
                        val arch = Rpf7Engine.parseRpf(FileByteSource(tmpOut), rootLayer.archive.name, keyStore)
                        RpfLayer(arch, fileHandle = null) to savedPath
                    }
                }
            }
            res.onSuccess { (newLayer, path) ->
                rpfStack.clear()
                rpfStack += newLayer
                _uiState.update { it.copy(isBusy = false, repackEncryptionChoice = RpfEncryption.OPEN) }
                syncExplorerState("✅ Berhasil didekripsi ke RPF OPEN: $path")
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, statusMessage = "❌ Gagal dekripsi: ${err.message}") }
            }
        }
    }

    fun openEntry(entry: RpfEntry) {
        val top = rpfStack.lastOrNull() ?: return
        if (entry is RpfEntry.Directory) {
            top.dirStack += entry
            syncExplorerState("Membuka folder ${entry.name}")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Membuka ${entry.name}...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = Rpf7Engine.readEntryBytes(top, entry, keyStore)
                    val kind = BinaryUtils.detectEntryKind(entry.name, bytes)
                    Triple(bytes, kind, entry)
                }
            }
            _uiState.update { it.copy(isBusy = false) }
            res.onFailure { err ->
                val encPrompt = (err as? RpfEncryptionException)?.encryption
                _uiState.update {
                    it.copy(missingKeyPrompt = encPrompt, statusMessage = "Error: ${err.message}")
                }
            }.onSuccess { (bytes, kind, e) ->
                when (kind) {
                    EntryKind.RPF -> openNestedRpf(top, e, bytes)
                    EntryKind.YTD -> openYtdViewer(e.name, bytes) { nb ->
                        top.modified[e] = nb
                        syncExplorerState("Perubahan ${e.name} siap di-repack.")
                    }
                    EntryKind.DDS -> openDdsViewer(e.name, bytes) { nb ->
                        top.modified[e] = nb
                        syncExplorerState("Perubahan ${e.name} siap di-repack.")
                    }
                    EntryKind.GXT -> openGxtEditor(e.name, bytes) { nb ->
                        top.modified[e] = nb
                        syncExplorerState("Perubahan ${e.name} siap di-repack.")
                    }
                    EntryKind.AWC -> openAwcEditor(e.name, bytes) { nb ->
                        top.modified[e] = nb
                        syncExplorerState("Perubahan ${e.name} siap di-repack.")
                    }
                    EntryKind.TXT -> {
                        _uiState.update {
                            it.copy(
                                textEditor = TextEditorState(e.name, BinaryUtils.textOf(bytes)) { newText ->
                                    top.modified[e] = newText.toByteArray(StandardCharsets.UTF_8)
                                    syncExplorerState("${e.name} diperbarui.")
                                    autoSaveIfDirect(e.name)
                                },
                                statusMessage = "Membuka teks ${e.name}"
                            )
                        }
                    }
                    EntryKind.PSO, EntryKind.RSC, EntryKind.BIN -> openBinInspector(e.name, kind, bytes) { nb ->
                        top.modified[e] = nb
                        syncExplorerState("Perubahan ${e.name} siap di-repack.")
                    }
                }
            }
        }
    }

    private fun openNestedRpf(parentLayer: RpfLayer, entry: RpfEntry, bytes: ByteArray) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val src = if (!parentLayer.modified.containsKey(entry) &&
                        entry is RpfEntry.Binary &&
                        entry.compressedSize == 0 &&
                        !entry.isEncrypted
                    ) {
                        parentLayer.archive.source.subSource(entry.offsetBlocks.toLong() * 512L, entry.uncompressedSize.toLong())
                    } else {
                        MemoryByteSource(bytes)
                    }
                    val arch = Rpf7Engine.parseRpf(src, entry.name, keyStore)
                    RpfLayer(arch, parentEntry = entry)
                }
            }
            res.onSuccess { nested ->
                rpfStack += nested
                syncExplorerState("RPF bersarang (${nested.archive.encryption.label}): ${entry.name}")
            }.onFailure { err ->
                val encPrompt = (err as? RpfEncryptionException)?.encryption
                _uiState.update {
                    it.copy(missingKeyPrompt = encPrompt, statusMessage = "Error RPF bersarang: ${err.message}")
                }
            }
        }
    }

    fun navigateBackRpf() {
        val top = rpfStack.lastOrNull() ?: return
        if (top.dirStack.isNotEmpty()) {
            top.dirStack.removeAt(top.dirStack.lastIndex)
        } else if (rpfStack.size > 1) {
            rpfStack.removeAt(rpfStack.lastIndex)
        }
        syncExplorerState()
    }

    fun toggleSelectEntry(entry: RpfEntry) {
        _uiState.update { st ->
            val next = st.selectedEntries.toMutableSet()
            if (!next.add(entry)) next.remove(entry)
            st.copy(selectedEntries = next)
        }
    }

    fun toggleSelectAll() {
        val cur = rpfStack.lastOrNull()?.currentDir?.children ?: return
        _uiState.update { st ->
            val next = if (st.selectedEntries.size == cur.size) emptySet() else cur.toSet()
            st.copy(selectedEntries = next)
        }
    }

    fun addFolder(name: String) {
        val clean = name.trim()
        val top = rpfStack.lastOrNull() ?: return
        if (clean.isEmpty()) {
            setStatus("Isi kolom nama folder dulu.")
            return
        }
        top.currentDir.children += RpfEntry.Directory(clean)
        syncExplorerState("Folder '$clean' ditambahkan.")
    }

    fun addFilesFromUris(uris: List<Uri>) {
        val top = rpfStack.lastOrNull() ?: return
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Menambahkan ${uris.size} file...") }
            val count = withContext(Dispatchers.IO) {
                var added = 0
                for (uri in uris) {
                    val fn = DeviceStorage.getFileName(app, uri)
                    val data = DeviceStorage.readUriBytes(app, uri)
                    top.currentDir.children.removeAll { it.name.equals(fn, ignoreCase = true) }
                    val newEntry = Rpf7Engine.entryFromBytes(fn, data)
                    top.currentDir.children += newEntry
                    top.modified[newEntry] = data
                    added++
                }
                added
            }
            _uiState.update { it.copy(isBusy = false) }
            syncExplorerState("$count file ditambahkan.")
        }
    }

    fun deleteSelectedEntries() {
        val top = rpfStack.lastOrNull() ?: return
        val sel = _uiState.value.selectedEntries
        if (sel.isEmpty()) return
        top.currentDir.children.removeAll { it in sel }
        sel.forEach { top.modified.remove(it) }
        syncExplorerState("${sel.size} item dihapus.")
    }

    fun prepareReplaceEntry(entry: RpfEntry) {
        pendingReplaceEntry = entry
    }

    fun completeReplaceEntry(uri: Uri) {
        val top = rpfStack.lastOrNull() ?: return
        val target = pendingReplaceEntry ?: return
        pendingReplaceEntry = null
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Mengganti ${target.name}...") }
            val newEntry = withContext(Dispatchers.IO) {
                val b = DeviceStorage.readUriBytes(app, uri)
                val ne = Rpf7Engine.entryFromBytes(target.name, b)
                val idx = top.currentDir.children.indexOf(target)
                if (idx >= 0) top.currentDir.children[idx] = ne
                top.modified.remove(target)
                top.modified[ne] = b
                ne
            }
            _uiState.update { it.copy(isBusy = false) }
            syncExplorerState("${newEntry.name} diganti.")
            autoSaveIfDirect(newEntry.name)
        }
    }

    fun syncNestedToParent() {
        if (rpfStack.size < 2) return
        val child = rpfStack.last()
        val parent = rpfStack[rpfStack.size - 2]
        val parentEntry = child.parentEntry ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Menyinkronkan ${child.archive.name} ke induk...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = Rpf7Engine.rebuildToBytes(child, keyStore)
                    parent.modified[parentEntry] = bytes
                }
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = res.fold(
                        onSuccess = { "${child.archive.name} disinkronkan ke ${parent.archive.name}" },
                        onFailure = { e -> "❌ ${e.message}" }
                    )
                )
            }
            syncExplorerState()
        }
    }

    fun extractSelectedOrAll() {
        val top = rpfStack.lastOrNull() ?: return
        val targets = _uiState.value.selectedEntries.ifEmpty { top.currentDir.children }.toList()
        if (targets.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Mengekstrak ${targets.size} item...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val items = mutableListOf<ZipItem>()
                    fun walk(e: RpfEntry, prefix: String) {
                        val path = if (prefix.isEmpty()) e.name else "$prefix/${e.name}"
                        if (e is RpfEntry.Directory) {
                            e.children.forEach { walk(it, path) }
                        } else {
                            _uiState.update { it.copy(statusMessage = "Ekstrak: $path") }
                            items += ZipItem(path, Rpf7Engine.readEntryBytes(top, e, keyStore))
                        }
                    }
                    targets.forEach { walk(it, "") }
                    val zipBytes = BinaryUtils.zipBuild(items)
                    val outName = top.archive.name.replace(Regex("\\.rpf$", RegexOption.IGNORE_CASE), "") + "_extract.zip"
                    DeviceStorage.saveExport(app, outName, zipBytes)
                }
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = res.fold(
                        onSuccess = { p -> "✅ Tersimpan: $p" },
                        onFailure = { e -> "❌ Gagal ekstrak: ${e.message}" }
                    )
                )
            }
        }
    }

    fun repackRpf() {
        val root = rpfStack.firstOrNull() ?: return
        if (root.fileHandle != null) {
            writeToOriginal()
            return
        }
        val top = rpfStack.lastOrNull() ?: return
        val encChoice = _uiState.value.repackEncryptionChoice
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Repack RPF...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = Rpf7Engine.rebuildToBytes(top, keyStore, encChoice)
                    val zipBytes = BinaryUtils.zipBuild(listOf(ZipItem(top.archive.name, bytes)))
                    val outName = "mod_" + top.archive.name.replace(Regex("\\.rpf$", RegexOption.IGNORE_CASE), "") + "_rpf.zip"
                    DeviceStorage.saveExport(app, outName, zipBytes)
                }
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = res.fold(
                        onSuccess = { p -> "✅ Repack tersimpan: $p" },
                        onFailure = { e -> "❌ Gagal repack: ${e.message}" }
                    )
                )
            }
        }
    }

    private fun autoSaveIfDirect(msg: String) {
        if (rpfStack.firstOrNull()?.fileHandle != null) {
            writeToOriginal()
        } else {
            setStatus("$msg disimpan ke arsip (tekan Repack untuk mengekspor .zip).")
        }
    }

    private fun writeToOriginal() {
        val root = rpfStack.firstOrNull() ?: return
        val fh = root.fileHandle ?: return
        val encChoice = _uiState.value.repackEncryptionChoice
        val navBackup = rpfStack.map { layer -> layer.archive.name to layer.dirStack.map { it.name } }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Repack & simpan ke file asli...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    for (i in rpfStack.lastIndex downTo 1) {
                        val child = rpfStack[i]
                        val parent = rpfStack[i - 1]
                        val pe = child.parentEntry ?: continue
                        parent.modified[pe] = Rpf7Engine.rebuildToBytes(child, keyStore, encChoice)
                    }
                    DeviceStorage.atomicWriteFile(fh) { tmp ->
                        Rpf7Engine.rebuildToFile(root, tmp, keyStore, encChoice)
                    }
                    val fresh = Rpf7Engine.parseRpf(FileByteSource(fh), fh.name, keyStore)
                    val freshRoot = RpfLayer(fresh, fileHandle = fh)
                    val rebuiltStack = mutableListOf(freshRoot)
                    var curDir = fresh.root
                    for (dn in navBackup[0].second) {
                        val sub = curDir.children.filterIsInstance<RpfEntry.Directory>()
                            .firstOrNull { it.name == dn } ?: break
                        freshRoot.dirStack += sub
                        curDir = sub
                    }
                    for (i in 1 until navBackup.size) {
                        val topL = rebuiltStack.last()
                        val entry = topL.currentDir.children.firstOrNull {
                            it !is RpfEntry.Directory && it.name == navBackup[i].first
                        } ?: break
                        val b = Rpf7Engine.readEntryBytes(topL, entry, keyStore)
                        val nested = Rpf7Engine.parseRpf(MemoryByteSource(b), entry.name, keyStore)
                        val nl = RpfLayer(nested, parentEntry = entry)
                        var nd = nested.root
                        for (dn in navBackup[i].second) {
                            val sub = nd.children.filterIsInstance<RpfEntry.Directory>()
                                .firstOrNull { it.name == dn } ?: break
                            nl.dirStack += sub
                            nd = sub
                        }
                        rebuiltStack += nl
                    }
                    rebuiltStack to fh
                }
            }
            res.onSuccess { (rebuiltStack, file) ->
                rpfStack.clear()
                rpfStack.addAll(rebuiltStack)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        textEditor = null,
                        ytdViewer = null,
                        ddsViewer = null,
                        gxtEditor = null,
                        awcEditor = null,
                        binInspector = null
                    )
                }
                syncExplorerState("✅ Tersimpan ke file asli: ${file.name} (%.1f MB)".format(file.length() / 1048576.0))
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "❌ Gagal menyimpan: ${err.message} (file asli aman)")
                }
            }
        }
    }

    private fun syncExplorerState(statusOverride: String? = null) {
        val top = rpfStack.lastOrNull()
        val root = rpfStack.firstOrNull()
        val bc = rpfStack.joinToString(" ➔ ") { l ->
            l.archive.name + if (l.dirStack.isEmpty()) "" else "/" + l.dirStack.joinToString("/") { it.name }
        }
        _uiState.update { st ->
            st.copy(
                stackVersion = st.stackVersion + 1,
                hasArchive = top != null,
                entries = top?.currentDir?.children?.toList() ?: emptyList(),
                selectedEntries = emptySet(),
                modifiedSet = top?.modified?.keys?.toSet() ?: emptySet(),
                breadcrumbs = if (bc.isNotEmpty()) "📁 $bc" else "",
                canGoBack = top != null && (top.dirStack.isNotEmpty() || rpfStack.size > 1),
                isNested = rpfStack.size > 1,
                modifiedCount = top?.modified?.size ?: 0,
                rootEncryption = root?.archive?.encryption,
                currentEncryption = top?.archive?.encryption,
                hasDirectHandle = root?.fileHandle != null,
                statusMessage = statusOverride ?: st.statusMessage
            )
        }
    }

    /* ---------- Standalone .YTD / 3D ---------- */

    fun openStandaloneResourceFile(file: File) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Membuka ${file.name}...") }
            val bytes = withContext(Dispatchers.IO) { file.readBytes() }
            _uiState.update { it.copy(isBusy = false) }
            openStandaloneBytes(file.name, bytes)
        }
    }

    fun openStandaloneResourceUri(uri: Uri) {
        viewModelScope.launch {
            val name = DeviceStorage.getFileName(app, uri)
            _uiState.update { it.copy(isBusy = true, statusMessage = "Membuka $name...") }
            val bytes = withContext(Dispatchers.IO) { DeviceStorage.readUriBytes(app, uri) }
            _uiState.update { it.copy(isBusy = false) }
            openStandaloneBytes(name, bytes)
        }
    }

    private fun openStandaloneBytes(name: String, bytes: ByteArray) {
        if (Regex("\\.(ydr|ydd|yft)$", RegexOption.IGNORE_CASE).containsMatchIn(name)) {
            openBinInspector(name, EntryKind.RSC, bytes, null)
        } else if (name.endsWith(".dds", ignoreCase = true)) {
            openDdsViewer(name, bytes, null)
        } else {
            openYtdViewer(name, bytes, onSave = null)
        }
    }

    /* ---------- YTD & DDS Viewer ---------- */

    private fun openYtdViewer(name: String, raw: ByteArray, dictOffset: Int = 0, onSave: ((ByteArray) -> Unit)? = null) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val doc = YtdDdsCodec.openYtd(name, raw, dictOffset)
                    val bmp = doc.textures.firstOrNull()?.let { YtdDdsCodec.decodeToBitmap(it) }
                    doc to bmp
                }
            }
            res.onSuccess { (doc, bmp) ->
                _uiState.update {
                    it.copy(
                        ytdViewer = YtdViewerState(doc, 0, bmp, onSave),
                        statusMessage = "YTD dimuat: ${doc.textures.size} tekstur"
                    )
                }
            }.onFailure { err ->
                setStatus("❌ Gagal membuka YTD: ${err.message}")
            }
        }
    }

    fun selectYtdTexture(index: Int) {
        val state = _uiState.value.ytdViewer ?: return
        val tex = state.doc.textures.getOrNull(index) ?: return
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) { YtdDdsCodec.decodeToBitmap(tex) }
            _uiState.update {
                it.copy(
                    ytdViewer = state.copy(selectedIndex = index, previewBitmap = bmp),
                    statusMessage = if (bmp == null) "Preview format ${YtdDdsCodec.formatLabel(tex.format)} belum didukung." else "${tex.name} (${tex.width}×${tex.height})"
                )
            }
        }
    }

    fun prepareYtdReplace(index: Int) {
        pendingYtdReplaceIndex = index
    }

    fun completeYtdReplace(uri: Uri) {
        val state = _uiState.value.ytdViewer ?: return
        val idx = pendingYtdReplaceIndex
        pendingYtdReplaceIndex = -1
        if (idx < 0) return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = DeviceStorage.readUriBytes(app, uri)
                    val doc = YtdDdsCodec.replaceTextureInYtd(state.doc, idx, bytes)
                    val bmp = doc.textures.getOrNull(idx)?.let { YtdDdsCodec.decodeToBitmap(it) }
                    doc to bmp
                }
            }
            res.onSuccess { (doc, bmp) ->
                _uiState.update {
                    it.copy(
                        ytdViewer = state.copy(doc = doc, selectedIndex = idx, previewBitmap = bmp),
                        statusMessage = "Tekstur '${doc.textures[idx].name}' diganti. Tekan Simpan."
                    )
                }
            }.onFailure { err ->
                setStatus("❌ ${err.message}")
            }
        }
    }

    fun saveYtd() {
        val state = _uiState.value.ytdViewer ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Menyimpan ${state.doc.name}...") }
            val bytes = withContext(Dispatchers.IO) { YtdDdsCodec.rebuildYtd(state.doc) }
            _uiState.update { it.copy(isBusy = false) }
            val cb = state.onSave
            if (cb != null) {
                cb(bytes)
                autoSaveIfDirect(state.doc.name)
            } else {
                val p = withContext(Dispatchers.IO) {
                    DeviceStorage.saveExport(app, "${state.doc.name}.zip", BinaryUtils.zipBuild(listOf(ZipItem(state.doc.name, bytes))))
                }
                setStatus("✅ Tersimpan: $p")
            }
        }
    }

    fun exportYtdAllPng() {
        val state = _uiState.value.ytdViewer ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Mengekspor PNG...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val items = state.doc.textures.mapNotNull { t ->
                        val bmp = YtdDdsCodec.decodeToBitmap(t) ?: return@mapNotNull null
                        ZipItem("${t.name.replace(Regex("[/\\\\]"), "_")}.png", YtdDdsCodec.bitmapToPngBytes(bmp))
                    }
                    require(items.isNotEmpty()) { "Tidak ada tekstur yang bisa didekode ke PNG." }
                    val outName = state.doc.name.replace(Regex("\\.ytd$", RegexOption.IGNORE_CASE), "") + "_png.zip"
                    DeviceStorage.saveExport(app, outName, BinaryUtils.zipBuild(items))
                }
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = res.fold({ "✅ PNG tersimpan: $it" }, { "❌ ${it.message}" })
                )
            }
        }
    }

    fun exportYtdAllDds() {
        val state = _uiState.value.ytdViewer ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val items = state.doc.textures.map { t ->
                        ZipItem("${t.name.replace(Regex("[/\\\\]"), "_")}.dds", YtdDdsCodec.buildDds(t))
                    }
                    val outName = state.doc.name.replace(Regex("\\.[^.]+$"), "") + "_dds.zip"
                    DeviceStorage.saveExport(app, outName, BinaryUtils.zipBuild(items))
                }
            }
            setStatus(res.fold({ "✅ DDS tersimpan: $it" }, { "❌ ${it.message}" }))
        }
    }

    fun closeYtdViewer() {
        _uiState.update { it.copy(ytdViewer = null) }
    }

    private fun openDdsViewer(name: String, raw: ByteArray, onSave: ((ByteArray) -> Unit)?) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val doc = YtdDdsCodec.parseDds(name, raw)
                    val bmp = YtdDdsCodec.decodeDdsToBitmap(doc)
                    doc to bmp
                }
            }
            res.onSuccess { (doc, bmp) ->
                _uiState.update { it.copy(ddsViewer = DdsViewerState(doc, bmp, onSave)) }
            }.onFailure { err ->
                setStatus("❌ ${err.message}")
            }
        }
    }

    fun replaceStandaloneDds(uri: Uri) {
        val state = _uiState.value.ddsViewer ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val b = DeviceStorage.readUriBytes(app, uri)
                    val doc = YtdDdsCodec.parseDds(state.doc.name, b)
                    val bmp = YtdDdsCodec.decodeDdsToBitmap(doc)
                    Triple(doc, bmp, b)
                }
            }
            res.onSuccess { (doc, bmp, b) ->
                state.onSave?.invoke(b)
                _uiState.update { it.copy(ddsViewer = state.copy(doc = doc, previewBitmap = bmp)) }
                autoSaveIfDirect(doc.name)
            }.onFailure { setStatus("❌ ${it.message}") }
        }
    }

    fun exportDdsPng() {
        val state = _uiState.value.ddsViewer ?: return
        val bmp = state.previewBitmap ?: return
        viewModelScope.launch {
            val p = withContext(Dispatchers.IO) {
                DeviceStorage.saveExport(app, "${state.doc.name}.png", YtdDdsCodec.bitmapToPngBytes(bmp))
            }
            setStatus("✅ Tersimpan: $p")
        }
    }

    fun closeDdsViewer() {
        _uiState.update { it.copy(ddsViewer = null) }
    }

    /* ---------- Text Editor ---------- */

    fun exportTextEditor() {
        val t = _uiState.value.textEditor ?: return
        viewModelScope.launch {
            val outName = t.name.replace(Regex("\\.[^.]*$"), "") + ".txt"
            val p = withContext(Dispatchers.IO) {
                DeviceStorage.saveExport(app, outName, t.content.toByteArray(StandardCharsets.UTF_8))
            }
            setStatus("✅ Tersimpan: $p")
        }
    }

    fun updateTextContent(content: String) {
        _uiState.update { st ->
            st.copy(textEditor = st.textEditor?.copy(content = content))
        }
    }

    fun closeTextEditor() {
        _uiState.update { it.copy(textEditor = null) }
    }

    /* ---------- GXT2 Editor ---------- */

    private fun openGxtEditor(name: String, raw: ByteArray, onSave: ((ByteArray) -> Unit)?) {
        runCatching { Gxt2Codec.parse(name, raw) }
            .onSuccess { doc -> _uiState.update { it.copy(gxtEditor = GxtEditorState(doc, onSave = onSave)) } }
            .onFailure { setStatus("❌ ${it.message}") }
    }

    fun updateGxtQuery(q: String) {
        _uiState.update { it.copy(gxtEditor = it.gxtEditor?.copy(query = q)) }
    }

    fun setGxtEntry(keyOrHash: String, text: String) {
        val st = _uiState.value.gxtEditor ?: return
        val hash = Gxt2Codec.parseHashInput(keyOrHash)
        if (hash == null) {
            setStatus("Isi key atau 0xHEX dulu.")
            return
        }
        val list = st.doc.entries
        val idx = list.indexOfFirst { it.hash == hash }
        if (idx >= 0) list[idx] = list[idx].copy(text = text) else list += com.openiv.lite.core.GxtEntry(hash, text)
        _uiState.update { it.copy(gxtEditor = st.copy(doc = st.doc.copy(entries = list.toMutableList()))) }
    }

    fun deleteGxtEntry(keyOrHash: String) {
        val st = _uiState.value.gxtEditor ?: return
        val hash = Gxt2Codec.parseHashInput(keyOrHash) ?: return
        val list = st.doc.entries.filter { it.hash != hash }.toMutableList()
        _uiState.update { it.copy(gxtEditor = st.copy(doc = st.doc.copy(entries = list))) }
    }

    fun saveGxt() {
        val st = _uiState.value.gxtEditor ?: return
        val cb = st.onSave ?: return
        val bytes = Gxt2Codec.build(st.doc.entries)
        cb(bytes)
        autoSaveIfDirect(st.doc.name)
    }

    fun exportGxtCsv() {
        val st = _uiState.value.gxtEditor ?: return
        viewModelScope.launch {
            val csv = Gxt2Codec.toCsv(st.doc.entries)
            val p = withContext(Dispatchers.IO) {
                DeviceStorage.saveExport(app, "${st.doc.name}.csv", csv.toByteArray(StandardCharsets.UTF_8))
            }
            setStatus("✅ Tersimpan: $p")
        }
    }

    fun closeGxtEditor() {
        _uiState.update { it.copy(gxtEditor = null) }
    }

    /* ---------- AWC Audio Editor ---------- */

    private fun openAwcEditor(name: String, raw: ByteArray, onSave: ((ByteArray) -> Unit)?) {
        runCatching { AwcCodec.parse(name, raw) }
            .onSuccess { doc -> _uiState.update { it.copy(awcEditor = AwcEditorState(doc, onSave = onSave)) } }
            .onFailure { setStatus("❌ ${it.message}") }
    }

    fun playAwcStream(stream: AwcStream) {
        val cur = _uiState.value.awcEditor ?: return
        if (cur.playingStreamId == stream.id) {
            AwcCodec.stopPlayback()
            _uiState.update { it.copy(awcEditor = cur.copy(playingStreamId = null)) }
        } else {
            AwcCodec.playStream(stream)
            _uiState.update { it.copy(awcEditor = cur.copy(playingStreamId = stream.id)) }
        }
    }

    fun prepareAwcReplace(stream: AwcStream) {
        pendingAwcReplaceStream = stream
    }

    fun completeAwcReplace(uri: Uri) {
        val st = _uiState.value.awcEditor ?: return
        val stream = pendingAwcReplaceStream ?: return
        pendingAwcReplaceStream = null
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val wav = DeviceStorage.readUriBytes(app, uri)
                    AwcCodec.replaceStreamWithWav(st.doc, stream, wav)
                }
            }
            res.onSuccess { doc ->
                _uiState.update { it.copy(awcEditor = st.copy(doc = doc), statusMessage = "Stream WAV diganti. Tekan Simpan.") }
            }.onFailure { setStatus("❌ ${it.message}") }
        }
    }

    fun exportAwcStream(stream: AwcStream) {
        viewModelScope.launch {
            val hex = stream.id.toString(16)
            val p = withContext(Dispatchers.IO) {
                DeviceStorage.saveExport(app, "stream_$hex.zip", BinaryUtils.zipBuild(listOf(ZipItem("stream_$hex.bin", stream.data))))
            }
            setStatus("✅ Tersimpan: $p")
        }
    }

    fun saveAwc() {
        val st = _uiState.value.awcEditor ?: return
        val cb = st.onSave ?: return
        cb(st.doc.bytes)
        autoSaveIfDirect(st.doc.name)
    }

    fun closeAwcEditor() {
        AwcCodec.stopPlayback()
        _uiState.update { it.copy(awcEditor = null) }
    }

    /* ---------- Binary / 3D Inspector ---------- */

    private fun openBinInspector(name: String, kind: EntryKind, raw: ByteArray, onSave: ((ByteArray) -> Unit)?) {
        viewModelScope.launch {
            val doc = withContext(Dispatchers.IO) { Mesh3dParser.openBinaryDocument(name, kind, raw) }
            _uiState.update { it.copy(binInspector = BinInspectorState(doc, onSave = onSave)) }
        }
    }

    fun setBinTab(tab: Int) {
        _uiState.update { it.copy(binInspector = it.binInspector?.copy(activeTab = tab)) }
    }

    fun setBinHexPage(page: Int) {
        _uiState.update { it.copy(binInspector = it.binInspector?.copy(hexPage = page.coerceAtLeast(0))) }
    }

    fun update3dTransform(yawDelta: Float = 0f, pitchDelta: Float = 0f, zoomFactor: Float = 1f, toggleWire: Boolean = false) {
        _uiState.update { st ->
            val b = st.binInspector ?: return@update st
            st.copy(
                binInspector = b.copy(
                    yaw = b.yaw + yawDelta,
                    pitch = (b.pitch + pitchDelta).coerceIn(-1.5f, 1.5f),
                    zoom = (b.zoom * zoomFactor).coerceIn(0.2f, 8f),
                    wireframe = if (toggleWire) !b.wireframe else b.wireframe
                )
            )
        }
    }

    fun openEmbeddedTextures() {
        val st = _uiState.value.binInspector ?: return
        val ed = st.doc.embeddedDictOffset ?: return
        openYtdViewer(st.doc.name, st.doc.raw, dictOffset = ed, onSave = st.onSave)
    }

    fun importObjIntoBin(uri: Uri) {
        val st = _uiState.value.binInspector ?: return
        viewModelScope.launch {
            val mesh = withContext(Dispatchers.IO) {
                val txt = BinaryUtils.textOf(DeviceStorage.readUriBytes(app, uri))
                Mesh3dParser.parseObj(txt)
            }
            st.doc.mesh = mesh
            _uiState.update {
                it.copy(
                    binInspector = st.copy(doc = st.doc, activeTab = 1),
                    statusMessage = "OBJ dimuat: ${mesh.vertices.size} vertex"
                )
            }
        }
    }

    fun exportBinObj() {
        val mesh = _uiState.value.binInspector?.doc?.mesh ?: return
        val name = _uiState.value.binInspector?.doc?.name ?: "mesh"
        viewModelScope.launch {
            val p = withContext(Dispatchers.IO) {
                val obj = Mesh3dParser.toObjText(mesh).toByteArray(StandardCharsets.UTF_8)
                DeviceStorage.saveExport(app, "${name}_obj.zip", BinaryUtils.zipBuild(listOf(ZipItem("$name.obj", obj))))
            }
            setStatus("✅ Tersimpan: $p")
        }
    }

    fun patchBinString(oldStr: String, newStr: String) {
        val st = _uiState.value.binInspector ?: return
        if (newStr.length > oldStr.length) {
            setStatus("Teks baru tidak boleh lebih panjang dari teks asli.")
            return
        }
        val ob = oldStr.toByteArray(StandardCharsets.UTF_8)
        val nb = ByteArray(ob.size)
        val rawNew = newStr.toByteArray(StandardCharsets.UTF_8)
        System.arraycopy(rawNew, 0, nb, 0, minOf(rawNew.size, nb.size))
        val p = st.doc.payload
        for (i in 0..(p.size - ob.size)) {
            var match = true
            for (j in ob.indices) {
                if (p[i + j] != ob[j]) { match = false; break }
            }
            if (match) System.arraycopy(nb, 0, p, i, nb.size)
        }
        _uiState.update { it.copy(binInspector = st.copy(), statusMessage = "String diperbarui di buffer.") }
    }

    fun patchBinHexRow(offset: Int, rowLen: Int, hexLine: String) {
        val st = _uiState.value.binInspector ?: return
        val parsed = hexLine.trim().split(Regex("\\s+")).mapNotNull { it.toIntOrNull(16)?.toByte() }
        if (parsed.size != rowLen) {
            setStatus("Jumlah byte harus tepat $rowLen byte.")
            return
        }
        val arr = parsed.toByteArray()
        System.arraycopy(arr, 0, st.doc.payload, offset, rowLen)
        _uiState.update { it.copy(binInspector = st.copy(), statusMessage = "Byte hex diperbarui.") }
    }

    fun saveBinInspector() {
        val st = _uiState.value.binInspector ?: return
        val cb = st.onSave ?: return
        viewModelScope.launch {
            val out = withContext(Dispatchers.IO) { Mesh3dParser.rebuildRsc7Payload(st.doc) }
            cb(out)
            autoSaveIfDirect(st.doc.name)
        }
    }

    fun replaceBinRaw(uri: Uri) {
        val st = _uiState.value.binInspector ?: return
        val cb = st.onSave ?: return
        viewModelScope.launch {
            val b = withContext(Dispatchers.IO) { DeviceStorage.readUriBytes(app, uri) }
            cb(b)
            closeBinInspector()
            autoSaveIfDirect(st.doc.name)
        }
    }

    fun downloadBinRaw() {
        val st = _uiState.value.binInspector ?: return
        viewModelScope.launch {
            val p = withContext(Dispatchers.IO) {
                DeviceStorage.saveExport(app, "${st.doc.name}.zip", BinaryUtils.zipBuild(listOf(ZipItem(st.doc.name, st.doc.raw))))
            }
            setStatus("✅ Tersimpan: $p")
        }
    }

    fun closeBinInspector() {
        _uiState.update { it.copy(binInspector = null) }
    }

    /* ---------- OIV Installer ---------- */

    private fun oivWorkDir(): File = File(app.cacheDir, "rpf_work").apply { mkdirs() }

    private fun cleanOldOivTempFiles(preserveBatchFiles: Boolean = false) {
        val protectedPaths = if (preserveBatchFiles) {
            _uiState.value.oivBatchQueue.map { it.pkg.oivFile.absolutePath }.toSet()
        } else {
            emptySet()
        }
        File(app.cacheDir, "rpf_work").listFiles()
            ?.filter { it.name.startsWith("oiv_") && it.absolutePath !in protectedPaths }
            ?.forEach { it.delete() }
    }

    fun openOivPackageUri(uri: Uri) {
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { DeviceStorage.getFileName(app, uri) }
            _uiState.update { it.copy(isBusy = true, statusMessage = "Membuka paket $name...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val direct = DeviceStorage.resolveDirectFileIfReadable(app, uri)
                    val oivFile = if (direct != null) {
                        cleanOldOivTempFiles(preserveBatchFiles = true)
                        direct
                    } else {
                        _uiState.update {
                            it.copy(statusMessage = "Menyalin $name ke penyimpanan sementara...")
                        }
                        DeviceStorage.copyUriToTempFile(app, uri, name, cleanPrefix = "oiv_pkg_")
                    }
                    _uiState.update { it.copy(statusMessage = "Membaca assembly.xml dari $name...") }
                    OivInstaller.parsePackage(oivFile)
                }
            }
            res.onSuccess { pkg ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        oivPackage = pkg,
                        oivSelectedTasks = pkg.archiveTasks.indices.toSet(),
                        oivSelectedAdds = pkg.modsAdds.indices.toSet(),
                        oivSelectedSubOps = pkg.archiveTasks.withIndex().associate { (idx, t) ->
                            idx to t.subOps.map { sub -> sub.index }.toSet()
                        },
                        oivShowBatchView = false,
                        oivInspectingBatchId = null,
                        oivLog = "Log instalasi: paket '${pkg.name}' siap (${pkg.entryNames.size} file).",
                        statusMessage = "OIV '${pkg.name}' siap."
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, statusMessage = "❌ Gagal membaca OIV: ${err.message}") }
            }
        }
    }

    fun toggleOivTaskSelection(index: Int) {
        val pkg = _uiState.value.oivPackage ?: return
        val task = pkg.archiveTasks.getOrNull(index) ?: return
        _uiState.update { st ->
            val currentSub = st.oivSelectedSubOps[index] ?: emptySet()
            val shouldUncheck = index in st.oivSelectedTasks && currentSub.isNotEmpty()
            val nextTasks = st.oivSelectedTasks.toMutableSet()
            val nextSubMap = st.oivSelectedSubOps.toMutableMap()
            if (shouldUncheck) {
                nextTasks.remove(index)
                nextSubMap[index] = emptySet()
                st.copy(oivSelectedTasks = nextTasks, oivSelectedSubOps = nextSubMap)
            } else {
                nextTasks.add(index)
                nextSubMap[index] = task.subOps.map { it.index }.toSet()
                val hasRisky = task.subOps.any { it.isAndroidRisky }
                st.copy(
                    oivSelectedTasks = nextTasks,
                    oivSelectedSubOps = nextSubMap,
                    oivSkipAndroidRisky = if (hasRisky) false else st.oivSkipAndroidRisky
                )
            }
        }
    }

    fun toggleOivSubOpSelection(taskIndex: Int, subOpIndex: Int) {
        val subOp = _uiState.value.oivPackage?.archiveTasks?.getOrNull(taskIndex)?.subOps?.firstOrNull { it.index == subOpIndex }
        _uiState.update { st ->
            val nextSubMap = st.oivSelectedSubOps.toMutableMap()
            val currentSub = (nextSubMap[taskIndex] ?: emptySet()).toMutableSet()
            val added = currentSub.add(subOpIndex)
            if (!added) currentSub.remove(subOpIndex)
            nextSubMap[taskIndex] = currentSub
            val nextTasks = st.oivSelectedTasks.toMutableSet()
            if (currentSub.isEmpty()) nextTasks.remove(taskIndex) else nextTasks.add(taskIndex)
            val nextSkip = if (added && subOp?.isAndroidRisky == true) false else st.oivSkipAndroidRisky
            st.copy(oivSelectedTasks = nextTasks, oivSelectedSubOps = nextSubMap, oivSkipAndroidRisky = nextSkip)
        }
    }

    fun toggleOivTaskCategory(taskIndex: Int, category: OivOpCategory) {
        val pkg = _uiState.value.oivPackage ?: return
        val task = pkg.archiveTasks.getOrNull(taskIndex) ?: return
        val catIndices = task.subOps.filter { it.category == category }.map { it.index }.toSet()
        if (catIndices.isEmpty()) return
        _uiState.update { st ->
            val nextSubMap = st.oivSelectedSubOps.toMutableMap()
            val currentSub = nextSubMap[taskIndex] ?: emptySet()
            val allSelected = catIndices.all { it in currentSub }
            val nextSub = if (allSelected) currentSub - catIndices else currentSub + catIndices
            nextSubMap[taskIndex] = nextSub
            val nextTasks = st.oivSelectedTasks.toMutableSet()
            if (nextSub.isEmpty()) nextTasks.remove(taskIndex) else nextTasks.add(taskIndex)
            val enablingRisky = !allSelected && task.subOps.any { it.category == category && it.isAndroidRisky }
            st.copy(
                oivSelectedTasks = nextTasks,
                oivSelectedSubOps = nextSubMap,
                oivSkipAndroidRisky = if (enablingRisky) false else st.oivSkipAndroidRisky
            )
        }
    }

    fun toggleOivAddSelection(index: Int) {
        val addItem = _uiState.value.oivPackage?.modsAdds?.getOrNull(index)
        _uiState.update { st ->
            val next = st.oivSelectedAdds.toMutableSet()
            val added = next.add(index)
            if (!added) next.remove(index)
            val nextSkip = if (added && addItem?.isAndroidRisky == true) false else st.oivSkipAndroidRisky
            st.copy(oivSelectedAdds = next, oivSkipAndroidRisky = nextSkip)
        }
    }

    fun toggleOivModGroup(group: OivModGroup) {
        val pkg = _uiState.value.oivPackage ?: return
        val groupAdds = pkg.modsAdds.withIndex().filter { it.value.modGroup == group }.map { it.index }.toSet()
        val groupSubsByTask = pkg.archiveTasks.withIndex().associate { (tIdx, t) ->
            tIdx to t.subOps.filter { it.modGroup == group }.map { it.index }.toSet()
        }.filterValues { it.isNotEmpty() }
        if (groupAdds.isEmpty() && groupSubsByTask.isEmpty()) return

        _uiState.update { st ->
            val allAddsSelected = groupAdds.all { it in st.oivSelectedAdds }
            val allSubsSelected = groupSubsByTask.all { (tIdx, subIndices) ->
                val cur = st.oivSelectedSubOps[tIdx] ?: emptySet()
                subIndices.all { it in cur }
            }
            val shouldUncheck = allAddsSelected && allSubsSelected

            val nextAdds = st.oivSelectedAdds.toMutableSet()
            if (shouldUncheck) nextAdds.removeAll(groupAdds) else nextAdds.addAll(groupAdds)

            val nextSubMap = st.oivSelectedSubOps.toMutableMap()
            val nextTasks = st.oivSelectedTasks.toMutableSet()
            for ((tIdx, subIndices) in groupSubsByTask) {
                val cur = nextSubMap[tIdx] ?: emptySet()
                val updated = if (shouldUncheck) cur - subIndices else cur + subIndices
                nextSubMap[tIdx] = updated
                if (updated.isEmpty()) nextTasks.remove(tIdx) else nextTasks.add(tIdx)
            }

            val enablingRisky = !shouldUncheck && (
                groupAdds.any { pkg.modsAdds[it].isAndroidRisky } ||
                    groupSubsByTask.any { (tIdx, subIndices) ->
                        pkg.archiveTasks[tIdx].subOps.any { it.index in subIndices && it.isAndroidRisky }
                    }
                )
            st.copy(
                oivSelectedAdds = nextAdds,
                oivSelectedTasks = nextTasks,
                oivSelectedSubOps = nextSubMap,
                oivSkipAndroidRisky = if (enablingRisky) false else st.oivSkipAndroidRisky
            )
        }
    }

    fun selectSafeOnlyInModGroup(group: OivModGroup) {
        val pkg = _uiState.value.oivPackage ?: return
        val groupAdds = pkg.modsAdds.withIndex().filter { it.value.modGroup == group }
        _uiState.update { st ->
            val nextAdds = st.oivSelectedAdds.toMutableSet()
            groupAdds.forEach { (idx, add) ->
                if (add.isAndroidRisky) nextAdds.remove(idx) else nextAdds.add(idx)
            }
            val nextSubMap = st.oivSelectedSubOps.toMutableMap()
            val nextTasks = st.oivSelectedTasks.toMutableSet()
            pkg.archiveTasks.forEachIndexed { tIdx, task ->
                val groupOps = task.subOps.filter { it.modGroup == group }
                if (groupOps.isNotEmpty()) {
                    val safeIndices = if (task.isUnusedPcArchive) emptySet()
                    else groupOps.filter { !it.isAndroidRisky }.map { it.index }.toSet()
                    val allGroupIndices = groupOps.map { it.index }.toSet()
                    val cur = nextSubMap[tIdx] ?: emptySet()
                    val updated = (cur - allGroupIndices) + safeIndices
                    nextSubMap[tIdx] = updated
                    if (updated.isEmpty()) nextTasks.remove(tIdx) else nextTasks.add(tIdx)
                }
            }
            st.copy(
                oivSelectedAdds = nextAdds,
                oivSelectedTasks = nextTasks,
                oivSelectedSubOps = nextSubMap
            )
        }
    }

    fun applyOivPreset(preset: OivSelectionPreset) {
        val pkg = _uiState.value.oivPackage ?: return
        _uiState.update { st ->
            when (preset) {
                OivSelectionPreset.ALL -> {
                    val subMap = pkg.archiveTasks.withIndex().associate { (idx, t) ->
                        idx to t.subOps.map { it.index }.toSet()
                    }
                    st.copy(
                        oivSelectedAdds = pkg.modsAdds.indices.toSet(),
                        oivSelectedTasks = pkg.archiveTasks.indices.toSet(),
                        oivSelectedSubOps = subMap,
                        oivSkipAndroidRisky = false
                    )
                }
                OivSelectionPreset.ANDROID_SAFE -> {
                    val adds = pkg.modsAdds.withIndex()
                        .filter { !it.value.isAndroidRisky }
                        .map { it.index }
                        .toSet()
                    val subMap = pkg.archiveTasks.withIndex().associate { (idx, t) ->
                        val ops = if (t.isUnusedPcArchive) emptySet()
                        else t.subOps.filter { !it.isAndroidRisky }.map { it.index }.toSet()
                        idx to ops
                    }
                    val tasks = subMap.filterValues { it.isNotEmpty() }.keys.toSet()
                    st.copy(
                        oivSelectedAdds = adds,
                        oivSelectedTasks = tasks,
                        oivSelectedSubOps = subMap,
                        oivSkipAndroidRisky = true
                    )
                }
                OivSelectionPreset.CONFIG_DLC -> {
                    val adds = pkg.modsAdds.withIndex()
                        .filter { !it.value.isAndroidRisky }
                        .map { it.index }
                        .toSet()
                    val subMap = pkg.archiveTasks.withIndex().associate { (idx, t) ->
                        val ops = if (t.isUnusedPcArchive) emptySet()
                        else t.subOps.filter { it.category == OivOpCategory.CONFIG_XML }.map { it.index }.toSet()
                        idx to ops
                    }
                    val tasks = subMap.filterValues { it.isNotEmpty() }.keys.toSet()
                    st.copy(
                        oivSelectedAdds = adds,
                        oivSelectedTasks = tasks,
                        oivSelectedSubOps = subMap,
                        oivSkipAndroidRisky = true
                    )
                }
                OivSelectionPreset.NONE -> {
                    val subMap = pkg.archiveTasks.indices.associateWith { emptySet<Int>() }
                    st.copy(
                        oivSelectedAdds = emptySet(),
                        oivSelectedTasks = emptySet(),
                        oivSelectedSubOps = subMap
                    )
                }
            }
        }
    }

    fun setOivSelectAll(selected: Boolean) {
        applyOivPreset(if (selected) OivSelectionPreset.ALL else OivSelectionPreset.NONE)
    }

    fun setOivSkipAndroidRisky(skip: Boolean) {
        val pkg = _uiState.value.oivPackage
        _uiState.update { st ->
            if (!skip || pkg == null) {
                st.copy(oivSkipAndroidRisky = skip)
            } else {
                val nextSubMap = st.oivSelectedSubOps.toMutableMap()
                val nextTasks = st.oivSelectedTasks.toMutableSet()
                pkg.archiveTasks.forEachIndexed { idx, task ->
                    val current = nextSubMap[idx] ?: emptySet()
                    val filtered = current.filter { subIdx ->
                        task.subOps.firstOrNull { it.index == subIdx }?.isAndroidRisky != true
                    }.toSet()
                    nextSubMap[idx] = filtered
                    if (filtered.isEmpty()) nextTasks.remove(idx)
                }
                val nextAdds = st.oivSelectedAdds.filter { addIdx ->
                    pkg.modsAdds.getOrNull(addIdx)?.isAndroidRisky != true
                }.toSet()
                st.copy(
                    oivSkipAndroidRisky = true,
                    oivSelectedAdds = nextAdds,
                    oivSelectedTasks = nextTasks,
                    oivSelectedSubOps = nextSubMap
                )
            }
        }
    }

    fun exportOivModsZip() {
        val pkg = _uiState.value.oivPackage ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, oivLog = it.oivLog + "\n⏳ Mengemas file paket OIV ke ZIP (streaming)...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val workDir = oivWorkDir()
                    val outZipTmp = File.createTempFile("oiv_export_", ".zip", workDir)
                    var addedCount = 0
                    try {
                        ZipFile(pkg.oivFile).use { zip ->
                            ZipOutputStream(BufferedOutputStream(FileOutputStream(outZipTmp), 262144)).use { zos ->
                                for (a in pkg.modsAdds) {
                                    val ze = OivInstaller.findContentZipEntry(zip, a.source) ?: continue
                                    val cleanDst = a.destination.replace('\\', '/').trimStart('/')
                                        .replace(Regex("^mods/", RegexOption.IGNORE_CASE), "")
                                        .replace(Regex("^x64/", RegexOption.IGNORE_CASE), "android/")
                                    val fn = cleanDst.substringAfterLast('/').ifEmpty { "file.bin" }
                                    val stageTmp = File.createTempFile("oiv_stage_", "_$fn", workDir)
                                    var decResult: Pair<File, Boolean>? = null
                                    try {
                                        OivInstaller.copyZipEntryToFile(zip, ze, stageTmp)
                                        decResult = OivInstaller.maybeDecryptRpfFile(stageTmp, fn, keyStore) { line ->
                                            _uiState.update { st -> st.copy(oivLog = st.oivLog + "\n" + line) }
                                        }
                                        val srcForZip = decResult.first
                                        zos.putNextEntry(ZipEntry(cleanDst))
                                        FileInputStream(srcForZip).use { fis ->
                                            fis.copyTo(zos, 262144)
                                        }
                                        zos.closeEntry()
                                        addedCount++
                                    } finally {
                                        if (decResult != null && decResult.second) decResult.first.delete()
                                        stageTmp.delete()
                                    }
                                }
                                zos.flush()
                            }
                        }
                        require(addedCount > 0) { "Konten tambahan tidak ditemukan." }
                        DeviceStorage.saveExportFile(app, "oiv_mods_folder.zip", outZipTmp)
                    } finally {
                        outZipTmp.delete()
                    }
                }
            }
            _uiState.update { st ->
                st.copy(
                    isBusy = false,
                    statusMessage = res.fold({ "✅ Tersimpan: $it" }, { "❌ ${it.message}" }),
                    oivLog = res.fold(
                        onSuccess = { p -> st.oivLog + "\n✅ ZIP diekspor ke $p" },
                        onFailure = { e -> st.oivLog + "\n❌ ${e.message}" }
                    )
                )
            }
        }
    }

    fun exportOivAddFile(item: OivAddModFile) {
        val pkg = _uiState.value.oivPackage ?: return
        val fn = item.destination.substringAfterLast('/').ifEmpty { "dlc.rpf" }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, oivLog = it.oivLog + "\n▶ Mengekspor $fn...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val workDir = oivWorkDir()
                    val stageTmp = File.createTempFile("oiv_add_", "_$fn", workDir)
                    val outZipTmp = File.createTempFile("oiv_add_zip_", ".zip", workDir)
                    var decResult: Pair<File, Boolean>? = null
                    try {
                        ZipFile(pkg.oivFile).use { zip ->
                            val ze = OivInstaller.findContentZipEntry(zip, item.source)
                                ?: error("File '${item.source}' tidak ditemukan di dalam paket .OIV.")
                            _uiState.update { st ->
                                st.copy(oivLog = st.oivLog + "\n⏳ Mengekstrak $fn (%.1f MB)...".format(ze.size / 1048576.0))
                            }
                            OivInstaller.copyZipEntryToFile(zip, ze, stageTmp)
                        }
                        decResult = OivInstaller.maybeDecryptRpfFile(stageTmp, fn, keyStore) { line ->
                            _uiState.update { st -> st.copy(oivLog = st.oivLog + "\n" + line) }
                        }
                        val srcForZip = decResult.first
                        ZipOutputStream(BufferedOutputStream(FileOutputStream(outZipTmp), 262144)).use { zos ->
                            zos.putNextEntry(ZipEntry(fn))
                            FileInputStream(srcForZip).use { fis ->
                                fis.copyTo(zos, 262144)
                            }
                            zos.closeEntry()
                            zos.flush()
                        }
                        val outZipName = fn.replace(Regex("\\.rpf$", RegexOption.IGNORE_CASE), "") + "_oiv.zip"
                        DeviceStorage.saveExportFile(app, outZipName, outZipTmp)
                    } finally {
                        if (decResult != null && decResult.second) decResult.first.delete()
                        stageTmp.delete()
                        outZipTmp.delete()
                    }
                }
            }
            _uiState.update { st ->
                st.copy(
                    isBusy = false,
                    statusMessage = res.fold({ "✅ Tersimpan: $it" }, { "❌ ${it.message}" }),
                    oivLog = res.fold(
                        onSuccess = { p -> st.oivLog + "\n✅ Selesai: $p" },
                        onFailure = { e -> st.oivLog + "\n❌ ${e.message}" }
                    )
                )
            }
        }
    }

    fun prepareOivTargetRpf(task: OivArchiveTask) {
        pendingOivTask = task
    }

    fun installOivTaskToTargetUri(uri: Uri) {
        val stNow = _uiState.value
        val pkg = stNow.oivPackage ?: return
        val task = pendingOivTask ?: return
        pendingOivTask = null
        val taskIdx = pkg.archiveTasks.indexOf(task)
        val taskSubOps = if (taskIdx >= 0) stNow.oivSelectedSubOps[taskIdx] else null
        val skipRisky = stNow.oivSkipAndroidRisky
        val name = DeviceStorage.getFileName(app, uri)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, oivLog = "▶ Instalasi ke $name...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val workDir = oivWorkDir()
                    val direct = DeviceStorage.resolveDirectFileIfReadable(app, uri)
                    val copiedTarget = if (direct == null) {
                        DeviceStorage.copyUriToTempFile(app, uri, name, cleanPrefix = "oiv_target_")
                    } else null
                    val targetFile = direct ?: copiedTarget!!
                    val outRpfTmp = File.createTempFile("oiv_rebuilt_", ".rpf", workDir)
                    val outZipTmp = File.createTempFile("oiv_rebuilt_zip_", ".zip", workDir)
                    var layer: RpfLayer? = null
                    try {
                        val arch = Rpf7Engine.parseRpf(FileByteSource(targetFile), name, keyStore)
                        layer = RpfLayer(arch, fileHandle = targetFile)
                        ZipFile(pkg.oivFile).use { zip ->
                            OivInstaller.runOps(
                                layer = layer,
                                el = task.element,
                                zip = zip,
                                keyStore = keyStore,
                                skipAndroidRiskyFiles = skipRisky,
                                selectedSubOpIndices = taskSubOps
                            ) { line ->
                                _uiState.update { st -> st.copy(oivLog = st.oivLog + "\n" + line) }
                            }
                        }
                        _uiState.update { it.copy(oivLog = it.oivLog + "\n⏳ Membangun ulang RPF...") }
                        Rpf7Engine.rebuildToFile(layer, outRpfTmp, keyStore)
                        ZipOutputStream(BufferedOutputStream(FileOutputStream(outZipTmp), 262144)).use { zos ->
                            zos.putNextEntry(ZipEntry(name))
                            FileInputStream(outRpfTmp).use { fis ->
                                fis.copyTo(zos, 262144)
                            }
                            zos.closeEntry()
                            zos.flush()
                        }
                        val outName = name.replace(Regex("\\.rpf$", RegexOption.IGNORE_CASE), "") + "_oiv.zip"
                        DeviceStorage.saveExportFile(app, outName, outZipTmp)
                    } finally {
                        layer?.cleanupTempFiles()
                        copiedTarget?.delete()
                        outRpfTmp.delete()
                        outZipTmp.delete()
                    }
                }
            }
            _uiState.update { st ->
                st.copy(
                    isBusy = false,
                    oivLog = res.fold(
                        onSuccess = { p -> st.oivLog + "\n✅ Selesai. Tersimpan di $p" },
                        onFailure = { e -> st.oivLog + "\n❌ ${e.message}" }
                    )
                )
            }
        }
    }

    fun buildNewRpfFromOivTask(task: OivArchiveTask) {
        val stNow = _uiState.value
        val pkg = stNow.oivPackage ?: return
        val taskIdx = pkg.archiveTasks.indexOf(task)
        val taskSubOps = if (taskIdx >= 0) stNow.oivSelectedSubOps[taskIdx] else null
        val skipRisky = stNow.oivSkipAndroidRisky
        val rn = task.path.split('/', '\\').lastOrNull()?.ifEmpty { "archive.rpf" } ?: "archive.rpf"
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, oivLog = "▶ Membuat $rn baru...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val workDir = oivWorkDir()
                    val outRpfTmp = File.createTempFile("oiv_new_", ".rpf", workDir)
                    val outZipTmp = File.createTempFile("oiv_new_zip_", ".zip", workDir)
                    val layer = RpfLayer(Rpf7Engine.createEmpty(rn))
                    try {
                        ZipFile(pkg.oivFile).use { zip ->
                            OivInstaller.runOps(
                                layer = layer,
                                el = task.element,
                                zip = zip,
                                keyStore = keyStore,
                                skipAndroidRiskyFiles = skipRisky,
                                selectedSubOpIndices = taskSubOps
                            ) { line ->
                                _uiState.update { st -> st.copy(oivLog = st.oivLog + "\n" + line) }
                            }
                        }
                        Rpf7Engine.rebuildToFile(layer, outRpfTmp, keyStore)
                        ZipOutputStream(BufferedOutputStream(FileOutputStream(outZipTmp), 262144)).use { zos ->
                            zos.putNextEntry(ZipEntry(rn))
                            FileInputStream(outRpfTmp).use { fis ->
                                fis.copyTo(zos, 262144)
                            }
                            zos.closeEntry()
                            zos.flush()
                        }
                        val outName = rn.replace(Regex("\\.rpf$", RegexOption.IGNORE_CASE), "") + "_baru.zip"
                        DeviceStorage.saveExportFile(app, outName, outZipTmp)
                    } finally {
                        layer.cleanupTempFiles()
                        outRpfTmp.delete()
                        outZipTmp.delete()
                    }
                }
            }
            _uiState.update { st ->
                st.copy(
                    isBusy = false,
                    oivLog = res.fold(
                        onSuccess = { p -> st.oivLog + "\n✅ Selesai: $p" },
                        onFailure = { e -> st.oivLog + "\n❌ ${e.message}" }
                    )
                )
            }
        }
    }

    private fun appendOivLog(existing: String, line: String): String {
        val combined = if (existing.isEmpty()) line else "$existing\n$line"
        return if (combined.length > 16000) combined.takeLast(14000) else combined
    }

    fun installOivToFolder(gameRoot: File) {
        val st = _uiState.value
        val pkg = st.oivPackage ?: return
        val selTasks = st.oivSelectedTasks
        val selAdds = st.oivSelectedAdds
        val selSubOps = st.oivSelectedSubOps
        val skipRisky = st.oivSkipAndroidRisky
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, oivLog = "▶ Memulai instalasi ke ${gameRoot.absolutePath}...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val effectiveRoot = OivInstaller.normalizeGameRootOrNull(gameRoot)
                        ?: throw IllegalStateException(
                            "Folder '${gameRoot.name}' bukan folder game GTA V (tidak ditemukan folder 'update/' atau file game). Silakan pilih folder .../files/game."
                        )
                    OivInstaller.installToGameFolder(
                        pkg = pkg,
                        gameRoot = effectiveRoot,
                        keyStore = keyStore,
                        selectedTaskIndices = selTasks,
                        selectedAddIndices = selAdds,
                        selectedSubOpsByTask = selSubOps,
                        skipAndroidRiskyFiles = skipRisky
                    ) { line ->
                        _uiState.update { cur -> cur.copy(oivLog = appendOivLog(cur.oivLog, line)) }
                    }.also { installRes ->
                        if (installRes.installedCount > 0 || installRes.failedCount == 0) {
                            withContext(Dispatchers.Main) { saveLastGameDir(effectiveRoot) }
                        }
                    }
                }
            }
            _uiState.update { cur ->
                val statusMsg = res.fold(
                    onSuccess = { r ->
                        when {
                            r.installedCount > 0 && r.failedCount == 0 && r.notFoundCount == 0 ->
                                "✅ Instalasi selesai: ${r.installedCount} item terinstal ke folder game."
                            r.installedCount > 0 && r.failedCount == 0 ->
                                "⚠️ Selesai sebagian: ${r.installedCount} terinstal, ${r.notFoundCount} target tidak ditemukan di folder game (cek log)."
                            r.installedCount > 0 ->
                                "⚠️ Selesai sebagian: ${r.installedCount} terinstal, ${r.failedCount} gagal (cek log)."
                            r.failedCount > 0 ->
                                "❌ Instalasi gagal (${r.failedCount} error, 0 terinstal). Cek log instalasi."
                            r.notFoundCount > 0 ->
                                "⚠️ Tidak ada yang terinstal (${r.notFoundCount} arsip/target tidak ditemukan di folder game)."
                            else ->
                                "ℹ️ Tidak ada perubahan yang diterapkan (${r.skippedCount} item dilewati)."
                        }
                    },
                    onFailure = { e -> "❌ Instalasi gagal: ${e.message ?: e.javaClass.simpleName}" }
                )
                cur.copy(
                    isBusy = false,
                    statusMessage = statusMsg,
                    oivLog = res.fold(
                        onSuccess = { cur.oivLog },
                        onFailure = { e -> appendOivLog(cur.oivLog, "❌ Gagal: ${e.message ?: e.javaClass.simpleName}") }
                    )
                )
            }
        }
    }

    /* ---------- Multi-OIV Batch Queue Installer ---------- */

    private fun naturalCompareNames(a: String, b: String): Int {
        val tokenRegex = Regex("(\\d+|\\D+)")
        val ta = tokenRegex.findAll(a).map { it.value }.toList()
        val tb = tokenRegex.findAll(b).map { it.value }.toList()
        val count = minOf(ta.size, tb.size)
        for (i in 0 until count) {
            val sa = ta[i]
            val sb = tb[i]
            val isNumA = sa[0].isDigit()
            val isNumB = sb[0].isDigit()
            val cmp = if (isNumA && isNumB) {
                val trimA = sa.trimStart('0').ifEmpty { "0" }
                val trimB = sb.trimStart('0').ifEmpty { "0" }
                if (trimA.length != trimB.length) trimA.length.compareTo(trimB.length)
                else trimA.compareTo(trimB)
            } else {
                sa.compareTo(sb, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return ta.size.compareTo(tb.size)
    }

    fun addOivPackagesFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    statusMessage = "Membaca ${uris.size} paket .OIV..."
                )
            }
            val parsed = withContext(Dispatchers.IO) {
                val items = mutableListOf<OivBatchItem>()
                val errors = mutableListOf<String>()
                for ((idx, uri) in uris.withIndex()) {
                    val name = DeviceStorage.getFileName(app, uri)
                    _uiState.update { st ->
                        st.copy(statusMessage = "Membaca (${idx + 1}/${uris.size}): $name...")
                    }
                    runCatching {
                        val direct = DeviceStorage.resolveDirectFileIfReadable(app, uri)
                        val isTemp = direct == null
                        val oivFile = direct ?: DeviceStorage.copyUriToTempFile(
                            app,
                            uri,
                            name,
                            cleanPrefix = "oiv_batch_${System.nanoTime()}_"
                        )
                        val pkg = OivInstaller.parsePackage(oivFile)
                        OivBatchItem(
                            id = "${oivFile.absolutePath}_${System.nanoTime()}",
                            fileName = oivFile.name,
                            pkg = pkg,
                            isTempCopy = isTemp
                        )
                    }.onSuccess { item ->
                        items += item
                    }.onFailure { err ->
                        errors += "$name: ${err.message ?: err.javaClass.simpleName}"
                    }
                }
                items to errors
            }
            val (newItems, errors) = parsed
            _uiState.update { st ->
                val existingPaths = st.oivBatchQueue.map { it.pkg.oivFile.absolutePath }.toSet()
                val uniqueNew = newItems.filter { it.pkg.oivFile.absolutePath !in existingPaths }
                val merged = (st.oivBatchQueue + uniqueNew)
                    .sortedWith { x, y -> naturalCompareNames(x.fileName, y.fileName) }
                val logMsgs = buildString {
                    if (uniqueNew.isNotEmpty()) {
                        append("📦 ${uniqueNew.size} file .OIV ditambahkan ke antrean (total ${merged.size}).")
                    }
                    if (errors.isNotEmpty()) {
                        if (isNotEmpty()) append("\n")
                        append("⚠️ Gagal membaca ${errors.size} file: ${errors.joinToString("; ")}")
                    }
                }.ifEmpty { "Tidak ada file .OIV baru yang ditambahkan." }
                st.copy(
                    isBusy = false,
                    oivBatchQueue = merged,
                    oivShowBatchView = merged.isNotEmpty(),
                    oivInspectingBatchId = null,
                    statusMessage = "Antrean .OIV: ${merged.size} paket siap.",
                    oivLog = appendOivLog(st.oivLog, logMsgs)
                )
            }
        }
    }

    fun loadOivFolderIntoBatch(dir: File) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Memindai file .OIV di ${dir.name}...") }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val files = dir.listFiles()
                        ?.filter { it.isFile && it.name.endsWith(".oiv", ignoreCase = true) }
                        ?.sortedWith { a, b -> naturalCompareNames(a.name, b.name) }
                        ?: emptyList()
                    require(files.isNotEmpty()) { "Tidak ada file .oiv di folder ${dir.name}." }
                    val items = mutableListOf<OivBatchItem>()
                    val errors = mutableListOf<String>()
                    for ((idx, f) in files.withIndex()) {
                        _uiState.update { st ->
                            st.copy(statusMessage = "Membaca (${idx + 1}/${files.size}): ${f.name}...")
                        }
                        runCatching {
                            val pkg = OivInstaller.parsePackage(f)
                            OivBatchItem(
                                id = "${f.absolutePath}_${System.nanoTime()}",
                                fileName = f.name,
                                pkg = pkg,
                                isTempCopy = false
                            )
                        }.onSuccess { items += it }
                            .onFailure { err -> errors += "${f.name}: ${err.message ?: err.javaClass.simpleName}" }
                    }
                    items to errors
                }
            }
            result.onSuccess { (newItems, errors) ->
                _uiState.update { st ->
                    val existingPaths = st.oivBatchQueue.map { it.pkg.oivFile.absolutePath }.toSet()
                    val uniqueNew = newItems.filter { it.pkg.oivFile.absolutePath !in existingPaths }
                    val merged = (st.oivBatchQueue + uniqueNew)
                        .sortedWith { x, y -> naturalCompareNames(x.fileName, y.fileName) }
                    val note = buildString {
                        append("📁 Memuat ${uniqueNew.size} file .OIV dari ${dir.name} (total antrean: ${merged.size}).")
                        if (errors.isNotEmpty()) append("\n⚠️ Gagal baca: ${errors.joinToString("; ")}")
                    }
                    st.copy(
                        isBusy = false,
                        oivBatchQueue = merged,
                        oivShowBatchView = merged.isNotEmpty(),
                        oivInspectingBatchId = null,
                        statusMessage = "Antrean siap: ${merged.size} file .OIV.",
                        oivLog = appendOivLog(st.oivLog, note)
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "❌ ${err.message}",
                        oivLog = appendOivLog(it.oivLog, "❌ ${err.message}")
                    )
                }
            }
        }
    }

    private fun addOivFilesToBatch(files: List<Pair<File, Boolean>>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Membaca file .OIV...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    files.map { (f, isTemp) ->
                        val pkg = OivInstaller.parsePackage(f)
                        OivBatchItem(
                            id = "${f.absolutePath}_${System.nanoTime()}",
                            fileName = f.name,
                            pkg = pkg,
                            isTempCopy = isTemp
                        )
                    }
                }
            }
            res.onSuccess { added ->
                _uiState.update { st ->
                    val existingPaths = st.oivBatchQueue.map { it.pkg.oivFile.absolutePath }.toSet()
                    val uniqueNew = added.filter { it.pkg.oivFile.absolutePath !in existingPaths }
                    val merged = (st.oivBatchQueue + uniqueNew)
                        .sortedWith { x, y -> naturalCompareNames(x.fileName, y.fileName) }
                    st.copy(
                        isBusy = false,
                        oivBatchQueue = merged,
                        oivShowBatchView = true,
                        oivInspectingBatchId = null,
                        statusMessage = "Antrean siap: ${merged.size} paket .OIV."
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, statusMessage = "❌ Gagal membaca .OIV: ${err.message}") }
            }
        }
    }

    fun toggleBatchItemChecked(id: String) {
        _uiState.update { st ->
            st.copy(
                oivBatchQueue = st.oivBatchQueue.map { item ->
                    if (item.id == id) item.copy(checked = !item.checked) else item
                }
            )
        }
    }

    fun setBatchAllChecked(checked: Boolean) {
        _uiState.update { st ->
            st.copy(
                oivBatchQueue = st.oivBatchQueue.map { it.copy(checked = checked) }
            )
        }
    }

    fun moveBatchItem(id: String, delta: Int) {
        _uiState.update { st ->
            val list = st.oivBatchQueue.toMutableList()
            val idx = list.indexOfFirst { it.id == id }
            val targetIdx = idx + delta
            if (idx < 0 || targetIdx !in list.indices) return@update st
            val item = list.removeAt(idx)
            list.add(targetIdx, item)
            st.copy(oivBatchQueue = list)
        }
    }

    fun removeBatchItem(id: String) {
        val removed = _uiState.value.oivBatchQueue.firstOrNull { it.id == id }
        if (removed?.isTempCopy == true) {
            removed.pkg.oivFile.delete()
        }
        _uiState.update { st ->
            val next = st.oivBatchQueue.filterNot { it.id == id }
            st.copy(
                oivBatchQueue = next,
                oivShowBatchView = next.isNotEmpty() && st.oivShowBatchView,
                oivInspectingBatchId = if (st.oivInspectingBatchId == id) null else st.oivInspectingBatchId
            )
        }
    }

    fun sortBatchQueueNaturally() {
        _uiState.update { st ->
            st.copy(
                oivBatchQueue = st.oivBatchQueue.sortedWith { a, b ->
                    naturalCompareNames(a.fileName, b.fileName)
                }
            )
        }
        setStatus("Antrean diurutkan sesuai nomor urut (1 → 9).")
    }

    fun clearBatchQueue() {
        _uiState.value.oivBatchQueue.forEach { item ->
            if (item.isTempCopy) item.pkg.oivFile.delete()
        }
        _uiState.update {
            it.copy(
                oivBatchQueue = emptyList(),
                oivShowBatchView = false,
                oivInspectingBatchId = null,
                oivBatchProgress = null
            )
        }
    }

    fun setShowBatchView(show: Boolean) {
        if (show) saveCurrentInspectingBatchSelection()
        _uiState.update { it.copy(oivShowBatchView = show) }
    }

    private fun saveCurrentInspectingBatchSelection() {
        val st = _uiState.value
        val inspectId = st.oivInspectingBatchId ?: return
        val pkg = st.oivPackage ?: return
        val existing = st.oivBatchQueue.firstOrNull { it.id == inspectId } ?: return
        if (existing.pkg.oivFile.absolutePath != pkg.oivFile.absolutePath) return
        _uiState.update { cur ->
            cur.copy(
                oivBatchQueue = cur.oivBatchQueue.map { item ->
                    if (item.id == inspectId) {
                        item.copy(
                            customSelectedAdds = cur.oivSelectedAdds,
                            customSelectedTasks = cur.oivSelectedTasks,
                            customSelectedSubOps = cur.oivSelectedSubOps
                        )
                    } else item
                }
            )
        }
    }

    fun openBatchItemDetail(item: OivBatchItem) {
        saveCurrentInspectingBatchSelection()
        val pkg = item.pkg
        val defaultAdds = pkg.modsAdds.indices.toSet()
        val defaultTasks = pkg.archiveTasks.indices.toSet()
        val defaultSubs = pkg.archiveTasks.withIndex().associate { (idx, t) ->
            idx to t.subOps.map { sub -> sub.index }.toSet()
        }
        _uiState.update {
            it.copy(
                oivPackage = pkg,
                oivSelectedAdds = item.customSelectedAdds ?: defaultAdds,
                oivSelectedTasks = item.customSelectedTasks ?: defaultTasks,
                oivSelectedSubOps = item.customSelectedSubOps ?: defaultSubs,
                oivShowBatchView = false,
                oivInspectingBatchId = item.id,
                statusMessage = "Mengatur isi ${item.fileName}."
            )
        }
    }

    fun installOivBatchToFolder(gameRoot: File) {
        saveCurrentInspectingBatchSelection()
        val st = _uiState.value
        val queueSnapshot = st.oivBatchQueue
        val checkedItems = queueSnapshot.filter { it.checked }
        if (checkedItems.isEmpty()) return
        val skipRisky = st.oivSkipAndroidRisky

        viewModelScope.launch {
            val effectiveRoot = withContext(Dispatchers.IO) {
                OivInstaller.normalizeGameRootOrNull(gameRoot)
            }
            if (effectiveRoot == null) {
                val errMsg = "❌ Folder '${gameRoot.name}' bukan folder game GTA V (tidak ditemukan folder 'update/' atau file game). Silakan pilih folder .../files/game."
                _uiState.update { cur ->
                    cur.copy(
                        isBusy = false,
                        oivBatchProgress = null,
                        statusMessage = errMsg,
                        oivLog = appendOivLog(cur.oivLog, errMsg)
                    )
                }
                return@launch
            }
            saveLastGameDir(effectiveRoot)

            _uiState.update { cur ->
                cur.copy(
                    isBusy = true,
                    oivBatchQueue = cur.oivBatchQueue.map { item ->
                        if (item.checked) item.copy(status = OivBatchStatus.PENDING, resultMessage = "")
                        else item.copy(status = OivBatchStatus.SKIPPED, resultMessage = "Tidak dicentang")
                    },
                    oivLog = "▶ Memulai instalasi batch ${checkedItems.size} file .OIV ke ${effectiveRoot.absolutePath}..."
                )
            }

            val summary = withContext(Dispatchers.IO) {
                var okPackages = 0
                var failPackages = 0
                var skippedPackages = 0
                val total = checkedItems.size
                for ((idx, item) in checkedItems.withIndex()) {
                    _uiState.update { cur ->
                        cur.copy(
                            oivBatchProgress = OivBatchProgress(idx + 1, total, item.fileName),
                            statusMessage = "Batch (${idx + 1}/$total): ${item.fileName}...",
                            oivBatchQueue = cur.oivBatchQueue.map { q ->
                                if (q.id == item.id) q.copy(status = OivBatchStatus.INSTALLING) else q
                            },
                            oivLog = appendOivLog(
                                cur.oivLog,
                                "\n==============================\n📦 [${idx + 1}/$total] ${item.pkg.name} (${item.fileName})"
                            )
                        )
                    }
                    val runRes = runCatching {
                        OivInstaller.installToGameFolder(
                            pkg = item.pkg,
                            gameRoot = effectiveRoot,
                            keyStore = keyStore,
                            selectedTaskIndices = item.customSelectedTasks,
                            selectedAddIndices = item.customSelectedAdds,
                            selectedSubOpsByTask = item.customSelectedSubOps,
                            skipAndroidRiskyFiles = skipRisky
                        ) { line ->
                            _uiState.update { cur -> cur.copy(oivLog = appendOivLog(cur.oivLog, line)) }
                        }
                    }
                    runRes.onSuccess { res ->
                        val (nextStatus, msg) = when {
                            res.installedCount > 0 && res.failedCount == 0 && res.notFoundCount == 0 -> {
                                okPackages++
                                OivBatchStatus.DONE to "${res.installedCount} target terinstal"
                            }
                            res.installedCount > 0 && res.failedCount == 0 -> {
                                okPackages++
                                OivBatchStatus.DONE to "${res.installedCount} terinstal (${res.notFoundCount} tidak ada)"
                            }
                            res.installedCount > 0 -> {
                                failPackages++
                                OivBatchStatus.FAILED to "${res.installedCount} ok, ${res.failedCount} gagal"
                            }
                            res.failedCount > 0 || res.notFoundCount > 0 -> {
                                failPackages++
                                OivBatchStatus.FAILED to "0 terinstal (${res.failedCount} error, ${res.notFoundCount} tidak ketemu)"
                            }
                            else -> {
                                skippedPackages++
                                OivBatchStatus.SKIPPED to "Dilewati (${res.skippedCount} item)"
                            }
                        }
                        _uiState.update { cur ->
                            cur.copy(
                                oivBatchQueue = cur.oivBatchQueue.map { q ->
                                    if (q.id == item.id) {
                                        q.copy(status = nextStatus, resultMessage = msg)
                                    } else q
                                }
                            )
                        }
                    }.onFailure { err ->
                        failPackages++
                        val msg = err.message ?: err.javaClass.simpleName
                        _uiState.update { cur ->
                            cur.copy(
                                oivBatchQueue = cur.oivBatchQueue.map { q ->
                                    if (q.id == item.id) {
                                        q.copy(status = OivBatchStatus.FAILED, resultMessage = msg)
                                    } else q
                                },
                                oivLog = appendOivLog(cur.oivLog, "❌ Gagal pada ${item.fileName}: $msg")
                            )
                        }
                    }
                }
                Triple(okPackages, failPackages, skippedPackages)
            }

            val (okCount, failCount, skipCount) = summary
            val doneMsg = when {
                okCount > 0 && failCount == 0 && skipCount == 0 ->
                    "✅ Batch selesai: semua $okCount paket .OIV berhasil diinstal!"
                okCount > 0 && failCount == 0 ->
                    "✅ Batch selesai: $okCount paket terinstal, $skipCount dilewati."
                okCount == 0 && failCount > 0 ->
                    "❌ Batch gagal: $failCount paket gagal (0 terinstal). Cek log!"
                failCount > 0 ->
                    "⚠️ Batch selesai sebagian: $okCount berhasil, $failCount gagal (cek log)."
                else ->
                    "ℹ️ Tidak ada perubahan yang diterapkan ($skipCount paket dilewati)."
            }
            _uiState.update { cur ->
                cur.copy(
                    isBusy = false,
                    oivBatchProgress = null,
                    statusMessage = doneMsg,
                    oivLog = appendOivLog(cur.oivLog, "\n$doneMsg")
                )
            }
        }
    }

    /* ---------- DLC & Backup (.bak) Manager ---------- */

    private fun saveLastGameDir(dir: File) {
        val normalized = OivInstaller.normalizeGameRootOrNull(dir) ?: dir
        prefs.edit().putString("last_game_dir", normalized.absolutePath).apply()
        _uiState.update { it.copy(fileBrowserPath = normalized, savedGameDir = normalized) }
    }

    private fun refreshManagerCandidatesAndSaved() {
        if (!DeviceStorage.hasStorageAccess(app)) return
        viewModelScope.launch {
            val candidates = withContext(Dispatchers.IO) {
                GameModManager.detectCandidateGameFolders()
            }
            val savedPath = prefs.getString("last_game_dir", null)
            val savedDir = savedPath?.let { OivInstaller.normalizeGameRootOrNull(File(it)) }
            if (savedDir != null && savedDir.absolutePath != savedPath) {
                prefs.edit().putString("last_game_dir", savedDir.absolutePath).apply()
            }
            val resolvedSaved = savedDir ?: candidates.firstOrNull()
            _uiState.update {
                it.copy(
                    candidateGameFolders = candidates,
                    savedGameDir = resolvedSaved
                )
            }
            if (_uiState.value.managerGameRoot == null) {
                if (resolvedSaved != null && _uiState.value.activeTab == AppTab.MANAGER) {
                    loadGameWorkspace(resolvedSaved)
                }
            }
        }
    }

    fun loadGameWorkspace(gameRoot: File) {
        val normalized = OivInstaller.normalizeGameRootOrNull(gameRoot) ?: gameRoot
        if (OivInstaller.normalizeGameRootOrNull(gameRoot) != null) {
            saveLastGameDir(normalized)
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    managerGameRoot = normalized,
                    statusMessage = "Memindai dlclist.xml & file .bak di ${normalized.name}..."
                )
            }
            val scan = withContext(Dispatchers.IO) {
                GameModManager.scanWorkspace(normalized, keyStore)
            }
            if (scan.updateRpfFile != null) {
                saveLastGameDir(scan.gameRoot)
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    managerGameRoot = scan.gameRoot,
                    managerUpdateRpf = scan.updateRpfFile,
                    dlcItems = scan.dlclistItems,
                    dlcListDirty = false,
                    dlcListError = scan.dlcListError,
                    bakBackups = scan.bakBackups,
                    statusMessage = if (scan.dlcListError != null) {
                        "⚠️ ${scan.dlcListError} • ${scan.bakBackups.size} file .bak ditemukan"
                    } else {
                        "Siap: ${scan.dlclistItems.count { d -> d.enabled }}/${scan.dlclistItems.size} DLC aktif • ${scan.bakBackups.size} backup .bak"
                    }
                )
            }
        }
    }

    fun refreshGameWorkspace() {
        val root = _uiState.value.managerGameRoot ?: return
        loadGameWorkspace(root)
    }

    fun toggleDlcItem(path: String) {
        _uiState.update { st ->
            val updated = st.dlcItems.map { item ->
                if (item.path.equals(path, ignoreCase = true)) item.copy(enabled = !item.enabled) else item
            }
            st.copy(dlcItems = updated, dlcListDirty = true)
        }
    }

    fun disableAllModDlcs() {
        _uiState.update { st ->
            val updated = st.dlcItems.map { item ->
                if (!item.isVanilla && item.enabled) item.copy(enabled = false) else item
            }
            st.copy(dlcItems = updated, dlcListDirty = true)
        }
        setStatus("Semua DLC mod dinonaktifkan di daftar (tekan Simpan dlclist.xml untuk menerapkan).")
    }

    fun enableAllDlcs() {
        _uiState.update { st ->
            val updated = st.dlcItems.map { item ->
                if (!item.enabled) item.copy(enabled = true) else item
            }
            st.copy(dlcItems = updated, dlcListDirty = true)
        }
        setStatus("Semua DLC diaktifkan di daftar (tekan Simpan dlclist.xml untuk menerapkan).")
    }

    fun saveDlcListChanges() {
        val st = _uiState.value
        val updateRpf = st.managerUpdateRpf ?: return
        val items = st.dlcItems
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Menyimpan perubahan dlclist.xml ke ${updateRpf.name}...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    GameModManager.saveDlcListToUpdateRpf(updateRpf, items, keyStore)
                    GameModManager.scanBakFiles(st.managerGameRoot ?: updateRpf.parentFile!!)
                }
            }
            res.onSuccess { baks ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        dlcListDirty = false,
                        bakBackups = baks,
                        statusMessage = "✅ dlclist.xml tersimpan (${items.count { d -> d.enabled }}/${items.size} DLC aktif)."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "❌ Gagal menyimpan dlclist.xml: ${err.message}")
                }
            }
        }
    }

    fun replaceGameConfigUri(uri: Uri) {
        val st = _uiState.value
        val updateRpf = st.managerUpdateRpf ?: return
        val name = DeviceStorage.getFileName(app, uri)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Memasang $name ke update.rpf...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = DeviceStorage.readUriBytes(app, uri)
                    val txt = BinaryUtils.textOf(bytes).trimStart()
                    require(txt.startsWith("<")) { "File yang dipilih bukan XML gameconfig.xml yang valid." }
                    GameModManager.replaceGameConfigInUpdateRpf(updateRpf, bytes, keyStore)
                    st.managerGameRoot?.let { GameModManager.scanWorkspace(it, keyStore) }
                }
            }
            res.onSuccess { scan ->
                _uiState.update { cur ->
                    cur.copy(
                        isBusy = false,
                        bakBackups = scan?.bakBackups ?: cur.bakBackups,
                        statusMessage = "✅ $name berhasil dipasang ke common/data/gameconfig.xml."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "❌ Gagal pasang gameconfig.xml: ${err.message}")
                }
            }
        }
    }

    fun restoreBackupItem(item: BakBackupItem) {
        val root = _uiState.value.managerGameRoot ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Memulihkan ${item.relativePath} dari .bak...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    GameModManager.restoreBackup(item)
                    GameModManager.scanWorkspace(root, keyStore)
                }
            }
            res.onSuccess { scan ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        managerUpdateRpf = scan.updateRpfFile,
                        dlcItems = scan.dlclistItems,
                        dlcListDirty = false,
                        dlcListError = scan.dlcListError,
                        bakBackups = scan.bakBackups,
                        statusMessage = "✅ Dipulihkan: ${item.relativePath}"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "❌ Gagal restore ${item.relativePath}: ${err.message}")
                }
            }
        }
    }

    fun restoreAllBackups() {
        val root = _uiState.value.managerGameRoot ?: return
        val backups = _uiState.value.bakBackups
        if (backups.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, statusMessage = "Memulihkan ${backups.size} file dari backup .bak...") }
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    var ok = 0
                    for (item in backups) {
                        _uiState.update { it.copy(statusMessage = "Restore (${ok + 1}/${backups.size}): ${item.relativePath}...") }
                        GameModManager.restoreBackup(item)
                        ok++
                    }
                    ok to GameModManager.scanWorkspace(root, keyStore)
                }
            }
            res.onSuccess { (ok, scan) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        managerUpdateRpf = scan.updateRpfFile,
                        dlcItems = scan.dlclistItems,
                        dlcListDirty = false,
                        dlcListError = scan.dlcListError,
                        bakBackups = scan.bakBackups,
                        statusMessage = "✅ $ok file berhasil dipulihkan dari backup .bak."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, statusMessage = "❌ Gagal restore semua backup: ${err.message}")
                }
            }
        }
    }

    fun deleteBackupItem(item: BakBackupItem) {
        val root = _uiState.value.managerGameRoot ?: return
        viewModelScope.launch {
            val baks = withContext(Dispatchers.IO) {
                GameModManager.deleteBackupFile(item)
                GameModManager.scanBakFiles(root)
            }
            _uiState.update {
                it.copy(
                    bakBackups = baks,
                    statusMessage = "🗑️ Backup ${item.bakFile.name} dihapus."
                )
            }
        }
    }

    override fun onCleared() {
        AwcCodec.stopPlayback()
        cleanOldOivTempFiles()
        super.onCleared()
    }
}
