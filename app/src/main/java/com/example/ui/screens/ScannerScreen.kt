package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.firebase.AppServiceFeature
import com.example.data.firebase.PortalConnectionStatus
import com.example.data.local.ScanHistoryEntity
import com.example.ui.MainUiState
import com.example.ui.NfcHardwareStatus
import com.example.ui.components.BdsCard
import com.example.ui.components.BdsIceBluePanel
import com.example.ui.components.BdsOutlinedActionButton
import com.example.ui.components.BdsPrimaryButton
import com.example.ui.components.BdsSectionEyebrow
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScannerScreen(
    uiState: MainUiState,
    onOpenNfcSettings: () -> Unit,
    onOpenRegistration: () -> Unit,
    onRequireNfcRegistration: () -> Unit,
    onGoogleSignInClick: () -> Unit,
    onSwitchGoogleAccount: () -> Unit,
    onReconnectPortal: () -> Unit,
    onStartRevisionMode: () -> Unit,
    onInspectScan: (ScanHistoryEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "nfc_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_alpha"
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Active Chip Revision Campaign Banner (`nastaveni/revize_cipu` when aktivni == true)
        val activeCampaign = uiState.portalDb.revisionCampaign?.takeIf { it.aktivni }
        if (activeCampaign != null) {
            item {
                val pendingCount = uiState.portalDb.pendingRevisionChipCount
                val totalPlanned = activeCampaign.celkemKRevizi.coerceAtLeast(pendingCount)
                val verifiedInCampaign = (totalPlanned - pendingCount).coerceAtLeast(0)
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = EmeraldSuccessBg,
                    border = BorderStroke(1.5.dp, EmeraldSuccess.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .testTag("active_revision_campaign_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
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
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(EmeraldSuccess.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.FactCheck,
                                        contentDescription = null,
                                        tint = EmeraldSuccess,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "PROBÍHÁ REVIZE ČIPŮ",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = EmeraldSuccess
                                    )
                                    Text(
                                        text = activeCampaign.resolvedTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = BdsNavy
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = EmeraldSuccess
                            ) {
                                Text(
                                    text = if (totalPlanned > 0) {
                                        "$verifiedInCampaign / $totalPlanned"
                                    } else {
                                        "Zbývá: $pendingCount"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = "Rozsah: ${activeCampaign.resolvedScope} • Čeká na ověření: $pendingCount",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        if (activeCampaign.poznamka.isNotBlank()) {
                            Text(
                                text = activeCampaign.poznamka,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = BdsNavy
                            )
                        }

                        BdsPrimaryButton(
                            text = "Spustit režim revize",
                            onClick = onStartRevisionMode,
                            icon = Icons.AutoMirrored.Filled.FactCheck,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("start_revision_mode_banner_button")
                        )
                    }
                }
            }
        }

        // Firebase Registration & Service Policy status banner
        item {
            val portal = uiState.firebasePortal
            val reg = portal.myRegistration
            val remainingDaily = portal.remainingDailyNfcScans
            val bannerTitle = when {
                portal.globalPolicy.openAccessInitialBuild -> "Otevřený režim: Všechny funkce dostupné"
                portal.hasUnlimitedNfc -> "Registrace schválena (${reg?.fullName?.ifBlank { portal.googleEmail } ?: portal.googleEmail})"
                portal.isSignedIn && reg?.resolvedStatus == com.example.data.firebase.UserAccountStatus.PENDING ->
                    "Registrace čeká na schválení"
                portal.isSignedIn && reg?.resolvedStatus == com.example.data.firebase.UserAccountStatus.SUSPENDED ->
                    "Účet byl pozastaven"
                portal.isSignedIn -> "Žádost o registraci neodeslána"
                else -> "Omezený režim bez registrace"
            }
            val bannerDesc = when {
                portal.globalPolicy.openAccessInitialBuild ->
                    "Všechny funkce jsou povoleny autorem. Registraci a služby spravujete v menu."
                portal.hasUnlimitedNfc ->
                    "Skenování NFC čipů je neomezené. Další funkce se řídí povolenými službami."
                reg?.resolvedStatus == com.example.data.firebase.UserAccountStatus.SUSPENDED ->
                    "Váš účet je pozastaven. Kontaktujte správce portálu."
                portal.globalPolicy.requireRegNfcScan ->
                    "Skenování NFC čipů i správa databáze vyžadují schválenou registraci."
                remainingDaily > 0 ->
                    "Bez schválené registrace lze naskenovat max. 1 čip denně (dnes zbývá $remainingDaily z ${portal.dailyNfcLimit})."
                else ->
                    "Denní limit skenování vyčerpán (${portal.todayNfcScanCount} / ${portal.dailyNfcLimit} dnes). Pro neomezené skenování odešlete registraci ke schválení."
            }
            BdsIceBluePanel(modifier = Modifier.widthIn(max = 680.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = bannerTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = BdsNavy
                        )
                        Text(
                            text = bannerDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    BdsPrimaryButton(
                        text = if (portal.isSignedIn) "Služby" else "Registrace",
                        onClick = onOpenRegistration,
                        icon = Icons.Filled.VerifiedUser,
                        modifier = Modifier.testTag("scanner_open_registration_button")
                    )
                }
            }
        }

        val portalDb = uiState.portalDb
        if (portalDb.connectionStatus == PortalConnectionStatus.AUTH_REQUIRED ||
            portalDb.connectionStatus == PortalConnectionStatus.ERROR
        ) {
            val isPermissionDenied =
                portalDb.errorMessage?.contains("PERMISSION_DENIED", ignoreCase = true) == true
            val signedInEmail = uiState.firebasePortal.googleEmail.ifBlank {
                uiState.firebasePortal.myRegistration?.email.orEmpty()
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
                        Text(
                            text = when {
                                portalDb.connectionStatus == PortalConnectionStatus.AUTH_REQUIRED ->
                                    "Databáze ${portalDb.projectId} vyžaduje přihlášení Googlem"
                                isPermissionDenied && uiState.firebasePortal.isSignedIn ->
                                    "Přístup k databázi BDS Portál zamítnut"
                                else ->
                                    "Databáze ${portalDb.projectId}: ${portalDb.connectionStatus.labelCs}"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = CoralError
                        )
                        Text(
                            text = when {
                                portalDb.connectionStatus == PortalConnectionStatus.AUTH_REQUIRED ->
                                    "Pro načtení čipů a obyvatel ze sdílené databáze ${portalDb.databaseName} se přihlaste Google účtem."
                                isPermissionDenied && uiState.firebasePortal.isSignedIn ->
                                    buildString {
                                        append("Přihlášený Google účet")
                                        if (signedInEmail.isNotBlank()) append(" ($signedInEmail)")
                                        append(" zatím nemá schválený přístup ke sdílené databázi webového BDS Portálu.\n\n")
                                        append("Schválení v mobilních Službách je samostatné. Pro načtení čipů a obyvatel je nutné tento Google účet registrovat a schválit také ve webovém BDS Portálu (Správa uživatelů).")
                                    }
                                else ->
                                    portalDb.errorMessage ?: "Zkontrolujte připojení a pravidla Firestore (${portalDb.databaseName})."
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
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("scanner_reconnect_portal_button")
                            )
                            if (!uiState.firebasePortal.isSignedIn) {
                                BdsPrimaryButton(
                                    text = "Přihlásit Googlem",
                                    onClick = onGoogleSignInClick,
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .testTag("scanner_google_sign_in_button")
                                )
                            } else if (isPermissionDenied) {
                                BdsPrimaryButton(
                                    text = "Přepnout účet",
                                    onClick = onSwitchGoogleAccount,
                                    modifier = Modifier
                                        .weight(1.1f)
                                        .testTag("scanner_switch_google_account_button")
                                )
                            }
                        }
                    }
                }
            }
        }

        // Main Light Portal Card (no dark banner, crisp white & ice-blue)
        item {
            BdsCard(modifier = Modifier.widthIn(max = 680.dp)) {
                Text(
                    text = "Čtečka přístupových čipů",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Přiložte přístupový čip nebo kartu k zadní straně telefonu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(14.dp))

                val canScanNfc = uiState.firebasePortal.canUse(AppServiceFeature.NFC_SCAN)
                val zoneBg = if (canScanNfc) {
                    BdsIceBlueBg
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                }
                val zoneBorder = if (canScanNfc) {
                    BdsNavy.copy(alpha = 0.75f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                }
                val zoneAccent = if (canScanNfc) {
                    BdsNavy
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.48f)
                }

                // Bright Ice-Blue NFC Scanner Zone (grayed out & clickable when registration required)
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = zoneBg,
                    border = BorderStroke(1.5.dp, zoneBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (!canScanNfc) {
                                Modifier.clickable(onClick = onRequireNfcRegistration)
                            } else {
                                Modifier
                            }
                        )
                        .testTag("nfc_scanner_zone")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier.size(96.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (canScanNfc && uiState.nfcStatus == NfcHardwareStatus.READY) {
                                Box(
                                    modifier = Modifier
                                        .size(86.dp)
                                        .scale(pulseScale)
                                        .alpha(pulseAlpha)
                                        .clip(CircleShape)
                                        .border(2.dp, BdsNavy, CircleShape)
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = if (canScanNfc) Color.White else MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                                border = BorderStroke(
                                    1.5.dp,
                                    if (canScanNfc) BdsIceBlueBorder else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier.size(72.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (canScanNfc) Icons.Filled.Contactless else Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = zoneAccent,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        val statusTitle = if (!canScanNfc) {
                            "Skenování NFC čipů je neaktivní"
                        } else {
                            when (uiState.nfcStatus) {
                                NfcHardwareStatus.READY -> stringResource(R.string.nfc_ready_title)
                                NfcHardwareStatus.DISABLED -> stringResource(R.string.nfc_disabled_title)
                                NfcHardwareStatus.UNSUPPORTED -> stringResource(R.string.nfc_unsupported_title)
                            }
                        }
                        val statusDesc = if (!canScanNfc) {
                            "Klepnutím otevřete výzvu k registraci a povolení neomezeného skenování."
                        } else {
                            when (uiState.nfcStatus) {
                                NfcHardwareStatus.READY -> stringResource(R.string.nfc_ready_desc)
                                NfcHardwareStatus.DISABLED -> stringResource(R.string.nfc_disabled_desc)
                                NfcHardwareStatus.UNSUPPORTED -> stringResource(R.string.nfc_unsupported_desc)
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (canScanNfc) Icons.Filled.Nfc else Icons.Filled.Lock,
                                contentDescription = null,
                                tint = zoneAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = statusTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = zoneAccent
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = statusDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (canScanNfc && uiState.nfcStatus == NfcHardwareStatus.DISABLED) {
                            Spacer(modifier = Modifier.height(12.dp))
                            BdsPrimaryButton(
                                text = stringResource(R.string.action_open_nfc_settings),
                                onClick = onOpenNfcSettings,
                                icon = Icons.Filled.Settings,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("open_nfc_settings_button")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                BdsOutlinedActionButton(
                    text = if (uiState.portalDb.pendingRevisionChipCount > 0) {
                        "Režim revize čipů (čeká: ${uiState.portalDb.pendingRevisionChipCount})"
                    } else {
                        "Režim revize čipů"
                    },
                    onClick = onStartRevisionMode,
                    icon = Icons.AutoMirrored.Filled.FactCheck,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_revision_mode_button")
                )
            }
        }

        // Quick Metrics Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BdsCard(modifier = Modifier.weight(1f)) {
                    BdsSectionEyebrow(text = "Čipy")
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Storage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = uiState.chipCount.toString(),
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                BdsCard(modifier = Modifier.weight(1f)) {
                    BdsSectionEyebrow(text = "Byty")
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Storage,
                            contentDescription = null,
                            tint = BdsNavy,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = uiState.residentCount.toString(),
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                BdsCard(modifier = Modifier.weight(1f)) {
                    BdsSectionEyebrow(text = stringResource(R.string.stat_scans_today))
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = BdsExcelGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = uiState.todayScanCount.toString(),
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Recent 5 Scans Card
        item {
            val timeFormatter = remember {
                SimpleDateFormat("HH:mm:ss", Locale.forLanguageTag("cs-CZ"))
            }
            BdsCard(modifier = Modifier.widthIn(max = 680.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BdsSectionEyebrow(text = stringResource(R.string.last_scan_label))
                    if (uiState.recentScans.isNotEmpty()) {
                        Text(
                            text = "${uiState.recentScans.size} / 5",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (uiState.recentScans.isEmpty()) {
                    BdsIceBluePanel {
                        Text(
                            text = stringResource(R.string.no_scans_yet),
                            style = MaterialTheme.typography.bodySmall,
                            color = BdsNavy
                        )
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("recent_scans_list")
                    ) {
                        uiState.recentScans.take(5).forEach { scan ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onInspectScan(scan) }
                                    .testTag("recent_scan_card_${scan.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val badgeBg = if (scan.isMatched) EmeraldSuccessBg else AmberWarningBg
                                    val badgeTint = if (scan.isMatched) EmeraldSuccess else AmberWarning
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(badgeBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (scan.isMatched) {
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
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = scan.matchedDisplayName ?: "Neznámý čip",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = timeFormatter.format(Date(scan.timestamp)),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = "Číslo čipu: ${scan.calculatedId}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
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
}
