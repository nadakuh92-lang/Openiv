package com.openiv.lite

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openiv.lite.storage.DeviceStorage
import com.openiv.lite.ui.AppTab
import com.openiv.lite.ui.FileBrowserMode
import com.openiv.lite.ui.OpenIvViewModel
import com.openiv.lite.ui.components.FileBrowserDialog
import com.openiv.lite.ui.components.MissingKeyDialog
import com.openiv.lite.ui.components.PermissionBanner
import com.openiv.lite.ui.screens.AwcEditorDialog
import com.openiv.lite.ui.screens.BinaryInspectorDialog
import com.openiv.lite.ui.screens.DdsViewerDialog
import com.openiv.lite.ui.screens.DlcBackupManagerScreen
import com.openiv.lite.ui.screens.GxtEditorDialog
import com.openiv.lite.ui.screens.KeyManagerDialog
import com.openiv.lite.ui.screens.OivInstallerScreen
import com.openiv.lite.ui.screens.RpfExplorerScreen
import com.openiv.lite.ui.screens.TextEditorDialog
import com.openiv.lite.ui.screens.YtdViewerDialog
import com.openiv.lite.ui.theme.JetBrainsMonoFontFamily
import com.openiv.lite.ui.theme.OpenIvTheme

class MainActivity : ComponentActivity() {

