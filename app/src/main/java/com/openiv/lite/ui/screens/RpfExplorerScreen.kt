package com.openiv.lite.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openiv.lite.core.RpfEncryption
import com.openiv.lite.core.RpfEntry
import com.openiv.lite.crypto.KeyStatus
import com.openiv.lite.ui.OpenIvUiState
import com.openiv.lite.ui.components.EncryptionBadge
import com.openiv.lite.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RpfExplorerScreen(
    state: OpenIvUiState,
    keyStatus: KeyStatus,
    onOpenRpf: () -> Unit,
    onOpenRpfSaf: () -> Unit,
    onCreateNewRpf: (String) -> Unit,
    onOpenYtd: () -> Unit,
    onBack: () -> Unit,
    onSelectAll: () -> Unit,
    onExtract: () -> Unit,
    onAddFiles: () -> Unit,
    onAddFolder: (String) -> Unit,
    onDeleteSelected: () -> Unit,
    onSyncParent: () -> Unit,
    onRepack: () -> Unit,
    onDecryptToOpen: (Boolean) -> Unit,
    onSetRepackEncryption: (RpfEncryption) -> Unit,
    onOpenKeyManager: () -> Unit,
    onToggleSelectEntry: (RpfEntry) -> Unit,
    onOpenEntry: (RpfEntry) -> Unit,
    onReplaceEntry: (RpfEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    var nameInput by remember { mutableStateOf("") }
    var decryptNested by remember { mutableStateOf(true) }

    Column(modifier = modifier.fillMaxSize()) {
        // Primary Toolbar
        Surface(color = MaterialTheme.colorScheme.surface) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onOpenRpf,
                    modifier = Modifier.testTag("open_rpf_button")
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Buka .RPF")
                }
                OutlinedButton(
                    onClick = onOpenRpfSaf,
                    modifier = Modifier.testTag("open_rpf_saf_button")
                ) {
                    Text("SAF")
                }
                FilledTonalButton(
                    onClick = {
                        onCreateNewRpf(nameInput)
                        nameInput = ""
                    },
                    modifier = Modifier.testTag("new_rpf_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("RPF Baru")
                }
                FilledTonalButton(
                    onClick = onOpenYtd,
                    modifier = Modifier.testTag("open_ytd_button")
                ) {
                    Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(".YTD / 3D")
                }
                if (state.canGoBack) {
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("rpf_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Kembali")
                    }
                }
                if (state.hasArchive && state.entries.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onSelectAll,
                        modifier = Modifier.testTag("select_all_button")
                    ) {
                        Icon(Icons.Filled.CheckBox, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Semua")
                    }
                    Button(
                        onClick = onExtract,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        modifier = Modifier.testTag("extract_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (state.selectedEntries.isNotEmpty()) "Ekstrak (${state.selectedEntries.size})"
                            else "Ekstrak Semua"
                        )
                    }
                }
            }
        }
        HorizontalDivider()

        // Encryption Action Strip (when archive uses AES or NG)
        val curEnc = state.currentEncryption
        if (state.hasArchive && (curEnc == RpfEncryption.AES || curEnc == RpfEncryption.NG)) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EncryptionBadge(curEnc)
                            Text(
                                text = if (curEnc == RpfEncryption.NG) {
                                    "Arsip NG didekripsi (Repack -> OPEN)"
                                } else {
                                    "Arsip terenkripsi AES-256"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = { onDecryptToOpen(decryptNested) },
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("decrypt_to_open_button")
                        ) {
                            Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Dekripsi ke OPEN")
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = decryptNested,
                            onCheckedChange = { decryptNested = it },
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Sekaligus dekripsi RPF bersarang di dalamnya",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            HorizontalDivider()
        }

        // Edit Mode Toolbar
        if (state.hasArchive && state.editMode) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            placeholder = { Text("Nama baru (RPF / folder)") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("new_name_input")
                        )
                        FilledTonalButton(
                            onClick = onAddFiles,
                            modifier = Modifier.testTag("add_file_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("File")
                        }
                        FilledTonalButton(
                            onClick = {
                                onAddFolder(nameInput)
                                nameInput = ""
                            },
                            modifier = Modifier.testTag("add_folder_button")
                        ) {
                            Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Folder")
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (state.selectedEntries.isNotEmpty()) {
                            Button(
                                onClick = onDeleteSelected,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.testTag("delete_entries_button")
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Hapus")
                            }
                        }
                        if (state.isNested) {
                            FilledTonalButton(
                                onClick = onSyncParent,
                                modifier = Modifier.testTag("sync_parent_button")
                            ) {
                                Icon(Icons.Filled.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Simpan ke Induk")
                            }
                        }
                        if (keyStatus.hasAesKey) {
                            FilterChip(
                                selected = state.repackEncryptionChoice == RpfEncryption.OPEN,
                                onClick = { onSetRepackEncryption(RpfEncryption.OPEN) },
                                label = { Text("Simpan: OPEN") }
                            )
                            FilterChip(
                                selected = state.repackEncryptionChoice == RpfEncryption.AES,
                                onClick = { onSetRepackEncryption(RpfEncryption.AES) },
                                label = { Text("Simpan: AES") }
                            )
                        }
                        Button(
                            onClick = onRepack,
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("repack_button")
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Repack (${state.modifiedCount})")
                        }
                    }
                }
            }
            HorizontalDivider()
        }

        // Breadcrumbs
        if (state.hasArchive && state.breadcrumbs.isNotEmpty()) {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.breadcrumbs,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontFamily = JetBrainsMonoFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    state.currentEncryption?.let {
                        Spacer(Modifier.width(8.dp))
                        EncryptionBadge(it)
                    }
                }
            }
            HorizontalDivider()
        }

        // Content List or Empty State
        if (!state.hasArchive) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Filled.Archive,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Belum ada arsip dibuka",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Buka file .rpf dari penyimpanan HP, buat arsip RPF baru, atau kelola kunci dekripsi AES / NG untuk membuka RPF terenkripsi GTA V.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(18.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Dukungan Dekripsi AES / NG", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "AES: ${if (keyStatus.hasAesKey) "Siap" else "Belum"} • NG: ${if (keyStatus.isNgReady) "Siap" else "Belum"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = onOpenKeyManager,
                            modifier = Modifier.testTag("empty_state_key_manager_button")
                        ) {
                            Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Kunci AES/NG")
                        }
                    }
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(state.entries, key = { System.identityHashCode(it) }) { entry ->
                    val isSelected = entry in state.selectedEntries
                    val isModified = entry in state.modifiedSet
                    val icon = when {
                        entry is RpfEntry.Directory -> Icons.Filled.Folder
                        entry.name.endsWith(".ytd", true) -> Icons.Filled.Image
                        entry.name.endsWith(".rpf", true) -> Icons.Filled.Archive
                        Regex("\\.(ydr|ydd|yft)$", RegexOption.IGNORE_CASE).containsMatchIn(entry.name) -> Icons.Filled.ViewInAr
                        else -> Icons.Filled.Description
                    }
                    val size = when (entry) {
                        is RpfEntry.Directory -> null
                        is RpfEntry.Binary -> entry.uncompressedSize
                        is RpfEntry.Resource -> entry.fileSize
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenEntry(entry) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onToggleSelectEntry(entry) }
                        )
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = when {
                                entry is RpfEntry.Directory -> MaterialTheme.colorScheme.tertiary
                                isModified -> MaterialTheme.colorScheme.secondary
                                else -> MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = entry.name + if (isModified) " *" else "",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isModified) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isModified) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (entry is RpfEntry.Binary && entry.isEncrypted) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Filled.Lock,
                                        contentDescription = "Terenkripsi",
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            Text(
                                text = when (entry) {
                                    is RpfEntry.Directory -> "Folder • ${entry.children.size} item"
                                    is RpfEntry.Resource -> "RSC7 • %,d byte".format(size ?: 0)
                                    is RpfEntry.Binary -> {
                                        val encLabel = if (entry.isEncrypted) " • Terenkripsi" else ""
                                        "Binary$encLabel • %,d byte".format(size ?: 0)
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (state.editMode && entry !is RpfEntry.Directory) {
                            IconButton(onClick = { onReplaceEntry(entry) }) {
                                Icon(Icons.Filled.Autorenew, contentDescription = "Ganti file")
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}
