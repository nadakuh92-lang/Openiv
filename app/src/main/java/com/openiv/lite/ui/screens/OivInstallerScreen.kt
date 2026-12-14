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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openiv.lite.core.OivAddModFile
import com.openiv.lite.core.OivArchiveTask
import com.openiv.lite.core.OivModGroup
import com.openiv.lite.core.OivOpCategory
import com.openiv.lite.core.OivSubOp
import com.openiv.lite.ui.OivBatchItem
import com.openiv.lite.ui.OivBatchStatus
import com.openiv.lite.ui.OivSelectionPreset
import com.openiv.lite.ui.OpenIvUiState
import com.openiv.lite.ui.theme.JetBrainsMonoFontFamily
import java.io.File
import java.util.Locale

private sealed class OivGroupEntry {
    abstract val modGroup: OivModGroup
    abstract val isAndroidRisky: Boolean
    abstract val isUnusedPcArchive: Boolean

    data class AddEntry(
        val addIndex: Int,
        val item: OivAddModFile
    ) : OivGroupEntry() {
        override val modGroup: OivModGroup get() = item.modGroup
        override val isAndroidRisky: Boolean get() = item.isAndroidRisky
        override val isUnusedPcArchive: Boolean get() = false
    }

    data class SubOpEntry(
        val taskIndex: Int,
        val taskPath: String,
        val subOp: OivSubOp,
        val taskUnusedPc: Boolean
    ) : OivGroupEntry() {
        override val modGroup: OivModGroup get() = subOp.modGroup
        override val isAndroidRisky: Boolean get() = subOp.isAndroidRisky
        override val isUnusedPcArchive: Boolean get() = taskUnusedPc
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OivInstallerScreen(
    state: OpenIvUiState,
    onPickOivPackage: () -> Unit,
    onPickMultipleOivPackages: () -> Unit,
    onPickOivFolderForBatch: () -> Unit,
    onExportModsZip: () -> Unit,
    onInstallTaskToRpf: (OivArchiveTask) -> Unit,
    onCreateNewRpfForTask: (OivArchiveTask) -> Unit,
    onExportAddFile: (OivAddModFile) -> Unit,
    onToggleSelectTask: (Int) -> Unit,
    onToggleSelectSubOp: (Int, Int) -> Unit,
    onToggleTaskCategory: (Int, OivOpCategory) -> Unit,
    onToggleSelectAdd: (Int) -> Unit,
    onToggleModGroup: (OivModGroup) -> Unit,
    onSelectSafeInModGroup: (OivModGroup) -> Unit,
    onApplyPreset: (OivSelectionPreset) -> Unit,
    onToggleSkipAndroidRisky: (Boolean) -> Unit,
    onAutoInstallToGameFolder: () -> Unit,
    onDirectInstallSingleToSavedDir: (File) -> Unit,
    onToggleBatchItem: (String) -> Unit,
    onSetBatchAllChecked: (Boolean) -> Unit,
    onMoveBatchItem: (String, Int) -> Unit,
    onRemoveBatchItem: (String) -> Unit,
    onSortBatchQueue: () -> Unit,
    onClearBatchQueue: () -> Unit,
    onSetShowBatchView: (Boolean) -> Unit,
    onOpenBatchItemDetail: (OivBatchItem) -> Unit,
    onAutoInstallBatchToFolder: () -> Unit,
    onDirectInstallBatchToSavedDir: (File) -> Unit,
    modifier: Modifier = Modifier
) {
    val pkg = state.oivPackage
    // 0 = Per Fitur (Rapi), 1 = Per File .RPF
    var viewMode by remember(pkg?.oivFile?.absolutePath, pkg?.name) {
        mutableIntStateOf(0)
    }
    var expandedGroups by remember(pkg?.oivFile?.absolutePath, pkg?.name) {
        mutableStateOf(setOf<OivModGroup>())
    }
    var expandedTasks by remember(pkg?.oivFile?.absolutePath, pkg?.name) {
        mutableStateOf(setOf<Int>())
    }
    var expandedCategories by remember(pkg?.oivFile?.absolutePath, pkg?.name) {
        mutableStateOf(setOf<Pair<Int, OivOpCategory>>())
    }

    Column(modifier = modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onPickOivPackage,
                    enabled = !state.isBusy,
                    modifier = Modifier.testTag("select_oiv_button")
                ) {
                    Icon(Icons.Filled.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pilih 1 .OIV")
                }
                FilledTonalButton(
                    onClick = onPickMultipleOivPackages,
                    enabled = !state.isBusy,
                    modifier = Modifier.testTag("select_multi_oiv_button")
                ) {
                    Icon(Icons.Filled.LibraryAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Instal Banyak")
                }
                OutlinedButton(
                    onClick = onPickOivFolderForBatch,
                    enabled = !state.isBusy,
                    modifier = Modifier.testTag("select_oiv_folder_button")
                ) {
                    Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Dari Folder")
                }
                if (pkg != null && pkg.modsAdds.isNotEmpty() && !state.oivShowBatchView) {
                    Button(
                        onClick = onExportModsZip,
                        enabled = !state.isBusy,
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

        if (state.oivBatchQueue.isNotEmpty() && !state.oivShowBatchView) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !state.isBusy) { onSetShowBatchView(true) }
                    .testTag("back_to_batch_queue_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Kembali ke antrean",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Kembali ke Antrean (${state.oivBatchQueue.size} file .OIV)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            if (state.oivInspectingBatchId != null) {
                                Text(
                                    text = "Perubahan centang otomatis tersimpan ke antrean",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                    TextButton(onClick = { onSetShowBatchView(true) }) {
                        Text("Buka Antrean")
                    }
                }
            }
            HorizontalDivider()
        }

        if (state.oivShowBatchView && state.oivBatchQueue.isNotEmpty()) {
            OivBatchQueueContent(
                state = state,
                onPickMultipleOivPackages = onPickMultipleOivPackages,
                onPickOivFolderForBatch = onPickOivFolderForBatch,
                onToggleBatchItem = onToggleBatchItem,
                onSetBatchAllChecked = onSetBatchAllChecked,
                onMoveBatchItem = onMoveBatchItem,
                onRemoveBatchItem = onRemoveBatchItem,
                onSortBatchQueue = onSortBatchQueue,
                onClearBatchQueue = onClearBatchQueue,
                onOpenBatchItemDetail = onOpenBatchItemDetail,
                onToggleSkipAndroidRisky = onToggleSkipAndroidRisky,
                onAutoInstallBatchToFolder = onAutoInstallBatchToFolder,
                onDirectInstallBatchToSavedDir = onDirectInstallBatchToSavedDir
            )
        } else if (pkg == null) {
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
                    text = "Pilih 1 file .oiv untuk melihat isinya terbagi rapi per fitur, atau pilih banyak file / 1 folder .oiv sekaligus (Part 1–22) untuk instal berurutan tanpa bolak-balik.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPickMultipleOivPackages,
                        enabled = !state.isBusy,
                        modifier = Modifier.testTag("empty_multi_oiv_button")
                    ) {
                        Icon(Icons.Filled.LibraryAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pilih Banyak .OIV")
                    }
                    OutlinedButton(
                        onClick = onPickOivFolderForBatch,
                        enabled = !state.isBusy,
                        modifier = Modifier.testTag("empty_folder_oiv_button")
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Muat Folder .OIV")
                    }
                }
            }
        } else {
            val totalSubOps = pkg.archiveTasks.sumOf { it.subOps.size }
            val totalSelectable = pkg.modsAdds.size + totalSubOps
            val selectedSubOpsCount = pkg.archiveTasks.indices.sumOf { idx ->
                state.oivSelectedSubOps[idx]?.size ?: 0
            }
            val selectedTotalCount = state.oivSelectedAdds.size + selectedSubOpsCount
            val selectedTaskOrAddCount = state.oivSelectedAdds.size + state.oivSelectedTasks.count { tIdx ->
                state.oivSelectedSubOps[tIdx]?.isNotEmpty() == true
            }
            val riskyTotal = pkg.modsAdds.count { it.isAndroidRisky } +
                pkg.archiveTasks.sumOf { t -> t.subOps.count { it.isAndroidRisky } }

            val groupedByModTopic = remember(pkg) {
                val allEntries = buildList<OivGroupEntry> {
                    pkg.modsAdds.forEachIndexed { idx, add ->
                        add(OivGroupEntry.AddEntry(idx, add))
                    }
                    pkg.archiveTasks.forEachIndexed { tIdx, task ->
                        task.subOps.forEach { sub ->
                            add(OivGroupEntry.SubOpEntry(tIdx, task.path, sub, task.isUnusedPcArchive))
                        }
                    }
                }
                OivModGroup.entries.mapNotNull { g ->
                    val items = allEntries.filter { it.modGroup == g }
                    if (items.isEmpty()) null else g to items
                }
            }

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
                                text = "${groupedByModTopic.size} topik fitur • ${pkg.archiveTasks.size} arsip RPF • $totalSelectable total item",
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
                                            text = "⚠️ $riskyTotal file berisiko PC",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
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
                            Spacer(Modifier.height(10.dp))
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                SegmentedButton(
                                    selected = viewMode == 0,
                                    onClick = { viewMode = 0 },
                                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                    modifier = Modifier.testTag("oiv_view_by_feature")
                                ) {
                                    Text("Per Fitur (Rapi)")
                                }
                                SegmentedButton(
                                    selected = viewMode == 1,
                                    onClick = { viewMode = 1 },
                                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                    modifier = Modifier.testTag("oiv_view_by_rpf")
                                ) {
                                    Text("Per File .RPF")
                                }
                            }
                        }
                    }
                }

