package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.firebase.AppServiceFeature
import com.example.data.local.ScanHistoryEntity
import com.example.ui.HistoryFilter
import com.example.ui.MainUiState
import com.example.ui.components.BdsCard
import com.example.ui.components.BdsGreenButton
import com.example.ui.components.BdsIceBluePanel
import com.example.ui.components.BdsOutlinedActionButton
import com.example.ui.components.BdsPrimaryButton
import com.example.ui.components.BdsSegmentedControl
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.AmberWarningBg
import com.example.ui.theme.BdsNavy
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.EmeraldSuccessBg
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    uiState: MainUiState,
    onFilterChange: (HistoryFilter) -> Unit,
    onExportHistoryXlsx: () -> Unit,
    onExportHistoryCsv: () -> Unit,
    onClearHistory: () -> Unit,
    onHistoryItemClick: (ScanHistoryEntity) -> Unit,
    onOpenRegistration: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    val portal = uiState.firebasePortal
    val canFullHistory = portal.canUse(AppServiceFeature.FULL_HISTORY)
    val canExport = portal.canUse(AppServiceFeature.EXCEL_EXPORT)
    val displayedHistory = remember(uiState.filteredHistory, canFullHistory) {
        if (canFullHistory) uiState.filteredHistory else uiState.filteredHistory.take(5)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!canFullHistory || !canExport) {
            item {
                BdsIceBluePanel(modifier = Modifier.widthIn(max = 680.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Omezený náhled historie bez registrace",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = BdsNavy
                            )
                            Text(
                                text = if (!canFullHistory) {
                                    "Zobrazuje se posledních 5 záznamů. Plnou historii a export odemknete registrací."
                                } else {
                                    "Export historie vyžaduje schválenou registraci."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        BdsPrimaryButton(
                            text = "Registrace",
                            onClick = onOpenRegistration,
                            icon = Icons.Filled.VerifiedUser,
                            modifier = Modifier.testTag("history_open_registration_button")
                        )
                    }
                }
            }
        }

        item {
            BdsCard(modifier = Modifier.widthIn(max = 680.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.history_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (canFullHistory) {
                                "Celkem záznamů skenování: ${uiState.history.size}"
                            } else {
                                "Náhled: ${displayedHistory.size} z ${uiState.history.size} záznamů"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (uiState.history.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (canFullHistory) {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            },
                            modifier = Modifier.testTag("clear_history_button")
                        ) {
                            IconButton(
                                onClick = {
                                    if (canFullHistory) showClearConfirm = true else onClearHistory()
                                }
                            ) {
                                Icon(
                                    imageVector = if (canFullHistory) Icons.Filled.DeleteSweep else Icons.Filled.Lock,
                                    contentDescription = "Vymazat historii",
                                    tint = if (canFullHistory) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                BdsSegmentedControl(
                    options = listOf(
                        HistoryFilter.ALL to stringResource(R.string.filter_all),
                        HistoryFilter.MATCHED to stringResource(R.string.filter_matched),
                        HistoryFilter.UNMATCHED to stringResource(R.string.filter_unmatched)
                    ),
                    selected = uiState.historyFilter,
                    onSelect = onFilterChange
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BdsGreenButton(
                        text = "Export (.xlsx)",
                        onClick = onExportHistoryXlsx,
                        icon = if (canExport) Icons.Filled.Download else Icons.Filled.Lock,
                        enabled = uiState.history.isNotEmpty() || !canExport,
                        locked = !canExport,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_history_xlsx_button")
                    )
                    BdsOutlinedActionButton(
                        text = "Export (.csv)",
                        onClick = onExportHistoryCsv,
                        icon = if (canExport) Icons.Filled.Download else Icons.Filled.Lock,
                        enabled = uiState.history.isNotEmpty() || !canExport,
                        locked = !canExport,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_history_csv_button")
                    )
                }
            }
        }

        if (displayedHistory.isEmpty()) {
            item {
                BdsCard(modifier = Modifier.widthIn(max = 680.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(42.dp)
                        )
                        Text(
                            text = stringResource(R.string.empty_history_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.empty_history_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(
                items = displayedHistory,
                key = { it.id }
            ) { item ->
                HistoryRow(
                    item = item,
                    onClick = { onHistoryItemClick(item) },
                    modifier = Modifier.widthIn(max = 680.dp)
                )
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Vymazat historii skenování?") },
            text = { Text("Tímto odstraníte všechny záznamy o naskenovaných čipech.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearHistory()
                        showClearConfirm = false
                    }
                ) {
                    Text("Vymazat", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Zrušit")
                }
            }
        )
    }
}

@Composable
private fun HistoryRow(
    item: ScanHistoryEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormat = remember { SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.forLanguageTag("cs-CZ")) }
    val badgeBg = if (item.isMatched) EmeraldSuccessBg else AmberWarningBg
    val badgeTint = if (item.isMatched) EmeraldSuccess else AmberWarning

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("history_row_${item.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (item.isMatched) {
                        Icons.Filled.CheckCircle
                    } else {
                        Icons.Filled.WarningAmber
                    },
                    contentDescription = null,
                    tint = badgeTint,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.matchedDisplayName ?: "Neznámý čip",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Číslo čipu: ${item.calculatedId}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${dateFormat.format(Date(item.timestamp))}  •  ${item.scanSource}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
