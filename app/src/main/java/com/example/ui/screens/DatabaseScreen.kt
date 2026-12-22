package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DoorFront
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.firebase.AppServiceFeature
import com.example.data.firebase.CipDocument
import com.example.data.firebase.ObyvatelDocument
import com.example.data.firebase.PortalConnectionStatus
import com.example.data.firebase.PristupoveDvereConfig
import com.example.ui.ChipDoorFilter
import com.example.ui.ChipStatusFilter
import com.example.ui.DatabaseViewMode
import com.example.ui.MainUiState
import com.example.ui.components.BdsCard
import com.example.ui.components.BdsGreenButton
import com.example.ui.components.BdsIceBluePanel
import com.example.ui.components.BdsOutlinedActionButton
import com.example.ui.components.BdsPrimaryButton
import com.example.ui.components.BdsSegmentedControl
import com.example.ui.components.ChipSyncStatusBadge
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.AmberWarningBg
import com.example.ui.theme.BdsExcelGreen
import com.example.ui.theme.BdsIceBlueBg
import com.example.ui.theme.BdsIceBlueBorder
import com.example.ui.theme.BdsNavy
import com.example.ui.theme.CoralError
import com.example.ui.theme.CoralErrorBg
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.EmeraldSuccessBg
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun DatabaseScreen(
    uiState: MainUiState,
    onSearchQueryChange: (String) -> Unit,
    onViewModeChange: (DatabaseViewMode) -> Unit,
    onCpFilterChange: (String) -> Unit,
    onChipStatusFilterChange: (ChipStatusFilter) -> Unit,
    onChipDoorFilterChange: (ChipDoorFilter) -> Unit,
    onImportExcelClick: () -> Unit,
    onOpenManualLookup: () -> Unit,
    onAddChipClick: () -> Unit,
    onChipClick: (CipDocument) -> Unit,
    onResidentClick: (ObyvatelDocument) -> Unit,
    onExportDatabaseXlsx: () -> Unit,
    onExportDatabaseCsv: () -> Unit,
    onSaveTemplateXlsx: () -> Unit,
    onReconnectPortal: () -> Unit,
    onGoogleSignInClick: () -> Unit,
    onSwitchGoogleAccount: () -> Unit,
    onOpenRegistration: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showExportMenu by remember { mutableStateOf(false) }
    var showDoorFilterDialog by remember { mutableStateOf(false) }
    val portal = uiState.firebasePortal
    val portalDb = uiState.portalDb
    val canImport = portal.canUse(AppServiceFeature.EXCEL_IMPORT)
    val canExport = portal.canUse(AppServiceFeature.EXCEL_EXPORT)
    val canEditDb = portal.canUse(AppServiceFeature.DATABASE_EDIT)
    val canManualLookup = portal.canUse(AppServiceFeature.MANUAL_LOOKUP)
    val hasRestrictions = !canImport || !canExport || !canEditDb || !canManualLookup

    val cpFilterOptions = remember(uiState.databaseViewMode, portalDb.obyvatele, portalDb.cipy) {
        val dynamicCps = if (uiState.databaseViewMode == DatabaseViewMode.RESIDENTS) {
            portalDb.obyvatele.map { it.cp }
        } else {
            portalDb.cipy.map { it.cp }
        }.filter { it.isNotBlank() }.distinct().sorted()
        val defaults = if (uiState.databaseViewMode == DatabaseViewMode.RESIDENTS) {
            listOf("854", "855", "856", "857", "858")
        } else {
            listOf("854", "855", "856", "857", "858", "UNI")
        }
        listOf("Vše") + (dynamicCps + defaults).distinct()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Live Firestore connection banner when auth required or error
        if (portalDb.connectionStatus == PortalConnectionStatus.AUTH_REQUIRED ||
            portalDb.connectionStatus == PortalConnectionStatus.ERROR
        ) {
            val isPermissionDenied =
                portalDb.errorMessage?.contains("PERMISSION_DENIED", ignoreCase = true) == true
            val signedInEmail = portal.googleEmail.ifBlank {
                portal.myRegistration?.email.orEmpty()
            }
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = CoralErrorBg,
                    border = BorderStroke(1.dp, CoralError.copy(alpha = 0.4f)),
                    modifier = Modifier.widthIn(max = 680.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.CloudOff,
                                contentDescription = null,
                                tint = CoralError
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    portalDb.connectionStatus == PortalConnectionStatus.AUTH_REQUIRED ->
                                        "Databáze ${portalDb.projectId} vyžaduje přihlášení"
                                    isPermissionDenied && portal.isSignedIn ->
                                        "Přístup k databázi BDS Portál zamítnut"
                                    else ->
                                        "Chyba připojení k databázi ${portalDb.projectId}"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = CoralError
                            )
                        }
                        Text(
                            text = when {
                                portalDb.connectionStatus == PortalConnectionStatus.AUTH_REQUIRED ->
                                    "Sdílená databáze ${portalDb.databaseName} (projekt ${portalDb.projectId}) vyžaduje přihlášení Google účtem. Po přihlášení se kolekce cipy a obyvatele načtou automaticky."
                                isPermissionDenied && portal.isSignedIn ->
                                    buildString {
                                        append("Přihlášený Google účet")
                                        if (signedInEmail.isNotBlank()) append(" ($signedInEmail)")
                                        append(" nemá oprávnění číst sdílenou databázi webového BDS Portálu (${portalDb.databaseName}).\n\n")
                                        append("Schválení v mobilních Službách nestačí – stejný Google účet musí být schválen také přímo ve webovém BDS Portálu (Správa uživatelů). Po schválení klepněte na Znovu připojit.")
                                    }
                                else ->
                                    buildString {
                                        append(portalDb.errorMessage ?: "Nepodařilo se načíst data z Cloud Firestore.")
                                        if (!portalDb.cipyError.isNullOrBlank()) append("\n• cipy: ${portalDb.cipyError}")
                                        if (!portalDb.obyvateleError.isNullOrBlank()) append("\n• obyvatele: ${portalDb.obyvateleError}")
                                    }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BdsOutlinedActionButton(
                                text = "Znovu připojit",
                                onClick = onReconnectPortal,
                                icon = Icons.Filled.Refresh,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("database_reconnect_portal_button")
                            )
                            if (!portal.isSignedIn) {
                                BdsPrimaryButton(
                                    text = "Přihlásit Googlem",
                                    onClick = onGoogleSignInClick,
                                    icon = Icons.Filled.VerifiedUser,
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .testTag("database_google_sign_in_button")
                                )
                            } else if (isPermissionDenied) {
                                BdsPrimaryButton(
                                    text = "Přepnout účet",
                                    onClick = onSwitchGoogleAccount,
                                    icon = Icons.Filled.VerifiedUser,
                                    modifier = Modifier
                                        .weight(1.1f)
                                        .testTag("database_switch_google_account_button")
                                )
                            }
                        }
                    }
                }
            }
        }

        if (hasRestrictions) {
            item {
                BdsIceBluePanel(modifier = Modifier.widthIn(max = 680.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Část funkcí databáze je bez registrace omezena",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = BdsNavy
                            )
                            Text(
                                text = "Databázi obyvatel a čipů můžete prohlížet. Úpravy, import a export odemknete registrací.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        BdsPrimaryButton(
                            text = "Registrace",
                            onClick = onOpenRegistration,
                            icon = Icons.Filled.VerifiedUser,
                            modifier = Modifier.testTag("db_open_registration_button")
                        )
                    }
                }
            }
        }

        // Header, View Mode, Actions, Search & Filters Card
        item {
            BdsCard(modifier = Modifier.widthIn(max = 680.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.database_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${uiState.residentCount} bytů / obyvatel • ${uiState.chipCount} čipů (${portalDb.projectId})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "DB: ${portalDb.databaseName}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val statusBadgeBg = when {
                        portalDb.hasPendingWrites -> BdsIceBlueBg
                        portalDb.isOfflineMode -> AmberWarningBg
                        portalDb.connectionStatus == PortalConnectionStatus.CONNECTED -> EmeraldSuccessBg
                        else -> AmberWarningBg
                    }
                    val statusBadgeFg = when {
                        portalDb.hasPendingWrites -> BdsNavy
                        portalDb.isOfflineMode -> AmberWarning
                        portalDb.connectionStatus == PortalConnectionStatus.CONNECTED -> EmeraldSuccess
                        else -> AmberWarning
                    }
                    val statusBadgeIcon = when {
                        portalDb.hasPendingWrites -> Icons.Filled.CloudUpload
                        portalDb.isOfflineMode -> Icons.Filled.CloudOff
                        else -> Icons.Filled.CloudDone
                    }
                    val statusBadgeText = when {
                        portalDb.hasPendingWrites -> "Čeká na odeslání"
                        portalDb.isOfflineMode -> "Offline (cache)"
                        portalDb.connectionStatus == PortalConnectionStatus.CONNECTED -> "Live"
                        else -> portalDb.connectionStatus.labelCs
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = statusBadgeBg,
                        modifier = Modifier.clickable(onClick = onReconnectPortal)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = statusBadgeIcon,
                                contentDescription = "Stav Firestore",
                                tint = if (portalDb.connectionStatus == PortalConnectionStatus.CONNECTED &&
                                    !portalDb.isOfflineMode &&
                                    !portalDb.hasPendingWrites
                                ) {
                                    BdsExcelGreen
                                } else {
                                    statusBadgeFg
                                },
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = statusBadgeText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = statusBadgeFg
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                BdsSegmentedControl(
                    options = listOf(
                        DatabaseViewMode.RESIDENTS to DatabaseViewMode.RESIDENTS.labelCs,
                        DatabaseViewMode.CHIPS to DatabaseViewMode.CHIPS.labelCs
                    ),
                    selected = uiState.databaseViewMode,
                    onSelect = onViewModeChange
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BdsPrimaryButton(
                        text = stringResource(R.string.action_add_chip),
                        onClick = onAddChipClick,
                        icon = if (canEditDb) Icons.Filled.Add else Icons.Filled.Lock,
                        locked = !canEditDb,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_chip_button")
                    )
                    BdsOutlinedActionButton(
                        text = stringResource(R.string.action_manual_lookup),
                        onClick = onOpenManualLookup,
                        icon = if (canManualLookup) Icons.Filled.Search else Icons.Filled.Lock,
                        locked = !canManualLookup,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("manual_lookup_button")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BdsGreenButton(
                        text = stringResource(R.string.action_import_excel),
                        onClick = onImportExcelClick,
                        icon = if (canImport) Icons.Filled.FileOpen else Icons.Filled.Lock,
                        locked = !canImport,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("db_import_excel_button")
                    )

                    Box(modifier = Modifier.weight(1f)) {
                        BdsOutlinedActionButton(
                            text = stringResource(R.string.action_export_data),
                            onClick = {
                                if (canExport) showExportMenu = true else onExportDatabaseXlsx()
                            },
                            icon = if (canExport) Icons.Filled.Download else Icons.Filled.Lock,
                            locked = !canExport,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("db_export_button")
                        )
                        DropdownMenu(
                            expanded = showExportMenu,
                            onDismissRequest = { showExportMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Exportovat čipy (.xlsx)") },
                                onClick = {
                                    showExportMenu = false
                                    onExportDatabaseXlsx()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Exportovat čipy (.csv)") },
                                onClick = {
                                    showExportMenu = false
                                    onExportDatabaseCsv()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Uložit šablonu pro cipy (.xlsx)") },
                                onClick = {
                                    showExportMenu = false
                                    onSaveTemplateXlsx()
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text(
                            if (uiState.databaseViewMode == DatabaseViewMode.RESIDENTS) {
                                "Hledat jméno obyvatele, byt, č.p. nebo telefon…"
                            } else {
                                "Hledat kartaCislo, byt, obyvatele nebo označení…"
                            }
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Vymazat hledání")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_chips_input")
                )

                Spacer(modifier = Modifier.height(8.dp))

                // CP (entrance) filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    cpFilterOptions.forEach { cpOption ->
                        FilterChip(
                            selected = uiState.cpFilter.equals(cpOption, ignoreCase = true),
                            onClick = { onCpFilterChange(cpOption) },
                            label = {
                                Text(
                                    if (cpOption == "Vše" || cpOption == "UNI") cpOption else "č.p. $cpOption"
                                )
                            }
                        )
                    }
                }

                if (uiState.databaseViewMode == DatabaseViewMode.CHIPS) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ChipStatusFilter.entries.forEach { statusOption ->
                            FilterChip(
                                selected = uiState.chipStatusFilter == statusOption,
                                onClick = { onChipStatusFilterChange(statusOption) },
                                label = { Text(statusOption.labelCs) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val doorFilter = uiState.chipDoorFilter
                        val selectedDoorObj = (doorFilter as? ChipDoorFilter.SpecificDoor)
                            ?.let { portalDb.pristupoveDvereConfig.dvereById[it.doorId] }
                        FilterChip(
                            selected = doorFilter is ChipDoorFilter.AllDoors,
                            onClick = { onChipDoorFilterChange(ChipDoorFilter.AllDoors) },
                            label = { Text("Všechny dveře") },
                            modifier = Modifier.testTag("door_filter_all")
                        )
                        FilterChip(
                            selected = doorFilter is ChipDoorFilter.ExtendedAccessOnly,
                            onClick = { onChipDoorFilterChange(ChipDoorFilter.ExtendedAccessOnly) },
                            label = { Text("Rozšířený přístup (jiný vchod)") },
                            modifier = Modifier.testTag("door_filter_extended")
                        )
                        FilterChip(
                            selected = doorFilter is ChipDoorFilter.SpecificDoor,
                            onClick = { showDoorFilterDialog = true },
                            label = {
                                Text(
                                    if (doorFilter is ChipDoorFilter.SpecificDoor) {
                                        "Dveře: ${selectedDoorObj?.displayShort ?: doorFilter.doorId}"
                                    } else {
                                        "Konkrétní dveře…"
                                    }
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.DoorFront,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("door_filter_specific")
                        )
                    }
                }
            }
        }

        if (uiState.databaseViewMode == DatabaseViewMode.RESIDENTS) {
            if (uiState.filteredObyvatele.isEmpty()) {
                item {
                    EmptyPortalListCard(
                        title = when {
                            portalDb.connectionStatus == PortalConnectionStatus.AUTH_REQUIRED ->
                                "Čeká se na přihlášení Google účtem"
                            portalDb.connectionStatus == PortalConnectionStatus.ERROR ->
                                "Nepodařilo se načíst kolekci obyvatele"
                            uiState.searchQuery.isBlank() && uiState.cpFilter == "Vše" ->
                                "Žádní obyvatelé v kolekci obyvatele"
                            else -> "Žádné výsledky vyhledávání"
                        },
                        description = when {
                            portalDb.connectionStatus == PortalConnectionStatus.CONNECTING ->
                                "Načítám data z Cloud Firestore (${portalDb.projectId})…"
                            portalDb.connectionStatus == PortalConnectionStatus.AUTH_REQUIRED ->
                                "Přihlaste se přes Google nahoře, aby šlo načíst kolekci obyvatele z projektu ${portalDb.projectId}."
                            portalDb.connectionStatus == PortalConnectionStatus.ERROR ->
                                portalDb.obyvateleError ?: portalDb.errorMessage ?: "Zkontrolujte oprávnění ve Firebase Console."
                            uiState.searchQuery.isBlank() && uiState.cpFilter == "Vše" ->
                                "Připojeno k ${portalDb.projectId} (databáze ${portalDb.databaseName}), kolekce obyvatele vrátila 0 dokumentů."
                            else -> "Upravte hledaný výraz nebo filtr vchodu."
                        }
                    )
                }
            } else {
                items(
                    items = uiState.filteredObyvatele,
                    key = { it.bytId }
                ) { ob ->
                    val activeCount = portalDb.activeChipsByBytId[ob.bytId]?.size ?: 0
                    ObyvatelDatabaseRow(
                        obyvatel = ob,
                        activeChipsCount = activeCount,
                        onClick = { onResidentClick(ob) },
                        modifier = Modifier.widthIn(max = 680.dp)
                    )
                }
            }
        } else {
            if (uiState.filteredCipy.isEmpty()) {
                item {
                    EmptyPortalListCard(
                        title = if (uiState.searchQuery.isBlank() && uiState.cpFilter == "Vše") {
                            stringResource(R.string.empty_database_title)
                        } else {
                            "Žádné čipy neodpovídají filtru"
                        },
                        description = if (portalDb.connectionStatus == PortalConnectionStatus.CONNECTING) {
                            "Načítám čipy z Cloud Firestore (${portalDb.projectId})…"
                        } else {
                            stringResource(R.string.empty_database_desc)
                        }
                    )
                }
            } else {
                items(
                    items = uiState.filteredCipy,
                    key = { it.kartaCislo }
                ) { cip ->
                    val linkedResident = cip.bytId?.let { portalDb.obyvateleById[it] }
                    CipDatabaseRow(
                        cip = cip,
                        linkedResident = linkedResident,
                        doorConfig = portalDb.pristupoveDvereConfig,
                        hasPendingWrites = portalDb.pendingChipIds.contains(cip.kartaCislo),
                        onClick = { onChipClick(cip) },
                        modifier = Modifier.widthIn(max = 680.dp)
                    )
                }
            }
        }
    }

    if (showDoorFilterDialog) {
        val controllerGroups = remember(portalDb.pristupoveDvereConfig) {
            portalDb.pristupoveDvereConfig.groupedDoorsByController()
        }
        val currentSpecificId = (uiState.chipDoorFilter as? ChipDoorFilter.SpecificDoor)?.doorId
        AlertDialog(
            onDismissRequest = { showDoorFilterDialog = false },
            title = {
                Text(
                    text = "Filtrovat podle dveří",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    controllerGroups.forEach { (controller, doors) ->
                        if (doors.isEmpty()) return@forEach
                        Text(
                            text = controller.nazev,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = BdsNavy,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        doors.forEach { door ->
                            val isSelected = currentSpecificId == door.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        onChipDoorFilterChange(ChipDoorFilter.SpecificDoor(door.id))
                                        showDoorFilterDialog = false
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = {
                                        onChipDoorFilterChange(ChipDoorFilter.SpecificDoor(door.id))
                                        showDoorFilterDialog = false
                                    }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = door.nazev,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = door.displayShort,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onChipDoorFilterChange(ChipDoorFilter.AllDoors)
                        showDoorFilterDialog = false
                    }
                ) {
                    Text("Všechny dveře")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDoorFilterDialog = false }) {
                    Text("Zavřít")
                }
            }
        )
    }
}

@Composable
private fun EmptyPortalListCard(
    title: String,
    description: String
) {
    BdsCard(modifier = Modifier.widthIn(max = 680.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Apartment,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ObyvatelDatabaseRow(
    obyvatel: ObyvatelDocument,
    activeChipsCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("obyvatel_row_${obyvatel.bytId}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = obyvatel.cpAndProstorLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = BdsNavy,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = obyvatel.uzivatel.ifBlank { "Neobsazeno / bez jména" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (activeChipsCount > 0) EmeraldSuccessBg else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (activeChipsCount > 0) {
                            EmeraldSuccess.copy(alpha = 0.35f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Nfc,
                            contentDescription = null,
                            tint = if (activeChipsCount > 0) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Aktivní: $activeChipsCount",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (activeChipsCount > 0) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (obyvatel.vztah.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = BdsIceBlueBg,
                        border = BorderStroke(1.dp, BdsIceBlueBorder)
                    ) {
                        Text(
                            text = obyvatel.vztah,
                            style = MaterialTheme.typography.labelSmall,
                            color = BdsNavy,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (obyvatel.telefon.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = null,
                            tint = EmeraldSuccess,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = obyvatel.telefon,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CipDatabaseRow(
    cip: CipDocument,
    linkedResident: ObyvatelDocument?,
    doorConfig: PristupoveDvereConfig,
    hasPendingWrites: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val doorAccess = remember(cip.kartaCislo, cip.povoleneDvere, cip.cp, cip.kategorie, doorConfig) {
        doorConfig.resolveChipDoorAccess(cip)
    }
    val statusBg = if (cip.aktivni) EmeraldSuccessBg else CoralErrorBg
    val statusFg = if (cip.aktivni) EmeraldSuccess else CoralError
    val titleText = when {
        linkedResident != null -> "${linkedResident.cpAndProstorLabel} • ${linkedResident.uzivatel}"
        cip.puvodniOznaceni.isNotBlank() -> cip.puvodniOznaceni
        else -> "Čip ${cip.kartaCislo}"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("chip_row_${cip.kartaCislo}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Vchod ${cip.cp} • ${cip.resolvedKategorie.labelCs}" +
                            (cip.puvodniOznaceni.takeIf { it.isNotBlank() && linkedResident != null }
                                ?.let { " • $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = BdsIceBlueBg,
                        border = BorderStroke(1.dp, BdsIceBlueBorder)
                    ) {
                        Text(
                            text = cip.kartaCislo,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = BdsNavy,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = statusBg
                    ) {
                        Text(
                            text = if (cip.aktivni) "AKTIVNÍ" else "DEAKTIVOVÁN",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = statusFg,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            val revStatus = cip.revisionStatus
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = when {
                        doorAccess.hasExtendedAccess -> AmberWarningBg
                        doorAccess.effectiveDoorIds.isEmpty() -> CoralErrorBg
                        else -> BdsIceBlueBg
                    },
                    border = BorderStroke(
                        1.dp,
                        when {
                            doorAccess.hasExtendedAccess -> AmberWarning.copy(alpha = 0.55f)
                            doorAccess.effectiveDoorIds.isEmpty() -> CoralError.copy(alpha = 0.4f)
                            else -> BdsIceBlueBorder
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DoorFront,
                            contentDescription = null,
                            tint = when {
                                doorAccess.hasExtendedAccess -> AmberWarning
                                doorAccess.effectiveDoorIds.isEmpty() -> CoralError
                                else -> BdsNavy
                            },
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = doorAccess.compactLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                doorAccess.hasExtendedAccess -> AmberWarning
                                doorAccess.effectiveDoorIds.isEmpty() -> CoralError
                                else -> BdsNavy
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (doorAccess.hasExtendedAccess && doorAccess.extendedBadgeLabel != null) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = AmberWarningBg,
                        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = "Rozšířený přístup (${doorAccess.extendedBadgeLabel})",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = AmberWarning,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (hasPendingWrites) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = BdsIceBlueBg,
                        border = BorderStroke(1.dp, BdsNavy.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "Čeká na odeslání do cloudu",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = BdsNavy,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                when (revStatus) {
                    com.example.data.firebase.CipRevisionStatus.PENDING_REVISION -> {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = AmberWarningBg
                        ) {
                            Text(
                                text = "Čeká na revizi",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = AmberWarning,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    com.example.data.firebase.CipRevisionStatus.VERIFIED -> {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = EmeraldSuccessBg
                        ) {
                            Text(
                                text = "Ověřeno",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldSuccess,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    com.example.data.firebase.CipRevisionStatus.NO_REVISION -> Unit
                }
                ChipSyncStatusBadge(status = cip.resolvedSyncStatus)
                if (cip.poznamka.isNotBlank()) {
                    Text(
                        text = cip.poznamka,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
