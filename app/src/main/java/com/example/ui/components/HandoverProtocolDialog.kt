package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.firebase.CipDocument
import com.example.data.firebase.HandoverActionType
import com.example.data.firebase.ObyvatelDocument
import com.example.data.firebase.PredavaciFormularTemplate
import com.example.data.firebase.normalizeKartaCislo
import com.example.domain.HandoverProtocolExporter
import com.example.domain.HandoverProtocolFormatter
import com.example.ui.HandoverPreviewPayload
import com.example.ui.HandoverProtocolDraft
import com.example.ui.theme.CoralError
import com.example.ui.theme.CoralErrorBg
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.EmeraldSuccessBg
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HandoverProtocolDialog(
    draft: HandoverProtocolDraft,
    template: PredavaciFormularTemplate,
    allObyvatele: List<ObyvatelDocument>,
    allCipy: List<CipDocument>,
    isBusy: Boolean,
    isOfflineMode: Boolean = false,
    onDismiss: () -> Unit,
    onConfirmAndSend: (
        bytId: String,
        cp: String,
        prostor: String,
        uzivatel: String,
        emailPrijemce: String,
        predaneCipy: List<String>,
        actionType: HandoverActionType,
        poznamka: String
    ) -> Unit
) {
    val vzhled = template.vzhled
    val primaryColor = remember(vzhled.primarniBarva) {
        parseComposeColor(vzhled.primarniBarva, Color(0xFF0F294A))
    }
    val accentColor = remember(vzhled.akcentBarva) {
        parseComposeColor(vzhled.akcentBarva, Color(0xFF1D4ED8))
    }
    val logoBitmap = remember(vzhled.logoBase64) {
        HandoverProtocolExporter.decodeLogoBitmap(vzhled.logoBase64)?.asImageBitmap()
    }
    val isSvgLogo = remember(vzhled.logoBase64) {
        vzhled.logoBase64.trim().startsWith("data:image/svg", ignoreCase = true)
    }

    var selectedBytId by remember(draft) { mutableStateOf(draft.bytId) }
    var cp by remember(draft) { mutableStateOf(draft.cp) }
    var prostor by remember(draft) { mutableStateOf(draft.prostor) }
    var uzivatel by remember(draft) { mutableStateOf(draft.uzivatel) }
    var emailPrijemce by remember(draft) { mutableStateOf(draft.emailPrijemce) }
    var actionType by remember(draft) { mutableStateOf(draft.initialActionType) }
    var poznamka by remember(draft) { mutableStateOf("") }
    var newChipInput by remember(draft) { mutableStateOf("") }
    var validationError by remember(draft) { mutableStateOf<String?>(null) }
    var showApartmentPicker by remember(draft) { mutableStateOf(false) }
    var apartmentSearch by remember(draft) { mutableStateOf("") }

    // Available chips list = apartment chips + pre-selected chip + manually added chips
    val extraManualChipIds = remember(draft) { mutableStateListOf<String>() }
    val selectedChipIds = remember(draft) {
        mutableStateListOf<String>().apply {
            addAll(draft.initialSelectedChipIds)
        }
    }

    val apartmentChips = remember(selectedBytId, draft.availableChips, allCipy) {
        if (selectedBytId.isNotBlank()) {
            val liveFromDb = allCipy.filter { it.bytId == selectedBytId }
            if (liveFromDb.isNotEmpty()) liveFromDb else draft.availableChips
        } else {
            draft.availableChips
        }
    }

    val allCandidateChipIds = remember(
        apartmentChips,
        draft.initialSelectedChipIds,
        extraManualChipIds.toList()
    ) {
        (apartmentChips.map { it.kartaCislo } +
            draft.initialSelectedChipIds +
            extraManualChipIds)
            .filter { it.isNotBlank() }
            .distinct()
    }
    val chipsById = remember(allCipy, draft.availableChips) {
        (draft.availableChips + allCipy).associateBy { it.kartaCislo }
    }

    val orderedKeys = remember(template) { template.orderedFieldKeys() }
    val subjectPreview = remember(template, prostor, uzivatel, cp) {
        template.formatEmailSubject(prostor = prostor, uzivatel = uzivatel, cp = cp)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .testTag("handover_protocol_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.5.dp, primaryColor.copy(alpha = 0.7f)),
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 740.dp)
            ) {
                // Header synced pixel-by-pixel with BDS portál (`nastaveni/predavaci_formular`)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(primaryColor.copy(alpha = 0.06f))
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = if (vzhled.isLogoCentered) {
                                Alignment.CenterHorizontally
                            } else {
                                Alignment.Start
                            }
                        ) {
                            if (logoBitmap != null) {
                                Image(
                                    bitmap = logoBitmap,
                                    contentDescription = "Logo organizace",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .widthIn(min = 36.dp, max = vzhled.logoSirkaPx.dp.coerceAtMost(260.dp))
                                        .heightIn(max = 88.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                            } else if (isSvgLogo) {
                                val svgHtml = remember(vzhled.logoBase64, vzhled.logoSirkaPx, vzhled.isLogoCentered) {
                                    val align = if (vzhled.isLogoCentered) "center" else "left"
                                    val safeUrl = HandoverProtocolFormatter.normalizeLogoDataUrl(vzhled.logoBase64)
                                    """<html><body style="margin:0;padding:0;background:transparent;text-align:$align;"><img src="$safeUrl" style="width:${vzhled.logoSirkaPx}px;max-width:100%;height:auto;"/></body></html>"""
                                }
                                AndroidView(
                                    factory = { ctx ->
                                        WebView(ctx).apply {
                                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                            settings.javaScriptEnabled = false
                                        }
                                    },
                                    update = { wv ->
                                        wv.loadDataWithBaseURL(null, svgHtml, "text/html", "UTF-8", null)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 40.dp, max = 72.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }

                            if (template.hlavickaOrganizace.isNotBlank()) {
                                Text(
                                    text = template.hlavickaOrganizace.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor,
                                    textAlign = if (vzhled.isLogoCentered) TextAlign.Center else TextAlign.Start
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                            }

                            Text(
                                text = template.nazev,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryColor,
                                textAlign = if (vzhled.isLogoCentered) TextAlign.Center else TextAlign.Start
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_handover_dialog_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Zavřít",
                                tint = primaryColor
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = primaryColor.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = when {
                                    template.isLoadedFromFirestore && isOfflineMode ->
                                        "Šablona BDS portál (offline paměť)"
                                    template.isLoadedFromFirestore ->
                                        "Šablona BDS portál (live)"
                                    else ->
                                        "Výchozí šablona BDS"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        if (selectedBytId.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = "bytId: $selectedBytId",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = accentColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 2.dp, color = primaryColor)

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Optional searchable apartment picker when opened from unassigned chip or to switch apartment
                    if (allObyvatele.isNotEmpty()) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            Icons.Filled.Apartment,
                                            contentDescription = null,
                                            tint = primaryColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (selectedBytId.isBlank()) {
                                                "Přiřadit byt z databáze"
                                            } else {
                                                "Byt: ${prostor.ifBlank { selectedBytId }}"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    TextButton(onClick = { showApartmentPicker = !showApartmentPicker }) {
                                        Text(if (showApartmentPicker) "Skrýt" else "Vybrat / změnit")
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
                                    val filteredApts = remember(allObyvatele, apartmentSearch) {
                                        val q = apartmentSearch.trim().lowercase()
                                        if (q.isEmpty()) {
                                            allObyvatele.take(12)
                                        } else {
                                            allObyvatele.filter { ob ->
                                                ob.bytId.lowercase().contains(q) ||
                                                    ob.prostor.lowercase().contains(q) ||
                                                    ob.uzivatel.lowercase().contains(q) ||
                                                    ob.cp.lowercase().contains(q)
                                            }.take(15)
                                        }
                                    }
                                    filteredApts.forEach { ob ->
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (ob.bytId == selectedBytId) {
                                                primaryColor.copy(alpha = 0.1f)
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            },
                                            border = BorderStroke(
                                                1.dp,
                                                if (ob.bytId == selectedBytId) primaryColor else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    selectedBytId = ob.bytId
                                                    cp = ob.cp
                                                    prostor = ob.prostor
                                                    uzivatel = ob.uzivatel
                                                    emailPrijemce = ob.email
                                                    showApartmentPicker = false
                                                }
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                                Text(
                                                    text = "${ob.cpAndProstorLabel} • ${ob.uzivatel}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                if (ob.email.isNotBlank()) {
                                                    Text(
                                                        text = ob.email,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Render configured fields in template order
                    orderedKeys.forEach { key ->
                        when (key) {
                            "typUkonu" -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = template.labelForField("typUkonu", "Typ úkonu"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = primaryColor
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        HandoverActionType.entries.forEach { option ->
                                            val selected = actionType == option
                                            Surface(
                                                onClick = { actionType = option },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (selected) primaryColor else MaterialTheme.colorScheme.surface,
                                                border = BorderStroke(
                                                    1.5.dp,
                                                    if (selected) primaryColor else MaterialTheme.colorScheme.outlineVariant
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("handover_action_${option.rawValue}")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.Center
                                                ) {
                                                    Icon(
                                                        imageVector = if (selected) {
                                                            Icons.Filled.CheckCircle
                                                        } else {
                                                            Icons.Filled.SwapHoriz
                                                        },
                                                        contentDescription = null,
                                                        tint = if (selected) Color.White else primaryColor,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = option.labelCs,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            "cp" -> {
                                OutlinedTextField(
                                    value = cp,
                                    onValueChange = { cp = it },
                                    label = { Text(template.labelForField("cp", "Číslo popisné (vchod)")) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("handover_cp_input")
                                )
                            }

                            "prostor" -> {
                                OutlinedTextField(
                                    value = prostor,
                                    onValueChange = { prostor = it },
                                    label = { Text(template.labelForField("prostor", "Prostor / byt")) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("handover_prostor_input")
                                )
                            }

                            "uzivatel" -> {
                                OutlinedTextField(
                                    value = uzivatel,
                                    onValueChange = { uzivatel = it },
                                    label = { Text(template.labelForField("uzivatel", "Uživatel / nájemce")) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("handover_uzivatel_input")
                                )
                            }

                            "emailPrijemce" -> {
                                OutlinedTextField(
                                    value = emailPrijemce,
                                    onValueChange = { emailPrijemce = it },
                                    label = { Text(template.labelForField("emailPrijemce", "E-mail příjemce")) },
                                    placeholder = { Text("např. najemnik@email.cz") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                    singleLine = true,
                                    leadingIcon = {
                                        Icon(Icons.Filled.Email, contentDescription = null, tint = accentColor)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("handover_email_input")
                                )
                            }

                            "predaneCipy" -> {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = primaryColor.copy(alpha = 0.04f),
                                    border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.35f)),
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
                                            Text(
                                                text = template.labelForField("predaneCipy", "Čipy k předání / vrácení"),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = primaryColor
                                            )
                                            Text(
                                                text = "Vybráno: ${selectedChipIds.size}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = accentColor
                                            )
                                        }

                                        if (allCandidateChipIds.isEmpty()) {
                                            Text(
                                                text = "K tomuto bytu nejsou v databázi přiřazeny žádné čipy. Přidejte číslo čipu níže.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        } else {
                                            allCandidateChipIds.forEach { chipId ->
                                                val chip = chipsById[chipId]
                                                val checked = chipId in selectedChipIds
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (checked) {
                                                        primaryColor.copy(alpha = 0.08f)
                                                    } else {
                                                        MaterialTheme.colorScheme.surface
                                                    },
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (checked) primaryColor else MaterialTheme.colorScheme.outlineVariant
                                                    ),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            validationError = null
                                                            if (checked) {
                                                                selectedChipIds.remove(chipId)
                                                            } else {
                                                                selectedChipIds.add(chipId)
                                                            }
                                                        }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Checkbox(
                                                            checked = checked,
                                                            onCheckedChange = { isNowChecked ->
                                                                validationError = null
                                                                if (isNowChecked && chipId !in selectedChipIds) {
                                                                    selectedChipIds.add(chipId)
                                                                } else if (!isNowChecked) {
                                                                    selectedChipIds.remove(chipId)
                                                                }
                                                            },
                                                            colors = CheckboxDefaults.colors(checkedColor = primaryColor)
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = chipId,
                                                                style = MaterialTheme.typography.titleSmall,
                                                                fontFamily = JetBrainsMonoFontFamily,
                                                                fontWeight = FontWeight.Bold,
                                                                color = primaryColor
                                                            )
                                                            val metaText = listOfNotNull(
                                                                chip?.puvodniOznaceni?.takeIf { it.isNotBlank() },
                                                                chip?.resolvedKategorie?.labelCs
                                                            ).joinToString(" • ")
                                                            if (metaText.isNotBlank()) {
                                                                Text(
                                                                    text = metaText,
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            }
                                                        }
                                                        if (chip != null) {
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = if (chip.aktivni) EmeraldSuccessBg else CoralErrorBg
                                                            ) {
                                                                Text(
                                                                    text = if (chip.aktivni) "AKTIVNÍ" else "DEAKTIVOVÁN",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = if (chip.aktivni) EmeraldSuccess else CoralError,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        } else {
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = accentColor.copy(alpha = 0.12f)
                                                            ) {
                                                                Text(
                                                                    text = "NOVÝ",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = accentColor,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        // Add new/additional chip ID manually
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = newChipInput,
                                                onValueChange = { newChipInput = it },
                                                label = { Text("Dopsat další číslo čipu") },
                                                placeholder = { Text("např. 24853086") },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                singleLine = true,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("handover_add_chip_input")
                                            )
                                            Button(
                                                onClick = {
                                                    val clean = normalizeKartaCislo(newChipInput)
                                                    if (clean.isNotEmpty()) {
                                                        if (clean !in allCandidateChipIds) {
                                                            extraManualChipIds.add(clean)
                                                        }
                                                        if (clean !in selectedChipIds) {
                                                            selectedChipIds.add(clean)
                                                        }
                                                        newChipInput = ""
                                                        validationError = null
                                                    }
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("handover_add_chip_confirm")
                                            ) {
                                                Icon(Icons.Filled.Add, contentDescription = "Přidat čip", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }

                            "poznamka" -> {
                                OutlinedTextField(
                                    value = poznamka,
                                    onValueChange = { poznamka = it },
                                    label = { Text(template.labelForField("poznamka", "Poznámka")) },
                                    minLines = 2,
                                    maxLines = 4,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("handover_note_input")
                                )
                            }
                        }
                    }

                    // Declaration card (`textProhlaseni` with {prostor}, {dum}, {uzivatel} replaced)
                    val formattedDeclarationPreview = remember(template, prostor, selectedBytId, cp, uzivatel) {
                        template.formatDeclarationText(
                            prostor = prostor.ifBlank { selectedBytId },
                            dum = template.formatDumLabel(cp),
                            uzivatel = uzivatel,
                            cp = cp
                        )
                    }
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Text prohlášení",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = primaryColor
                            )
                            Text(
                                text = formattedDeclarationPreview,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // E-mail preview summary
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = accentColor.copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Předmět e-mailu: $subjectPreview",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryColor
                            )
                            if (template.kopieEmail.isNotBlank()) {
                                Text(
                                    text = "Kopie (CC): ${template.kopieEmail}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (!validationError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = CoralErrorBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = validationError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralError,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                // Footer CTA
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isBusy,
                        modifier = Modifier.weight(0.75f)
                    ) {
                        Text("Zrušit")
                    }
                    Button(
                        onClick = {
                            val chips = selectedChipIds.distinct().take(50)
                            if (chips.isEmpty()) {
                                validationError = "Vyberte nebo přidejte alespoň jeden čip k předání/vrácení."
                                return@Button
                            }
                            validationError = null
                            onConfirmAndSend(
                                selectedBytId.trim(),
                                cp.trim(),
                                prostor.trim(),
                                uzivatel.trim(),
                                emailPrijemce.trim(),
                                chips,
                                actionType,
                                poznamka.trim()
                            )
                        },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primaryColor,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1.45f)
                            .heightIn(min = 48.dp)
                            .testTag("confirm_and_send_handover_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Email,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isBusy) "Ukládám…" else "Potvrdit a odeslat e-mailem",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HandoverPreviewDialog(
    payload: HandoverPreviewPayload,
    liveTemplate: PredavaciFormularTemplate = payload.template,
    liveChipsById: Map<String, CipDocument> = emptyMap(),
    liveAllCipy: List<CipDocument> = emptyList(),
    onLaunchEmail: () -> Unit,
    onSharePdf: () -> Unit,
    onPrintOrSavePdf: (WebView) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val effectiveHtml = remember(payload, liveTemplate, liveChipsById, liveAllCipy) {
        if (liveAllCipy.isNotEmpty() || liveChipsById.isNotEmpty()) {
            HandoverProtocolFormatter.buildHtmlDocument(
                record = payload.record,
                template = liveTemplate,
                chipsById = liveChipsById,
                allCipy = liveAllCipy
            )
        } else {
            payload.htmlContent
        }
    }

    LaunchedEffect(payload.record.id, payload.autoLaunchEmail) {
        if (payload.autoLaunchEmail) {
            onLaunchEmail()
        }
    }

    val primaryColor = remember(liveTemplate.vzhled.primarniBarva) {
        parseComposeColor(liveTemplate.vzhled.primarniBarva, Color(0xFF0F3D6E))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp)
                .testTag("handover_preview_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 740.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(primaryColor.copy(alpha = 0.08f))
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Description,
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Náhled protokolu (A4 BDS Portál) & PDF / E-mail",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = primaryColor
                        )
                        Text(
                            text = "${payload.record.prostor.ifBlank { payload.record.bytId }} • ${payload.record.predaneCipy.size} dotčených čipů",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Zavřít")
                    }
                }
                HorizontalDivider(color = primaryColor.copy(alpha = 0.5f))

                // HTML Print Preview in WebView
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                ) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = false
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                                webViewRef = this
                            }
                        },
                        update = { wv ->
                            webViewRef = wv
                            wv.loadDataWithBaseURL(
                                null,
                                effectiveHtml,
                                "text/html",
                                "UTF-8",
                                null
                            )
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onLaunchEmail,
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("preview_open_email_button")
                        ) {
                            Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Otevřít e-mail", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onSharePdf,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("preview_share_pdf_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sdílet PDF", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val wv = webViewRef ?: WebView(context).apply {
                                    loadDataWithBaseURL(null, effectiveHtml, "text/html", "UTF-8", null)
                                }
                                onPrintOrSavePdf(wv)
                            },
                            modifier = Modifier
                                .weight(1.2f)
                                .heightIn(min = 48.dp)
                                .testTag("preview_save_pdf_button")
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Uložit do PDF / Tisk", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(0.8f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Zavřít")
                        }
                    }
                }
            }
        }
    }
}

fun parseComposeColor(hex: String, fallback: Color): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrDefault(fallback)
