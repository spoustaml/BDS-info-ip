package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoorFront
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.firebase.CipDocument
import com.example.data.firebase.CipKategorie
import com.example.data.firebase.CipRevisionStatus
import com.example.data.firebase.ObyvatelDocument
import com.example.data.firebase.PristupoveDvereConfig
import com.example.ui.ScanPopupState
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
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScanResultDialog(
    popup: ScanPopupState,
    canEditDatabase: Boolean,
    canPerformChipRevision: Boolean,
    canManageDoorAccess: Boolean,
    isAdmin: Boolean,
    pristupoveDvereConfig: PristupoveDvereConfig,
    allObyvatele: List<ObyvatelDocument>,
    onDismiss: () -> Unit,
    onAddOrEditChip: (prefillId: String, existing: CipDocument?) -> Unit,
    onDeactivateChip: (CipDocument) -> Unit,
    onActivateChip: (CipDocument, ObyvatelDocument?) -> Unit,
    onChangeCategory: (
        cip: CipDocument,
        targetKategorie: CipKategorie,
        selectedObyvatel: ObyvatelDocument?,
        customCp: String,
        customDesignation: String,
        customAktivni: Boolean
    ) -> Unit,
    onVerifyChipRevision: (cip: CipDocument, note: String) -> Unit,
    onToggleChipRevisionRequired: (cip: CipDocument, revizeNutna: Boolean) -> Unit,
    onOpenDoorAccessEditor: (CipDocument) -> Unit,
    onInspectOtherChip: (kartaCislo: String) -> Unit,
    onOpenHandoverProtocol: () -> Unit
) {
    val context = LocalContext.current
    val cip = popup.matchedCip
    val obyvatel = popup.matchedObyvatel
    val isMatched = cip != null
    var showDeactivateConfirm by remember(cip?.kartaCislo) { mutableStateOf(false) }
    var showChangeCategoryDialog by remember(cip?.kartaCislo) { mutableStateOf(false) }
    var showVerifyDeactivatedConfirm by remember(cip?.kartaCislo) { mutableStateOf(false) }
    var revisionNoteInput by remember(cip?.kartaCislo) { mutableStateOf(cip?.revizePoznamka.orEmpty()) }
    val revisionDateFormatter = remember {
        SimpleDateFormat("d. M. yyyy HH:mm", Locale.forLanguageTag("cs-CZ"))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("scan_result_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 680.dp)
            ) {
                // Header Status Banner
                val bannerBg = when {
                    cip == null -> AmberWarningBg
                    cip.aktivni -> EmeraldSuccessBg
                    else -> CoralErrorBg
                }
                val bannerTint = when {
                    cip == null -> AmberWarning
                    cip.aktivni -> EmeraldSuccess
                    else -> CoralError
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bannerBg.copy(alpha = 0.85f))
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(bannerTint.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isMatched && cip.aktivni) {
                                Icons.Filled.CheckCircle
                            } else {
                                Icons.Filled.WarningAmber
                            },
                            contentDescription = null,
                            tint = bannerTint,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                cip == null -> "Neznámý / neregistrovaný čip"
                                cip.aktivni -> "Čip nalezen • AKTIVNÍ"
                                else -> "Čip nalezen • DEAKTIVOVÁN"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Zdroj: ${popup.scanSource} • ${
                                if (popup.isFromCache) "Offline paměť telefonu" else "Firestore live"
                            }",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_scan_result_icon")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Scrollable body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Chip ID hero badge + Status Pill
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = BdsIceBlueBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = 1.dp,
                                color = BdsIceBlueBorder,
                                shape = MaterialTheme.shapes.medium
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Číslo čipu (kartaCislo)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = popup.queriedId,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = BdsNavy
                                )
                                if (cip != null && !cip.aktivni && cip.puvodniOznaceni.isNotBlank()) {
                                    Text(
                                        text = "Označení: ${cip.puvodniOznaceni}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = CoralError
                                    )
                                }
                            }
                            if (cip != null) {
                                val (pillBg, pillFg, pillText) = if (cip.aktivni) {
                                    Triple(EmeraldSuccessBg, EmeraldSuccess, "AKTIVNÍ")
                                } else {
                                    Triple(CoralErrorBg, CoralError, "DEAKTIVOVÁN")
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = pillBg,
                                    border = BorderStroke(1.dp, pillFg.copy(alpha = 0.35f)),
                                    modifier = Modifier.testTag("chip_status_badge")
                                ) {
                                    Text(
                                        text = pillText,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = pillFg,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Nfc,
                                    contentDescription = null,
                                    tint = BdsNavy,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }

                    if (!popup.lookupError.isNullOrBlank() && cip == null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CoralErrorBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Chyba čtení Firestore: ${popup.lookupError}",
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralError,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    if (cip == null) {
                        // Unknown / unregistered chip warning
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AmberWarningBg,
                            border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Neznámý / neregistrovaný čip",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = AmberWarning
                                )
                                Text(
                                    text = "V kolekci cipy neexistuje dokument s ID ${popup.queriedId}. Můžete jej rovnou přidat do databáze a přiřadit k vchodu a bytu.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    } else {
                        // Chip badges row
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MetaChipBadge(label = "Vchod: ${cip.cp}")
                            MetaChipBadge(label = "Kategorie: ${cip.resolvedKategorie.labelCs}")
                            if (cip.puvodniOznaceni.isNotBlank()) {
                                MetaChipBadge(label = cip.puvodniOznaceni)
                            }
                            if (cip.systemId > 0L) {
                                MetaChipBadge(label = "Slot #${cip.systemId}")
                            }
                            if (popup.hasPendingWrites) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = BdsIceBlueBg,
                                    border = BorderStroke(1.dp, BdsNavy.copy(alpha = 0.45f)),
                                    modifier = Modifier.testTag("scan_pending_writes_badge")
                                ) {
                                    Text(
                                        text = "Čeká na odeslání do cloudu",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = BdsNavy,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            when (cip.revisionStatus) {
                                CipRevisionStatus.PENDING_REVISION -> {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = AmberWarningBg,
                                        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = "Čeká na revizi",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = AmberWarning,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                CipRevisionStatus.VERIFIED -> {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = EmeraldSuccessBg,
                                        border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = "Ověřeno v revizi",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = EmeraldSuccess,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                CipRevisionStatus.NO_REVISION -> Unit
                            }
                            ChipSyncStatusBadge(status = cip.resolvedSyncStatus)
                        }

                        // Two-step controller sync status card (VARNET AC800NT2 / iCCard3000.mdb)
                        ChipSyncStatusDetailCard(cip = cip)

                        // Dedicated Category card (read-only for regular/signed-out users; admin can change)
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = BdsIceBlueBg.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, BdsIceBlueBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chip_category_card")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Category,
                                        contentDescription = null,
                                        tint = BdsNavy,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            text = "Kategorie čipu",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = cip.resolvedKategorie.labelCs,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BdsNavy,
                                            modifier = Modifier.testTag("chip_category_value")
                                        )
                                    }
                                }
                                if (isAdmin) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    OutlinedButton(
                                        onClick = { showChangeCategoryDialog = true },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, BdsNavy.copy(alpha = 0.6f)),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("change_chip_category_button")
                                    ) {
                                        Text(
                                            text = "Změnit kategorii",
                                            fontWeight = FontWeight.SemiBold,
                                            color = BdsNavy
                                        )
                                    }
                                }
                            }
                        }

                        // Case 1: Chip linked to apartment (bytId != null)
                        if (!cip.bytId.isNullOrBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                                        Column {
                                            Text(
                                                text = "Vlastnictví čipu • Domovský vchod ${cip.cp}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = obyvatel?.cpAndProstorLabel ?: "Byt ${cip.bytId}",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = BdsNavy
                                            )
                                        }
                                    }

                                    if (obyvatel == null) {
                                        Text(
                                            text = "Načítám nebo nenalezen záznam v kolekci obyvatele/${cip.bytId}.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        DetailKeyValueRow(
                                            label = "Obyvatel / uživatel",
                                            value = obyvatel.uzivatel.ifBlank { "—" },
                                            icon = Icons.Filled.Person
                                        )
                                        if (obyvatel.vztah.isNotBlank()) {
                                            DetailKeyValueRow(
                                                label = "Vztah",
                                                value = obyvatel.vztah,
                                                icon = Icons.Filled.Badge
                                            )
                                        }
                                        if (obyvatel.podlazi != null) {
                                            DetailKeyValueRow(
                                                label = "Podlaží",
                                                value = "${obyvatel.podlazi}."
                                            )
                                        }
                                        if (obyvatel.pocetOsob != null) {
                                            DetailKeyValueRow(
                                                label = "Počet osob",
                                                value = obyvatel.pocetOsob.toString(),
                                                icon = Icons.Filled.Group
                                            )
                                        }
                                        if (obyvatel.email.isNotBlank()) {
                                            DetailKeyValueRow(
                                                label = "E-mail",
                                                value = obyvatel.email
                                            )
                                        }

                                        // Clickable phones to dial
                                        val phones = obyvatel.allPhones
                                        if (phones.isNotEmpty()) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = "Telefon (klepnutím vytočíte)",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                phones.forEach { phone ->
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = EmeraldSuccessBg,
                                                        border = BorderStroke(
                                                            1.dp,
                                                            EmeraldSuccess.copy(alpha = 0.35f)
                                                        ),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable {
                                                                val cleanTel = phone.filter {
                                                                    it.isDigit() || it == '+'
                                                                }
                                                                val intent = Intent(
                                                                    Intent.ACTION_DIAL,
                                                                    Uri.parse("tel:$cleanTel")
                                                                )
                                                                runCatching { context.startActivity(intent) }
                                                            }
                                                            .testTag("dial_phone_button")
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(
                                                                horizontal = 12.dp,
                                                                vertical = 10.dp
                                                            ),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Filled.Call,
                                                                contentDescription = "Vytočit číslo",
                                                                tint = EmeraldSuccess,
                                                                modifier = Modifier.size(18.dp)
                                                            )
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            Text(
                                                                text = phone,
                                                                style = MaterialTheme.typography.titleSmall,
                                                                fontFamily = JetBrainsMonoFontFamily,
                                                                fontWeight = FontWeight.Bold,
                                                                color = EmeraldSuccess
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Active chips summary for this apartment
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = BdsIceBlueBg.copy(alpha = 0.6f),
                                border = BorderStroke(1.dp, BdsIceBlueBorder),
                                modifier = Modifier.fillMaxWidth()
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
                                        Text(
                                            text = "Aktivní čipy na tento byt",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BdsNavy
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = BdsNavy
                                        ) {
                                            Text(
                                                text = "Celkem: ${popup.activeChipsForByt.size}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    if (popup.activeChipsForByt.isEmpty()) {
                                        Text(
                                            text = "Na tento byt není evidován žádný aktivní čip.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            popup.activeChipsForByt.forEach { activeChip ->
                                                val isCurrent = activeChip.kartaCislo == cip.kartaCislo
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (isCurrent) {
                                                        EmeraldSuccessBg
                                                    } else {
                                                        MaterialTheme.colorScheme.surface
                                                    },
                                                    border = BorderStroke(
                                                        width = if (isCurrent) 1.5.dp else 1.dp,
                                                        color = if (isCurrent) {
                                                            EmeraldSuccess
                                                        } else {
                                                            MaterialTheme.colorScheme.outlineVariant
                                                        }
                                                    ),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable(enabled = !isCurrent) {
                                                            onInspectOtherChip(activeChip.kartaCislo)
                                                        }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(
                                                            horizontal = 12.dp,
                                                            vertical = 8.dp
                                                        ),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = activeChip.kartaCislo,
                                                                style = MaterialTheme.typography.titleSmall,
                                                                fontFamily = JetBrainsMonoFontFamily,
                                                                fontWeight = FontWeight.Bold,
                                                                color = if (isCurrent) EmeraldSuccess else BdsNavy
                                                            )
                                                            if (activeChip.puvodniOznaceni.isNotBlank()) {
                                                                Text(
                                                                    text = activeChip.puvodniOznaceni,
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                        }
                                                        if (isCurrent) {
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = EmeraldSuccess
                                                            ) {
                                                                Text(
                                                                    text = "Aktuální",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                                    modifier = Modifier.padding(
                                                                        horizontal = 8.dp,
                                                                        vertical = 3.dp
                                                                    )
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            // Case 2: Service / Reserve chip (bytId == null)
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.Build,
                                            contentDescription = null,
                                            tint = BdsNavy,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = "Vlastnictví čipu • Domovský vchod ${cip.cp}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "Servisní / rezervní čip (bez bytu)",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = BdsNavy
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    DetailKeyValueRow(
                                        label = "Kategorie",
                                        value = cip.resolvedKategorie.labelCs
                                    )
                                    DetailKeyValueRow(
                                        label = "Původní označení",
                                        value = cip.puvodniOznaceni.ifBlank { "—" }
                                    )
                                    DetailKeyValueRow(
                                        label = "Vchod (č.p.)",
                                        value = cip.cp
                                    )
                                }
                            }
                        }

                        // Dedicated Allowed Doors card ("Otevírané dveře")
                        val doorAccess = remember(cip.kartaCislo, cip.povoleneDvere, cip.cp, cip.kategorie, pristupoveDvereConfig) {
                            pristupoveDvereConfig.resolveChipDoorAccess(cip)
                        }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (doorAccess.hasExtendedAccess) {
                                AmberWarningBg.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = when {
                                    doorAccess.hasExtendedAccess -> AmberWarning.copy(alpha = 0.65f)
                                    doorAccess.effectiveDoorIds.isEmpty() -> CoralError.copy(alpha = 0.5f)
                                    else -> BdsIceBlueBorder
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chip_allowed_doors_card")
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
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.DoorFront,
                                            contentDescription = null,
                                            tint = if (doorAccess.hasExtendedAccess) AmberWarning else BdsNavy,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Otevírané dveře",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BdsNavy
                                        )
                                    }
                                    when {
                                        doorAccess.hasExtendedAccess -> {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = AmberWarningBg,
                                                border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.5f)),
                                                modifier = Modifier.testTag("chip_extended_access_badge")
                                            ) {
                                                Text(
                                                    text = "Rozšířený přístup (${doorAccess.extendedBadgeLabel})",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = AmberWarning,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        doorAccess.effectiveDoorIds.isEmpty() -> {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = CoralErrorBg,
                                                border = BorderStroke(1.dp, CoralError.copy(alpha = 0.45f))
                                            ) {
                                                Text(
                                                    text = "Žádné dveře",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = CoralError,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        doorAccess.opensAllActiveDoors -> {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = EmeraldSuccessBg,
                                                border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.45f))
                                            ) {
                                                Text(
                                                    text = "Všechny dveře",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = EmeraldSuccess,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                if (doorAccess.effectiveDoors.isNotEmpty() || doorAccess.unknownDoorIds.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        doorAccess.effectiveDoors.forEach { door ->
                                            val isExtraDoor = !doorAccess.isServiceOrUni &&
                                                !door.cp.equals(cip.cp.trim(), ignoreCase = true)
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (isExtraDoor) AmberWarningBg else BdsIceBlueBg,
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isExtraDoor) AmberWarning.copy(alpha = 0.5f) else BdsIceBlueBorder
                                                )
                                            ) {
                                                Text(
                                                    text = door.displayShort,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isExtraDoor) AmberWarning else BdsNavy,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        doorAccess.unknownDoorIds.forEach { unknownId ->
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = CoralErrorBg,
                                                border = BorderStroke(1.dp, CoralError.copy(alpha = 0.4f))
                                            ) {
                                                Text(
                                                    text = unknownId,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    color = CoralError,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "Čip nemá povolen vstup přes žádné dveře.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CoralError
                                    )
                                }

                                if (doorAccess.isDefaultDerived) {
                                    Text(
                                        text = if (doorAccess.isServiceOrUni) {
                                            "(výchozí pro servis / UNI)"
                                        } else {
                                            "(výchozí dle domovského vchodu)"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (canManageDoorAccess) {
                                    OutlinedButton(
                                        onClick = { onOpenDoorAccessEditor(cip) },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, BdsNavy.copy(alpha = 0.65f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("edit_chip_doors_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DoorFront,
                                            contentDescription = null,
                                            tint = BdsNavy,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Upravit dveře",
                                            fontWeight = FontWeight.SemiBold,
                                            color = BdsNavy
                                        )
                                    }
                                }
                            }
                        }

                        // Validity & Note section
                        if (cip.platnostOd.isNotBlank() || cip.platnostDo.isNotBlank() || cip.poznamka.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (cip.platnostOd.isNotBlank() || cip.platnostDo.isNotBlank()) {
                                        Text(
                                            text = "Platnost: ${cip.platnostOd.ifBlank { "—" }} → ${cip.platnostDo.ifBlank { "neurčito" }}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (cip.poznamka.isNotBlank()) {
                                        Text(
                                            text = "Poznámka: ${cip.poznamka}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        // Stav revize section (synchronized in real time with BDS Portál)
                        val revStatus = cip.revisionStatus
                        val (revBadgeBg, revBadgeFg) = when (revStatus) {
                            CipRevisionStatus.PENDING_REVISION -> AmberWarningBg to AmberWarning
                            CipRevisionStatus.VERIFIED -> EmeraldSuccessBg to EmeraldSuccess
                            CipRevisionStatus.NO_REVISION -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                width = 1.dp,
                                color = when (revStatus) {
                                    CipRevisionStatus.PENDING_REVISION -> AmberWarning.copy(alpha = 0.55f)
                                    CipRevisionStatus.VERIFIED -> EmeraldSuccess.copy(alpha = 0.5f)
                                    CipRevisionStatus.NO_REVISION -> MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chip_revision_status_card")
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
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.FactCheck,
                                            contentDescription = null,
                                            tint = BdsNavy,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Stav revize",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = BdsNavy
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = revBadgeBg,
                                        border = BorderStroke(1.dp, revBadgeFg.copy(alpha = 0.35f)),
                                        modifier = Modifier.testTag("chip_revision_status_badge")
                                    ) {
                                        Text(
                                            text = revStatus.labelCs,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = revBadgeFg,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                if (cip.posledniRevize != null ||
                                    cip.reviziProvedl.isNotBlank() ||
                                    cip.revizeZdroj.isNotBlank() ||
                                    cip.revizePoznamka.isNotBlank()
                                ) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    cip.posledniRevize?.toDate()?.let { revDate ->
                                        DetailKeyValueRow(
                                            label = "Poslední revize",
                                            value = revisionDateFormatter.format(revDate)
                                        )
                                    }
                                    if (cip.reviziProvedl.isNotBlank()) {
                                        DetailKeyValueRow(
                                            label = "Ověřil",
                                            value = cip.reviziProvedl
                                        )
                                    }
                                    if (cip.revizeZdroj.isNotBlank()) {
                                        DetailKeyValueRow(
                                            label = "Zdroj",
                                            value = cip.revizeZdroj
                                        )
                                    }
                                    if (cip.revizePoznamka.isNotBlank()) {
                                        DetailKeyValueRow(
                                            label = "Poznámka",
                                            value = cip.revizePoznamka
                                        )
                                    }
                                } else {
                                    Text(
                                        text = if (cip.revizeNutna) {
                                            "Čip je zařazen do revize a čeká na fyzické ověření."
                                        } else {
                                            "Tento čip zatím neprošel fyzickou revizí."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (canPerformChipRevision) {
                                    OutlinedTextField(
                                        value = revisionNoteInput,
                                        onValueChange = { revisionNoteInput = it.take(500) },
                                        label = { Text("Poznámka k revizi (volitelná)") },
                                        placeholder = { Text("např. Ověřeno NFC čtečkou") },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("detail_revision_note_input")
                                    )

                                    Button(
                                        onClick = {
                                            if (cip.aktivni) {
                                                onVerifyChipRevision(cip, revisionNoteInput)
                                            } else {
                                                showVerifyDeactivatedConfirm = true
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = EmeraldSuccess,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("verify_chip_revision_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Ověřit čip v revizi",
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            onToggleChipRevisionRequired(cip, !cip.revizeNutna)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (cip.revizeNutna) {
                                                MaterialTheme.colorScheme.outline
                                            } else {
                                                AmberWarning.copy(alpha = 0.7f)
                                            }
                                        ),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = if (cip.revizeNutna) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                AmberWarning
                                            }
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("toggle_chip_revision_required_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Flag,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (cip.revizeNutna) "Zrušit požadavek" else "Vyžádat revizi",
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        // Dedicated Deaktivovat / Aktivovat action button
                        if (cip.aktivni) {
                            OutlinedButton(
                                onClick = {
                                    if (canEditDatabase) {
                                        showDeactivateConfirm = true
                                    } else {
                                        onDeactivateChip(cip)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (canEditDatabase) {
                                        CoralError.copy(alpha = 0.65f)
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                    }
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (canEditDatabase) {
                                        CoralErrorBg.copy(alpha = 0.65f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                    },
                                    contentColor = if (canEditDatabase) {
                                        CoralError
                                    } else {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("deactivate_chip_button")
                            ) {
                                Icon(
                                    imageVector = if (canEditDatabase) Icons.Filled.WarningAmber else Icons.Filled.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Deaktivovat",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Button(
                                onClick = { onActivateChip(cip, obyvatel) },
                                shape = RoundedCornerShape(10.dp),
                                colors = if (canEditDatabase) {
                                    ButtonDefaults.buttonColors(
                                        containerColor = EmeraldSuccess,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                                        contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("activate_chip_button")
                            ) {
                                Icon(
                                    imageVector = if (canEditDatabase) Icons.Filled.CheckCircle else Icons.Filled.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Aktivovat",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Handover protocol trigger button
                    Button(
                        onClick = onOpenHandoverProtocol,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BdsNavy,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_handover_from_scan_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Description,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Protokol o předání přístupového čipu",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Footer Buttons
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (cip == null) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dismiss_scan_button")
                        ) {
                            Text(stringResource(R.string.action_close))
                        }
                        Button(
                            onClick = { onAddOrEditChip(popup.queriedId, null) },
                            colors = if (canEditDatabase) {
                                ButtonDefaults.buttonColors()
                            } else {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                                    contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                )
                            },
                            modifier = Modifier
                                .weight(1.35f)
                                .testTag("add_scanned_chip_button")
                        ) {
                            Icon(
                                imageVector = if (canEditDatabase) Icons.Filled.Add else Icons.Filled.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Přidat do cipy")
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onAddOrEditChip(cip.kartaCislo, cip) },
                            border = BorderStroke(
                                1.dp,
                                if (canEditDatabase) {
                                    MaterialTheme.colorScheme.outline
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                }
                            ),
                            colors = if (canEditDatabase) {
                                ButtonDefaults.outlinedButtonColors()
                            } else {
                                ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("edit_scanned_chip_button")
                        ) {
                            Icon(
                                imageVector = if (canEditDatabase) Icons.Filled.Edit else Icons.Filled.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (cip.bytId == null) "Přiřadit / Upravit" else "Upravit")
                        }
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("confirm_scan_close_button")
                        ) {
                            Text(stringResource(R.string.action_close))
                        }
                    }
                }
            }
        }
    }

    if (showDeactivateConfirm && cip != null) {
        AlertDialog(
            onDismissRequest = { showDeactivateConfirm = false },
            title = {
                Text(
                    text = "Deaktivovat čip ${cip.kartaCislo}?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "Čip bude označen jako deaktivovaný (aktivni = false, povoleneDvere = [], puvodniOznaceni = \"deaktivován\", platnostOd = dnešní datum). Přiřazení k bytu a vchodu (${cip.bytId ?: "bez bytu"}, č.p. ${cip.cp}) zůstane zachováno.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeactivateConfirm = false
                        onDeactivateChip(cip)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoralError,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_deactivate_chip_button")
                ) {
                    Text("Deaktivovat", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeactivateConfirm = false },
                    modifier = Modifier.testTag("cancel_deactivate_chip_button")
                ) {
                    Text("Zrušit")
                }
            }
        )
    }

    if (showVerifyDeactivatedConfirm && cip != null) {
        AlertDialog(
            onDismissRequest = { showVerifyDeactivatedConfirm = false },
            title = {
                Text(
                    text = "Ověřit deaktivovaný čip ${cip.kartaCislo}?",
                    fontWeight = FontWeight.Bold,
                    color = CoralError
                )
            },
            text = {
                Text(
                    text = "Čip je označen jako DEAKTIVOVANÝ (aktivni = false). Skutečně chcete zapsat ověření v revizi?",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showVerifyDeactivatedConfirm = false
                        onVerifyChipRevision(cip, revisionNoteInput)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoralError,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Přesto ověřit", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showVerifyDeactivatedConfirm = false }) {
                    Text("Zrušit")
                }
            }
        )
    }

    if (showChangeCategoryDialog && isAdmin && cip != null) {
        ChangeChipCategoryDialog(
            cip = cip,
            obyvatele = allObyvatele,
            onConfirm = { targetKat, pickedResident, customCp, customDesignation, customAktivni ->
                onChangeCategory(
                    cip,
                    targetKat,
                    pickedResident,
                    customCp,
                    customDesignation,
                    customAktivni
                )
            },
            onDismiss = { showChangeCategoryDialog = false }
        )
    }
}

@Composable
private fun MetaChipBadge(label: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun DetailKeyValueRow(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(0.45f)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.55f)
        )
    }
}