    private val viewModel: OpenIvViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OpenIvTheme {
                OpenIvRoot(
                    viewModel = viewModel,
                    onRequestAllFilesPermission = { requestAllFilesAccess() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            requestPermissions(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ),
                12
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenIvRoot(
    viewModel: OpenIvViewModel,
    onRequestAllFilesPermission: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val keyStatus by viewModel.keyStatus.collectAsStateWithLifecycle()

    // SAF Pickers
    val openRpfSaf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.openRpfFromUri(it) }
    }
    val openYtdSaf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.openStandaloneResourceUri(it) }
    }
    val addFilesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.addFilesFromUris(uris)
    }
    val replaceEntryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.completeReplaceEntry(it) }
    }
    val replaceYtdTexLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.completeYtdReplace(it) }
    }
    val replaceDdsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.replaceStandaloneDds(it) }
    }
    val replaceWavLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.completeAwcReplace(it) }
    }
    val importObjLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importObjIntoBin(it) }
    }
    val replaceBinLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.replaceBinRaw(it) }
    }
    val openOivLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.openOivPackageUri(it) }
    }
    val openMultipleOivLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.addOivPackagesFromUris(uris)
    }
    val oivTargetRpfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.installOivTaskToTargetUri(it) }
    }
    val importKeyFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importKeyUri(it) }
    }
    val scanExeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.scanExecutableUri(it) }
    }
    val replaceGameConfigLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.replaceGameConfigUri(it) }
    }

    val legacyPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions()
    }

    BackHandler(enabled = state.activeTab == AppTab.RPF && state.canGoBack) {
        viewModel.navigateBackRpf()
    }
    BackHandler(
        enabled = state.activeTab == AppTab.OIV &&
            !state.oivShowBatchView &&
            state.oivBatchQueue.isNotEmpty() &&
            !state.isBusy
    ) {
        viewModel.setShowBatchView(true)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    title = {
                        Column {
                            Text(
                                text = "OpenIV Lite",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (state.hasArchive) {
                                Text(
                                    text = if (state.hasDirectHandle) "Simpan langsung" else "Ekspor ZIP",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (state.hasDirectHandle) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.openKeyManager(true) },
                            modifier = Modifier.testTag("key_manager_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (keyStatus.hasAesKey || keyStatus.isNgReady) {
                                        Badge(
                                            containerColor = if (keyStatus.hasAesKey && keyStatus.isNgReady) {
                                                MaterialTheme.colorScheme.secondary
                                            } else {
                                                MaterialTheme.colorScheme.tertiary
                                            }
                                        )
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (keyStatus.isNgReady) Icons.Filled.Security else Icons.Filled.Key,
                                    contentDescription = "Kunci Dekripsi AES/NG"
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Text("Edit", style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = state.editMode,
                                onCheckedChange = { viewModel.setEditMode(it) },
                                modifier = Modifier.testTag("edit_mode_switch")
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = state.activeTab == AppTab.RPF,
                            onClick = { viewModel.setTab(AppTab.RPF) },
                            icon = { Icon(Icons.Filled.Archive, contentDescription = null) },
                            label = { Text("RPF Explorer") },
                            modifier = Modifier.testTag("nav_rpf_tab")
                        )
                        NavigationBarItem(
                            selected = state.activeTab == AppTab.OIV,
                            onClick = { viewModel.setTab(AppTab.OIV) },
                            icon = { Icon(Icons.Filled.InstallMobile, contentDescription = null) },
                            label = { Text("OIV Installer") },
                            modifier = Modifier.testTag("nav_oiv_tab")
                        )
                        NavigationBarItem(
                            selected = state.activeTab == AppTab.MANAGER,
                            onClick = { viewModel.setTab(AppTab.MANAGER) },
                            icon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                            label = { Text("DLC & Backup") },
                            modifier = Modifier.testTag("nav_manager_tab")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        NavigationRailItem(
                            selected = state.activeTab == AppTab.RPF,
                            onClick = { viewModel.setTab(AppTab.RPF) },
                            icon = { Icon(Icons.Filled.Archive, contentDescription = null) },
                            label = { Text("RPF") }
                        )
                        NavigationRailItem(
                            selected = state.activeTab == AppTab.OIV,
                            onClick = { viewModel.setTab(AppTab.OIV) },
                            icon = { Icon(Icons.Filled.InstallMobile, contentDescription = null) },
                            label = { Text("OIV") }
                        )
                        NavigationRailItem(
                            selected = state.activeTab == AppTab.MANAGER,
                            onClick = { viewModel.setTab(AppTab.MANAGER) },
                            icon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                            label = { Text("DLC") }
                        )
                    }
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    // Status Strip
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Column {
                            Text(
                                text = state.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                            if (state.isBusy) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            HorizontalDivider()
                        }
                    }

                    if (!state.hasStorageAccess) {
                        PermissionBanner(
                            onGrantClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    onRequestAllFilesPermission()
                                } else {
                                    legacyPermLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.READ_EXTERNAL_STORAGE,
                                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }

                    when (state.activeTab) {
                        AppTab.RPF -> RpfExplorerScreen(
                            state = state,
                            keyStatus = keyStatus,
                            onOpenRpf = {
                                if (state.hasStorageAccess) viewModel.openFileBrowser(FileBrowserMode.RPF)
                                else openRpfSaf.launch(arrayOf("*/*"))
                            },
                            onOpenRpfSaf = { openRpfSaf.launch(arrayOf("*/*")) },
                            onCreateNewRpf = { viewModel.createNewRpf(it) },
                            onOpenYtd = {
                                if (state.hasStorageAccess) viewModel.openFileBrowser(FileBrowserMode.YTD)
                                else openYtdSaf.launch(arrayOf("*/*"))
                            },
                            onBack = { viewModel.navigateBackRpf() },
                            onSelectAll = { viewModel.toggleSelectAll() },
                            onExtract = { viewModel.extractSelectedOrAll() },
                            onAddFiles = { addFilesLauncher.launch(arrayOf("*/*")) },
                            onAddFolder = { viewModel.addFolder(it) },
                            onDeleteSelected = { viewModel.deleteSelectedEntries() },
                            onSyncParent = { viewModel.syncNestedToParent() },
                            onRepack = { viewModel.repackRpf() },
                            onDecryptToOpen = { viewModel.decryptCurrentRpfToOpen(it) },
                            onSetRepackEncryption = { viewModel.setRepackEncryption(it) },
                            onOpenKeyManager = { viewModel.openKeyManager(true) },
                            onToggleSelectEntry = { viewModel.toggleSelectEntry(it) },
                            onOpenEntry = { viewModel.openEntry(it) },
                            onReplaceEntry = {
                                viewModel.prepareReplaceEntry(it)
                                replaceEntryLauncher.launch(arrayOf("*/*"))
                            },
                            modifier = Modifier.weight(1f)
                        )
                        AppTab.OIV -> OivInstallerScreen(
                            state = state,
                            onPickOivPackage = { openOivLauncher.launch(arrayOf("*/*")) },
                            onPickMultipleOivPackages = { openMultipleOivLauncher.launch(arrayOf("*/*")) },
                            onPickOivFolderForBatch = {
                                if (state.hasStorageAccess) {
                                    viewModel.openFileBrowser(FileBrowserMode.OIV_BATCH_DIR)
                                } else {
                                    viewModel.setStatus("Aktifkan izin akses semua file dulu untuk memuat 1 folder .OIV, atau gunakan tombol Instal Banyak.")
                                }
                            },
                            onExportModsZip = { viewModel.exportOivModsZip() },
                            onInstallTaskToRpf = { task ->
                                viewModel.prepareOivTargetRpf(task)
                                oivTargetRpfLauncher.launch(arrayOf("*/*"))
                            },
                            onCreateNewRpfForTask = { viewModel.buildNewRpfFromOivTask(it) },
                            onExportAddFile = { viewModel.exportOivAddFile(it) },
                            onToggleSelectTask = { viewModel.toggleOivTaskSelection(it) },
                            onToggleSelectSubOp = { tIdx, subIdx -> viewModel.toggleOivSubOpSelection(tIdx, subIdx) },
                            onToggleTaskCategory = { tIdx, cat -> viewModel.toggleOivTaskCategory(tIdx, cat) },
                            onToggleSelectAdd = { viewModel.toggleOivAddSelection(it) },
                            onToggleModGroup = { viewModel.toggleOivModGroup(it) },
                            onSelectSafeInModGroup = { viewModel.selectSafeOnlyInModGroup(it) },
                            onApplyPreset = { viewModel.applyOivPreset(it) },
                            onToggleSkipAndroidRisky = { viewModel.setOivSkipAndroidRisky(it) },
                            onAutoInstallToGameFolder = {
                                if (state.hasStorageAccess) {
                                    viewModel.openFileBrowser(FileBrowserMode.GAME_DIR)
                                } else {
                                    viewModel.setStatus("Aktifkan izin akses semua file terlebih dahulu untuk instal otomatis ke folder game.")
                                }
                            },
                            onDirectInstallSingleToSavedDir = { dir -> viewModel.installOivToFolder(dir) },
                            onToggleBatchItem = { viewModel.toggleBatchItemChecked(it) },
                            onSetBatchAllChecked = { viewModel.setBatchAllChecked(it) },
                            onMoveBatchItem = { id, delta -> viewModel.moveBatchItem(id, delta) },
                            onRemoveBatchItem = { viewModel.removeBatchItem(it) },
                            onSortBatchQueue = { viewModel.sortBatchQueueNaturally() },
                            onClearBatchQueue = { viewModel.clearBatchQueue() },
                            onSetShowBatchView = { viewModel.setShowBatchView(it) },
                            onOpenBatchItemDetail = { viewModel.openBatchItemDetail(it) },
                            onAutoInstallBatchToFolder = {
                                if (state.hasStorageAccess) {
                                    viewModel.openFileBrowser(FileBrowserMode.BATCH_GAME_DIR)
                                } else {
                                    viewModel.setStatus("Aktifkan izin akses semua file terlebih dahulu untuk instal batch ke folder game.")
                                }
                            },
                            onDirectInstallBatchToSavedDir = { dir -> viewModel.installOivBatchToFolder(dir) },
                            modifier = Modifier.weight(1f)
                        )
                        AppTab.MANAGER -> DlcBackupManagerScreen(
                            state = state,
                            onPickGameFolder = {
                                if (state.hasStorageAccess) {
                                    viewModel.openFileBrowser(FileBrowserMode.MANAGER_GAME_DIR)
                                } else {
                                    viewModel.setStatus("Aktifkan izin akses semua file terlebih dahulu untuk mengelola DLC & backup.")
                                }
                            },
                            onSelectCandidateFolder = { viewModel.loadGameWorkspace(it) },
                            onRefreshWorkspace = { viewModel.refreshGameWorkspace() },
                            onToggleDlc = { viewModel.toggleDlcItem(it) },
                            onDisableAllMods = { viewModel.disableAllModDlcs() },
                            onEnableAllDlcs = { viewModel.enableAllDlcs() },
                            onSaveDlcList = { viewModel.saveDlcListChanges() },
                            onReplaceGameConfig = { replaceGameConfigLauncher.launch(arrayOf("*/*")) },
                            onRestoreBak = { viewModel.restoreBackupItem(it) },
                            onRestoreAllBaks = { viewModel.restoreAllBackups() },
                            onDeleteBak = { viewModel.deleteBackupItem(it) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    // Dialogs & Sub-screens
    state.missingKeyPrompt?.let { enc ->
        MissingKeyDialog(
            encryption = enc,
            onOpenKeyManager = { viewModel.openKeyManager(true) },
            onDismiss = { viewModel.dismissMissingKeyPrompt() }
        )
    }

    if (state.showKeyManager) {
        KeyManagerDialog(
            keyStatus = keyStatus,
            statusMessage = state.statusMessage,
            isBusy = state.isBusy,
            onImportAesHex = { viewModel.importAesKeyText(it) },
            onPickKeyFile = { importKeyFileLauncher.launch(arrayOf("*/*")) },
            onScanExeFile = { scanExeLauncher.launch(arrayOf("*/*")) },
            onSelectAesRounds = { viewModel.setAesRounds(it) },
            onClearKeys = { viewModel.clearAllKeys() },
            onClose = { viewModel.openKeyManager(false) }
        )
    }

    state.fileBrowserMode?.let { mode ->
        FileBrowserDialog(
            mode = mode,
            currentPath = state.fileBrowserPath,
            items = state.fileBrowserItems,
            onNavigateUp = { viewModel.navigateBrowserUp() },
            onOpenDir = { viewModel.navigateBrowserTo(it) },
            onPickFile = { viewModel.selectBrowserFile(it) },
            onConfirmFolder = { viewModel.confirmGameFolderSelection() },
            onPickSystemSaf = {
                viewModel.closeFileBrowser()
                if (mode == FileBrowserMode.YTD) openYtdSaf.launch(arrayOf("*/*"))
                else openRpfSaf.launch(arrayOf("*/*"))
            },
            onClose = { viewModel.closeFileBrowser() }
        )
    }

    state.textEditor?.let { t ->
        TextEditorDialog(
            state = t,
            editMode = state.editMode,
            onContentChange = { viewModel.updateTextContent(it) },
            onSave = { t.onSave?.invoke(t.content) },
            onExportTxt = { viewModel.exportTextEditor() },
            onClose = { viewModel.closeTextEditor() }
        )
    }

    state.ytdViewer?.let { y ->
        YtdViewerDialog(
            state = y,
            editMode = state.editMode,
            onSelectTexture = { viewModel.selectYtdTexture(it) },
            onReplaceTexture = { idx ->
                viewModel.prepareYtdReplace(idx)
                replaceYtdTexLauncher.launch(arrayOf("*/*"))
            },
            onSave = { viewModel.saveYtd() },
            onExportPng = { viewModel.exportYtdAllPng() },
            onExportDds = { viewModel.exportYtdAllDds() },
            onClose = { viewModel.closeYtdViewer() }
        )
    }

    state.ddsViewer?.let { d ->
        DdsViewerDialog(
            state = d,
            editMode = state.editMode,
            onReplace = { replaceDdsLauncher.launch(arrayOf("*/*")) },
            onExportPng = { viewModel.exportDdsPng() },
            onClose = { viewModel.closeDdsViewer() }
        )
    }

    state.gxtEditor?.let { g ->
        GxtEditorDialog(
            state = g,
            editMode = state.editMode,
            onQueryChange = { viewModel.updateGxtQuery(it) },
            onSetEntry = { k, v -> viewModel.setGxtEntry(k, v) },
            onDeleteEntry = { viewModel.deleteGxtEntry(it) },
            onSave = { viewModel.saveGxt() },
            onExportCsv = { viewModel.exportGxtCsv() },
            onClose = { viewModel.closeGxtEditor() }
        )
    }

    state.awcEditor?.let { a ->
        AwcEditorDialog(
            state = a,
            editMode = state.editMode,
            onPlayStream = { viewModel.playAwcStream(it) },
            onReplaceStream = {
                viewModel.prepareAwcReplace(it)
                replaceWavLauncher.launch(arrayOf("*/*"))
            },
            onExportStream = { viewModel.exportAwcStream(it) },
            onSave = { viewModel.saveAwc() },
            onClose = { viewModel.closeAwcEditor() }
        )
    }

    state.binInspector?.let { b ->
        BinaryInspectorDialog(
            state = b,
            editMode = state.editMode,
            onSelectTab = { viewModel.setBinTab(it) },
            onOpenEmbeddedTextures = { viewModel.openEmbeddedTextures() },
            onReplaceRaw = { replaceBinLauncher.launch(arrayOf("*/*")) },
            onSave = { viewModel.saveBinInspector() },
            onDownloadRaw = { viewModel.downloadBinRaw() },
            onTransform3d = { yd, pd, zf, tw -> viewModel.update3dTransform(yd, pd, zf, tw) },
            onImportObj = { importObjLauncher.launch(arrayOf("*/*")) },
            onExportObj = { viewModel.exportBinObj() },
            onPatchString = { oldS, newS -> viewModel.patchBinString(oldS, newS) },
            onHexPageChange = { viewModel.setBinHexPage(it) },
            onPatchHexRow = { off, len, line -> viewModel.patchBinHexRow(off, len, line) },
            onClose = { viewModel.closeBinInspector() }
        )
    }
}
