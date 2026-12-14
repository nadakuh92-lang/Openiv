package com.openiv.lite.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.openiv.lite.core.AwcStream
import com.openiv.lite.core.Gxt2Codec
import com.openiv.lite.core.YtdDdsCodec
import com.openiv.lite.ui.AwcEditorState
import com.openiv.lite.ui.DdsViewerState
import com.openiv.lite.ui.GxtEditorState
import com.openiv.lite.ui.TextEditorState
import com.openiv.lite.ui.YtdViewerState
import com.openiv.lite.ui.theme.JetBrainsMonoFontFamily

@Composable
private fun CheckerboardBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = 14.dp.toPx()
            val cols = (size.width / cell).toInt() + 1
            val rows = (size.height / cell).toInt() + 1
            val light = Color(0xFF2B313C)
            val dark = Color(0xFF1F242D)
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    drawRect(
                        color = if ((r + c) % 2 == 0) light else dark,
                        topLeft = Offset(c * cell, r * cell),
                        size = Size(cell, cell)
                    )
                }
            }
        }
        content()
    }
}

@Composable
fun TextEditorDialog(
    state: TextEditorState,
    editMode: Boolean,
    onContentChange: (String) -> Unit,
    onSave: () -> Unit,
    onExportTxt: () -> Unit,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (editMode && state.onSave != null) {
                            IconButton(onClick = onSave) {
                                Icon(Icons.Filled.Save, contentDescription = "Simpan")
                            }
                        }
                        IconButton(onClick = onExportTxt) {
                            Icon(Icons.Filled.Download, contentDescription = "Unduh TXT")
                        }
                        IconButton(onClick = onClose) {
                            Icon(Icons.Filled.Close, contentDescription = "Tutup")
                        }
                    }
                }
                HorizontalDivider()
                BasicTextField(
                    value = state.content,
                    onValueChange = { if (editMode) onContentChange(it) },
                    readOnly = !editMode,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onBackground
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp)
                )
            }
        }
    }
}

