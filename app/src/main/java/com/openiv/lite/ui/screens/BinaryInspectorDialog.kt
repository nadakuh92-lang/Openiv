package com.openiv.lite.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.openiv.lite.core.BoundingInfo
import com.openiv.lite.core.Mesh3dParser
import com.openiv.lite.core.Vec3
import com.openiv.lite.ui.BinInspectorState
import com.openiv.lite.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BinaryInspectorDialog(
    state: BinInspectorState,
    editMode: Boolean,
    onSelectTab: (Int) -> Unit,
    onOpenEmbeddedTextures: () -> Unit,
    onReplaceRaw: () -> Unit,
    onSave: () -> Unit,
    onDownloadRaw: () -> Unit,
    onTransform3d: (yawDelta: Float, pitchDelta: Float, zoomFactor: Float, toggleWire: Boolean) -> Unit,
    onImportObj: () -> Unit,
    onExportObj: () -> Unit,
    onPatchString: (oldStr: String, newStr: String) -> Unit,
    onHexPageChange: (Int) -> Unit,
    onPatchHexRow: (offset: Int, rowLen: Int, hexLine: String) -> Unit,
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
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.doc.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.doc.embeddedDictOffset != null) {
                            IconButton(onClick = onOpenEmbeddedTextures) {
                                Icon(Icons.Filled.Image, contentDescription = "Tekstur embedded")
                            }
                        }
                        if (editMode && state.onSave != null) {
                            IconButton(onClick = onReplaceRaw) {
                                Icon(Icons.Filled.Autorenew, contentDescription = "Ganti biner")
                            }
                            IconButton(onClick = onSave) {
                                Icon(Icons.Filled.Save, contentDescription = "Simpan")
                            }
                        }
                        IconButton(onClick = onDownloadRaw) {
                            Icon(Icons.Filled.Download, contentDescription = "Unduh")
                        }
                        IconButton(onClick = onClose) {
                            Icon(Icons.Filled.Close, contentDescription = "Tutup")
                        }
                    }
                }
                PrimaryTabRow(selectedTabIndex = state.activeTab) {
                    listOf("Info", "3D", "Strings", "Hex").forEachIndexed { idx, label ->
                        Tab(
                            selected = state.activeTab == idx,
                            onClick = { onSelectTab(idx) },
                            text = { Text(label) }
                        )
                    }
                }
                when (state.activeTab) {
                    0 -> InfoTab(state)
                    1 -> Viewport3dTab(state, onTransform3d, onImportObj, onExportObj)
                    2 -> StringsTab(state, editMode, onPatchString)
                    else -> HexTab(state, editMode, onHexPageChange, onPatchHexRow)
                }
            }
        }
    }
}

@Composable
private fun InfoTab(state: BinInspectorState) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                text = "${state.doc.kind.name}: ${state.doc.name}",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Payload: %,d byte".format(state.doc.payload.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
        }
        items(state.doc.sections) { (k, v) ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(k, style = MaterialTheme.typography.bodyMedium)
                    Text(v, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFontFamily)
                }
            }
        }
    }
}

private data class ProjectedTri(
    val p0: Offset,
    val p1: Offset,
    val p2: Offset,
    val z: Float,
    val shade: Float
)