                if (viewMode == 0) {
                    groupedByModTopic.forEach { (group, groupEntries) ->
                        val isGroupExpanded = group in expandedGroups
                        val selectedInGroup = groupEntries.count { entry ->
                            when (entry) {
                                is OivGroupEntry.AddEntry -> entry.addIndex in state.oivSelectedAdds
                                is OivGroupEntry.SubOpEntry -> entry.subOp.index in (state.oivSelectedSubOps[entry.taskIndex] ?: emptySet())
                            }
                        }
                        val riskyInGroup = groupEntries.count { it.isAndroidRisky }
                        val safeInGroup = groupEntries.size - riskyInGroup
                        val groupTriState = when {
                            selectedInGroup == 0 -> ToggleableState.Off
                            selectedInGroup >= groupEntries.size -> ToggleableState.On
                            else -> ToggleableState.Indeterminate
                        }

                        item(key = "mod_group_${group.name}") {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("oiv_mod_group_${group.name}")
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        TriStateCheckbox(
                                            state = groupTriState,
                                            onClick = if (state.isBusy) null else {
                                                { onToggleModGroup(group) }
                                            },
                                            enabled = !state.isBusy,
                                            modifier = Modifier.testTag("oiv_group_checkbox_${group.name}")
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    expandedGroups = if (isGroupExpanded) {
                                                        expandedGroups - group
                                                    } else {
                                                        expandedGroups + group
                                                    }
                                                }
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = modGroupIcon(group),
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = group.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Icon(
                                                    imageVector = if (isGroupExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                                    contentDescription = if (isGroupExpanded) "Tutup daftar" else "Lihat daftar",
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = group.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                CategoryBadge(
                                                    text = "$selectedInGroup/${groupEntries.size} dipilih",
                                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                                if (riskyInGroup > 0) {
                                                    CategoryBadge(
                                                        text = "⚠️ $riskyInGroup berisiko PC",
                                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 42.dp, top = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(
                                            onClick = {
                                                expandedGroups = if (isGroupExpanded) {
                                                    expandedGroups - group
                                                } else {
                                                    expandedGroups + group
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isGroupExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (isGroupExpanded) "Tutup Rincian" else "Lihat Rincian (${groupEntries.size})")
                                        }
                                        if (riskyInGroup > 0 && safeInGroup > 0) {
                                            OutlinedButton(
                                                onClick = { onSelectSafeInModGroup(group) },
                                                enabled = !state.isBusy,
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.Filled.Shield, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Aman Saja ($safeInGroup)")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (isGroupExpanded) {
                            itemsIndexed(
                                items = groupEntries,
                                key = { itemPos, entry ->
                                    when (entry) {
                                        is OivGroupEntry.AddEntry -> "fg_${group.name}_add_${entry.addIndex}_$itemPos"
                                        is OivGroupEntry.SubOpEntry -> "fg_${group.name}_sub_${entry.taskIndex}_${entry.subOp.index}_$itemPos"
                                    }
                                }
                            ) { _, entry ->
                                when (entry) {
                                    is OivGroupEntry.AddEntry -> {
                                        val checked = entry.addIndex in state.oivSelectedAdds
                                        GroupedItemRow(
                                            title = entry.item.destination,
                                            subtitle = "Salin file langsung (${entry.item.source})",
                                            nestedPreview = emptyList(),
                                            isRisky = entry.item.isAndroidRisky,
                                            isUnusedPc = false,
                                            checked = checked,
                                            isBusy = state.isBusy,
                                            onToggle = { onToggleSelectAdd(entry.addIndex) }
                                        )
                                    }
                                    is OivGroupEntry.SubOpEntry -> {
                                        val checked = entry.subOp.index in (state.oivSelectedSubOps[entry.taskIndex] ?: emptySet())
                                        GroupedItemRow(
                                            title = entry.subOp.path,
                                            subtitle = "${entry.subOp.detail} • target ${entry.taskPath}",
                                            nestedPreview = entry.subOp.nestedPreviewPaths,
                                            isRisky = entry.subOp.isAndroidRisky,
                                            isUnusedPc = entry.isUnusedPcArchive,
                                            checked = checked,
                                            isBusy = state.isBusy,
                                            onToggle = { onToggleSelectSubOp(entry.taskIndex, entry.subOp.index) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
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
                                            text = "${addItem.modGroup.title} • ${addItem.source}",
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
                            val savedDir = state.savedGameDir
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (savedDir != null) {
                                    Button(
                                        onClick = { onDirectInstallSingleToSavedDir(savedDir) },
                                        enabled = !state.isBusy && selectedTotalCount > 0,
                                        modifier = Modifier.testTag("single_direct_install_button")
                                    ) {
                                        Icon(Icons.Filled.RocketLaunch, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Instal ke ${savedDir.name} ($selectedTotalCount item)")
                                    }
                                    OutlinedButton(
                                        onClick = onAutoInstallToGameFolder,
                                        enabled = !state.isBusy && selectedTotalCount > 0,
                                        modifier = Modifier.testTag("auto_install_oiv_button")
                                    ) {
                                        Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Pilih Folder Lain...")
                                    }
                                } else {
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
private fun OivBatchQueueContent(
    state: OpenIvUiState,
    onPickMultipleOivPackages: () -> Unit,
    onPickOivFolderForBatch: () -> Unit,
    onToggleBatchItem: (String) -> Unit,
    onSetBatchAllChecked: (Boolean) -> Unit,
    onMoveBatchItem: (String, Int) -> Unit,
    onRemoveBatchItem: (String) -> Unit,
    onSortBatchQueue: () -> Unit,
    onClearBatchQueue: () -> Unit,
    onOpenBatchItemDetail: (OivBatchItem) -> Unit,
    onToggleSkipAndroidRisky: (Boolean) -> Unit,
    onAutoInstallBatchToFolder: () -> Unit,
    onDirectInstallBatchToSavedDir: (File) -> Unit
) {
    val queue = state.oivBatchQueue
    val checkedCount = queue.count { it.checked }
    val allChecked = queue.isNotEmpty() && checkedCount == queue.size

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "batch_header_card") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Antrean Banyak .OIV ($checkedCount/${queue.size} dipilih)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Urutkan dari Part 1 sampai akhir lalu instal sekaligus ke folder game.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    state.oivBatchProgress?.let { prog ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Memasang (${prog.currentIndex}/${prog.totalCount}): ${prog.currentName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = {
                                prog.currentIndex.toFloat() / prog.totalCount.coerceAtLeast(1).toFloat()
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onPickMultipleOivPackages,
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("batch_add_files_button")
                        ) {
                            Icon(Icons.Filled.LibraryAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("+ File")
                        }
                        OutlinedButton(
                            onClick = onPickOivFolderForBatch,
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("batch_add_folder_button")
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("+ Folder")
                        }
                        OutlinedButton(
                            onClick = onSortBatchQueue,
                            enabled = !state.isBusy && queue.size > 1,
                            modifier = Modifier.testTag("batch_sort_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Urutkan 1→9")
                        }
                        OutlinedButton(
                            onClick = { onSetBatchAllChecked(!allChecked) },
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("batch_toggle_all_button")
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (allChecked) "Lepas Semua" else "Pilih Semua")
                        }
                        TextButton(
                            onClick = onClearBatchQueue,
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("batch_clear_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Hapus Antrean")
                        }
                    }
                }
            }
        }

        itemsIndexed(
            items = queue,
            key = { _, item -> item.id }
        ) { idx, item ->
            OivBatchItemCard(
                index = idx,
                totalCount = queue.size,
                item = item,
                isBusy = state.isBusy,
                onToggleChecked = { onToggleBatchItem(item.id) },
                onMoveUp = { onMoveBatchItem(item.id, -1) },
                onMoveDown = { onMoveBatchItem(item.id, 1) },
                onOpenDetail = { onOpenBatchItemDetail(item) },
                onRemove = { onRemoveBatchItem(item.id) }
            )
        }

        item(key = "batch_install_card") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Instal Sekaligus ($checkedCount paket)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Semua file .OIV yang dicentang dipasang berurutan #1 → #${queue.size}. RPF yang diubah otomatis dibackup .bak.",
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
                                text = "Lewati file PC berisiko crash (.ymt, .bik, .rel, scaleform_platform_pc.rpf) & arsip update2.rpf",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = state.oivSkipAndroidRisky,
                            onCheckedChange = onToggleSkipAndroidRisky,
                            enabled = !state.isBusy,
                            modifier = Modifier.testTag("batch_android_safe_switch")
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    val savedDir = state.savedGameDir
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (savedDir != null) {
                            Button(
                                onClick = { onDirectInstallBatchToSavedDir(savedDir) },
                                enabled = !state.isBusy && checkedCount > 0,
                                modifier = Modifier.testTag("batch_direct_install_button")
                            ) {
                                Icon(Icons.Filled.RocketLaunch, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Instal Semua ke ${savedDir.name} ($checkedCount)")
                            }
                            OutlinedButton(
                                onClick = onAutoInstallBatchToFolder,
                                enabled = !state.isBusy && checkedCount > 0,
                                modifier = Modifier.testTag("batch_pick_folder_install_button")
                            ) {
                                Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pilih Folder Game Lain...")
                            }
                        } else {
                            Button(
                                onClick = onAutoInstallBatchToFolder,
                                enabled = !state.isBusy && checkedCount > 0,
                                modifier = Modifier.testTag("batch_pick_folder_install_button")
                            ) {
                                Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pilih Folder Game & Instal ($checkedCount)")
                            }
                        }
                    }
                }
            }
        }

        item(key = "batch_install_log") {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OivBatchItemCard(
    index: Int,
    totalCount: Int,
    item: OivBatchItem,
    isBusy: Boolean,
    onToggleChecked: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onOpenDetail: () -> Unit,
    onRemove: () -> Unit
) {
    val pkg = item.pkg
    val riskyCount = remember(pkg) {
        pkg.modsAdds.count { it.isAndroidRisky } +
            pkg.archiveTasks.sumOf { t -> t.subOps.count { it.isAndroidRisky } }
    }
    val hasCustomSelection = item.customSelectedAdds != null ||
        item.customSelectedTasks != null ||
        item.customSelectedSubOps != null
    val sizeMb = remember(pkg.oivFile.length()) {
        String.format(Locale.US, "%.1f MB", pkg.oivFile.length() / (1024f * 1024f))
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("batch_item_card_$index")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Checkbox(
                    checked = item.checked,
                    onCheckedChange = { onToggleChecked() },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("batch_item_checkbox_$index")
                )
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "#${index + 1} • ${pkg.name}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.fileName} • $sizeMb",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CategoryBadge(
                            text = "${pkg.archiveTasks.size} RPF",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (pkg.modsAdds.isNotEmpty()) {
                            CategoryBadge(
                                text = "${pkg.modsAdds.size} file",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        if (riskyCount > 0) {
                            CategoryBadge(
                                text = "⚠️ $riskyCount risiko PC",
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        if (hasCustomSelection) {
                            CategoryBadge(
                                text = "Isi diatur khusus",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        val (stLabel, stBg, stFg) = when (item.status) {
                            OivBatchStatus.PENDING -> Triple(
                                "Menunggu",
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OivBatchStatus.INSTALLING -> Triple(
                                "Memasang...",
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            OivBatchStatus.DONE -> Triple(
                                "Selesai",
                                MaterialTheme.colorScheme.secondaryContainer,
                                MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            OivBatchStatus.FAILED -> Triple(
                                "Gagal",
                                MaterialTheme.colorScheme.errorContainer,
                                MaterialTheme.colorScheme.onErrorContainer
                            )
                            OivBatchStatus.SKIPPED -> Triple(
                                "Dilewati",
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        CategoryBadge(text = stLabel, containerColor = stBg, contentColor = stFg)
                    }
                    if (item.resultMessage.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.resultMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.status == OivBatchStatus.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = !isBusy && index > 0,
                        modifier = Modifier.testTag("batch_move_up_$index")
                    ) {
                        Icon(Icons.Filled.ArrowUpward, contentDescription = "Naikkan urutan")
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = !isBusy && index < totalCount - 1,
                        modifier = Modifier.testTag("batch_move_down_$index")
                    ) {
                        Icon(Icons.Filled.ArrowDownward, contentDescription = "Turunkan urutan")
                    }
                    OutlinedButton(
                        onClick = onOpenDetail,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("batch_inspect_button_$index")
                    ) {
                        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Atur Isi")
                    }
                }
                IconButton(
                    onClick = onRemove,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("batch_remove_button_$index")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Hapus dari antrean")
                }
            }
        }
    }
}

@Composable
private fun GroupedItemRow(
    title: String,
    subtitle: String,
    nestedPreview: List<String>,
    isRisky: Boolean,
    isUnusedPc: Boolean,
    checked: Boolean,
    isBusy: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clickable(enabled = !isBusy) { onToggle() }
                .padding(horizontal = 8.dp, vertical = 6.dp),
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
                    .padding(top = 8.dp, end = 6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = if (isRisky) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isRisky || isUnusedPc) {
                    Spacer(Modifier.height(3.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isRisky) {
                            CategoryBadge(
                                text = "Risiko PC",
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        if (isUnusedPc) {
                            CategoryBadge(
                                text = "PC Only (update2)",
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
                if (nestedPreview.isNotEmpty()) {
                    val preview = nestedPreview.take(4).joinToString(", ") { it.substringAfterLast('/') }
                    val more = (nestedPreview.size - 4).coerceAtLeast(0)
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
}

private fun modGroupIcon(group: OivModGroup): ImageVector = when (group) {
    OivModGroup.LOADING_UI -> Icons.Filled.Image
    OivModGroup.VEGETATION_WEATHER -> Icons.Filled.Park
    OivModGroup.WORLD_PROPS -> Icons.Filled.LocationCity
    OivModGroup.WEAPONS_VFX -> Icons.Filled.LocalFireDepartment
    OivModGroup.PEDS_AI_SCENARIO -> Icons.Filled.DirectionsWalk
    OivModGroup.VEHICLES -> Icons.Filled.DirectionsCar
    OivModGroup.AUDIO -> Icons.Filled.VolumeUp
    OivModGroup.DLC_TEXT_SYSTEM -> Icons.Filled.Translate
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
                                    text = "${single.path} (${single.modGroup.title})",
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
                text = "${subOp.modGroup.title} • ${subOp.detail}",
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