@Composable
fun YtdViewerDialog(
    state: YtdViewerState,
    editMode: Boolean,
    onSelectTexture: (Int) -> Unit,
    onReplaceTexture: (Int) -> Unit,
    onSave: () -> Unit,
    onExportPng: () -> Unit,
    onExportDds: () -> Unit,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${state.doc.name} (${state.doc.textures.size})",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (editMode) {
                            IconButton(onClick = onSave) {
                                Icon(Icons.Filled.Save, contentDescription = "Simpan YTD")
                            }
                        }
                        FilledTonalButton(onClick = onExportPng) { Text("PNG") }
                        Spacer(Modifier.width(4.dp))
                        FilledTonalButton(onClick = onExportDds) { Text("DDS") }
                        IconButton(onClick = onClose) {
                            Icon(Icons.Filled.Close, contentDescription = "Tutup")
                        }
                    }
                }
                HorizontalDivider()
                CheckerboardBackground(
                    modifier = Modifier.fillMaxWidth().height(230.dp)
                ) {
                    val bmp = state.previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Preview tekstur",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(10.dp)
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "Preview tidak tersedia untuk format ini",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.LightGray
                            )
                        }
                    }
                }
                HorizontalDivider()
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(state.doc.textures) { idx, tex ->
                        val selected = idx == state.selectedIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (selected) MaterialTheme.colorScheme.surfaceContainerHigh
                                    else Color.Transparent
                                )
                                .clickable { onSelectTexture(idx) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tex.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${tex.width}×${tex.height} • ${YtdDdsCodec.formatLabel(tex.format)} • ${tex.mipCount} mip",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (editMode) {
                                FilledTonalButton(onClick = { onReplaceTexture(idx) }) {
                                    Text("Replace")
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

@Composable
fun DdsViewerDialog(
    state: DdsViewerState,
    editMode: Boolean,
    onReplace: () -> Unit,
    onExportPng: () -> Unit,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(state.doc.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${state.doc.width}×${state.doc.height} • ${YtdDdsCodec.formatLabel(state.doc.format)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (editMode && state.onSave != null) {
                            IconButton(onClick = onReplace) {
                                Icon(Icons.Filled.Autorenew, contentDescription = "Replace DDS")
                            }
                        }
                        IconButton(onClick = onExportPng) {
                            Icon(Icons.Filled.Download, contentDescription = "Ekspor PNG")
                        }
                        IconButton(onClick = onClose) {
                            Icon(Icons.Filled.Close, contentDescription = "Tutup")
                        }
                    }
                }
                HorizontalDivider()
                CheckerboardBackground(modifier = Modifier.fillMaxSize()) {
                    val bmp = state.previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = state.doc.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GxtEditorDialog(
    state: GxtEditorState,
    editMode: Boolean,
    onQueryChange: (String) -> Unit,
    onSetEntry: (String, String) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onSave: () -> Unit,
    onExportCsv: () -> Unit,
    onClose: () -> Unit
) {
    var keyInput by remember { mutableStateOf("") }
    var textInput by remember { mutableStateOf("") }
    val q = state.query.lowercase()
    val filtered = remember(state.doc.entries, q) {
        state.doc.entries.filter { e ->
            q.isEmpty() || e.text.lowercase().contains(q) || e.hash.toString(16).contains(q)
        }.take(300)
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${state.doc.name} (${state.doc.entries.size})",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        if (editMode && state.onSave != null) {
                            IconButton(onClick = onSave) {
                                Icon(Icons.Filled.Save, contentDescription = "Simpan GXT2")
                            }
                        }
                        FilledTonalButton(onClick = onExportCsv) { Text("CSV") }
                        IconButton(onClick = onClose) {
                            Icon(Icons.Filled.Close, contentDescription = "Tutup")
                        }
                    }
                }
                HorizontalDivider()
                if (editMode) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = keyInput,
                                onValueChange = { keyInput = it },
                                label = { Text("Key / 0xHEX") },
                                singleLine = true,
                                modifier = Modifier.weight(0.45f)
                            )
                            OutlinedTextField(
                                value = textInput,
                                onValueChange = { textInput = it },
                                label = { Text("Teks") },
                                singleLine = true,
                                modifier = Modifier.weight(0.55f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onSetEntry(keyInput, textInput) }) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Set / Tambah")
                            }
                            Button(
                                onClick = { onDeleteEntry(keyInput) },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Hapus", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    HorizontalDivider()
                }
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Cari teks atau hash (0x...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(10.dp)
                )
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(filtered, key = { it.hash.toLong() }) { entry ->
                        val hex = Gxt2Codec.formatHash(entry.hash)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = editMode) {
                                    keyInput = hex
                                    textInput = entry.text
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(entry.text, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                hex,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun AwcEditorDialog(
    state: AwcEditorState,
    editMode: Boolean,
    onPlayStream: (AwcStream) -> Unit,
    onReplaceStream: (AwcStream) -> Unit,
    onExportStream: (AwcStream) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${state.doc.name} (${state.doc.streams.size})",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        if (editMode && state.onSave != null) {
                            IconButton(onClick = onSave) {
                                Icon(Icons.Filled.Save, contentDescription = "Simpan AWC")
                            }
                        }
                        IconButton(onClick = onClose) {
                            Icon(Icons.Filled.Close, contentDescription = "Tutup")
                        }
                    }
                }
                HorizontalDivider()
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.doc.streams, key = { it.id }) { s ->
                        val isPlaying = state.playingStreamId == s.id
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Stream #${s.id.toString(16).uppercase()}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontFamily = JetBrainsMonoFontFamily
                                )
                                Text(
                                    text = "${s.codecLabel} • ${s.sampleRate} Hz • %,d byte".format(s.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (s.codec == 0 || s.codec == 2) {
                                IconButton(onClick = { onPlayStream(s) }) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                        contentDescription = if (isPlaying) "Stop" else "Putar"
                                    )
                                }
                            }
                            if (editMode) {
                                FilledTonalButton(onClick = { onReplaceStream(s) }) { Text("WAV") }
                            }
                            IconButton(onClick = { onExportStream(s) }) {
                                Icon(Icons.Filled.Download, contentDescription = "Ekspor stream")
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}