@Composable
private fun Viewport3dTab(
    state: BinInspectorState,
    onTransform3d: (Float, Float, Float, Boolean) -> Unit,
    onImportObj: () -> Unit,
    onExportObj: () -> Unit
) {
    val bd = state.doc.bounding ?: BoundingInfo(Vec3(0f, 0f, 0f), 2f, Vec3(-1f, -1f, -1f), Vec3(1f, 1f, 1f))
    val mesh = state.doc.mesh

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF263238), Color(0xFF0E1117))))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onTransform3d(dragAmount.x * 0.01f, dragAmount.y * 0.01f, 1f, false)
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val rad = max(0.01f, bd.radius)
            val k = min(w, h) * 0.36f * state.zoom / rad
            val cy = cos(state.yaw)
            val sy = sin(state.yaw)
            val cp = cos(state.pitch)
            val sp = sin(state.pitch)
            val bx = bd.center.x
            val by = bd.center.y
            val bz = bd.center.z

            fun project(v: Vec3): Triple<Float, Float, Float> {
                val dx = v.x - bx
                val dy = v.y - by
                val dz = v.z - bz
                val x1 = dx * cy - dy * sy
                val y1 = dx * sy + dy * cy
                val z2 = dz * cp - y1 * sp
                val y2 = dz * sp + y1 * cp
                val p = 1f / (1f + y2 / max(10f, rad * 6f))
                return Triple(w / 2f + x1 * k * p, h / 2f - z2 * k * p, y2)
            }

            fun drawSeg(a: Vec3, b: Vec3, color: Color, strokeWidth: Float) {
                val pa = project(a)
                val pb = project(b)
                drawLine(color, Offset(pa.first, pa.second), Offset(pb.first, pb.second), strokeWidth = strokeWidth)
            }

            if (mesh != null) {
                val pv = mesh.vertices.map { project(it) }
                val step = if (mesh.triangles.size > 16000) ceil(mesh.triangles.size / 16000.0).toInt() else 1
                val tris = ArrayList<ProjectedTri>(mesh.triangles.size / step + 1)
                var i = 0
                while (i < mesh.triangles.size) {
                    val (a, b, c) = mesh.triangles[i]
                    val pa = pv[a]; val pb = pv[b]; val pc = pv[c]
                    val va = mesh.vertices[a]; val vb = mesh.vertices[b]; val vc = mesh.vertices[c]
                    val nx = (vb.y - va.y) * (vc.z - va.z) - (vb.z - va.z) * (vc.y - va.y)
                    val ny = (vb.z - va.z) * (vc.x - va.x) - (vb.x - va.x) * (vc.z - va.z)
                    val nz = (vb.x - va.x) * (vc.y - va.y) - (vb.y - va.y) * (vc.x - va.x)
                    val len = hypot(hypot(nx, ny), nz).coerceAtLeast(1e-5f)
                    val dot = abs((nx * 0.4f + ny * 0.3f + nz * 0.85f) / len)
                    tris += ProjectedTri(
                        Offset(pa.first, pa.second),
                        Offset(pb.first, pb.second),
                        Offset(pc.first, pc.second),
                        (pa.third + pb.third + pc.third) / 3f,
                        (0.35f + 0.65f * dot).coerceIn(0.25f, 1f)
                    )
                    i += step
                }
                tris.sortByDescending { it.z }
                val path = Path()
                for (t in tris) {
                    path.reset()
                    path.moveTo(t.p0.x, t.p0.y)
                    path.lineTo(t.p1.x, t.p1.y)
                    path.lineTo(t.p2.x, t.p2.y)
                    path.close()
                    if (state.wireframe) {
                        drawPath(path, Color(0xCC66BB6A), style = Stroke(width = 1.4f))
                    } else {
                        val g = (175f * t.shade + 40f).toInt().coerceIn(0, 255)
                        val r = (g * 0.75f).toInt().coerceIn(0, 255)
                        val bl = (145f * t.shade + 35f).toInt().coerceIn(0, 255)
                        drawPath(path, Color(r, g, bl), style = Fill)
                        drawPath(path, Color(0x28000000), style = Stroke(width = 1f))
                    }
                }
            } else {
                val mn = bd.min; val mx = bd.max
                val edges = listOf(
                    Vec3(mn.x, mn.y, mn.z) to Vec3(mx.x, mn.y, mn.z),
                    Vec3(mx.x, mn.y, mn.z) to Vec3(mx.x, mx.y, mn.z),
                    Vec3(mx.x, mx.y, mn.z) to Vec3(mn.x, mx.y, mn.z),
                    Vec3(mn.x, mx.y, mn.z) to Vec3(mn.x, mn.y, mn.z),
                    Vec3(mn.x, mn.y, mx.z) to Vec3(mx.x, mn.y, mx.z),
                    Vec3(mx.x, mn.y, mx.z) to Vec3(mx.x, mx.y, mx.z),
                    Vec3(mx.x, mx.y, mx.z) to Vec3(mn.x, mx.y, mx.z),
                    Vec3(mn.x, mx.y, mx.z) to Vec3(mn.x, mn.y, mx.z),
                    Vec3(mn.x, mn.y, mn.z) to Vec3(mn.x, mn.y, mx.z),
                    Vec3(mx.x, mn.y, mn.z) to Vec3(mx.x, mn.y, mx.z),
                    Vec3(mx.x, mx.y, mn.z) to Vec3(mx.x, mx.y, mx.z),
                    Vec3(mn.x, mx.y, mn.z) to Vec3(mn.x, mx.y, mx.z)
                )
                edges.forEach { (p, q) -> drawSeg(p, q, Color(0xFF42A5F5), 2.5f) }
            }

            val ax = rad * 0.35f
            drawSeg(bd.center, Vec3(bx + ax, by, bz), Color(0xFFEF5350), 3.5f)
            drawSeg(bd.center, Vec3(bx, by + ax, bz), Color(0xFF66BB6A), 3.5f)
            drawSeg(bd.center, Vec3(bx, by, bz + ax), Color(0xFF42A5F5), 3.5f)
        }

        // HUD controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(color = Color(0xAA000000), shape = MaterialTheme.shapes.small) {
                Text(
                    text = if (mesh != null) {
                        "Mesh: %,d vertex • %,d segitiga".format(mesh.vertices.size, mesh.triangles.size)
                    } else {
                        "Bounding box (geser untuk memutar)"
                    },
                    color = Color(0xFFCFD8DC),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalButton(onClick = { onTransform3d(0f, 0f, 1.25f, false) }) {
                    Icon(Icons.Filled.Add, contentDescription = "Perbesar")
                }
                FilledTonalButton(onClick = { onTransform3d(0f, 0f, 0.8f, false) }) {
                    Icon(Icons.Filled.Remove, contentDescription = "Perkecil")
                }
                FilledTonalButton(onClick = { onTransform3d(0f, 0f, 1f, true) }) {
                    Text(if (state.wireframe) "Solid" else "Wire")
                }
                if (mesh != null) {
                    Button(onClick = onExportObj) { Text("OBJ") }
                }
                OutlinedButton(onClick = onImportObj) { Text("+OBJ") }
            }
        }
    }
}

