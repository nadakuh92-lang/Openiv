package com.openiv.lite.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.openiv.lite.core.OivInstaller
import com.openiv.lite.core.RpfEncryption
import com.openiv.lite.ui.FileBrowserMode
import com.openiv.lite.ui.theme.JetBrainsMonoFontFamily
import java.io.File

@Composable
fun EncryptionBadge(
    encryption: RpfEncryption,
    modifier: Modifier = Modifier
) {
    val (bg, fg, icon) = when (encryption) {
        RpfEncryption.OPEN, RpfEncryption.NONE -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Filled.LockOpen
        )
        RpfEncryption.AES -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Icons.Filled.Lock
        )
        RpfEncryption.NG -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            Icons.Filled.Security
        )
    }
    Surface(
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = encryption.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun PermissionBanner(
    onGrantClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Izin Akses Semua File Diperlukan",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = "Aktifkan izin agar OpenIV Lite bisa menimpa .rpf langsung & menginstal .oiv ke folder game.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onGrantClick,
                modifier = Modifier.testTag("grant_storage_permission_button")
            ) {
                Text("Aktifkan")
            }
        }
    }
}

@Composable
fun MissingKeyDialog(
    encryption: RpfEncryption,
    onOpenKeyManager: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (encryption == RpfEncryption.AES) Icons.Filled.Lock else Icons.Filled.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text("Arsip Terenkripsi (${encryption.label})")
        },
        text = {
            Text(
                if (encryption == RpfEncryption.AES) {
                    "File .rpf ini menggunakan enkripsi AES-256 (0x0FFFFFF9). Impor Kunci AES (32 byte / 64 hex) di menu Kunci AES/NG untuk membukanya."
                } else {
                    "File .rpf ini menggunakan enkripsi NG Next-Gen (0x0FEFFFFF). Impor magic.dat atau paket ng_keys + ng_decrypt_tables di menu Kunci AES/NG untuk membukanya."
                }
            )
        },
        confirmButton = {
            Button(
                onClick = onOpenKeyManager,
                modifier = Modifier.testTag("open_key_manager_from_prompt")
            ) {
                Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Buka Kunci AES/NG")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        }
    )
}

@Composable
fun FileBrowserDialog(
    mode: FileBrowserMode,
    currentPath: File,
    items: List<File>,
    onNavigateUp: () -> Unit,
    onOpenDir: (File) -> Unit,
    onPickFile: (File) -> Unit,
    onConfirmFolder: () -> Unit,
    onPickSystemSaf: () -> Unit,
    onClose: () -> Unit
) {
    val filtered = items.filter { f ->
        if (f.isDirectory) true
        else when (mode) {
            FileBrowserMode.GAME_DIR, FileBrowserMode.MANAGER_GAME_DIR, FileBrowserMode.BATCH_GAME_DIR -> false
            FileBrowserMode.RPF -> f.name.endsWith(".rpf", ignoreCase = true)
            FileBrowserMode.YTD -> Regex("\\.(ytd|ydr|ydd|yft|dds)$", RegexOption.IGNORE_CASE).containsMatchIn(f.name)
            FileBrowserMode.OIV_BATCH_DIR -> f.name.endsWith(".oiv", ignoreCase = true)
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onNavigateUp,
                            modifier = Modifier.testTag("file_browser_up_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Naik folder")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (mode) {
                                    FileBrowserMode.RPF -> "Penjelajah File HP (.RPF)"
                                    FileBrowserMode.YTD -> "Pilih .YTD / 3D / .DDS"
                                    FileBrowserMode.GAME_DIR, FileBrowserMode.MANAGER_GAME_DIR, FileBrowserMode.BATCH_GAME_DIR -> "Pilih Folder Game"
                                    FileBrowserMode.OIV_BATCH_DIR -> "Pilih Folder Berisi .OIV"
                                },
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = currentPath.absolutePath,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (mode == FileBrowserMode.GAME_DIR ||
                            mode == FileBrowserMode.MANAGER_GAME_DIR ||
                            mode == FileBrowserMode.BATCH_GAME_DIR ||
                            mode == FileBrowserMode.OIV_BATCH_DIR
                        ) {
                            FilledTonalButton(
                                onClick = onConfirmFolder,
                                modifier = Modifier.testTag("file_browser_confirm_button")
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (mode == FileBrowserMode.OIV_BATCH_DIR) "Muat Folder" else "Pilih")
                            }
                        } else {
                            TextButton(
                                onClick = onPickSystemSaf,
                                modifier = Modifier.testTag("file_browser_saf_button")
                            ) {
                                Text("SAF")
                            }
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("file_browser_close_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Tutup")
                        }
                    }
                }
                HorizontalDivider()
                if (mode == FileBrowserMode.GAME_DIR ||
                    mode == FileBrowserMode.MANAGER_GAME_DIR ||
                    mode == FileBrowserMode.BATCH_GAME_DIR
                ) {
                    val detectedRoot = remember(currentPath.absolutePath) {
                        OivInstaller.normalizeGameRootOrNull(currentPath)
                    }
                    val (bannerBg, bannerFg, bannerText) = when {
                        detectedRoot == null -> Triple(
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.onTertiaryContainer,
                            "Masuk ke folder .../files/game (yang berisi folder update/ atau common.rpf)"
                        )
                        detectedRoot.absolutePath == currentPath.absolutePath -> Triple(
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer,
                            "✓ Folder game GTA V terdeteksi — siap tekan Pilih"
                        )
                        else -> Triple(
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer,
                            "✓ Subfolder ${detectedRoot.name}/ terdeteksi — otomatis diarahkan ke ${detectedRoot.name}/"
                        )
                    }
                    Surface(color = bannerBg, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.labelSmall,
                            color = bannerFg,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    HorizontalDivider()
                }
                if (filtered.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Filled.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (mode == FileBrowserMode.GAME_DIR || mode == FileBrowserMode.MANAGER_GAME_DIR || mode == FileBrowserMode.BATCH_GAME_DIR) {
                                "Tidak ada subfolder di sini."
                            } else {
                                "Tidak ada folder atau file yang cocok di folder ini."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(filtered, key = { it.absolutePath }) { f ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { if (f.isDirectory) onOpenDir(f) else onPickFile(f) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when {
                                        f.isDirectory -> Icons.Filled.Folder
                                        mode == FileBrowserMode.YTD -> Icons.Filled.Image
                                        else -> Icons.Filled.Archive
                                    },
                                    contentDescription = null,
                                    tint = if (f.isDirectory) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = f.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!f.isDirectory) {
                                        Text(
                                            text = "%.2f MB".format(f.length() / 1048576.0),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}
