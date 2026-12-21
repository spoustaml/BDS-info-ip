package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.firebase.CipDocument
import com.example.data.firebase.CipRevisionStatus
import com.example.data.firebase.HandoverActionType
import com.example.data.firebase.ObyvatelDocument
import com.example.data.firebase.PredavaciProtokolRecord
import com.example.domain.HandoverProtocolFormatter
import com.example.ui.ResidentPopupState
import java.text.SimpleDateFormat
import java.util.Locale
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

@Composable
fun ResidentDetailDialog(
    popup: ResidentPopupState,
    canEditDatabase: Boolean,
    onDismiss: () -> Unit,
    onInspectChip: (CipDocument) -> Unit,
    onAddChipToResident: (ObyvatelDocument) -> Unit,
    onOpenHandoverProtocol: (ObyvatelDocument) -> Unit,
    onInspectHandoverProtocol: (PredavaciProtokolRecord) -> Unit
) {
    val context = LocalContext.current
    val ob = popup.obyvatel
    val inactiveChips = popup.allChips.filter { !it.aktivni }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("resident_detail_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 680.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BdsIceBlueBg)
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(BdsNavy.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Apartment,
                            contentDescription = null,
                            tint = BdsNavy,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ob.cpAndProstorLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = BdsNavy
                        )
                        Text(
                            text = "ID: ${ob.bytId} • ${ob.typProstoru}${if (popup.isFromCache) " • Offline paměť" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_resident_detail_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Zavřít"
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (popup.hasPendingWrites) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = BdsIceBlueBg,
                            border = BorderStroke(1.dp, BdsNavy.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("resident_pending_writes_badge")
                        ) {
                            Text(
                                text = "Čeká na odeslání do cloudu",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = BdsNavy,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    // Resident contact card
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
                            ResidentInfoRow(
                                label = "Obyvatel / uživatel",
                                value = ob.uzivatel.ifBlank { "Neuvedeno" },
                                icon = Icons.Filled.Person
                            )
                            if (ob.vztah.isNotBlank()) {
                                ResidentInfoRow(
                                    label = "Vztah",
                                    value = ob.vztah,
                                    icon = Icons.Filled.Badge
                                )
                            }
                            if (ob.podlazi != null) {
                                ResidentInfoRow(
                                    label = "Podlaží",
                                    value = "${ob.podlazi}."
                                )
                            }
                            if (ob.pocetOsob != null) {
                                ResidentInfoRow(
                                    label = "Počet osob",
                                    value = ob.pocetOsob.toString(),
                                    icon = Icons.Filled.Group
                                )
                            }
                            if (ob.email.isNotBlank()) {
                                ResidentInfoRow(
                                    label = "E-mail",
                                    value = ob.email,
                                    icon = Icons.Filled.Email
                                )
                            }

                            val phones = ob.allPhones
                            if (phones.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Text(
                                    text = "Telefonní kontakty (klepnutím vytočíte)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                phones.forEach { phone ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = EmeraldSuccessBg,
                                        border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val cleanTel = phone.filter { it.isDigit() || it == '+' }
                                                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleanTel"))
                                                runCatching { context.startActivity(intent) }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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

                    // Active chips for this apartment
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = BdsIceBlueBg.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, BdsIceBlueBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val verifiedActiveCount = popup.activeChips.count {
                                it.revisionStatus == CipRevisionStatus.VERIFIED
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Aktivní čipy bytu",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = BdsNavy
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (popup.activeChips.isNotEmpty()) {
                                        val allVerified = verifiedActiveCount == popup.activeChips.size
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (allVerified) EmeraldSuccessBg else AmberWarningBg,
                                            border = BorderStroke(
                                                1.dp,
                                                if (allVerified) {
                                                    EmeraldSuccess.copy(alpha = 0.4f)
                                                } else {
                                                    AmberWarning.copy(alpha = 0.4f)
                                                }
                                            ),
                                            modifier = Modifier.testTag("resident_verified_count_badge")
                                        ) {
                                            Text(
                                                text = "Ověřeno: $verifiedActiveCount/${popup.activeChips.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (allVerified) EmeraldSuccess else AmberWarning,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (popup.activeChips.isNotEmpty()) EmeraldSuccess else MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = "Aktivní: ${popup.activeChips.size}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (popup.activeChips.isNotEmpty()) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            if (popup.activeChips.isEmpty()) {
                                Text(
                                    text = "K tomuto bytu není přiřazen žádný aktivní čip.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                popup.activeChips.forEach { cip ->
                                    ResidentChipRow(
                                        cip = cip,
                                        onClick = { onInspectChip(cip) }
                                    )
                                }
                            }
                        }
                    }

                    if (inactiveChips.isNotEmpty()) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Deaktivované čipy bytu (${inactiveChips.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CoralError
                                )
                                inactiveChips.forEach { cip ->
                                    ResidentChipRow(
                                        cip = cip,
                                        onClick = { onInspectChip(cip) }
                                    )
                                }
                            }
                        }
                    }

                    // Handover protocol trigger button
                    Button(
                        onClick = { onOpenHandoverProtocol(ob) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BdsNavy,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("open_handover_from_resident_button")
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

                    // Real-time Shared Handover Protocol History (`predavaci_protokoly`)
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("resident_handover_history_section")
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
                                        imageVector = Icons.Filled.History,
                                        contentDescription = null,
                                        tint = BdsNavy,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Historie předávacích protokolů",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = BdsNavy
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = BdsIceBlueBg
                                ) {
                                    Text(
                                        text = "${popup.handoverProtocols.size}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = BdsNavy,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            if (popup.handoverProtocols.isEmpty()) {
                                Text(
                                    text = "Zatím nebyly k tomuto bytu odeslány žádné předávací protokoly.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                popup.handoverProtocols.forEach { protokol ->
                                    HandoverHistoryItemCard(
                                        record = protokol,
                                        onClick = { onInspectHandoverProtocol(protokol) }
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onAddChipToResident(ob) },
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
                            .weight(1.25f)
                            .testTag("add_chip_to_resident_button")
                    ) {
                        Icon(
                            imageVector = if (canEditDatabase) Icons.Filled.Add else Icons.Filled.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Přidat čip")
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Zavřít")
                    }
                }
            }
        }
    }
}

@Composable
private fun ResidentInfoRow(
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
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.55f)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResidentChipRow(
    cip: CipDocument,
    onClick: () -> Unit
) {
    val isActive = cip.aktivni
    val bg = if (isActive) MaterialTheme.colorScheme.surface else CoralErrorBg.copy(alpha = 0.55f)
    val tint = if (isActive) EmeraldSuccess else CoralError
    val badgeBg = if (isActive) EmeraldSuccessBg else CoralErrorBg
    val revStatus = cip.revisionStatus
    val revDateText = cip.posledniRevize?.toDate()?.let { date ->
        SimpleDateFormat("dd.MM.yyyy", Locale("cs", "CZ")).format(date)
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = BorderStroke(1.dp, if (isActive) MaterialTheme.colorScheme.outlineVariant else CoralError.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("resident_chip_row_${cip.kartaCislo}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isActive) Icons.Filled.CheckCircle else Icons.Filled.Nfc,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = cip.kartaCislo,
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = BdsNavy
                        )
                        if (cip.puvodniOznaceni.isNotBlank() || cip.poznamka.isNotBlank()) {
                            Text(
                                text = listOf(cip.puvodniOznaceni, cip.poznamka)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeBg
                ) {
                    Text(
                        text = if (isActive) "AKTIVNÍ" else "DEAKTIVOVÁN",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = tint,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val (revBg, revFg, revBorder, revIcon, revLabel) = when (revStatus) {
                    CipRevisionStatus.VERIFIED -> RevisionBadgeStyle(
                        bg = EmeraldSuccessBg,
                        fg = EmeraldSuccess,
                        border = EmeraldSuccess.copy(alpha = 0.35f),
                        icon = Icons.Filled.VerifiedUser,
                        label = if (revDateText != null) "Ověřeno • $revDateText" else "Ověřeno"
                    )
                    CipRevisionStatus.PENDING_REVISION -> RevisionBadgeStyle(
                        bg = AmberWarningBg,
                        fg = AmberWarning,
                        border = AmberWarning.copy(alpha = 0.4f),
                        icon = Icons.Filled.WarningAmber,
                        label = "Čeká na revizi"
                    )
                    CipRevisionStatus.NO_REVISION -> RevisionBadgeStyle(
                        bg = MaterialTheme.colorScheme.surfaceVariant,
                        fg = MaterialTheme.colorScheme.onSurfaceVariant,
                        border = MaterialTheme.colorScheme.outlineVariant,
                        icon = Icons.Filled.Info,
                        label = "Neověřeno"
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = revBg,
                    border = BorderStroke(1.dp, revBorder),
                    modifier = Modifier.testTag("resident_chip_revision_badge_${cip.kartaCislo}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = revIcon,
                            contentDescription = null,
                            tint = revFg,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = revLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = revFg
                        )
                    }
                }
            }
        }
    }
}

private data class RevisionBadgeStyle(
    val bg: androidx.compose.ui.graphics.Color,
    val fg: androidx.compose.ui.graphics.Color,
    val border: androidx.compose.ui.graphics.Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val label: String
)

@Composable
private fun HandoverHistoryItemCard(
    record: PredavaciProtokolRecord,
    onClick: () -> Unit
) {
    val isReturn = record.actionType == HandoverActionType.VRACENI
    val isFromPortal = record.odeslanoZ.equals(PredavaciProtokolRecord.SOURCE_PORTAL, ignoreCase = true)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isReturn) AmberWarningBg else EmeraldSuccessBg
                ) {
                    Text(
                        text = record.actionType.labelCs,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isReturn) AmberWarning else EmeraldSuccess,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isFromPortal) BdsIceBlueBg else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (isFromPortal) BdsIceBlueBorder else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Text(
                        text = record.odeslanoZ,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = BdsNavy,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = record.uzivatel.ifBlank { "—" },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (record.sentAtMillis > 0L) {
                        HandoverProtocolFormatter.formatTimestamp(record.sentAtMillis)
                    } else {
                        "Právě uloženo"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "Čipy (${record.predaneCipy.size}): ${
                    record.predaneCipy.joinToString(", ").ifBlank { "—" }
                }",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = BdsNavy
            )

            if (record.emailPrijemce.isNotBlank()) {
                Text(
                    text = "E-mail: ${record.emailPrijemce}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (record.poznamka.isNotBlank()) {
                Text(
                    text = "Poznámka: ${record.poznamka}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