@Composable
private fun StringsTab(
    state: BinInspectorState,
    editMode: Boolean,
    onPatchString: (String, String) -> Unit
) {
    val strings = remember(state.doc.payload, state.doc.payload.contentHashCode()) {
        Mesh3dParser.extractStrings(state.doc.payload)
    }
    var selectedOld by remember { mutableStateOf<String?>(null) }
    var replacement by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        if (editMode) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = replacement,
                    onValueChange = { replacement = it },
                    placeholder = { Text("Klik string, ubah (maks sama panjang)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val old = selectedOld
                        if (old != null) onPatchString(old, replacement)
                    },
                    enabled = selectedOld != null
                ) {
                    Text("Terapkan")
                }
            }
            HorizontalDivider()
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(strings) { s ->
                Text(
                    text = s,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = editMode) {
                            selectedOld = s
                            replacement = s
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun HexTab(
    state: BinInspectorState,
    editMode: Boolean,
    onPageChange: (Int) -> Unit,
    onPatchHexRow: (offset: Int, rowLen: Int, hexLine: String) -> Unit
) {
    val pageSize = 4096
    val totalPages = max(1, (state.doc.payload.size + pageSize - 1) / pageSize)
    val page = state.hexPage.coerceIn(0, totalPages - 1)
    val start = page * pageSize
    val end = min(state.doc.payload.size, start + pageSize)
    val rowOffsets = (start until end step 16).toList()

    var selectedOffset by remember { mutableStateOf<Int?>(null) }
    var selectedLen by remember { mutableStateOf(0) }
    var hexEditInput by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = { onPageChange(page - 1) }, enabled = page > 0) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Sebelumnya")
            }
            Text("Hal ${page + 1}/$totalPages", style = MaterialTheme.typography.bodySmall)
            IconButton(onClick = { onPageChange(page + 1) }, enabled = page < totalPages - 1) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Berikutnya")
            }
        }
        if (editMode) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = hexEditInput,
                    onValueChange = { hexEditInput = it },
                    placeholder = { Text("Klik baris hex untuk ubah byte") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        val o = selectedOffset ?: return@Button
                        onPatchHexRow(o, selectedLen, hexEditInput)
                    },
                    enabled = selectedOffset != null
                ) {
                    Text("Terapkan")
                }
            }
        }
        HorizontalDivider()
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(rowOffsets) { o ->
                val len = min(16, end - o)
                val slice = state.doc.payload.copyOfRange(o, o + len)
                val hex = slice.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
                val asc = slice.map { b ->
                    val v = b.toInt() and 0xFF
                    if (v in 32..126) v.toChar() else '.'
                }.joinToString("")
                val line = "%06X  %-47s  |%s|".format(o, hex, asc)
                Text(
                    text = line,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = editMode) {
                            selectedOffset = o
                            selectedLen = len
                            hexEditInput = hex
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}
