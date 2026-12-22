package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.firebase.AppServiceFeature
import com.example.data.firebase.GlobalServicePolicy
import com.example.data.firebase.ServicePermissions
import com.example.data.firebase.UserAccountStatus
import com.example.data.firebase.UserRegistrationRecord
import com.example.security.GoogleAuthHelper
import com.example.ui.FirebasePortalUiState
import com.example.ui.components.BdsCard
import com.example.ui.components.BdsGreenButton
import com.example.ui.components.BdsIceBluePanel
import com.example.ui.components.BdsOutlinedActionButton
import com.example.ui.components.BdsPrimaryButton
import com.example.ui.components.BdsSectionEyebrow
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.AmberWarningBg
import com.example.ui.theme.BdsIceBlueBg
import com.example.ui.theme.BdsIceBlueBorder
import com.example.ui.theme.BdsNavy
import com.example.ui.theme.CoralErrorBg
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.EmeraldSuccessBg

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RegistrationScreen(
    portalState: FirebasePortalUiState,
    onGoogleSignInSuccess: () -> Unit,
    onGoogleSignInError: (String) -> Unit,
    onBeforeGoogleSignOut: suspend () -> Unit,
    onSubmitRegistration: (
        fullName: String,
        email: String,
        organization: String,
        phone: String
    ) -> Unit,
    onCancelMyRegistration: () -> Unit,
    onAdminUpdateUserAccess: (
        targetUserId: String,
        accountStatus: UserAccountStatus,
        services: ServicePermissions
    ) -> Unit,
    onAdminDeleteUserRegistration: (targetUserId: String) -> Unit,
    onAdminSaveGlobalPolicy: (GlobalServicePolicy) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var googleSignInLoading by remember { mutableStateOf(false) }
    var showCancelOwnConfirm by remember { mutableStateOf(false) }

    val existing = portalState.myRegistration
    var fullName by remember(portalState.firebaseUid, existing?.fullName) {
        mutableStateOf(
            existing?.fullName?.ifBlank { portalState.googleDisplayName }
                ?: portalState.googleDisplayName
        )
    }
    var email by remember(portalState.firebaseUid, existing?.email) {
        mutableStateOf(
            existing?.email?.ifBlank { portalState.googleEmail }
                ?: portalState.googleEmail
        )
    }
    var organization by remember(portalState.firebaseUid, existing?.organization) {
        mutableStateOf(existing?.organization.orEmpty())
    }
    var phone by remember(portalState.firebaseUid, existing?.phone) {
        mutableStateOf(existing?.phone.orEmpty())
    }

    var draftPolicy by remember(portalState.globalPolicy) {
        mutableStateOf(portalState.globalPolicy)
    }
    LaunchedEffect(portalState.globalPolicy) {
        draftPolicy = portalState.globalPolicy
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.testTag("registration_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Zpět",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Zpět do aplikace")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_bds_brand_logo),
                    contentDescription = "Ikona BDS - Info čip",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Registrační menu",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Projekt bds-portal-b2278 • databáze ai-studio-android-bdsinfoi-f5a0673f-f226-4ca6-9cf4-e7a30bc254c3",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Card 1: Firebase & Google Sign-In Status
            BdsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.CloudDone,
                            contentDescription = null,
                            tint = BdsNavy,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Firebase účet (Google)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    val badgeBg = if (portalState.isSignedIn) EmeraldSuccessBg else BdsIceBlueBg
                    val badgeFg = if (portalState.isSignedIn) EmeraldSuccess else BdsNavy
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeBg
                    ) {
                        Text(
                            text = if (portalState.isSignedIn) "Připojeno" else "Nepřihlášeno",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                BdsIceBluePanel {
                    val modeText = if (portalState.globalPolicy.openAccessInitialBuild) {
                        "Otevřený režim: Autor aktuálně povolil všechny funkce i bez registrace."
                    } else {
                        "Bez schválené registrace lze naskenovat maximálně 1 čip denně. Pro neomezené skenování, import, export a úpravy databáze odešlete žádost o registraci a vyčkejte na schválení správcem."
                    }
                    Text(
                        text = modeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = BdsNavy
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (!portalState.isSignedIn) {
                    BdsPrimaryButton(
                        text = if (googleSignInLoading) "Přihlašuji..." else "Přihlásit se přes Google",
                        onClick = {
                            googleSignInLoading = true
                            GoogleAuthHelper.onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = {
                                    googleSignInLoading = false
                                    onGoogleSignInSuccess()
                                },
                                onAuthError = { msg ->
                                    googleSignInLoading = false
                                    onGoogleSignInError(msg)
                                },
                                scope = scope,
                                onAuthCancelled = {
                                    googleSignInLoading = false
                                }
                            )
                        },
                        enabled = !googleSignInLoading,
                        icon = Icons.AutoMirrored.Filled.Login,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("google_sign_in_button")
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = portalState.googleDisplayName.ifBlank { "Google uživatel" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = portalState.googleEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            val regStatus = portalState.myRegistration?.resolvedStatus
                            val (statusText, statusBg, statusFg) = when (regStatus) {
                                UserAccountStatus.APPROVED ->
                                    Triple("Schváleno", EmeraldSuccessBg, EmeraldSuccess)
                                UserAccountStatus.SUSPENDED ->
                                    Triple("Pozastaveno", CoralErrorBg, MaterialTheme.colorScheme.error)
                                UserAccountStatus.PENDING ->
                                    Triple("Čeká na schválení", AmberWarningBg, AmberWarning)
                                null ->
                                    Triple("Neodesláno", BdsIceBlueBg, BdsNavy)
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = statusBg
                            ) {
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = statusFg,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (portalState.isAdmin) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = EmeraldSuccessBg,
                                border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.AdminPanelSettings,
                                        contentDescription = null,
                                        tint = EmeraldSuccess,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Režim správce aktivní – seznam žádostí k registraci a správu služeb najdete ihned pod touto kartou.",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = EmeraldSuccess
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                GoogleAuthHelper.signOut(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    beforeSignOut = onBeforeGoogleSignOut
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("google_sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Odhlásit Google účet", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Messages (Errors / Status)
            if (!portalState.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CoralErrorBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = portalState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (!portalState.statusMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = EmeraldSuccessBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = portalState.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = EmeraldSuccess,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Admin Panel (placed right below Google account card for immediate visibility)
            if (portalState.isAdmin) {
                AdminManagementCard(
                    portalState = portalState,
                    draftPolicy = draftPolicy,
                    onDraftPolicyChange = { draftPolicy = it },
                    onAdminUpdateUserAccess = onAdminUpdateUserAccess,
                    onAdminDeleteUserRegistration = onAdminDeleteUserRegistration,
                    onAdminSaveGlobalPolicy = onAdminSaveGlobalPolicy
                )
            }

            // Card 2: Registration Form (writes to Firestore /users/{uid})
            BdsCard(isHighlighted = portalState.isSignedIn && existing == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = BdsNavy,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (portalState.isSignedIn && existing == null) {
                            "Krok 2: Žádost o registraci služeb"
                        } else {
                            "Registrační údaje uživatele"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        !portalState.isSignedIn ->
                            "Pro odeslání žádosti o registraci do databáze se nejprve přihlaste přes Google výše."
                        existing == null ->
                            "Účet Google je připojen, ale žádost zatím není v databázi. Vyplňte údaje a odešlete ji ke schválení (kolekce users)."
                        else ->
                            "Záznam v databázi Firebase: users/${existing.userId} (stav: ${existing.resolvedStatus.labelCs})."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    enabled = portalState.isSignedIn && !portalState.isSubmitting,
                    label = { Text("Jméno a příjmení *") },
                    placeholder = { Text("např. Jan Novák") },
                    leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reg_fullname_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    enabled = portalState.isSignedIn && !portalState.isSubmitting,
                    label = { Text("E-mail *") },
                    placeholder = { Text("např. jan.novak@firma.cz") },
                    leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reg_email_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = organization,
                    onValueChange = { organization = it },
                    enabled = portalState.isSignedIn && !portalState.isSubmitting,
                    label = { Text("Firma / Středisko") },
                    placeholder = { Text("např. BDS Provoz") },
                    leadingIcon = { Icon(Icons.Filled.Business, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reg_org_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    enabled = portalState.isSignedIn && !portalState.isSubmitting,
                    label = { Text("Telefon (volitelné)") },
                    placeholder = { Text("např. +420 777 123 456") },
                    leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (portalState.isSignedIn) {
                                onSubmitRegistration(fullName, email, organization, phone)
                            }
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reg_phone_input")
                )

                Spacer(modifier = Modifier.height(14.dp))

                BdsPrimaryButton(
                    text = when {
                        portalState.isSubmitting -> "Ukládám do Firebase…"
                        existing != null -> "Aktualizovat registrační údaje"
                        else -> "Odeslat žádost o registraci"
                    },
                    onClick = { onSubmitRegistration(fullName, email, organization, phone) },
                    enabled = portalState.isSignedIn && !portalState.isSubmitting,
                    icon = Icons.Filled.VerifiedUser,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reg_submit_button")
                )

                if (portalState.isSignedIn && existing?.resolvedStatus == UserAccountStatus.PENDING) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showCancelOwnConfirm = true },
                        enabled = !portalState.isSubmitting,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("reg_cancel_own_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteForever,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Zrušit odeslanou žádost", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Card 3: Service-Enabling System Overview
            BdsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = BdsNavy,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Systém povolování služeb",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (portalState.globalPolicy.openAccessInitialBuild) {
                        "Přehled modulů aplikace. V otevřeném režimu jsou všechny funkce povoleny bez registrace."
                    } else {
                        "Aktuální stav oprávnění pro vaše zařízení a účet:"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppServiceFeature.entries.forEach { feature ->
                        val effective = portalState.effectiveServices[feature]
                        val allowed = effective?.allowed ?: true
                        val badgeBg = if (allowed) EmeraldSuccessBg else AmberWarningBg
                        val badgeFg = if (allowed) EmeraldSuccess else AmberWarning
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (allowed) Icons.Filled.LockOpen else Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = badgeFg,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = feature.titleCs,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = effective?.statusLabel ?: feature.descriptionCs,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = badgeBg
                                ) {
                                    Text(
                                        text = if (allowed) "Povoleno" else "Blokováno",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showCancelOwnConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelOwnConfirm = false },
            title = { Text("Zrušit žádost o registraci?") },
            text = { Text("Vaše čekající žádost bude odstraněna z databáze Firebase.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCancelOwnConfirm = false
                        onCancelMyRegistration()
                    }
                ) {
                    Text("Zrušit žádost", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelOwnConfirm = false }) {
                    Text("Ponechat")
                }
            }
        )
    }
}

@Composable
private fun AdminManagementCard(
    portalState: FirebasePortalUiState,
    draftPolicy: GlobalServicePolicy,
    onDraftPolicyChange: (GlobalServicePolicy) -> Unit,
    onAdminUpdateUserAccess: (
        targetUserId: String,
        accountStatus: UserAccountStatus,
        services: ServicePermissions
    ) -> Unit,
    onAdminDeleteUserRegistration: (targetUserId: String) -> Unit,
    onAdminSaveGlobalPolicy: (GlobalServicePolicy) -> Unit
) {
    val sortedRegistrations = remember(portalState.allRegistrations) {
        portalState.allRegistrations.sortedWith(
            compareBy<UserRegistrationRecord> {
                when (it.resolvedStatus) {
                    UserAccountStatus.PENDING -> 0
                    UserAccountStatus.APPROVED -> 1
                    UserAccountStatus.SUSPENDED -> 2
                }
            }.thenByDescending { it.createdAt?.seconds ?: 0L }
        )
    }
    val pendingCount = remember(sortedRegistrations) {
        sortedRegistrations.count { it.resolvedStatus == UserAccountStatus.PENDING }
    }

    BdsCard(isHighlighted = true) {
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
                    imageVector = Icons.Filled.AdminPanelSettings,
                    contentDescription = null,
                    tint = BdsNavy,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Obsluha registrovaných a správa služeb",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            if (pendingCount > 0) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AmberWarningBg
                ) {
                    Text(
                        text = "$pendingCount čeká",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = AmberWarning,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        BdsIceBluePanel {
            Text(
                text = "Schválení zde povolí služby v mobilní aplikaci. Pro přístup ke sdílené databázi čipů a obyvatel musí být stejný Google účet schválen také ve webovém BDS Portálu (Správa uživatelů).",
                style = MaterialTheme.typography.bodySmall,
                color = BdsNavy
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        BdsSectionEyebrow(
            text = "Žádosti k registraci a uživatelé (${sortedRegistrations.size})"
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (portalState.adminListLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        } else if (sortedRegistrations.isEmpty()) {
            BdsIceBluePanel {
                Text(
                    text = "Zatím není evidována žádná žádost o registraci. Žádost se zde i v kolekci users databáze Firebase objeví poté, co se uživatel přihlásí přes Google a odešle formulář níže.",
                    style = MaterialTheme.typography.bodySmall,
                    color = BdsNavy
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                sortedRegistrations.forEach { userRecord ->
                    AdminUserAccessCard(
                        record = userRecord,
                        enabled = !portalState.isSubmitting,
                        onUpdateAccess = { status, services ->
                            onAdminUpdateUserAccess(userRecord.userId, status, services)
                        },
                        onDeleteRegistration = {
                            onAdminDeleteUserRegistration(userRecord.userId)
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(12.dp))

        BdsSectionEyebrow(text = "Globální politika systému služeb")
        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Otevřený režim pro všechny",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Povolit všechny funkce i bez registrace (vývojové nastavení)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = draftPolicy.openAccessInitialBuild,
                onCheckedChange = { checked ->
                    onDraftPolicyChange(draftPolicy.copy(openAccessInitialBuild = checked))
                }
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Služby vyžadující schválenou registraci (při vypnutí otevřeného režimu):",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))

        AppServiceFeature.entries.forEach { feature ->
            val required = feature.requiresRegistration(draftPolicy)
            val switchLabel = if (feature == AppServiceFeature.NFC_SCAN) {
                "Skenování NFC čipů (zakázat i 1 čip denně bez registrace)"
            } else {
                feature.titleCs
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = switchLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = required,
                    onCheckedChange = { checked ->
                        onDraftPolicyChange(feature.toggleRequirementIn(draftPolicy, checked))
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        BdsGreenButton(
            text = "Uložit globální politiku služeb",
            onClick = { onAdminSaveGlobalPolicy(draftPolicy) },
            enabled = !portalState.isSubmitting,
            icon = Icons.Filled.CheckCircle,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("save_global_policy_button")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminUserAccessCard(
    record: UserRegistrationRecord,
    enabled: Boolean,
    onUpdateAccess: (UserAccountStatus, ServicePermissions) -> Unit,
    onDeleteRegistration: () -> Unit
) {
    var expanded by remember(record.userId) { mutableStateOf(false) }
    var showDeleteConfirm by remember(record.userId) { mutableStateOf(false) }
    val status = record.resolvedStatus
    val (statusBg, statusFg) = when (status) {
        UserAccountStatus.APPROVED -> EmeraldSuccessBg to EmeraldSuccess
        UserAccountStatus.PENDING -> AmberWarningBg to AmberWarning
        UserAccountStatus.SUSPENDED -> CoralErrorBg to MaterialTheme.colorScheme.error
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.fullName.ifBlank { record.email },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(record.email)
                            if (record.organization.isNotBlank()) {
                                append(" • ${record.organization}")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = statusBg
                ) {
                    Text(
                        text = status.labelCs,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = status == UserAccountStatus.APPROVED,
                    onClick = {
                        if (enabled) {
                            val nextServices = if (status != UserAccountStatus.APPROVED &&
                                record.services == ServicePermissions.allDisabled()
                            ) {
                                ServicePermissions.allEnabled()
                            } else {
                                record.services
                            }
                            onUpdateAccess(UserAccountStatus.APPROVED, nextServices)
                        }
                    },
                    label = { Text("Schválit") }
                )
                FilterChip(
                    selected = status == UserAccountStatus.PENDING,
                    onClick = {
                        if (enabled) onUpdateAccess(UserAccountStatus.PENDING, record.services)
                    },
                    label = { Text("Čeká") }
                )
                FilterChip(
                    selected = status == UserAccountStatus.SUSPENDED,
                    onClick = {
                        if (enabled) onUpdateAccess(UserAccountStatus.SUSPENDED, record.services)
                    },
                    label = { Text("Pozastavit") }
                )
                TextButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Služby")
                }
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BdsOutlinedActionButton(
                        text = "Povolit vše",
                        enabled = enabled,
                        onClick = {
                            onUpdateAccess(UserAccountStatus.APPROVED, ServicePermissions.allEnabled())
                        },
                        modifier = Modifier.weight(1f)
                    )
                    BdsOutlinedActionButton(
                        text = "Zakázat vše",
                        enabled = enabled,
                        onClick = {
                            onUpdateAccess(status, ServicePermissions.allDisabled())
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                AppServiceFeature.entries.forEach { feature ->
                    val checked = feature.isEnabledForUser(record.services)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = feature.titleCs,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = checked,
                            enabled = enabled,
                            onCheckedChange = { isEnabled ->
                                onUpdateAccess(status, feature.toggleIn(record.services, isEnabled))
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteForever,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Zrušit registraci (smazat z databáze)")
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Zrušit registraci uživatele?") },
            text = {
                Text(
                    "Záznam uživatele ${record.fullName.ifBlank { record.email }} bude trvale odstraněn z databáze Firebase a uživatel ztratí přístup k placeným/registrovaným službám."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteRegistration()
                    }
                ) {
                    Text("Smazat z databáze", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Zpět")
                }
            }
        )
    }
}
