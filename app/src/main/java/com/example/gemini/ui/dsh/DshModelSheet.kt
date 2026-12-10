package com.example.gemini.ui.dsh

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.gemini.R
import com.example.gemini.data.agent.dsh.DshChatBackend
import com.example.gemini.data.agent.dsh.DshModelKeys
import com.example.gemini.domain.model.AgentKind
import com.example.gemini.ui.agents.AgentSheetHeader
import com.example.gemini.ui.components.DshAccent
import com.example.gemini.ui.components.ScanAmber
import com.example.gemini.ui.components.ScanFilter
import com.example.gemini.ui.components.ScanFilterChips
import com.example.gemini.ui.components.ScanGreen
import com.example.gemini.ui.components.ScanKind
import com.example.gemini.ui.components.ScanRed
import com.example.gemini.ui.components.ScanVerdict
import com.example.gemini.ui.components.scanKindOf

/**
 * The harness's model picker: exactly the routes this DSH home can run, grouped by provider, with a filter.
 *
 * The model list comes from [DshChatBackend.availableModels], which is built from DSH's own profiles and credential
 * store — so a row here is a route the harness will resolve with a key it already holds, never one the app guessed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DshModelSheet(
    backend: DshChatBackend,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val models by backend.availableModels.collectAsState()
    val selected by backend.selectedModelId.collectAsState()
    val refreshing by backend.isRefreshingModels.collectAsState()
    val error by backend.modelsError.collectAsState()
    val scanning by backend.isScanning.collectAsState()
    val scanningProvider by backend.scanningProvider.collectAsState()
    val scanProgress by backend.scanProgress.collectAsState()
    val scanError by backend.scanError.collectAsState()
    var query by remember { mutableStateOf("") }
    // All / working / broken, the same three the other agents' pickers show after a scan.
    var scanFilter by remember { mutableStateOf(ScanFilter.ALL) }
    // The provider chip last picked ("" = All). A provider that disappears falls back to All.
    var filter by remember { mutableStateOf("") }

    // The catalogue is read on disk: a picker opened before the first read would otherwise show one route only.
    LaunchedEffect(Unit) { backend.refreshModels() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 16.dp).navigationBarsPadding()
        ) {
            AgentSheetHeader(
                AgentKind.DEEPSEEK_HARNESS,
                title = stringResource(R.string.l6_select_model),
                detail = if (models.isNotEmpty()) pluralStringResource(R.plurals.dsh_model_count, models.size, models.size) else null,
                refreshing = refreshing,
                onRefresh = { backend.refreshModels() }
            )

            val scanned = models.mapNotNull { backend.verdictFor(it.id) }
            val scanCounts = mapOf(
                ScanFilter.ALL to models.size,
                ScanFilter.WORKING to scanned.count { it.ok },
                ScanFilter.BROKEN to scanned.count { !it.ok },
            )
            if (scanned.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                ScanFilterChips(
                    filter = scanFilter,
                    counts = scanCounts,
                    accent = DshAccent,
                    onFilterChange = { scanFilter = it },
                )
            }

            val byProvider = remember(models) {
                models.groupBy { DshModelKeys.provider(it.id, it.description) }
            }
            val chips = if (byProvider.size < 2) emptyList() else {
                listOf(ProviderChip("", stringResource(R.string.dsh_model_all), models.size)) +
                    byProvider.map { (id, list) ->
                        ProviderChip(
                            key = id,
                            label = list.first().description.ifBlank { DshModelKeys.providerLabel(id) },
                            count = list.size,
                            hasCurrent = list.any { it.id == selected },
                        )
                    }
            }
            val shownProvider = filter.takeIf { f -> chips.any { it.key == f } }.orEmpty()

            Spacer(Modifier.height(10.dp))
            if (models.size > 8) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    placeholder = { Text(stringResource(R.string.dsh_model_search)) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
            }
            if (chips.isNotEmpty()) {
                ProviderFilterRow(chips, shownProvider, DshAccent) { filter = it }
                Spacer(Modifier.height(8.dp))
            }
            error?.let {
                Text(
                    stringResource(R.string.dsh_model_error, it),
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }
            scanError?.let {
                Text(
                    stringResource(R.string.dsh_scan_error, it),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
            // No remember: each row's verdict is read from the shared scan store, and the filter must
            // follow a verdict that arrives while the sheet is open.
            val shown = byProvider
                .filterKeys { shownProvider.isEmpty() || it == shownProvider }
                .mapValues { (_, list) ->
                    list.filter { m ->
                        val matchesQuery = query.isBlank() ||
                            m.displayName.contains(query, true) ||
                            m.id.contains(query, true) ||
                            m.description.contains(query, true)
                        val verdict = backend.verdictFor(m.id)
                        matchesQuery && when (scanFilter) {
                            ScanFilter.WORKING -> verdict?.ok == true
                            ScanFilter.BROKEN -> verdict != null && !verdict.ok
                            ScanFilter.ALL -> true
                        }
                    }
                }
                .filterValues { it.isNotEmpty() }
            if (models.isEmpty() && !refreshing) {
                Text(
                    stringResource(R.string.dsh_model_none),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                shown.forEach { (provider, list) ->
                    item(key = "provider:$provider") {
                        val groupVerdicts = list.mapNotNull { backend.verdictFor(it.id) }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp, start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${list.first().description.ifBlank { DshModelKeys.providerLabel(provider) }} · ${list.size}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = DshAccent,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(8.dp))
                            when {
                                scanningProvider == provider -> Text(
                                    stringResource(R.string.dsh_scan_progress, scanProgress.first, scanProgress.second),
                                    fontSize = 10.5.sp,
                                    color = DshAccent,
                                    fontWeight = FontWeight.Medium
                                )
                                groupVerdicts.isNotEmpty() -> Text(
                                    stringResource(
                                        R.string.dsh_scan_counts,
                                        groupVerdicts.count { it.ok },
                                        groupVerdicts.count { !it.ok }
                                    ),
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                onClick = { backend.scanProvider(provider, force = groupVerdicts.isNotEmpty()) },
                                enabled = !scanning,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    stringResource(
                                        if (groupVerdicts.isNotEmpty()) R.string.dsh_scan_retest else R.string.dsh_scan_test
                                    ),
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                    items(list, key = { it.id }) { model ->
                        val isOn = model.id == selected
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isOn) DshAccent.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (isOn) DshAccent.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            ),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    backend.selectModel(model.id)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        model.displayName,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        listOf(
                                            model.key.takeIf { it.isNotBlank() && it != model.displayName },
                                            model.description.ifBlank { null }
                                        ).filterNotNull().joinToString(" · "),
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                backend.verdictFor(model.id)?.let { verdict ->
                                    val kind = scanKindOf(verdict.ok, verdict.status, verdict.error)
                                    Spacer(Modifier.width(6.dp))
                                    Box(
                                        Modifier.size(8.dp).background(
                                            when {
                                                kind == ScanKind.OK -> ScanGreen
                                                kind.isBroken -> ScanRed
                                                else -> ScanAmber
                                            },
                                            CircleShape
                                        )
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        ScanVerdict(kind, verdict.latency_ms, verdict.status, verdict.error).badge(),
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                    )
                                }
                                if (isOn) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.Outlined.Check, null, tint = DshAccent, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { onDismiss(); onOpenSettings() }) {
                Icon(Icons.Outlined.Settings, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.dsh_model_providers_and_keys))
            }
        }
    }
}
