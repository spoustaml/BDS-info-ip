package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.firebase.CipDocument
import com.example.data.firebase.ObyvatelDocument
import com.example.data.firebase.RevizeCipuCampaignDocument
import com.example.ui.MainUiState
import com.example.ui.NfcHardwareStatus
import com.example.ui.RevisionFeedbackOutcome
import com.example.ui.RevisionScanEntry
import com.example.ui.RevisionSyncState
import com.example.ui.components.BdsCard
import com.example.ui.components.BdsSectionEyebrow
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
import java.util.Date
import java.util.Locale

@Composable
fun RevisionModeScreen(
    uiState: MainUiState,
    onClose: () -> Unit,
    onAutoVerifyChange: (Boolean) -> Unit,
    onNoteChange: (String) -> Unit,
    onManualLookup: (String) -> Unit,
    onConfirmVerify: (CipDocument, ObyvatelDocument?, String) -> Unit,
    onInspectChip: (kartaCislo: String) -> Unit,
    onClearSession: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    val revState = uiState.revisionMode
    val portalDb = uiState.portalDb
    val campaign = portalDb.revisionCampaign?.takeIf { it.aktivni }
    val canVerify = uiState.canPerformChipRevision

    var manualInput by remember { mutableStateOf("") }
    var pendingDeactivatedOverride by remember { mutableStateOf<RevisionScanEntry?>(null) }

    val timeFormatter = remember {
        SimpleDateFormat("HH:mm:ss", Locale.forLanguageTag("cs-CZ"))
    }
    val dateTimeFormatter = remember {
        SimpleDateFormat("d. M. yyyy HH:mm", Locale.forLanguageTag("cs-CZ"))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("revision_mode_screen")
    ) {
        // Top Header Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("revision_mode_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Ukončit režim revize",
                            tint = BdsNavy
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Režim revize čipů",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = BdsNavy
                        )
                        Text(
                            text = if (uiState.nfcStatus == NfcHardwareStatus.READY) {
                                "NFC připraveno • přikládejte čipy za sebou"
                            } else {
                                "Přikládejte čipy nebo zadejte kód ručně"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    // Session verified counter badge
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = EmeraldSuccessBg,
                        border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("revision_verified_count_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.FactCheck,
                                contentDescription = null,
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "${revState.verifiedCount}",
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldSuccess
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }

                // Sync / Connectivity strip
                val isOffline = portalDb.isOfflineMode
                val hasPending = portalDb.hasPendingWrites
                val stripBg = when {
                    isOffline -> AmberWarningBg
                    hasPending -> BdsIceBlueBg
                    else -> EmeraldSuccessBg.copy(alpha = 0.65f)
                }
                val stripFg = when {
                    isOffline -> AmberWarning
                    hasPending -> BdsNavy
                    else -> EmeraldSuccess
                }
                val stripIcon = when {
                    isOffline -> Icons.Filled.CloudOff
                    hasPending -> Icons.Filled.CloudSync
                    else -> Icons.Filled.CloudDone
                }
                val stripText = when {
                    isOffline -> "Offline režim – ověření se ukládají lokálně a odešlou se po připojení"
                    hasPending -> "Odesílání lokálně uložených ověření do BDS Portálu…"
                    else -> "Online • Synchronizováno v reálném čase s BDS Portálem"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(stripBg)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = stripIcon,
                        contentDescription = null,
                        tint = stripFg,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stripText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = stripFg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (revState.isProcessingScan) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        // Scrollable Body
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Active Revision Campaign Header Card (from nastaveni/revize_cipu)
            if (campaign != null) {
                item {
                    ActiveCampaignSummaryCard(
                        campaign = campaign,
                        pendingCount = portalDb.pendingRevisionChipCount,
                        dateTimeFormatter = dateTimeFormatter
                    )
                }
            }

            // Permission warning if user cannot write revisions
            if (!canVerify) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = AmberWarningBg,
                        border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.5f)),
                        modifier = Modifier.widthIn(max = 680.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = AmberWarning,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = if (!uiState.firebasePortal.isSignedIn) {
                                    "Nejste přihlášeni Google účtem. Pro ukládání revize se nejprve přihlaste."
                                } else {
                                    "Váš účet je v režimu čtení. Zapisovat revizi čipů může pouze správce nebo administrátor."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Hero Last Scan Result OR Waiting Pulse Zone
            item {
                val last = revState.lastResult
                if (last == null) {
                    WaitingForChipCard(
                        nfcReady = uiState.nfcStatus == NfcHardwareStatus.READY,
                        autoVerifyOnScan = revState.autoVerifyOnScan
                    )
                } else {
                    RevisionResultHeroCard(
                        entry = last,
                        doorConfig = uiState.portalDb.pristupoveDvereConfig,
                        canVerify = canVerify,
                        timeFormatter = timeFormatter,
                        dateTimeFormatter = dateTimeFormatter,
                        onConfirmVerify = { cip, obyvatel ->
                            onConfirmVerify(cip, obyvatel, revState.noteInput)
                        },
                        onRequestDeactivatedOverride = { entry ->
                            pendingDeactivatedOverride = entry
                        },
                        onInspectChip = onInspectChip
                    )
                }
            }

            // Quick Controls: Auto-verify toggle, Optional note, Manual code input
            item {
                BdsCard(modifier = Modifier.widthIn(max = 680.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Automaticky ověřit po přiložení",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (revState.autoVerifyOnScan) {
                                    "Aktivní čip se ihned označí jako ověřený bez dalšího klikání"
                                } else {
                                    "Po přiložení čipu zobrazí náhled a ověření potvrdíte tlačítkem"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = revState.autoVerifyOnScan,
                            onCheckedChange = onAutoVerifyChange,
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = EmeraldSuccess,
                                checkedThumbColor = Color.White
                            ),
                            modifier = Modifier.testTag("revision_auto_verify_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = revState.noteInput,
                        onValueChange = onNoteChange,
                        label = { Text("Poznámka k ověření (volitelná)") },
                        placeholder = { Text("např. Ověřeno NFC čtečkou") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("revision_note_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = manualInput,
                            onValueChange = { manualInput = it },
                            label = { Text("Ruční zadání kódu čipu (Wiegand / HEX)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (manualInput.isNotBlank()) {
                                        onManualLookup(manualInput)
                                        manualInput = ""
                                    }
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("revision_manual_code_input")
                        )
                        Button(
                            onClick = {
                                if (manualInput.isNotBlank()) {
                                    onManualLookup(manualInput)
                                    manualInput = ""
                                }
                            },
                            enabled = manualInput.isNotBlank() && !revState.isProcessingScan,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BdsNavy,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("revision_manual_lookup_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = "Ověřit zadaný kód",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Session History Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BdsSectionEyebrow(
                        text = "Naposledy ověřené v této relaci (${revState.sessionEntries.size})"
                    )
                    if (revState.sessionEntries.isNotEmpty()) {
                        TextButton(
                            onClick = onClearSession,
                            modifier = Modifier.testTag("revision_clear_session_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteSweep,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Vymazat seznam")
                        }
                    }
                }
            }

            if (revState.sessionEntries.isEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = BdsIceBlueBg.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, BdsIceBlueBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 680.dp)
                    ) {
                        Text(
                            text = "Zatím nebyl v této relaci načten žádný čip. Přiložte první čip k zadní straně telefonu.",
                            style = MaterialTheme.typography.bodySmall,
                            color = BdsNavy,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(
                    items = revState.sessionEntries,
                    key = { it.id }
                ) { entry ->
                    RevisionSessionRow(
                        entry = entry,
                        doorConfig = uiState.portalDb.pristupoveDvereConfig,
                        timeFormatter = timeFormatter,
                        onClick = { onInspectChip(entry.kartaCislo) }
                    )
                }
            }
        }
    }

    // Explicit admin/manager confirmation dialog before verifying a deactivated chip
    val deactivatedEntry = pendingDeactivatedOverride
    if (deactivatedEntry != null && deactivatedEntry.cip != null) {
        AlertDialog(
            onDismissRequest = { pendingDeactivatedOverride = null },
            title = {
                Text(
                    text = "Ověřit deaktivovaný čip ${deactivatedEntry.kartaCislo}?",
                    fontWeight = FontWeight.Bold,
                    color = CoralError
                )
            },
            text = {
                Text(
                    text = "Tento čip je v databázi veden jako DEAKTIVOVANÝ (aktivni = false). " +
                        "Skutečně chcete zapsat dnešní datum revize i přes deaktivovaný stav? " +
                        "Stav aktivace čipu zůstane nezměněn.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cip = deactivatedEntry.cip
                        val ob = deactivatedEntry.obyvatel
                        pendingDeactivatedOverride = null
                        onConfirmVerify(cip, ob, revState.noteInput)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CoralError,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("confirm_deactivated_revision_override_button")
                ) {
                    Text("Přesto ověřit", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeactivatedOverride = null }) {
                    Text("Zrušit")
                }
            }
        )
    }
}

@Composable
private fun ActiveCampaignSummaryCard(
    campaign: RevizeCipuCampaignDocument,
    pendingCount: Int,
    dateTimeFormatter: SimpleDateFormat
) {
    val total = campaign.celkemKRevizi.coerceAtLeast(pendingCount)
    val done = (total - pendingCount).coerceAtLeast(0)
    val progress = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f

    Surface(
        shape = MaterialTheme.shapes.large,
        color = BdsIceBlueBg,
        border = BorderStroke(1.5.dp, BdsNavy.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .testTag("revision_active_campaign_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = campaign.resolvedTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = BdsNavy,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = BdsNavy
                ) {
                    Text(
                        text = "Zbývá: $pendingCount",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = "Rozsah: ${campaign.resolvedScope}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (campaign.poznamka.isNotBlank()) {
                Text(
                    text = "Pokyn: ${campaign.poznamka}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = BdsNavy
                )
            }

            if (total > 0) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = EmeraldSuccess,
                    trackColor = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Ověřeno v kampani: $done / $total",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    campaign.zahajenoDne?.toDate()?.let { startedDate ->
                        Text(
                            text = "Od ${dateTimeFormatter.format(startedDate)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WaitingForChipCard(
    nfcReady: Boolean,
    autoVerifyOnScan: Boolean
) {
    val infiniteTransition = rememberInfiniteTransition(label = "rev_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400),
            repeatMode = RepeatMode.Restart
        ),
        label = "rev_pulse_scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400),
            repeatMode = RepeatMode.Restart
        ),
        label = "rev_pulse_alpha"
    )

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = Color.White,
        border = BorderStroke(1.5.dp, BdsNavy.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .testTag("revision_waiting_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(88.dp),
                contentAlignment = Alignment.Center
            ) {
                if (nfcReady) {
                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .scale(pulseScale)
                            .alpha(pulseAlpha)
                            .clip(CircleShape)
                            .border(2.dp, EmeraldSuccess, CircleShape)
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = BdsIceBlueBg,
                    border = BorderStroke(1.5.dp, BdsNavy.copy(alpha = 0.4f)),
                    modifier = Modifier.size(66.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Contactless,
                            contentDescription = null,
                            tint = BdsNavy,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Přiložte čip k telefonu",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = BdsNavy
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (autoVerifyOnScan) {
                    "Režim automatického ověření je zapnutý — čip se ihned ověří a zapíše do BDS Portálu."
                } else {
                    "Režim ručního potvrzení — po přiložení čipu zkontrolujete údaje a potvrdíte ověření."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RevisionResultHeroCard(
    entry: RevisionScanEntry,
    doorConfig: com.example.data.firebase.PristupoveDvereConfig,
    canVerify: Boolean,
    timeFormatter: SimpleDateFormat,
    dateTimeFormatter: SimpleDateFormat,
    onConfirmVerify: (CipDocument, ObyvatelDocument?) -> Unit,
    onRequestDeactivatedOverride: (RevisionScanEntry) -> Unit,
    onInspectChip: (String) -> Unit
) {
    val (bg, border, accent, headline, icon) = when (entry.outcome) {
        RevisionFeedbackOutcome.VERIFIED -> ResultPalette(
            bg = EmeraldSuccessBg,
            border = EmeraldSuccess,
            accent = EmeraldSuccess,
            headline = "OVĚŘENO V REVIZI",
            icon = Icons.Filled.CheckCircle
        )
        RevisionFeedbackOutcome.READY_TO_VERIFY -> ResultPalette(
            bg = BdsIceBlueBg,
            border = BdsNavy,
            accent = BdsNavy,
            headline = "PŘIPRAVENO K OVĚŘENÍ",
            icon = Icons.AutoMirrored.Filled.FactCheck
        )
        RevisionFeedbackOutcome.ALREADY_VERIFIED -> ResultPalette(
            bg = BdsIceBlueBg,
            border = BdsNavy.copy(alpha = 0.7f),
            accent = BdsNavy,
            headline = "ČIP UŽ BYL OVĚŘEN",
            icon = Icons.Filled.Info
        )
        RevisionFeedbackOutcome.DEACTIVATED_WARNING -> ResultPalette(
            bg = CoralErrorBg,
            border = CoralError,
            accent = CoralError,
            headline = "POZOR – DEAKTIVOVANÝ ČIP",
            icon = Icons.Filled.WarningAmber
        )
        RevisionFeedbackOutcome.UNKNOWN_CHIP -> ResultPalette(
            bg = CoralErrorBg,
            border = CoralError,
            accent = CoralError,
            headline = "NEZNÁMÝ ČIP – NENALEZEN V EVIDENCI",
            icon = Icons.Filled.ErrorOutline
        )
        RevisionFeedbackOutcome.NO_PERMISSION -> ResultPalette(
            bg = AmberWarningBg,
            border = AmberWarning,
            accent = AmberWarning,
            headline = "NEDOSTATEČNÁ OPRÁVNĚNÍ",
            icon = Icons.Filled.WarningAmber
        )
        RevisionFeedbackOutcome.ERROR -> ResultPalette(
            bg = CoralErrorBg,
            border = CoralError,
            accent = CoralError,
            headline = "CHYBA UKLÁDÁNÍ REVIZE",
            icon = Icons.Filled.ErrorOutline
        )
    }

    val unitLine = when {
        entry.obyvatel != null -> entry.obyvatel.cpAndProstorLabel
        entry.cip != null && !entry.cip.bytId.isNullOrBlank() -> "Byt ${entry.cip.bytId} (č.p. ${entry.cip.cp})"
        entry.cip != null -> "Vchod ${entry.cip.cp} • ${entry.cip.resolvedKategorie.labelCs}"
        else -> null
    }
    val userLine = entry.obyvatel?.uzivatel?.takeIf { it.isNotBlank() }
        ?: entry.cip?.puvodniOznaceni?.takeIf { it.isNotBlank() }

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = bg,
        border = BorderStroke(2.dp, border),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .testTag("revision_result_hero_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = accent
                    )
                    Text(
                        text = "Čip ${entry.kartaCislo} • ${timeFormatter.format(Date(entry.scannedAtMillis))}",
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (unitLine != null || userLine != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, border.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (unitLine != null) {
                            Text(
                                text = unitLine,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = BdsNavy
                            )
                        }
                        if (userLine != null) {
                            Text(
                                text = userLine,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        val cipObj = entry.cip
                        if (cipObj != null) {
                            val doorAccess = remember(cipObj.kartaCislo, cipObj.povoleneDvere, cipObj.cp, cipObj.kategorie, doorConfig) {
                                doorConfig.resolveChipDoorAccess(cipObj)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (doorAccess.hasExtendedAccess) AmberWarningBg else BdsIceBlueBg,
                                border = BorderStroke(
                                    1.dp,
                                    if (doorAccess.hasExtendedAccess) AmberWarning.copy(alpha = 0.55f) else BdsIceBlueBorder
                                )
                            ) {
                                Text(
                                    text = buildString {
                                        append("Dveře: ${doorAccess.compactLabel}")
                                        if (doorAccess.hasExtendedAccess && doorAccess.extendedBadgeLabel != null) {
                                            append(" • Rozšířený přístup (${doorAccess.extendedBadgeLabel})")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (doorAccess.hasExtendedAccess) AmberWarning else BdsNavy,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            com.example.ui.components.ChipSyncStatusBadge(status = cipObj.resolvedSyncStatus)
                        }
                    }
                }
            }

            // Specific contextual message
            val contextMessage = when (entry.outcome) {
                RevisionFeedbackOutcome.ALREADY_VERIFIED -> {
                    val prevDateStr = entry.previouslyVerifiedAtMillis?.let {
                        dateTimeFormatter.format(Date(it))
                    } ?: "dříve"
                    val prevBy = entry.previouslyVerifiedBy.ifBlank { "Správce" }
                    "Čip už byl ověřen dne $prevDateStr ($prevBy)."
                }
                RevisionFeedbackOutcome.UNKNOWN_CHIP -> {
                    "Wiegand kód ${entry.kartaCislo} není evidován v kolekci cipy. Můžete otevřít detail a čip zaevidovat."
                }
                else -> entry.message
            }
            if (contextMessage.isNotBlank()) {
                Text(
                    text = contextMessage,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (entry.outcome == RevisionFeedbackOutcome.DEACTIVATED_WARNING) {
                        FontWeight.Bold
                    } else {
                        FontWeight.Medium
                    },
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Sync state pill on VERIFIED
            if (entry.outcome == RevisionFeedbackOutcome.VERIFIED) {
                val isQueued = entry.syncState == RevisionSyncState.QUEUED_OFFLINE
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isQueued) AmberWarningBg else Color.White,
                    border = BorderStroke(1.dp, if (isQueued) AmberWarning else EmeraldSuccess.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isQueued) Icons.Filled.CloudSync else Icons.Filled.CloudDone,
                            contentDescription = null,
                            tint = if (isQueued) AmberWarning else EmeraldSuccess,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = entry.syncState.labelCs,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isQueued) AmberWarning else EmeraldSuccess
                        )
                    }
                }
            }

            // Contextual action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (entry.outcome) {
                    RevisionFeedbackOutcome.READY_TO_VERIFY -> {
                        if (entry.cip != null && canVerify) {
                            Button(
                                onClick = { onConfirmVerify(entry.cip, entry.obyvatel) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldSuccess,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .heightIn(min = 48.dp)
                                    .testTag("revision_confirm_verify_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ověřit čip v revizi", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    RevisionFeedbackOutcome.ALREADY_VERIFIED -> {
                        if (entry.cip != null && canVerify) {
                            Button(
                                onClick = { onConfirmVerify(entry.cip, entry.obyvatel) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BdsNavy,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1.5f)
                                    .heightIn(min = 48.dp)
                                    .testTag("revision_reverify_today_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Aktualizovat ověření na dnešní", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    RevisionFeedbackOutcome.DEACTIVATED_WARNING -> {
                        if (entry.cip != null && canVerify) {
                            OutlinedButton(
                                onClick = { onRequestDeactivatedOverride(entry) },
                                border = BorderStroke(1.dp, CoralError),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = Color.White,
                                    contentColor = CoralError
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1.2f)
                                    .heightIn(min = 48.dp)
                                    .testTag("revision_override_deactivated_button")
                            ) {
                                Text("Přesto ověřit", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    else -> Unit
                }

                OutlinedButton(
                    onClick = { onInspectChip(entry.kartaCislo) },
                    border = BorderStroke(1.dp, border.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White,
                        contentColor = BdsNavy
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("revision_open_chip_detail_button")
                ) {
                    Text(
                        text = if (entry.outcome == RevisionFeedbackOutcome.UNKNOWN_CHIP) {
                            "Detail / Přidat"
                        } else {
                            "Detail čipu"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

private data class ResultPalette(
    val bg: Color,
    val border: Color,
    val accent: Color,
    val headline: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

@Composable
private fun RevisionSessionRow(
    entry: RevisionScanEntry,
    doorConfig: com.example.data.firebase.PristupoveDvereConfig,
    timeFormatter: SimpleDateFormat,
    onClick: () -> Unit
) {
    val (badgeBg, badgeFg, badgeText) = when (entry.outcome) {
        RevisionFeedbackOutcome.VERIFIED -> Triple(EmeraldSuccessBg, EmeraldSuccess, "Ověřeno")
        RevisionFeedbackOutcome.READY_TO_VERIFY -> Triple(BdsIceBlueBg, BdsNavy, "Čeká")
        RevisionFeedbackOutcome.ALREADY_VERIFIED -> Triple(BdsIceBlueBg, BdsNavy, "Již ověřeno")
        RevisionFeedbackOutcome.DEACTIVATED_WARNING -> Triple(CoralErrorBg, CoralError, "Deaktivovaný")
        RevisionFeedbackOutcome.UNKNOWN_CHIP -> Triple(CoralErrorBg, CoralError, "Neznámý")
        RevisionFeedbackOutcome.NO_PERMISSION -> Triple(AmberWarningBg, AmberWarning, "Bez oprávnění")
        RevisionFeedbackOutcome.ERROR -> Triple(CoralErrorBg, CoralError, "Chyba")
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 680.dp)
            .clickable(onClick = onClick)
            .testTag("revision_session_row_${entry.kartaCislo}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = entry.kartaCislo,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = BdsNavy
                    )
                    Text(
                        text = timeFormatter.format(Date(entry.scannedAtMillis)),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val subtitle = buildString {
                    val unit = entry.obyvatel?.cpAndProstorLabel
                        ?: entry.cip?.let { "Vchod ${it.cp}" }
                        ?: "Nenalezen v databázi"
                    append(unit)
                    val person = entry.obyvatel?.uzivatel?.takeIf { it.isNotBlank() }
                        ?: entry.cip?.puvodniOznaceni?.takeIf { it.isNotBlank() }
                    if (person != null) {
                        append(" • ")
                        append(person)
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val rowCip = entry.cip
                if (rowCip != null) {
                    val doorAccess = remember(rowCip.kartaCislo, rowCip.povoleneDvere, rowCip.cp, rowCip.kategorie, doorConfig) {
                        doorConfig.resolveChipDoorAccess(rowCip)
                    }
                    Text(
                        text = buildString {
                            append("Dveře: ${doorAccess.compactLabel}")
                            if (doorAccess.hasExtendedAccess && doorAccess.extendedBadgeLabel != null) {
                                append(" • Rozšířený přístup (${doorAccess.extendedBadgeLabel})")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (doorAccess.hasExtendedAccess) FontWeight.Bold else FontWeight.Medium,
                        color = if (doorAccess.hasExtendedAccess) AmberWarning else BdsNavy,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (rowCip.resolvedSyncStatus != com.example.data.firebase.ChipSyncStatus.SYNCED) {
                        Spacer(modifier = Modifier.height(2.dp))
                        com.example.ui.components.ChipSyncStatusBadge(status = rowCip.resolvedSyncStatus)
                    }
                }
                if (entry.outcome == RevisionFeedbackOutcome.VERIFIED &&
                    entry.syncState == RevisionSyncState.QUEUED_OFFLINE
                ) {
                    Text(
                        text = "Uloženo lokálně – čeká na synchronizaci",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberWarning,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = badgeBg,
                border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.35f))
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = badgeFg,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
