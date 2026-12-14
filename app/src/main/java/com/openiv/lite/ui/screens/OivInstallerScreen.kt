package com.openiv.lite.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openiv.lite.core.OivAddModFile
import com.openiv.lite.core.OivArchiveTask
import com.openiv.lite.ui.OpenIvUiState
import com.openiv.lite.ui.theme.JetBrainsMonoFontFamily

@Composable
fun OivInstallerScreen(
    state: OpenIvUiState,
    onPickOivPackage: () -> Unit,
    onExportModsZip: () -> Unit,
    onInstallTaskToRpf: (OivArchiveTask) -> Unit,
    onCreateNewRpfForTask: (OivArchiveTask) -> Unit,
    onExportAddFile: (OivAddModFile) -> Unit,
    onToggleSelectTask: (Int) -> Unit,
    onToggleSelectAdd: (Int) -> Unit,
    onSelectAllOivItems: (Boolean) -> Unit,
    onToggleSkipAndroidRisky: (Boolean) -> Unit,
    onAutoInstallToGameFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pkg = state.oivPackage

    Column(modifier = modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPickOivPackage,
                    modifier = Modifier.testTag("select_oiv_button")
                ) {
                    Icon(Icons.Filled.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pilih Paket .OIV")
                }
                if (pkg != null && pkg.modsAdds.isNotEmpty()) {
                    Button(
                        onClick = onExportModsZip,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        modifier = Modifier.testTag("export_mods_zip_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ekspor File (${pkg.modsAdds.size})")
                    }
                }
            }
        }
        HorizontalDivider()

        if (pkg == null) {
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
                    text = "OIV Mod Installer",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Pilih file .oiv untuk melihat metadata, isi mod, dan menginstalnya ke .rpf target maupun dlc.rpf (mendukung RPF OPEN, AES, & NG).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val totalItems = pkg.modsAdds.size + pkg.archiveTasks.size
            val selectedItemsCount = state.oivSelectedAdds.size + state.oivSelectedTasks.size
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(pkg.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Author: ${pkg.author}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(pkg.description, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "File tambahan: ${pkg.modsAdds.size} • Target RPF: ${pkg.archiveTasks.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (totalItems > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Bagian diinstal ($selectedItemsCount/$totalItems dipilih)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { onSelectAllOivItems(true) },
                                enabled = !state.isBusy && selectedItemsCount < totalItems
                            ) {
                                Text("Pilih Semua")
                            }
                            TextButton(
                                onClick = { onSelectAllOivItems(false) },
                                enabled = !state.isBusy && selectedItemsCount > 0
                            ) {
                                Text("Kosongkan")
                            }
                        }
                    }
                }

                pkg.modsAdds.forEachIndexed { idx, addItem ->
                    val checked = idx in state.oivSelectedAdds
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggleSelectAdd(idx) },
                                enabled = !state.isBusy
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "📦 ${addItem.destination}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = JetBrainsMonoFontFamily
                                )
                                Text(
                                    text = "Salin file (${addItem.source})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (addItem.destination.endsWith(".rpf", ignoreCase = true)) {
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = { onExportAddFile(addItem) },
                                        enabled = !state.isBusy
                                    ) {
                                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Ekspor RPF (OPEN)")
                                    }
                                }
                            }
                        }
                    }
                }

                pkg.archiveTasks.forEachIndexed { idx, task ->
                    val checked = idx in state.oivSelectedTasks
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggleSelectTask(idx) },
                                enabled = !state.isBusy
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "📦 ${task.path}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = JetBrainsMonoFontFamily
                                )
                                Text(
                                    text = "${task.operationCount} operasi",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onInstallTaskToRpf(task) },
                                        enabled = !state.isBusy
                                    ) {
                                        Icon(Icons.Filled.RocketLaunch, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Pilih RPF & Install")
                                    }
                                    OutlinedButton(
                                        onClick = { onCreateNewRpfForTask(task) },
                                        enabled = !state.isBusy
                                    ) {
                                        Icon(Icons.Filled.AddBox, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Buat RPF Baru")
                                    }
                                }
                            }
                        }
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(6.dp))
                            Text("Instal Otomatis", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Hanya bagian yang dicentang di atas yang akan dipasang ke folder game (RPF asli dibackup .bak otomatis).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Mode Aman Android",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    text = "Lewati file PC berisiko crash saat loading (.ymt, .bik, .rel, scaleform_platform_pc.rpf)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = state.oivSkipAndroidRisky,
                                onCheckedChange = onToggleSkipAndroidRisky,
                                enabled = !state.isBusy,
                                modifier = Modifier.testTag("oiv_android_safe_mode_switch")
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = onAutoInstallToGameFolder,
                            enabled = !state.isBusy && selectedItemsCount > 0,
                            modifier = Modifier.testTag("auto_install_oiv_button")
                        ) {
                            Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pilih Folder Game & Instal ($selectedItemsCount)")
                        }
                    }
                }

                Surface(
                    color = Color(0xFF0A0D12),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 260.dp)
                ) {
                    Text(
                        text = state.oivLog,
                        color = Color(0xFFA5D6A7),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                }
            }
        }
    }
}
