package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoorFront
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.firebase.CipDocument
import com.example.data.firebase.ObyvatelDocument
import com.example.data.firebase.PristupoveDvereConfig
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.AmberWarningBg
import com.example.ui.theme.BdsIceBlueBg
import com.example.ui.theme.BdsIceBlueBorder
import com.example.ui.theme.BdsNavy
import com.example.ui.theme.CoralError
import com.example.ui.theme.CoralErrorBg
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.EmeraldSuccessBg
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoorAccessDialog(
    cip: CipDocument,
    obyvatel: ObyvatelDocument?,
    config: PristupoveDvereConfig,
    isActivating: Boolean = false,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val initialSummary = remember(cip.kartaCislo, cip.povoleneDvere, cip.cp, cip.kategorie, cip.aktivni, config) {
        config.resolveChipDoorAccess(cip)
    }
    val defaultActivationDoors = remember(config, cip.cp, cip.kategorie) {
        config.resolveDefaultDoorIds(cip.cp, cip.kategorie)
    }
    var selectedIds by remember(cip.kartaCislo, cip.povoleneDvere, isActivating, config) {
        val initial = if (isActivating && initialSummary.effectiveDoorIds.isEmpty()) {
            defaultActivationDoors
        } else {
            initialSummary.effectiveDoorIds
        }
        mutableStateOf(initial.toSet())
    }
    val controllerGroups = remember(config) { config.groupedDoorsByController() }
    val allActiveIds = remember(config) {
        config.activeDoors.map { it.id }.take(CipDocument.MAX_ALLOWED_DOORS)
    }
    val homeActiveIds = remember(config, cip.cp) {
        config.activeDoorIdsForCp(cip.cp)
    }
    val isServiceOrUni = remember(config, cip) { config.isServiceOrUniChip(cip) }
    val knownDoorIds = remember(config) { config.dvere.map { it.id }.toSet() }
    val unknownSelectedIds = remember(selectedIds, knownDoorIds) {
        selectedIds.filter { it !in knownDoorIds }
    }
    val selectedExtraCps = remember(selectedIds, config, cip.cp, isServiceOrUni) {
        if (isServiceOrUni) {
            emptyList()
        } else {
            val doorsById = config.dvereById
            selectedIds.mapNotNull { doorsById[it]?.cp?.trim() }
                .filter { it.isNotEmpty() && !it.equals(cip.cp.trim(), ignoreCase = true) }
                .distinct()
        }
    }
    val limitReached = selectedIds.size >= CipDocument.MAX_ALLOWED_DOORS

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .testTag("door_access_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 720.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BdsIceBlueBg)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.DoorFront,
                        contentDescription = null,
                        tint = BdsNavy,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isActivating) "Aktivovat čip – výběr dveří" else "Přístupy ke dveřím",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = BdsNavy
                        )
                        val subtitle = buildString {
                            append("Čip ${cip.kartaCislo}")
                            if (cip.cp.isNotBlank()) {
                                append(" • Domovský vchod: ${cip.cp}")
                            }
                            if (obyvatel != null && obyvatel.uzivatel.isNotBlank()) {
                                append(" • ${obyvatel.uzivatel}")
                            }
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("door_access_close_icon")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Zavřít",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Selection summary strip
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selectedExtraCps.isNotEmpty()) AmberWarningBg else BdsIceBlueBg.copy(alpha = 0.65f),
                        border = BorderStroke(
                            1.dp,
                            if (selectedExtraCps.isNotEmpty()) AmberWarning.copy(alpha = 0.55f) else BdsIceBlueBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Vybráno dveří: ${selectedIds.size} / ${CipDocument.MAX_ALLOWED_DOORS}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selectedExtraCps.isNotEmpty()) AmberWarning else BdsNavy
                                )
                                Text(
                                    text = when {
                                        isActivating && selectedIds.isEmpty() ->
                                            "Aktivní čip musí mít povoleny alespoň jedny dveře. Vyberte dveře níže."
                                        selectedIds.isEmpty() ->
                                            "Uložení s 0 dveřmi automaticky deaktivuje čip (aktivni = false, puvodniOznaceni = \"deaktivován\"). Přiřazení k bytu a vchodu zůstane zachováno."
                                        isActivating ->
                                            "Předvybrány výchozí dveře. Po uložení se čip aktivuje."
                                        selectedExtraCps.isNotEmpty() ->
                                            "Rozšířený přístup mimo domovský vchod (+ č.p. ${selectedExtraCps.joinToString(", ")})"
                                        cip.povoleneDvere == null ->
                                            if (isServiceOrUni) {
                                                "Aktuálně výchozí režim pro servis / UNI (všechny aktivní dveře)."
                                            } else {
                                                "Aktuálně výchozí režim dle domovského vchodu č.p. ${cip.cp}."
                                            }
                                        else ->
                                            "Vlastní nastavení povolených dveří."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selectedIds.isEmpty()) CoralError else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    if (selectedIds.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = CoralErrorBg,
                            border = BorderStroke(1.dp, CoralError.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("door_access_empty_warning")
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.WarningAmber,
                                    contentDescription = null,
                                    tint = CoralError,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isActivating) {
                                        "Aktivní čip musí mít povoleny alespoň jedny dveře. Aktivaci bez dveří nelze uložit."
                                    } else {
                                        "Uložení s 0 dveřmi automaticky nastaví čip jako deaktivovaný (aktivni = false, puvodniOznaceni = \"deaktivován\", povoleneDvere = [])."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CoralError
                                )
                            }
                        }
                    }

                    if (limitReached) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = CoralErrorBg,
                            border = BorderStroke(1.dp, CoralError.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.WarningAmber,
                                    contentDescription = null,
                                    tint = CoralError,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Byl dosažen maximální limit ${CipDocument.MAX_ALLOWED_DOORS} povolených dveří na jeden čip.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CoralError
                                )
                            }
                        }
                    }

                    if (!config.isLoadedFromFirestore) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Používám výchozí sadu 5 kontrolérů a 10 dveří (854–858), protože konfigurace zatím není ve Firestore.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Quick presets
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isServiceOrUni && homeActiveIds.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { selectedIds = homeActiveIds.toSet() },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, BdsNavy.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("door_preset_home_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Home,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = BdsNavy
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Jen domovský vchod", color = BdsNavy, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        OutlinedButton(
                            onClick = { selectedIds = allActiveIds.toSet() },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("door_preset_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SelectAll,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = EmeraldSuccess
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Všechny dveře", color = EmeraldSuccess, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = { selectedIds = emptySet() },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CoralError.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("door_preset_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteSweep,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = CoralError
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Vymazat vše", color = CoralError, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    // Controller cards
                    controllerGroups.forEach { (controller, doors) ->
                        if (doors.isEmpty()) return@forEach
                        val isHomeController = !isServiceOrUni &&
                            controller.cp.equals(cip.cp.trim(), ignoreCase = true)
                        val hasExtendedSelectionInGroup = !isServiceOrUni &&
                            doors.any { it.id in selectedIds && !it.cp.equals(cip.cp.trim(), ignoreCase = true) }
                        val allDoorsInGroupSelected = doors.all { it.id in selectedIds }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                width = if (hasExtendedSelectionInGroup) 1.5.dp else 1.dp,
                                color = when {
                                    hasExtendedSelectionInGroup -> AmberWarning.copy(alpha = 0.7f)
                                    isHomeController -> BdsNavy.copy(alpha = 0.45f)
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("door_controller_card_${controller.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = controller.nazev,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BdsNavy
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(top = 2.dp)
                                        ) {
                                            if (controller.cp.isNotBlank()) {
                                                Text(
                                                    text = "č.p. ${controller.cp}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (isHomeController) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = EmeraldSuccessBg
                                                ) {
                                                    Text(
                                                        text = "Domovský vchod",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = EmeraldSuccess,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            } else if (hasExtendedSelectionInGroup) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = AmberWarningBg
                                                ) {
                                                    Text(
                                                        text = "Rozšířený přístup",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = AmberWarning,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        if (!controller.poznamka.isNullOrBlank()) {
                                            Text(
                                                text = controller.poznamka,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(top = 2.dp)
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = {
                                            selectedIds = if (allDoorsInGroupSelected) {
                                                selectedIds - doors.map { it.id }.toSet()
                                            } else {
                                                val additions = doors.map { it.id }.filter { it !in selectedIds }
                                                val remaining = (CipDocument.MAX_ALLOWED_DOORS - selectedIds.size).coerceAtLeast(0)
                                                selectedIds + additions.take(remaining)
                                            }
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("door_toggle_controller_${controller.id}")
                                    ) {
                                        Text(
                                            text = if (allDoorsInGroupSelected) "Odebrat vchod" else "Celý vchod",
                                            fontWeight = FontWeight.SemiBold,
                                            color = BdsNavy
                                        )
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                doors.forEach { door ->
                                    val isChecked = door.id in selectedIds
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clickable {
                                                selectedIds = if (isChecked) {
                                                    selectedIds - door.id
                                                } else if (selectedIds.size < CipDocument.MAX_ALLOWED_DOORS) {
                                                    selectedIds + door.id
                                                } else {
                                                    selectedIds
                                                }
                                            }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                            .testTag("door_checkbox_row_${door.id}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { checked ->
                                                selectedIds = if (!checked) {
                                                    selectedIds - door.id
                                                } else if (selectedIds.size < CipDocument.MAX_ALLOWED_DOORS) {
                                                    selectedIds + door.id
                                                } else {
                                                    selectedIds
                                                }
                                            }
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = door.nazev,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isChecked) FontWeight.SemiBold else FontWeight.Normal,
                                                color = if (door.aktivni) {
                                                    MaterialTheme.colorScheme.onSurface
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                            Text(
                                                text = "ID: ${door.id}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        if (!door.aktivni) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = CoralErrorBg
                                            ) {
                                                Text(
                                                    text = "Neaktivní",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = CoralError,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(4.dp))
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isChecked) BdsIceBlueBg else MaterialTheme.colorScheme.surfaceVariant,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isChecked) BdsIceBlueBorder else MaterialTheme.colorScheme.outlineVariant
                                            )
                                        ) {
                                            Text(
                                                text = door.displayShort,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isChecked) BdsNavy else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Orphan / unknown door IDs saved on the chip that no longer appear in config
                    if (unknownSelectedIds.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AmberWarningBg,
                            border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Neznámé / dříve odebrané dveře na čipu",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = AmberWarning
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    unknownSelectedIds.forEach { unknownId ->
                                        OutlinedButton(
                                            onClick = { selectedIds = selectedIds - unknownId },
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, AmberWarning),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text(
                                                text = "$unknownId ×",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = AmberWarning
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("door_access_cancel_button")
                    ) {
                        Text("Zrušit")
                    }
                    val saveBlocked = isActivating && selectedIds.isEmpty()
                    val willAutoDeactivate = !isActivating && selectedIds.isEmpty()
                    Button(
                        onClick = {
                            onSave(selectedIds.toList().take(CipDocument.MAX_ALLOWED_DOORS))
                            onDismiss()
                        },
                        enabled = !saveBlocked,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (willAutoDeactivate) CoralError else BdsNavy,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .heightIn(min = 48.dp)
                            .testTag("door_access_save_button")
                    ) {
                        Icon(
                            imageVector = if (willAutoDeactivate) Icons.Filled.WarningAmber else Icons.Filled.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                isActivating -> "Aktivovat čip"
                                willAutoDeactivate -> "Uložit a deaktivovat"
                                else -> "Uložit přístupy"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
