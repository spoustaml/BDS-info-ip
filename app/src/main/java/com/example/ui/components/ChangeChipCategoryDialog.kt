package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.firebase.CipDocument
import com.example.data.firebase.CipKategorie
import com.example.data.firebase.ObyvatelDocument
import com.example.data.firebase.resolveApartmentDesignation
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

private val SERVIS_PRESETS = listOf("ÚKLID", "SERVIS", "SPRÁVCE", "TECHNIK")
private val OSTATNI_CP_OPTIONS = listOf("UNI", "854", "855", "856", "857", "858")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChangeChipCategoryDialog(
    cip: CipDocument,
    obyvatele: List<ObyvatelDocument>,
    onConfirm: (
        targetKategorie: CipKategorie,
        selectedObyvatel: ObyvatelDocument?,
        customCp: String,
        customDesignation: String,
        customAktivni: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedCategory by remember(cip.kartaCislo) {
        mutableStateOf(cip.resolvedKategorie)
    }

    val initialResident = remember(cip.bytId, obyvatele) {
        cip.bytId?.let { id -> obyvatele.firstOrNull { it.bytId == id } }
    }
    var selectedResident by remember(cip.kartaCislo, initialResident) {
        mutableStateOf(initialResident)
    }
    var residentSearch by remember(cip.kartaCislo) { mutableStateOf("") }
    var filterByCategoryUnitType by remember(cip.kartaCislo) { mutableStateOf(true) }

    var servisDesignation by remember(cip.kartaCislo) {
        mutableStateOf(
            if (cip.resolvedKategorie == CipKategorie.SERVIS && cip.puvodniOznaceni.isNotBlank()) {
                cip.puvodniOznaceni
            } else {
                "SERVIS"
            }
        )
    }

    var apartmentDesignation by remember(cip.kartaCislo, initialResident) {
        mutableStateOf(
            initialResident?.let { resolveApartmentDesignation(it, it.bytId) }
                ?: cip.puvodniOznaceni
        )
    }

    var ostatniCp by remember(cip.kartaCislo) {
        mutableStateOf(cip.cp.ifBlank { "UNI" })
    }
    var ostatniDesignation by remember(cip.kartaCislo) {
        mutableStateOf(
            if (cip.resolvedKategorie == CipKategorie.OSTATNI) cip.puvodniOznaceni else ""
        )
    }
    var ostatniAktivni by remember(cip.kartaCislo) {
        mutableStateOf(cip.aktivni)
    }

    val requiresResident = selectedCategory == CipKategorie.BYT || selectedCategory == CipKategorie.NEBYT
    val canConfirm = when (selectedCategory) {
        CipKategorie.BYT, CipKategorie.NEBYT -> selectedResident != null
        CipKategorie.SERVIS -> servisDesignation.trim().isNotEmpty()
        CipKategorie.REZERVA -> true
        CipKategorie.OSTATNI -> true
    }

    val previewBytId = when (selectedCategory) {
        CipKategorie.BYT, CipKategorie.NEBYT -> selectedResident?.bytId ?: "—"
        CipKategorie.REZERVA, CipKategorie.SERVIS, CipKategorie.OSTATNI -> "null (bez bytu)"
    }
    val previewCp = when (selectedCategory) {
        CipKategorie.BYT, CipKategorie.NEBYT -> selectedResident?.cp?.ifBlank { "UNI" } ?: "—"
        CipKategorie.SERVIS -> "UNI"
        CipKategorie.REZERVA -> cip.cp.ifBlank { "UNI" }
        CipKategorie.OSTATNI -> ostatniCp.ifBlank { "UNI" }
    }
    val previewAktivni = when (selectedCategory) {
        CipKategorie.REZERVA -> false
        CipKategorie.SERVIS, CipKategorie.BYT, CipKategorie.NEBYT -> true
        CipKategorie.OSTATNI -> ostatniAktivni
    }
    val previewOznaceni = when (selectedCategory) {
        CipKategorie.REZERVA -> if (cip.systemId > 0L) cip.systemId.toString() else ""
        CipKategorie.SERVIS -> servisDesignation.trim()
        CipKategorie.BYT, CipKategorie.NEBYT -> {
            val res = selectedResident
            apartmentDesignation.trim().ifEmpty {
                if (res != null) resolveApartmentDesignation(res, res.bytId) else "—"
            }
        }
        CipKategorie.OSTATNI -> ostatniDesignation.trim()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("change_chip_category_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 700.dp)
            ) {
                // Header
                Surface(
                    color = BdsIceBlueBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AdminPanelSettings,
                            contentDescription = null,
                            tint = BdsNavy,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Změnit kategorii čipu",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = BdsNavy
                            )
                            Text(
                                text = "Čip ${cip.kartaCislo} • aktuálně ${cip.resolvedKategorie.labelCs}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Vyberte novou kategorii",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CipKategorie.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat.labelCs) },
                                modifier = Modifier.testTag("category_option_${cat.rawValue}")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    when (selectedCategory) {
                        CipKategorie.REZERVA -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AmberWarningBg.copy(alpha = 0.7f),
                                border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.Inventory2,
                                            contentDescription = null,
                                            tint = AmberWarning,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Přesun do rezervy",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = AmberWarning
                                        )
                                    }
                                    Text(
                                        text = "Čip bude odpojen od bytu (bytId = null), označen jako DEAKTIVOVÁN (aktivni = false)" +
                                            if (cip.systemId > 0L) {
                                                " a původní označení se nastaví na číslo systémového slotu (${cip.systemId})."
                                            } else {
                                                " a původní označení se vyprázdní (čip nemá vyplněné systemId)."
                                            },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        CipKategorie.SERVIS -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = BdsIceBlueBg.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, BdsIceBlueBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.Build,
                                            contentDescription = null,
                                            tint = BdsNavy,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Servisní / UNI čip",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BdsNavy
                                        )
                                    }
                                    Text(
                                        text = "Automaticky nastaví bytId = null, cp = \"UNI\" a aktivni = true. Zadejte popis označení čipu:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        SERVIS_PRESETS.forEach { preset ->
                                            FilterChip(
                                                selected = servisDesignation.trim().equals(preset, ignoreCase = true),
                                                onClick = { servisDesignation = preset },
                                                label = { Text(preset) }
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = servisDesignation,
                                        onValueChange = { servisDesignation = it },
                                        label = { Text("Popis označení (puvodniOznaceni)") },
                                        placeholder = { Text("Např. ÚKLID, SERVIS, SPRÁVCE") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("category_servis_designation_input")
                                    )
                                }
                            }
                        }

                        CipKategorie.BYT, CipKategorie.NEBYT -> {
                            val expectedUnitType = selectedCategory.rawValue
                            val query = residentSearch.trim().lowercase()
                            val filteredResidents = remember(
                                obyvatele,
                                query,
                                filterByCategoryUnitType,
                                expectedUnitType
                            ) {
                                val typeMatched = if (filterByCategoryUnitType) {
                                    obyvatele.filter {
                                        it.typProstoru.equals(expectedUnitType, ignoreCase = true)
                                    }
                                } else {
                                    obyvatele
                                }
                                val base = typeMatched.ifEmpty { obyvatele }
                                base.filter { ob ->
                                    query.isEmpty() ||
                                        ob.uzivatel.lowercase().contains(query) ||
                                        ob.prostor.lowercase().contains(query) ||
                                        ob.bytId.lowercase().contains(query) ||
                                        ob.cp.lowercase().contains(query)
                                }.take(30)
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = BdsIceBlueBg.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, BdsIceBlueBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.Apartment,
                                            contentDescription = null,
                                            tint = BdsNavy,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Přiřazení k ${if (selectedCategory == CipKategorie.NEBYT) "nebytu" else "bytu"}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BdsNavy
                                        )
                                    }

                                    OutlinedTextField(
                                        value = residentSearch,
                                        onValueChange = { residentSearch = it },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.Search,
                                                contentDescription = null
                                            )
                                        },
                                        label = { Text("Hledat byt, č.p. nebo jméno") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("category_resident_search_input")
                                    )

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        FilterChip(
                                            selected = filterByCategoryUnitType,
                                            onClick = { filterByCategoryUnitType = true },
                                            label = {
                                                Text(
                                                    if (selectedCategory == CipKategorie.NEBYT) {
                                                        "Jen nebyty"
                                                    } else {
                                                        "Jen byty"
                                                    }
                                                )
                                            }
                                        )
                                        FilterChip(
                                            selected = !filterByCategoryUnitType,
                                            onClick = { filterByCategoryUnitType = false },
                                            label = { Text("Všechny jednotky") }
                                        )
                                    }

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 210.dp)
                                            .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        filteredResidents.forEach { ob ->
                                            val isPicked = selectedResident?.bytId == ob.bytId
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (isPicked) {
                                                    BdsNavy.copy(alpha = 0.12f)
                                                } else {
                                                    MaterialTheme.colorScheme.surface
                                                },
                                                border = BorderStroke(
                                                    width = if (isPicked) 1.5.dp else 1.dp,
                                                    color = if (isPicked) BdsNavy else MaterialTheme.colorScheme.outlineVariant
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .clickable {
                                                        selectedResident = ob
                                                        apartmentDesignation = resolveApartmentDesignation(ob, ob.bytId)
                                                    }
                                                    .testTag("category_resident_option_${ob.bytId}")
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = "${ob.cpAndProstorLabel} • ${ob.uzivatel.ifBlank { "—" }}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = ob.bytId,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    if (isPicked) {
                                                        Icon(
                                                            imageVector = Icons.Filled.CheckCircle,
                                                            contentDescription = "Vybráno",
                                                            tint = BdsNavy,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        if (filteredResidents.isEmpty()) {
                                            Text(
                                                text = "V lokální mezipaměti obyvatele nebyl nalezen odpovídající záznam.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    if (selectedResident == null) {
                                        Text(
                                            text = "Vyberte cílový prostor ze seznamu výše.",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = CoralError
                                        )
                                    } else {
                                        OutlinedTextField(
                                            value = apartmentDesignation,
                                            onValueChange = { apartmentDesignation = it },
                                            label = { Text("Označení čipu (puvodniOznaceni)") },
                                            placeholder = { Text("Např. BYT 21") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("category_apartment_designation_input")
                                        )
                                    }
                                }
                            }
                        }

                        CipKategorie.OSTATNI -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.Category,
                                            contentDescription = null,
                                            tint = BdsNavy,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Kategorie Ostatní",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BdsNavy
                                        )
                                    }
                                    Text(
                                        text = "Vchod / zařazení (cp)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        OSTATNI_CP_OPTIONS.forEach { option ->
                                            FilterChip(
                                                selected = ostatniCp.equals(option, ignoreCase = true),
                                                onClick = { ostatniCp = option },
                                                label = { Text(option) }
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = ostatniDesignation,
                                        onValueChange = { ostatniDesignation = it },
                                        label = { Text("Popis označení (puvodniOznaceni)") },
                                        placeholder = { Text("Např. KOČÁRKÁRNA, SUŠÁRNA") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("category_ostatni_designation_input")
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Čip je aktivní",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = if (ostatniAktivni) "AKTIVNÍ" else "DEAKTIVOVÁN",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (ostatniAktivni) EmeraldSuccess else CoralError
                                            )
                                        }
                                        Switch(
                                            checked = ostatniAktivni,
                                            onCheckedChange = { ostatniAktivni = it }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Summary preview of Firestore fields
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (previewAktivni) {
                            EmeraldSuccessBg.copy(alpha = 0.5f)
                        } else {
                            CoralErrorBg.copy(alpha = 0.5f)
                        },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Výsledné hodnoty pro Firestore (cipy/${cip.kartaCislo})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = BdsNavy
                            )
                            Text(
                                text = "kategorie: ${selectedCategory.rawValue} (${selectedCategory.labelCs})",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                            Text(
                                text = "bytId: $previewBytId • cp: $previewCp",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                            Text(
                                text = "aktivni: $previewAktivni (${if (previewAktivni) "AKTIVNÍ" else "DEAKTIVOVÁN"})",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                            Text(
                                text = "puvodniOznaceni: ${previewOznaceni.ifBlank { "\"\"" }}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily
                            )
                        }
                    }
                }

                // Footer
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("cancel_change_category_button")
                    ) {
                        Text("Zrušit")
                    }
                    Button(
                        onClick = {
                            if (!requiresResident || selectedResident != null) {
                                val designationArg = when (selectedCategory) {
                                    CipKategorie.SERVIS -> servisDesignation
                                    CipKategorie.BYT, CipKategorie.NEBYT -> apartmentDesignation
                                    CipKategorie.OSTATNI -> ostatniDesignation
                                    CipKategorie.REZERVA -> ""
                                }
                                onConfirm(
                                    selectedCategory,
                                    selectedResident,
                                    previewCp,
                                    designationArg,
                                    previewAktivni
                                )
                                onDismiss()
                            }
                        },
                        enabled = canConfirm,
                        colors = ButtonDefaults.buttonColors(containerColor = BdsNavy),
                        modifier = Modifier
                            .weight(1.3f)
                            .heightIn(min = 48.dp)
                            .testTag("confirm_change_category_button")
                    ) {
                        Text("Uložit kategorii", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
