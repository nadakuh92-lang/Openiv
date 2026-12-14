package com.openiv.lite.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openiv.lite.core.OivAddModFile
import com.openiv.lite.core.OivArchiveTask
import com.openiv.lite.core.OivOpCategory
import com.openiv.lite.core.OivSubOp
import com.openiv.lite.ui.OivSelectionPreset
import com.openiv.lite.ui.OpenIvUiState
import com.openiv.lite.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OivInstallerScreen(
    state: OpenIvUiState,
    onPickOivPackage: () -> Unit,
    onExportModsZip: () -> Unit,
    onInstallTaskToRpf: (OivArchiveTask) -> Unit,
    onCreateNewRpfForTask: (OivArchiveTask) -> Unit,
    onExportAddFile: (OivAddModFile) -> Unit,
    onToggleSelectTask: (Int) -> Unit,
    onToggleSelectSubOp: (Int, Int) -> Unit,
    onToggleTaskCategory: (Int, OivOpCategory) -> Unit,
    onToggleSelectAdd: (Int) -> Unit,
    onApplyPreset: (OivSelectionPreset) -> Unit,
    onToggleSkipAndroidRisky: (Boolean) -> Unit,
    onAutoInstallToGameFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pkg = state.oivPackage
    var expandedTasks by remember(pkg?.oivFile?.absolutePath, pkg?.name) {
        mutableStateOf(setOf<Int>())
    }
    var expandedCategories by remember(pkg?.oivFile?.absolutePath, pkg?.name) {
        mutableStateOf(setOf<Pair<Int, OivOpCategory>>())
    }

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
                    text = "Pilih file .oiv untuk melihat metadata, isi mod yang terbagi rapi per kategori, dan menginstalnya ke folder game atau .rpf target.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val totalSubOps = pkg.archiveTasks.sumOf { it.subOps.size }
            val totalSelectable = pkg.modsAdds.size + totalSubOps
            val selectedSubOpsCount = pkg.archiveTasks.indices.sumOf { idx ->
                state.oivSelectedSubOps[idx]?.size ?: 0
            }
            val selectedTotalCount = state.oivSelectedAdds.size + selectedSubOpsCount
            val selectedTaskOrAddCount = state.oivSelectedAdds.size + state.oivSelectedTasks.count { tIdx ->
                (state.oivSelectedSubOps[tIdx]?.isNotEmpty() == true)
            }
            val riskyTotal = pkg.modsAdds.count { it.isAndroidRisky } +
                pkg.archiveTasks.sumOf { t -> t.subOps.count { it.isAndroidRisky } }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "metadata_card") {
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
                            Text(
                                text = pkg.description,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "DLC/File langsung: ${pkg.modsAdds.size} • Target RPF: ${pkg.archiveTasks.size} • Total item: $totalSelectable",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                item(key = "preset_bar") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Pilih Cepat ($selectedTotalCount/$totalSelectable item)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (riskyTotal > 0) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Text(
                                            text = "⚠️ $riskyTotal file berisiko",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Isi arsip RPF dikelompokkan per kategori (Risiko PC, Tekstur/UI, Data/XML, Model). Ketuk arsip untuk memilih isinya satu per satu, atau gunakan preset:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterChip(
                                    selected = selectedTotalCount == totalSelectable && totalSelectable > 0 && !state.oivSkipAndroidRisky,
                                    onClick = { onApplyPreset(OivSelectionPreset.ALL) },
                                    enabled = !state.isBusy,
                                    leadingIcon = {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("Semua") },
                                    modifier = Modifier.testTag("oiv_preset_all")
                                )
                                FilterChip(
                                    selected = state.oivSkipAndroidRisky && selectedTotalCount > 0,
                                    onClick = { onApplyPreset(OivSelectionPreset.ANDROID_SAFE) },
                                    enabled = !state.isBusy,
                                    leadingIcon = {
                                        Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("Aman Android") },
                                    modifier = Modifier.testTag("oiv_preset_android_safe")
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { onApplyPreset(OivSelectionPreset.CONFIG_DLC) },
                                    enabled = !state.isBusy,
                                    leadingIcon = {
                                        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("Data & DLC Saja") },
                                    modifier = Modifier.testTag("oiv_preset_config_dlc")
                                )
                                FilterChip(
                                    selected = selectedTotalCount == 0,
                                    onClick = { onApplyPreset(OivSelectionPreset.NONE) },
                                    enabled = !state.isBusy,
                                    leadingIcon = {
                                        Icon(Icons.Filled.ClearAll, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("Kosongkan") },
                                    modifier = Modifier.testTag("oiv_preset_none")
                                )
                            }
                        }
                    }
                }

                if (pkg.modsAdds.isNotEmpty()) {
                    itemsIndexed(
                        items = pkg.modsAdds,
                        key = { idx, item -> "add_${idx}_${item.destination}" }
                    ) { idx, addItem ->
                        val checked = idx in state.oivSelectedAdds
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !state.isBusy) { onToggleSelectAdd(idx) }
                                    .padding(12.dp),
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
                                        text = "Salin file langsung (${addItem.source}) • ${addItem.category.shortLabel}",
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
                }

                itemsIndexed(
                    items = pkg.archiveTasks,
                    key = { idx, task -> "task_${idx}_${task.path}" }
                ) { idx, task ->
                    val selectedSubSet = state.oivSelectedSubOps[idx] ?: emptySet()
                    val isExpanded = idx in expandedTasks
                    OivArchiveTaskCard(
                        taskIndex = idx,
                        task = task,
                        selectedSubOps = selectedSubSet,
                        isExpanded = isExpanded,
                        expandedCategories = expandedCategories,
                        isBusy = state.isBusy,
                        onToggleTask = { onToggleSelectTask(idx) },
                        onToggleExpandTask = {
                            expandedTasks = if (isExpanded) expandedTasks - idx else expandedTasks + idx
                        },
                        onToggleCategory = { cat -> onToggleTaskCategory(idx, cat) },
                        onToggleExpandCategory = { cat ->
                            val key = idx to cat
                            expandedCategories = if (key in expandedCategories) {
                                expandedCategories - key
                            } else {
                                expandedCategories + key
                            }
                        },
                        onToggleSubOp = { subIdx -> onToggleSelectSubOp(idx, subIdx) },
                        onInstallTaskToRpf = { onInstallTaskToRpf(task) },
                        onCreateNewRpfForTask = { onCreateNewRpfForTask(task) }
                    )
                }

                item(key = "auto_install_card") {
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
                                text = "Hanya item yang dicentang ($selectedTotalCount/$totalSelectable item di $selectedTaskOrAddCount target) yang dipasang. RPF asli otomatis dibackup .bak.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Mode Aman Android",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = "Otomatis lewati file PC berisiko crash (.ymt, .bik, .rel, scaleform_platform_pc.rpf)",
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
                                enabled = !state.isBusy && selectedTotalCount > 0,
                                modifier = Modifier.testTag("auto_install_oiv_button")
                            ) {
                                Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pilih Folder Game & Instal ($selectedTotalCount item)")
                            }
                        }
                    }
                }

                item(key = "install_log") {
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OivArchiveTaskCard(
    taskIndex: Int,
    task: OivArchiveTask,
    selectedSubOps: Set<Int>,
    isExpanded: Boolean,
    expandedCategories: Set<Pair<Int, OivOpCategory>>,
    isBusy: Boolean,
    onToggleTask: () -> Unit,
    onToggleExpandTask: () -> Unit,
    onToggleCategory: (OivOpCategory) -> Unit,
    onToggleExpandCategory: (OivOpCategory) -> Unit,
    onToggleSubOp: (Int) -> Unit,
    onInstallTaskToRpf: () -> Unit,
    onCreateNewRpfForTask: () -> Unit
) {
    val totalCount = task.subOps.size
    val selectedCount = selectedSubOps.size
    val triState = when {
        totalCount == 0 -> ToggleableState.Off
        selectedCount == 0 -> ToggleableState.Off
        selectedCount >= totalCount -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    val riskyCount = remember(task) { task.subOps.count { it.isAndroidRisky } }
    val grouped = remember(task) {
        val order = listOf(
            OivOpCategory.RISKY_PC,
            OivOpCategory.TEXTURES_UI,
            OivOpCategory.CONFIG_XML,
            OivOpCategory.MODELS_WORLD,
            OivOpCategory.AUDIO
        )
        order.mapNotNull { cat ->
            val items = task.subOps.filter { it.category == cat }
            if (items.isEmpty()) null else cat to items
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("oiv_task_card_$taskIndex")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                TriStateCheckbox(
                    state = triState,
                    onClick = if (isBusy) null else onToggleTask,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("oiv_task_checkbox_$taskIndex")
                )
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = totalCount > 0) { onToggleExpandTask() },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "📦 ${task.path}",
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                            Spacer(Modifier.height(2.dp))
                            if (totalCount == 1) {
                                val single = task.subOps.first()
                                Text(
                                    text = "${single.path} (${single.detail})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Text(
                                    text = "$selectedCount/$totalCount item dipilih (${task.operationCount} total operasi)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (totalCount > 1) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (isExpanded) "Tutup isi arsip" else "Lihat isi arsip",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (grouped.size > 1 || riskyCount > 0 || task.isUnusedPcArchive) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (task.isUnusedPcArchive) {
                                CategoryBadge(
                                    text = "PC Only (update2)",
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            grouped.forEach { (cat, items) ->
                                val catSel = items.count { it.index in selectedSubOps }
                                val (bg, fg) = categoryColors(cat)
                                CategoryBadge(
                                    text = "${cat.shortLabel}: $catSel/${items.size}",
                                    containerColor = bg,
                                    contentColor = fg
                                )
                            }
                        }
                    }

                    if (totalCount > 1) {
                        Spacer(Modifier.height(4.dp))
                        TextButton(
                            onClick = onToggleExpandTask,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("oiv_expand_task_$taskIndex")
                        ) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (isExpanded) "Tutup Daftar Isi" else "Pilih Kategori & Isi ($totalCount)")
                        }
                    }
                }
            }

            if (isExpanded && grouped.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    grouped.forEach { (cat, items) ->
                        val catSelectedCount = items.count { it.index in selectedSubOps }
                        val catTriState = when {
                            catSelectedCount == 0 -> ToggleableState.Off
                            catSelectedCount >= items.size -> ToggleableState.On
                            else -> ToggleableState.Indeterminate
                        }
                        val catExpanded = (taskIndex to cat) in expandedCategories || items.size <= 8
                        val (bg, fg) = categoryColors(cat)
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable { onToggleExpandCategory(cat) },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TriStateCheckbox(
                                        state = catTriState,
                                        onClick = if (isBusy) null else {
                                            { onToggleCategory(cat) }
                                        },
                                        enabled = !isBusy,
                                        modifier = Modifier.testTag("oiv_cat_checkbox_${taskIndex}_${cat.name}")
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (cat == OivOpCategory.RISKY_PC) {
                                                Icon(
                                                    Icons.Filled.WarningAmber,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Text(
                                                text = cat.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Text(
                                            text = "$catSelectedCount/${items.size} dipilih • ${cat.subtitle}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    CategoryBadge(
                                        text = "$catSelectedCount/${items.size}",
                                        containerColor = bg,
                                        contentColor = fg
                                    )
                                    if (items.size > 8) {
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            imageVector = if (catExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                            contentDescription = if (catExpanded) "Tutup daftar" else "Buka daftar"
                                        )
                                    }
                                }

                                if (catExpanded) {
                                    Spacer(Modifier.height(4.dp))
                                    HorizontalDivider()
                                    Column(modifier = Modifier.padding(top = 4.dp)) {
                                        items.forEach { subOp ->
                                            SubOpRow(
                                                subOp = subOp,
                                                checked = subOp.index in selectedSubOps,
                                                isBusy = isBusy,
                                                onToggle = { onToggleSubOp(subOp.index) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onInstallTaskToRpf,
                    enabled = !isBusy && selectedCount > 0
                ) {
                    Icon(Icons.Filled.RocketLaunch, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Pilih RPF & Install")
                }
                OutlinedButton(
                    onClick = onCreateNewRpfForTask,
                    enabled = !isBusy && selectedCount > 0
                ) {
                    Icon(Icons.Filled.AddBox, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Buat RPF Baru")
                }
            }
        }
    }
}

@Composable
private fun SubOpRow(
    subOp: OivSubOp,
    checked: Boolean,
    isBusy: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(enabled = !isBusy) { onToggle() }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.Top
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = { onToggle() },
            enabled = !isBusy
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 10.dp, end = 6.dp)
        ) {
            Text(
                text = subOp.path,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = if (subOp.isAndroidRisky) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subOp.detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (subOp.nestedPreviewPaths.isNotEmpty()) {
                val preview = subOp.nestedPreviewPaths.take(4).joinToString(", ") {
                    it.substringAfterLast('/')
                }
                val more = (subOp.nestedPreviewPaths.size - 4).coerceAtLeast(0)
                Text(
                    text = if (more > 0) "Isi: $preview (+$more lainnya)" else "Isi: $preview",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CategoryBadge(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        color = containerColor,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun categoryColors(category: OivOpCategory): Pair<Color, Color> {
    return when (category) {
        OivOpCategory.RISKY_PC ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        OivOpCategory.TEXTURES_UI ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        OivOpCategory.CONFIG_XML ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        OivOpCategory.MODELS_WORLD, OivOpCategory.AUDIO ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
}
