package com.openiv.lite.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Scanner
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.openiv.lite.crypto.KeyStatus
import com.openiv.lite.ui.theme.JetBrainsMonoFontFamily

@Composable
fun KeyManagerDialog(
    keyStatus: KeyStatus,
    statusMessage: String,
    isBusy: Boolean,
    onImportAesHex: (String) -> Unit,
    onPickKeyFile: () -> Unit,
    onScanExeFile: () -> Unit,
    onSelectAesRounds: (Int) -> Unit,
    onClearKeys: () -> Unit,
    onClose: () -> Unit
) {
    var aesInput by remember { mutableStateOf("") }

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
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Sistem Dekripsi AES / NG",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Kelola kunci dekripsi RPF7 GTA V",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("close_key_manager_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Tutup")
                        }
                    }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Status Panel
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Status Sistem Dekripsi",
                                style = MaterialTheme.typography.titleSmall
                            )
                            StatusLine(
                                title = "Kunci AES-256 (0x0FFFFFF9)",
                                subtitle = if (keyStatus.hasAesKey) {
                                    "Aktif (${keyStatus.aesKeyLengthBits}-bit) • SHA-1: ${keyStatus.aesFingerprint}"
                                } else {
                                    "Belum dimuat"
                                },
                                active = keyStatus.hasAesKey
                            )
                            StatusLine(
                                title = "Kunci NG (101 × 272 byte)",
                                subtitle = if (keyStatus.hasNgKeys) "Aktif (27.472 byte)" else "Belum dimuat",
                                active = keyStatus.hasNgKeys
                            )
                            StatusLine(
                                title = "Tabel Dekripsi NG (17 × 16 × 256)",
                                subtitle = if (keyStatus.hasNgTables) "Aktif (278.528 byte)" else "Belum dimuat",
                                active = keyStatus.hasNgTables
                            )
                            StatusLine(
                                title = "Hash LUT (GTA5Hash)",
                                subtitle = if (keyStatus.hasCustomLut) "Custom LUT (256 byte)" else "Standar bawaan aktif",
                                active = true
                            )
                        }
                    }

                    // Input Hex / Base64 AES Key
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("1. Kunci AES (Hex / Base64)", style = MaterialTheme.typography.titleSmall)
                            }
                            OutlinedTextField(
                                value = aesInput,
                                onValueChange = { aesInput = it },
                                label = { Text("Tempel 64 karakter hex atau Base64") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("aes_hex_input")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {
                                        onImportAesHex(aesInput)
                                        aesInput = ""
                                    },
                                    enabled = aesInput.isNotBlank() && !isBusy,
                                    modifier = Modifier.testTag("save_aes_hex_button")
                                ) {
                                    Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Simpan Kunci AES")
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Putaran AES:", style = MaterialTheme.typography.bodySmall)
                                FilterChip(
                                    selected = keyStatus.aesRounds == 16,
                                    onClick = { onSelectAesRounds(16) },
                                    label = { Text("16 Putaran (GTA V)") }
                                )
                                FilterChip(
                                    selected = keyStatus.aesRounds == 1,
                                    onClick = { onSelectAesRounds(1) },
                                    label = { Text("1 Putaran") }
                                )
                            }
                        }
                    }

                    // Impor File Kunci NG / magic.dat / JSON / ZIP
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("2. Impor File Kunci AES & NG", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Mendukung file .dat (gtav_aes_key.dat, key.dat, magic.dat), keys.json, ZIP keypack, atau file biner terpisah (pc_aes_key.bin, pc_ng_keys.bin, pc_ng_decrypt_tables.bin, pc_lut.bin).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onPickKeyFile,
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("import_key_file_button")
                                ) {
                                    Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Impor Kunci (.dat / .bin / .json)")
                                }
                            }
                            OutlinedButton(
                                onClick = onScanExeFile,
                                enabled = !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("scan_gta_exe_button")
                            ) {
                                Icon(Icons.Filled.Scanner, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pindai GTA5.exe (Deteksi LUT)")
                            }
                        }
                    }

                    // Status operasi terakhir
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    // Hapus kunci
                    if (keyStatus.hasAesKey || keyStatus.hasNgKeys || keyStatus.hasNgTables || keyStatus.hasCustomLut) {
                        OutlinedButton(
                            onClick = onClearKeys,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clear_keys_button")
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Hapus Semua Kunci Tersimpan")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusLine(title: String, subtitle: String, active: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (active) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
