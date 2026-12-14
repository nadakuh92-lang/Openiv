package com.openiv.lite.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openiv.lite.core.BakBackupItem
import com.openiv.lite.core.DlcEntryItem
import com.openiv.lite.ui.OpenIvUiState
import com.openiv.lite.ui.theme.JetBrainsMonoFontFamily
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DlcFilterMode(val label: String) {
    ALL("Semua"),
    MODS_ONLY("Mod Saja"),
    DISABLED("Nonaktif")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DlcBackupManagerScreen(
    state: OpenIvUiState,
    onPickGameFolder: () -> Unit,
    onSelectCandidateFolder: (File) -> Unit,
    onRefreshWorkspace: () -> Unit,
    onToggleDlc: (String) -> Unit,
    onDisableAllMods: () -> Unit,
    onEnableAllDlcs: () -> Unit,
    onSaveDlcList: () -> Unit,
    onReplaceGameConfig: () -> Unit,
    onRestoreBak: (BakBackupItem) -> Unit,
    onRestoreAllBaks: () -> Unit,
    onDeleteBak: (BakBackupItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var subTab by remember { mutableIntStateOf(0) } // 0 = dlclist.xml, 1 = Backup .bak
    var query by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf(DlcFilterMode.ALL) }
    var confirmRestoreAll by remember { mutableStateOf(false) }
    var bakToDelete by remember { mutableStateOf<BakBackupItem?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        // Header pilih folder game
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Folder Game Aktif",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = state.managerGameRoot?.absolutePath ?: "Belum dipilih",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = onPickGameFolder,
                        enabled = !state.isBusy,
                        modifier = Modifier.testTag("manager_pick_folder_button")
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Folder")
                    }
                    if (state.managerGameRoot != null) {
                        IconButton(
                            onClick = onRefreshWorkspace,
                            enabled = !state.isBusy,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("manager_refresh_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Muat ulang daftar DLC & backup")
                        }
                    }
                }

                if (state.managerGameRoot != null) {
                    val activeCount = state.dlcItems.count { it.enabled }
                    val totalCount = state.dlcItems.size
                    val bakCount = state.bakBackups.size
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = subTab == 0,
                            onClick = { subTab = 0 },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            modifier = Modifier.testTag("subtab_dlclist")
                        ) {
                            Text("dlclist.xml ($activeCount/$totalCount)")
                        }
                        SegmentedButton(
                            selected = subTab == 1,
                            onClick = { subTab = 1 },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            modifier = Modifier.testTag("subtab_bak_restore")
                        ) {
                            Text("Backup .bak ($bakCount)")
                        }
                    }
                }
            }
        }
        HorizontalDivider()

        if (state.managerGameRoot == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Filled.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Pengelola DLC & Backup .bak",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Pilih folder game GTA V Anda untuk mengaktifkan/menonaktifkan entri dlclist.xml (uji mod satu per satu) atau memulihkan file asli dari backup .bak.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onPickGameFolder,
                    enabled = !state.isBusy,
                    modifier = Modifier.testTag("empty_manager_pick_folder_button")
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Pilih Folder Game")
                }

                if (state.candidateGameFolders.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = "Folder Terdeteksi Otomatis:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.height(8.dp))
                    state.candidateGameFolders.forEach { folder ->
                        OutlinedButton(
                            onClick = { onSelectCandidateFolder(folder) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = folder.absolutePath,
                                fontFamily = JetBrainsMonoFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        } else if (subTab == 0) {
            // Sub-tab 0: Toggle dlclist.xml
            val filteredItems = remember(state.dlcItems, query, filterMode) {
                val q = query.trim().lowercase()
                state.dlcItems.filter { item ->
                    val matchesFilter = when (filterMode) {
                        DlcFilterMode.ALL -> true
                        DlcFilterMode.MODS_ONLY -> !item.isVanilla
                        DlcFilterMode.DISABLED -> !item.enabled
                    }
                    val matchesQuery = q.isEmpty() ||
                        item.folderName.lowercase().contains(q) ||
                        item.path.lowercase().contains(q)
                    matchesFilter && matchesQuery
                }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.dlcListError != null) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = state.dlcListError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = state.dlcListDirty) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Ada perubahan belum disimpan ke update.rpf",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Button(
                                        onClick = onSaveDlcList,
                                        enabled = !state.isBusy,
                                        modifier = Modifier.testTag("save_dlclist_banner_button")
                                    ) {
                                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Simpan")
                                    }
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Button(
                                onClick = onSaveDlcList,
                                enabled = state.dlcListDirty && state.managerUpdateRpf != null && !state.isBusy,
                                modifier = Modifier.testTag("save_dlclist_button")
                            ) {
                                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Simpan dlclist.xml")
                            }
                            OutlinedButton(
                                onClick = onDisableAllMods,
                                enabled = state.dlcItems.any { !it.isVanilla && it.enabled } && !state.isBusy,
                                modifier = Modifier.testTag("disable_all_mods_button")
                            ) {
                                Text("Matikan Semua Mod")
                            }
                            OutlinedButton(
                                onClick = onEnableAllDlcs,
                                enabled = state.dlcItems.any { !it.enabled } && !state.isBusy,
                                modifier = Modifier.testTag("enable_all_dlcs_button")
                            ) {
                                Text("Aktifkan Semua")
                            }
                            if (state.managerUpdateRpf != null) {
                                FilledTonalButton(
                                    onClick = onReplaceGameConfig,
                                    enabled = !state.isBusy,
                                    modifier = Modifier.testTag("replace_gameconfig_button")
                                ) {
                                    Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Ganti gameconfig.xml")
                                }
                            }
                        }

                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Cari nama DLC (mis. LA_REVO atau Real_Traffic)...") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dlc_search_input")
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DlcFilterMode.entries.forEach { mode ->
                                val count = when (mode) {
                                    DlcFilterMode.ALL -> state.dlcItems.size
                                    DlcFilterMode.MODS_ONLY -> state.dlcItems.count { !it.isVanilla }
                                    DlcFilterMode.DISABLED -> state.dlcItems.count { !it.enabled }
                                }
                                FilterChip(
                                    selected = filterMode == mode,
                                    onClick = { filterMode = mode },
                                    label = { Text("${mode.label} ($count)") }
                                )
                            }
                        }
                    }
                }
                HorizontalDivider()

                if (filteredItems.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (state.dlcItems.isEmpty()) "Tidak ada entri DLC ditemukan."
                            else "Tidak ada DLC yang cocok dengan filter.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(filteredItems, key = { it.path.lowercase() }) { item ->
                            DlcEntryRow(
                                item = item,
                                enabled = !state.isBusy,
                                onToggle = { onToggleDlc(item.path) }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        } else {
            // Sub-tab 1: Backup .bak
            val totalBakSize = remember(state.bakBackups) {
                state.bakBackups.sumOf { it.bakSizeBytes }
            }
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${state.bakBackups.size} file backup .bak (${formatSize(totalBakSize)})",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Pulihkan file game asli sebelum mod dipasang dalam 1 ketukan.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (state.bakBackups.size > 1) {
                                Button(
                                    onClick = { confirmRestoreAll = true },
                                    enabled = !state.isBusy,
                                    modifier = Modifier.testTag("restore_all_bak_button")
                                ) {
                                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Restore Semua")
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()

                if (state.bakBackups.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Belum ada file backup (.bak) di folder game ini.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(state.bakBackups, key = { it.bakFile.absolutePath }) { item ->
                            BakBackupRow(
                                item = item,
                                busy = state.isBusy,
                                onRestore = { onRestoreBak(item) },
                                onRequestDelete = { bakToDelete = item }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }

    if (confirmRestoreAll) {
        AlertDialog(
            onDismissRequest = { confirmRestoreAll = false },
            icon = { Icon(Icons.Filled.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Restore Semua Backup?") },
            text = {
                Text("Semua ${state.bakBackups.size} file backup .bak akan dipulihkan kembali ke file aslinya. File .bak tetap disimpan sebagai cadangan.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmRestoreAll = false
                        onRestoreAllBaks()
                    }
                ) {
                    Text("Restore Semua")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestoreAll = false }) {
                    Text("Batal")
                }
            }
        )
    }

    bakToDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { bakToDelete = null },
            icon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Hapus Backup .bak?") },
            text = {
                Text("Hapus ${item.bakFile.name} (${formatSize(item.bakSizeBytes)}) untuk menghemat ruang penyimpanan? Tindakan ini tidak bisa dibatalkan.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        bakToDelete = null
                        onDeleteBak(item)
                    }
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { bakToDelete = null }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun DlcEntryRow(
    item: DlcEntryItem,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = item.folderName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (item.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Surface(
                    color = if (item.isVanilla) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = if (item.isVanilla) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (item.isVanilla) "Resmi" else "Mod",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = item.path,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append(if (item.enabled) "Aktif" else "Nonaktif")
                    if (item.installedOnDisk) {
                        append(" • ")
                        append(formatSize(item.diskSizeBytes))
                    } else if (!item.isVanilla) {
                        append(" • dlc.rpf tidak ditemukan")
                    }
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (item.enabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = item.enabled,
            onCheckedChange = { if (enabled) onToggle() },
            enabled = enabled,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("dlc_switch_${item.folderName}")
        )
    }
}

@Composable
private fun BakBackupRow(
    item: BakBackupItem,
    busy: Boolean,
    onRestore: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val dateLabel = remember(item.lastModifiedMs) {
        SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(item.lastModifiedMs))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.relativePath,
                style = MaterialTheme.typography.titleSmall,
                fontFamily = JetBrainsMonoFontFamily,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    append("Backup: ${formatSize(item.bakSizeBytes)}")
                    append(" • ")
                    if (item.targetExists) {
                        append("Saat ini: ${formatSize(item.targetSizeBytes)}")
                    } else {
                        append("File asli belum ada")
                    }
                    append(" • $dateLabel")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(
            onClick = onRestore,
            enabled = !busy,
            modifier = Modifier.testTag("restore_bak_button_${item.targetFile.name}")
        ) {
            Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Restore")
        }
        IconButton(
            onClick = onRequestDelete,
            enabled = !busy,
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Icon(
                Icons.Filled.DeleteOutline,
                contentDescription = "Hapus backup ${item.bakFile.name}",
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

private fun formatSize(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
