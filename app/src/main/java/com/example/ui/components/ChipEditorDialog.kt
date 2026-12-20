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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.firebase.CipDocument
import com.example.data.firebase.CipKategorie
import com.example.data.firebase.ObyvatelDocument
import com.example.data.firebase.formatChipDesignation
import com.example.data.firebase.localTodayIsoDate
import com.example.data.firebase.normalizeKartaCislo
import com.example.ui.theme.BdsIceBlueBg
import com.example.ui.theme.BdsIceBlueBorder
import com.example.ui.theme.BdsNavy
import com.example.ui.theme.CoralError
import com.example.ui.theme.CoralErrorBg
import com.example.ui.theme.JetBrainsMonoFontFamily

private val CP_OPTIONS = listOf("854", "855", "856", "857", "858", "UNI")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipEditorDialog(
    initialChipId: String,
    prefillBytId: String? = null,
    prefillCp: String? = null,
    existingCip: CipDocument?,
    obyvatele: List<ObyvatelDocument>,
    isAdmin: Boolean = false,
    onSave: (
        existingCip: CipDocument?,
        kartaCislo: String,
        systemId: Long,
        bytId: String?,
        cp: String,
        puvodniOznaceni: String,
        kategorie: String,
        aktivni: Boolean,
        platnostOd: String,
        platnostDo: String,
        poznamka: String,
        revizeNutna: Boolean
    ) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val isEditing = existingCip != null
    val defaultToday = remember { localTodayIsoDate() }

    var kartaCislo by remember(existingCip, initialChipId) {
        mutableStateOf(existingCip?.kartaCislo ?: initialChipId)
    }
    var selectedBytId by remember(existingCip, prefillBytId) {
        mutableStateOf(existingCip?.bytId ?: prefillBytId)
    }
    var cp by remember(existingCip, prefillCp) {
        mutableStateOf(existingCip?.cp ?: prefillCp ?: "854")
    }
    var kategorie by remember(existingCip, prefillBytId) {
        mutableStateOf(
            existingCip?.kategorie ?: if (prefillBytId != null) {
                CipKategorie.BYT.rawValue
            } else {
                CipKategorie.REZERVA.rawValue
            }
        )
    }
    var puvodniOznaceni by remember(existingCip, prefillBytId) {
        val prefillRes = prefillBytId?.let { id -> obyvatele.firstOrNull { it.bytId == id } }
        mutableStateOf(existingCip?.puvodniOznaceni ?: prefillRes?.prostor.orEmpty())
    }
    var systemIdText by remember(existingCip) {
        mutableStateOf(existingCip?.systemId?.takeIf { it > 0L }?.toString().orEmpty())
    }
    var aktivni by remember(existingCip) {
        mutableStateOf(existingCip?.aktivni ?: true)
    }
    var revizeNutna by remember(existingCip) {
        mutableStateOf(existingCip?.revizeNutna ?: false)
    }
    var platnostOd by remember(existingCip) {
        mutableStateOf(existingCip?.platnostOd?.ifBlank { defaultToday } ?: defaultToday)
    }
    var platnostDo by remember(existingCip) {
        mutableStateOf(existingCip?.platnostDo.orEmpty())
    }
    var poznamka by remember(existingCip) {
        mutableStateOf(existingCip?.poznamka.orEmpty())
    }
    var apartmentSearch by remember { mutableStateOf("") }
    var showApartmentPicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val cleanKartaCislo = normalizeKartaCislo(kartaCislo)
    val selectedObyvatel = remember(selectedBytId, obyvatele) {
        selectedBytId?.let { id -> obyvatele.firstOrNull { it.bytId == id } }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("chip_editor_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 680.dp)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isEditing) "Upravit čip (cipy)" else "Přidat čip do databáze",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = kartaCislo,
                        onValueChange = { if (!isEditing) kartaCislo = it },
                        label = { Text("kartaCislo (Wiegand dec)") },
                        placeholder = { Text("Např. 24853086") },
                        enabled = !isEditing,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chip_id_input")
                    )
                    if (!isEditing && kartaCislo.isNotBlank() && cleanKartaCislo != kartaCislo.trim()) {
                        Text(
                            text = "Uloží se jako: ${cleanKartaCislo.ifEmpty { "neplatné" }}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = BdsNavy
                        )
                    }

                    Text(
                        text = "Vchod (cp)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CP_OPTIONS.forEach { option ->
                            FilterChip(
                                selected = cp.equals(option, ignoreCase = true),
                                onClick = { cp = option },
                                label = { Text(option) }
                            )
                        }
                    }

                    // Resident / apartment assignment card
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = BdsIceBlueBg.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, BdsIceBlueBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Přiřazení k bytu (bytId)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = when {
                                            selectedObyvatel != null ->
                                                "${selectedObyvatel.cpAndProstorLabel} (${selectedObyvatel.uzivatel})"
                                            !selectedBytId.isNullOrBlank() -> selectedBytId!!
                                            else -> "Bez bytu (servis / rezerva)"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = BdsNavy
                                    )
                                }
                                TextButton(onClick = { showApartmentPicker = !showApartmentPicker }) {
                                    Text(if (showApartmentPicker) "Skrýt výběr" else "Vybrat byt")
                                }
                            }

                            if (showApartmentPicker) {
                                OutlinedTextField(
                                    value = apartmentSearch,
                                    onValueChange = { apartmentSearch = it },
                                    label = { Text("Hledat byt, č.p. nebo jméno") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                TextButton(
                                    onClick = {
                                        selectedBytId = null
                                        if (isAdmin && (kategorie == CipKategorie.BYT.rawValue ||
                                                kategorie == CipKategorie.NEBYT.rawValue)
                                        ) {
                                            kategorie = CipKategorie.REZERVA.rawValue
                                        }
                                        showApartmentPicker = false
                                    }
                                ) {
                                    Text("Zrušit přiřazení k bytu (servis / rezerva)")
                                }

                                val q = apartmentSearch.trim().lowercase()
                                val matchingResidents = remember(obyvatele, q, cp) {
                                    obyvatele.filter { ob ->
                                        val matchesCp = q.isNotEmpty() ||
                                            cp == "UNI" ||
                                            ob.cp.equals(cp, ignoreCase = true)
                                        val matchesQuery = q.isEmpty() ||
                                            ob.uzivatel.lowercase().contains(q) ||
                                            ob.prostor.lowercase().contains(q) ||
                                            ob.bytId.lowercase().contains(q) ||
                                            ob.cp.lowercase().contains(q)
                                        matchesCp && matchesQuery
                                    }.take(25)
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    matchingResidents.forEach { ob ->
                                        val isCurrent = ob.bytId == selectedBytId
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isCurrent) {
                                                BdsNavy.copy(alpha = 0.12f)
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            },
                                            border = BorderStroke(
                                                1.dp,
                                                if (isCurrent) BdsNavy else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    selectedBytId = ob.bytId
                                                    if (ob.cp.isNotBlank()) cp = ob.cp
                                                    if (!isEditing || isAdmin) {
                                                        kategorie = if (ob.typProstoru.equals("nebyt", ignoreCase = true)) {
                                                            CipKategorie.NEBYT.rawValue
                                                        } else {
                                                            CipKategorie.BYT.rawValue
                                                        }
                                                    }
                                                    if (puvodniOznaceni.isBlank()) {
                                                        puvodniOznaceni = ob.prostor
                                                    }
                                                    showApartmentPicker = false
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "${ob.cpAndProstorLabel} • ${ob.uzivatel}",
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
                                            }
                                        }
                                    }
                                    if (matchingResidents.isEmpty()) {
                                        Text(
                                            text = "Pro vybraný filtr nejsou v kolekci obyvatele žádné záznamy.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val canEditCategory = !isEditing || isAdmin
                    Text(
                        text = if (canEditCategory) {
                            "Kategorie čipu"
                        } else {
                            "Kategorie čipu (pouze pro čtení – změna jen pro administrátora)"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CipKategorie.entries.forEach { cat ->
                            FilterChip(
                                selected = kategorie.equals(cat.rawValue, ignoreCase = true),
                                enabled = canEditCategory,
                                onClick = { if (canEditCategory) kategorie = cat.rawValue },
                                label = { Text(cat.labelCs) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = puvodniOznaceni,
                        onValueChange = { puvodniOznaceni = it },
                        label = { Text("Označení (puvodniOznaceni)") },
                        placeholder = { Text("Např. BYT 21, ÚKLID, PŘEDSEDA SA") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chip_name_input")
                    )

                    val designationPreview = remember(
                        aktivni,
                        selectedBytId,
                        cp,
                        systemIdText,
                        selectedObyvatel,
                        puvodniOznaceni
                    ) {
                        formatChipDesignation(
                            aktivni = aktivni,
                            bytId = selectedBytId,
                            cp = cp,
                            systemId = systemIdText.toLongOrNull() ?: 0L,
                            obyvatel = selectedObyvatel,
                            rawLabel = puvodniOznaceni
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (aktivni) BdsIceBlueBg.copy(alpha = 0.6f) else CoralErrorBg,
                        border = BorderStroke(
                            1.dp,
                            if (aktivni) BdsIceBlueBorder else CoralError.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (aktivni) {
                                "Výsledné označení (puvodniOznaceni): \"${designationPreview.ifEmpty { "—" }}\". Při aktivaci bez dveří se přiřadí výchozí dveře vchodu č.p. $cp."
                            } else {
                                "Deaktivovaný čip bude uložen s povoleneDvere = [] a označením \"deaktivován\". Přiřazení k bytu (bytId) a vchodu (cp) zůstane zachováno."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (aktivni) BdsNavy else CoralError,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Čip je aktivní",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (aktivni) "AKTIVNÍ" else "DEAKTIVOVÁN",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = aktivni,
                            onCheckedChange = { aktivni = it }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Nutná revize (revizeNutna)",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = revizeNutna,
                            onCheckedChange = { revizeNutna = it }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = platnostOd,
                            onValueChange = { },
                            enabled = false,
                            label = { Text("Platnost od (auto)") },
                            placeholder = { Text("YYYY-MM-DD") },
                            supportingText = { Text("Nastaví se dnešní lokální datum ($defaultToday).") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = platnostDo,
                            onValueChange = { if (!isEditing) platnostDo = it },
                            enabled = !isEditing,
                            label = { Text("Platnost do") },
                            placeholder = { Text("YYYY-MM-DD") },
                            supportingText = if (isEditing) {
                                { Text("Při úpravě se nemění.") }
                            } else null,
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedTextField(
                        value = systemIdText,
                        onValueChange = { value ->
                            systemIdText = value.filter { it.isDigit() }
                        },
                        label = { Text("systemId (slot systému)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = poznamka,
                        onValueChange = { poznamka = it },
                        label = { Text("Poznámka") },
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chip_note_input")
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (existingCip != null && onDelete != null) {
                        TextButton(onClick = { showDeleteConfirm = true }) {
                            Text("Smazat", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = onDismiss) {
                        Text("Zrušit")
                    }
                    Button(
                        onClick = {
                            onSave(
                                existingCip,
                                cleanKartaCislo,
                                systemIdText.toLongOrNull() ?: 0L,
                                selectedBytId,
                                cp,
                                puvodniOznaceni,
                                kategorie,
                                aktivni,
                                platnostOd,
                                platnostDo,
                                poznamka,
                                revizeNutna
                            )
                            onDismiss()
                        },
                        enabled = cleanKartaCislo.isNotEmpty(),
                        modifier = Modifier.testTag("save_chip_button")
                    ) {
                        Text("Uložit")
                    }
                }
            }
        }
    }

    if (showDeleteConfirm && existingCip != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Smazat čip ${existingCip.kartaCislo}?") },
            text = { Text("Čip bude trvale odstraněn ze sdílené kolekce cipy v Cloud Firestore.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(existingCip.kartaCislo)
                        onDismiss()
                    }
                ) {
                    Text("Smazat", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Zrušit")
                }
            }
        )
    }
}
