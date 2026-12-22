package com.example

import android.content.Intent
import android.content.pm.ActivityInfo
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.Contactless
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.firebase.AppServiceFeature
import com.example.data.firebase.CipDocument
import com.example.domain.HandoverProtocolExporter
import com.example.domain.HandoverProtocolFormatter
import com.example.security.GoogleAuthHelper
import com.example.ui.MainUiState
import com.example.ui.MainViewModel
import com.example.ui.NfcHardwareStatus
import com.example.ui.components.AppInfoDialog
import com.example.ui.components.AppUpdateDialog
import com.example.ui.components.AppUpdateLauncher
import com.example.ui.components.BdsConnectionFooter
import com.example.ui.components.BdsTopHeader
import com.example.ui.components.ChipEditorDialog
import com.example.ui.components.DoorAccessDialog
import com.example.ui.components.HandoverPreviewDialog
import com.example.ui.components.HandoverProtocolDialog
import com.example.ui.components.ImportMappingDialog
import com.example.ui.components.ManualLookupDialog
import com.example.ui.components.ResidentDetailDialog
import com.example.ui.components.ScanResultDialog
import com.example.ui.components.SecuritySettingsDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DatabaseScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.RegistrationScreen
import com.example.ui.screens.RevisionModeScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.theme.BdsIceBlueBg
import com.example.ui.theme.BdsInfoChipTheme
import com.example.ui.theme.BdsNavy
import kotlinx.coroutines.launch

private const val ROUTE_SCANNER = "scanner"
private const val ROUTE_DATABASE = "database"
private const val ROUTE_HISTORY = "history"

private data class NavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private data class EditorDialogState(
    val initialChipId: String,
    val prefillBytId: String? = null,
    val prefillCp: String? = null,
    val existingCip: CipDocument? = null
)

class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory(application)
    }
    private var nfcAdapter: NfcAdapter? = null
    private var suppressNextAutoLock = false
    private var isResumedState = false

    private val readerCallback = NfcAdapter.ReaderCallback { tag ->
        val uidBytes = tag?.id ?: return@ReaderCallback
        runOnUiThread {
            viewModel.onNfcTagScanned(uidBytes)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.WHITE,
                android.graphics.Color.WHITE
            )
        )
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        AppUpdateLauncher.cleanupCachedUpdates(this)
        syncBiometricAvailability()
        handleNfcIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(uiState.auth.securitySettings.rotationLocked) {
                requestedOrientation = if (uiState.auth.securitySettings.rotationLocked) {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }

            LaunchedEffect(uiState.auth.isAuthenticated, isResumedState) {
                if (isResumedState) {
                    syncNfcReaderMode(uiState.auth.isAuthenticated)
                }
            }

            BdsInfoChipTheme {
                when {
                    !uiState.auth.isAuthenticated -> {
                        val isSetupMode = !uiState.auth.isAccountConfigured
                        val canUseBiometrics = !isSetupMode &&
                            uiState.auth.isBiometricAvailable &&
                            uiState.auth.securitySettings.biometricEnabled
                        AuthScreen(
                            isSetupMode = isSetupMode,
                            initialUsername = uiState.auth.storedUsername,
                            rememberUsername = uiState.auth.securitySettings.rememberUsername,
                            stayLoggedIn = uiState.auth.securitySettings.stayLoggedIn,
                            canUseBiometrics = canUseBiometrics,
                            errorMessage = uiState.auth.errorMessage,
                            lockoutSecondsRemaining = uiState.auth.lockoutSecondsRemaining,
                            onRememberUsernameChange = viewModel::setRememberUsername,
                            onStayLoggedInChange = viewModel::setStayLoggedIn,
                            onSubmitSetup = viewModel::setupAccount,
                            onSubmitLogin = viewModel::login,
                            onTriggerBiometric = { showBiometricPrompt() },
                            onQuickDevLogin = viewModel::quickDevLogin
                        )
                    }
                    uiState.auth.showRegistrationModal -> {
                        val firebaseKey = uiState.firebasePortal.firebaseUid ?: "unregistered"
                        key(firebaseKey) {
                            RegistrationScreen(
                                portalState = uiState.firebasePortal,
                                onGoogleSignInSuccess = viewModel::reportFirebaseAuthSuccess,
                                onGoogleSignInError = viewModel::reportFirebaseAuthError,
                                onBeforeGoogleSignOut = viewModel::prepareForFirebaseSignOut,
                                onSubmitRegistration = viewModel::submitFirebaseRegistration,
                                onCancelMyRegistration = viewModel::cancelMyPendingRegistration,
                                onAdminUpdateUserAccess = viewModel::adminUpdateUserAccess,
                                onAdminDeleteUserRegistration = viewModel::adminDeleteUserRegistration,
                                onAdminSaveGlobalPolicy = viewModel::adminSaveGlobalPolicy,
                                onNavigateBack = viewModel::closeRegistrationScreen
                            )
                        }
                    }
                    else -> {
                        BdsAppRoot(
                            uiState = uiState,
                            viewModel = viewModel,
                            onBeforeExternalActivity = { suppressNextAutoLock = true },
                            onOpenNfcSettings = { openNfcSettings() }
                        )
                    }
                }

                val availableUpdate = uiState.availableUpdate
                if (availableUpdate != null) {
                    val context = LocalContext.current
                    AppUpdateDialog(
                        updateInfo = availableUpdate,
                        context = context,
                        onBeforeLaunchInstaller = { suppressNextAutoLock = true },
                        onUpdateCompletedOrDismissed = viewModel::dismissUpdateDialog
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isResumedState = true
        suppressNextAutoLock = false
        syncBiometricAvailability()
        syncNfcReaderMode(viewModel.uiState.value.auth.isAuthenticated)
    }

    override fun onPause() {
        super.onPause()
        isResumedState = false
        runCatching {
            nfcAdapter?.disableReaderMode(this)
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !suppressNextAutoLock) {
            viewModel.lockIfAutoLockEnabled()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNfcIntent(intent)
    }

    private fun syncNfcReaderMode(isAuthenticated: Boolean) {
        val adapter = NfcAdapter.getDefaultAdapter(this).also { nfcAdapter = it }
        when {
            adapter == null -> viewModel.updateNfcStatus(NfcHardwareStatus.UNSUPPORTED)
            !adapter.isEnabled -> viewModel.updateNfcStatus(NfcHardwareStatus.DISABLED)
            else -> {
                viewModel.updateNfcStatus(NfcHardwareStatus.READY)
                if (isAuthenticated) {
                    val flags = NfcAdapter.FLAG_READER_NFC_A or
                        NfcAdapter.FLAG_READER_NFC_B or
                        NfcAdapter.FLAG_READER_NFC_F or
                        NfcAdapter.FLAG_READER_NFC_V or
                        NfcAdapter.FLAG_READER_NFC_BARCODE
                    val readerExtras = Bundle().apply {
                        putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 2000)
                    }
                    runCatching {
                        adapter.enableReaderMode(this, readerCallback, flags, readerExtras)
                    }
                } else {
                    runCatching { adapter.disableReaderMode(this) }
                }
            }
        }
    }

    private fun handleNfcIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        if (action == NfcAdapter.ACTION_TAG_DISCOVERED ||
            action == NfcAdapter.ACTION_TECH_DISCOVERED ||
            action == NfcAdapter.ACTION_NDEF_DISCOVERED
        ) {
            val tag: Tag? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
            }
            val uidBytes = tag?.id ?: intent.getByteArrayExtra(NfcAdapter.EXTRA_ID)
            intent.action = null
            intent.removeExtra(NfcAdapter.EXTRA_TAG)
            intent.removeExtra(NfcAdapter.EXTRA_ID)
            if (uidBytes != null && uidBytes.isNotEmpty()) {
                viewModel.onNfcTagScanned(uidBytes)
            }
        }
    }

    private fun openNfcSettings() {
        suppressNextAutoLock = true
        val intent = Intent(Settings.ACTION_NFC_SETTINGS)
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
        }
    }

    private fun syncBiometricAvailability() {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        val status = BiometricManager.from(this).canAuthenticate(authenticators)
        viewModel.updateBiometricAvailability(status == BiometricManager.BIOMETRIC_SUCCESS)
    }

    private fun showBiometricPrompt() {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        val biometricManager = BiometricManager.from(this)
        if (biometricManager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) {
            viewModel.updateBiometricAvailability(false)
            return
        }

        val executor = ContextCompat.getMainExecutor(this)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                viewModel.onBiometricAuthenticated()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                val ignored = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                if (!ignored && errString.isNotBlank()) {
                    viewModel.reportBiometricError(errString.toString())
                }
            }
        }

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Ověření identity")
            .setSubtitle("BDS - Info čip")
            .setDescription("Přiložte prst nebo použijte rozpoznání obličeje pro odemčení aplikace.")
            .setNegativeButtonText("Použít heslo")
            .setAllowedAuthenticators(authenticators)
            .build()

        BiometricPrompt(this, executor, callback).authenticate(promptInfo)
    }
}

@Composable
private fun BdsAppRoot(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onBeforeExternalActivity: () -> Unit,
    onOpenNfcSettings: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var showManualDialog by remember { mutableStateOf(false) }
    var showSecurityDialog by remember { mutableStateOf(false) }
    var showAppInfoDialog by remember { mutableStateOf(false) }
    var editorDialogState by remember { mutableStateOf<EditorDialogState?>(null) }
    var doorAccessEditorRequest by remember { mutableStateOf<Pair<CipDocument, Boolean>?>(null) }
    var restrictedFeaturePrompt by remember { mutableStateOf<AppServiceFeature?>(null) }

    val guardFeature: (AppServiceFeature, () -> Unit) -> Unit = { feature, action ->
        if (uiState.firebasePortal.canUse(feature)) {
            action()
        } else {
            restrictedFeaturePrompt = feature
        }
    }

    val triggerGoogleSignIn: () -> Unit = {
        GoogleAuthHelper.onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                viewModel.reportFirebaseAuthSuccess()
            },
            onAuthError = { msg ->
                viewModel.reportFirebaseAuthError(msg)
                scope.launch { snackbarHostState.showSnackbar(msg) }
            },
            scope = scope,
            onAuthCancelled = {
                scope.launch {
                    snackbarHostState.showSnackbar("Přihlášení Googlem bylo zrušeno.")
                }
            }
        )
    }

    val triggerSwitchGoogleAccount: () -> Unit = {
        GoogleAuthHelper.signOut(
            credentialManager = credentialManager,
            scope = scope,
            onSignOutComplete = {
                viewModel.clearFirebaseMessages()
                triggerGoogleSignIn()
            }
        )
    }

    LaunchedEffect(Unit) {
        GoogleAuthHelper.attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { viewModel.reportFirebaseAuthSuccess() },
            onUnauthenticated = { },
            scope = scope
        )
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.restrictedFeatureEvents.collect { feature ->
            restrictedFeaturePrompt = feature
        }
    }

    // SAF Document Launchers (Zero Storage Permissions Required)
    val importExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.prepareExcelImport(uri)
        }
    }

    val exportDbXlsxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) viewModel.exportDatabase(uri, asXlsx = true)
    }

    val exportDbCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) viewModel.exportDatabase(uri, asXlsx = false)
    }

    val exportHistoryXlsxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) viewModel.exportHistory(uri, asXlsx = true)
    }

    val exportHistoryCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) viewModel.exportHistory(uri, asXlsx = false)
    }

    val exportTemplateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) viewModel.exportTemplateXlsx(uri)
    }

    val launchExcelPicker = {
        onBeforeExternalActivity()
        importExcelLauncher.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel",
                "text/csv",
                "text/comma-separated-values",
                "text/plain",
                "*/*"
            )
        )
    }

    val tabs = remember {
        listOf(
            NavTab(
                route = ROUTE_SCANNER,
                labelRes = R.string.nav_scanner,
                selectedIcon = Icons.Filled.Contactless,
                unselectedIcon = Icons.Outlined.Contactless,
                testTag = "nav_tab_scanner"
            ),
            NavTab(
                route = ROUTE_DATABASE,
                labelRes = R.string.nav_database,
                selectedIcon = Icons.Filled.Storage,
                unselectedIcon = Icons.Outlined.Storage,
                testTag = "nav_tab_database"
            ),
            NavTab(
                route = ROUTE_HISTORY,
                labelRes = R.string.nav_history,
                selectedIcon = Icons.Filled.History,
                unselectedIcon = Icons.Outlined.History,
                testTag = "nav_tab_history"
            )
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val nfcLabel = when (uiState.nfcStatus) {
        NfcHardwareStatus.READY -> "NFC aktivní"
        NfcHardwareStatus.DISABLED -> "NFC vypnuto"
        NfcHardwareStatus.UNSUPPORTED -> "Bez NFC"
    }
    val portal = uiState.firebasePortal
    val localOwnerName = uiState.auth.storedUsername.ifBlank { "Vlastník" }
    val regStatusLabel = when {
        portal.isAdmin -> "Správce"
        portal.isSignedIn && portal.myRegistration != null -> portal.myRegistration.resolvedStatus.labelCs
        portal.isSignedIn -> "Registrace nedokončena"
        else -> "Bez registrace"
    }
    val userSubtitle = buildString {
        append(localOwnerName)
        append(" • ")
        if (portal.isSignedIn) {
            val label = portal.myRegistration?.fullName?.ifBlank { portal.googleDisplayName }
                ?: portal.googleDisplayName.ifBlank { portal.googleEmail }
            if (label.isNotBlank() && !label.equals(localOwnerName, ignoreCase = true)) {
                append(label)
                append(" • ")
            }
        } else {
            append("Bez registrace • ")
        }
        append(nfcLabel)
    }
    val regBadgeLabel = if (portal.isSignedIn) "Služby" else "Registrace"

    if (uiState.revisionMode.isActive) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { revPadding ->
            RevisionModeScreen(
                uiState = uiState,
                onClose = viewModel::closeRevisionMode,
                onAutoVerifyChange = viewModel::setRevisionAutoVerify,
                onNoteChange = viewModel::updateRevisionNote,
                onManualLookup = viewModel::onRevisionManualLookup,
                onConfirmVerify = { cip, obyvatel, note ->
                    viewModel.confirmVerifyRevisionEntry(cip = cip, obyvatel = obyvatel, note = note)
                },
                onInspectChip = { kartaCislo ->
                    viewModel.openChipDetail(kartaCislo)
                },
                onClearSession = viewModel::clearRevisionSession,
                modifier = Modifier.padding(revPadding)
            )
        }
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 700.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                Column(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surface)
                        .statusBarsPadding()
                ) {
                    BdsTopHeader(
                        title = stringResource(R.string.scanner_title),
                        subtitle = userSubtitle,
                        nfcStatus = uiState.nfcStatus,
                        isFirebaseSignedIn = portal.isSignedIn,
                        registrationBadgeLabel = regBadgeLabel,
                        portalDb = uiState.portalDb,
                        canLockApp = uiState.auth.isAccountConfigured,
                        onNfcBadgeClick = {
                            if (uiState.nfcStatus == NfcHardwareStatus.DISABLED) {
                                onOpenNfcSettings()
                            }
                        },
                        onConnectionBadgeClick = viewModel::reconnectPortalStreams,
                        onOpenRegistrationClick = viewModel::openRegistrationScreen,
                        onAccountSettingsClick = { showSecurityDialog = true },
                        onAppInfoClick = { showAppInfoDialog = true },
                        onLockAppClick = viewModel::logout
                    )
                    if (uiState.isBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            bottomBar = {
                if (!useNavRail) {
                    Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        BdsConnectionFooter(
                            portalDb = uiState.portalDb,
                            onReconnect = viewModel::reconnectPortalStreams
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets.navigationBars,
                            tonalElevation = 0.dp
                        ) {
                            tabs.forEach { tab ->
                                val selected = currentDestination?.hierarchy?.any {
                                    it.route == tab.route
                                } == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = BdsNavy,
                                        selectedTextColor = BdsNavy,
                                        indicatorColor = BdsIceBlueBg,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == tab.route
                            } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = BdsNavy,
                                    selectedTextColor = BdsNavy,
                                    indicatorColor = BdsIceBlueBg
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_SCANNER,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(ROUTE_SCANNER) {
                            ScannerScreen(
                                uiState = uiState,
                                onOpenNfcSettings = onOpenNfcSettings,
                                onOpenRegistration = viewModel::openRegistrationScreen,
                                onRequireNfcRegistration = {
                                    restrictedFeaturePrompt = AppServiceFeature.NFC_SCAN
                                },
                                onGoogleSignInClick = triggerGoogleSignIn,
                                onSwitchGoogleAccount = triggerSwitchGoogleAccount,
                                onReconnectPortal = viewModel::reconnectPortalStreams,
                                onStartRevisionMode = viewModel::openRevisionMode,
                                onInspectScan = { item ->
                                    viewModel.openChipDetail(
                                        kartaCislo = item.calculatedId,
                                        source = item.scanSource,
                                        timestamp = item.timestamp
                                    )
                                }
                            )
                        }

                        composable(ROUTE_DATABASE) {
                            DatabaseScreen(
                                uiState = uiState,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onViewModeChange = viewModel::updateDatabaseViewMode,
                                onCpFilterChange = viewModel::updateCpFilter,
                                onChipStatusFilterChange = viewModel::updateChipStatusFilter,
                                onChipDoorFilterChange = viewModel::updateChipDoorFilter,
                                onImportExcelClick = {
                                    guardFeature(AppServiceFeature.EXCEL_IMPORT) {
                                        launchExcelPicker()
                                    }
                                },
                                onOpenManualLookup = {
                                    guardFeature(AppServiceFeature.MANUAL_LOOKUP) {
                                        showManualDialog = true
                                    }
                                },
                                onAddChipClick = {
                                    guardFeature(AppServiceFeature.DATABASE_EDIT) {
                                        editorDialogState = EditorDialogState(initialChipId = "")
                                    }
                                },
                                onChipClick = { cip ->
                                    viewModel.openChipDetail(cip.kartaCislo)
                                },
                                onResidentClick = { obyvatel ->
                                    viewModel.openResidentDetail(obyvatel.bytId)
                                },
                                onExportDatabaseXlsx = {
                                    guardFeature(AppServiceFeature.EXCEL_EXPORT) {
                                        onBeforeExternalActivity()
                                        exportDbXlsxLauncher.launch("BDS_databaze_cipu.xlsx")
                                    }
                                },
                                onExportDatabaseCsv = {
                                    guardFeature(AppServiceFeature.EXCEL_EXPORT) {
                                        onBeforeExternalActivity()
                                        exportDbCsvLauncher.launch("BDS_databaze_cipu.csv")
                                    }
                                },
                                onSaveTemplateXlsx = {
                                    guardFeature(AppServiceFeature.EXCEL_EXPORT) {
                                        onBeforeExternalActivity()
                                        exportTemplateLauncher.launch("BDS_vzor_cipy.xlsx")
                                    }
                                },
                                onReconnectPortal = viewModel::reconnectPortalStreams,
                                onGoogleSignInClick = triggerGoogleSignIn,
                                onSwitchGoogleAccount = triggerSwitchGoogleAccount,
                                onOpenRegistration = viewModel::openRegistrationScreen
                            )
                        }

                        composable(ROUTE_HISTORY) {
                            HistoryScreen(
                                uiState = uiState,
                                onFilterChange = viewModel::updateHistoryFilter,
                                onExportHistoryXlsx = {
                                    guardFeature(AppServiceFeature.EXCEL_EXPORT) {
                                        onBeforeExternalActivity()
                                        exportHistoryXlsxLauncher.launch("BDS_historie_skenovani.xlsx")
                                    }
                                },
                                onExportHistoryCsv = {
                                    guardFeature(AppServiceFeature.EXCEL_EXPORT) {
                                        onBeforeExternalActivity()
                                        exportHistoryCsvLauncher.launch("BDS_historie_skenovani.csv")
                                    }
                                },
                                onClearHistory = {
                                    guardFeature(AppServiceFeature.FULL_HISTORY) {
                                        viewModel.clearHistory()
                                    }
                                },
                                onHistoryItemClick = { item ->
                                    viewModel.openChipDetail(
                                        kartaCislo = item.calculatedId,
                                        source = item.scanSource,
                                        timestamp = item.timestamp
                                    )
                                },
                                onOpenRegistration = viewModel::openRegistrationScreen
                            )
                        }
                    }
                    if (useNavRail) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        BdsConnectionFooter(
                            portalDb = uiState.portalDb,
                            onReconnect = viewModel::reconnectPortalStreams
                        )
                    }
                }
            }
        }
    }
    }

    // Active NFC, Manual Lookup or Live Chip Detail Popup
    val popupToShow = uiState.activeScanPopup
    if (popupToShow != null) {
        ScanResultDialog(
            popup = popupToShow,
            canEditDatabase = portal.canUse(AppServiceFeature.DATABASE_EDIT),
            canPerformChipRevision = uiState.canPerformChipRevision,
            canManageDoorAccess = uiState.canManageDoorAccess,
            isAdmin = portal.isSignedIn && portal.isAdmin,
            pristupoveDvereConfig = uiState.portalDb.pristupoveDvereConfig,
            allObyvatele = uiState.portalDb.obyvatele,
            onDismiss = viewModel::dismissScanPopup,
            onAddOrEditChip = { prefillId, existing ->
                guardFeature(AppServiceFeature.DATABASE_EDIT) {
                    editorDialogState = EditorDialogState(
                        initialChipId = prefillId,
                        prefillBytId = existing?.bytId,
                        prefillCp = existing?.cp,
                        existingCip = existing
                    )
                }
            },
            onDeactivateChip = viewModel::deactivateChipWithDesignation,
            onActivateChip = { cip, obyvatel ->
                val effectiveDoors = uiState.portalDb.pristupoveDvereConfig
                    .resolveChipDoorAccess(cip)
                    .effectiveDoorIds
                if (effectiveDoors.isEmpty()) {
                    doorAccessEditorRequest = cip to true
                } else {
                    viewModel.activateChipWithDesignation(cip, obyvatel, effectiveDoors)
                }
            },
            onChangeCategory = viewModel::changeChipCategory,
            onVerifyChipRevision = viewModel::verifyChipFromDetail,
            onToggleChipRevisionRequired = viewModel::setChipRevisionRequiredFromDetail,
            onOpenDoorAccessEditor = { cip -> doorAccessEditorRequest = cip to false },
            onInspectOtherChip = { kartaCislo ->
                viewModel.openChipDetail(kartaCislo)
            },
            onOpenHandoverProtocol = {
                viewModel.openHandoverFromScan(popupToShow)
            }
        )
    }

    // Door Access Editor Dialog (`nastaveni/pristupove_dvere` -> `cipy/{kartaCislo}.povoleneDvere`)
    val editingDoorRequest = doorAccessEditorRequest
    if (editingDoorRequest != null) {
        val (editingDoorChip, isActivatingDoorFlow) = editingDoorRequest
        val liveDoorChip = uiState.portalDb.cipyById[editingDoorChip.kartaCislo] ?: editingDoorChip
        val linkedResident = liveDoorChip.bytId?.let { uiState.portalDb.obyvateleById[it] }
        DoorAccessDialog(
            cip = liveDoorChip,
            obyvatel = linkedResident,
            config = uiState.portalDb.pristupoveDvereConfig,
            isActivating = isActivatingDoorFlow,
            onSave = { selectedDoorIds ->
                viewModel.updateChipDoorAccess(
                    cip = liveDoorChip,
                    selectedDoorIds = selectedDoorIds,
                    activateChip = isActivatingDoorFlow
                )
            },
            onDismiss = { doorAccessEditorRequest = null }
        )
    }

    // Resident / Apartment Reverse Lookup Detail Dialog
    val residentPopup = uiState.activeResidentPopup
    if (residentPopup != null) {
        ResidentDetailDialog(
            popup = residentPopup,
            canEditDatabase = portal.canUse(AppServiceFeature.DATABASE_EDIT),
            onDismiss = viewModel::dismissResidentDetail,
            onInspectChip = { cip ->
                viewModel.dismissResidentDetail()
                viewModel.openChipDetail(cip.kartaCislo)
            },
            onAddChipToResident = { ob ->
                guardFeature(AppServiceFeature.DATABASE_EDIT) {
                    editorDialogState = EditorDialogState(
                        initialChipId = "",
                        prefillBytId = ob.bytId,
                        prefillCp = ob.cp,
                        existingCip = null
                    )
                }
            },
            onOpenHandoverProtocol = {
                viewModel.openHandoverFromResident(residentPopup)
            },
            onInspectHandoverProtocol = viewModel::openHandoverHistoryPreview
        )
    }

    // Handover Protocol Form Dialog (`nastaveni/predavaci_formular`)
    val handoverDraft = uiState.handoverDraft
    if (handoverDraft != null) {
        HandoverProtocolDialog(
            draft = handoverDraft,
            template = uiState.portalDb.handoverTemplate,
            allObyvatele = uiState.portalDb.obyvatele,
            allCipy = uiState.portalDb.cipy,
            isBusy = uiState.isBusy,
            isOfflineMode = uiState.portalDb.isOfflineMode,
            onDismiss = viewModel::dismissHandoverDraft,
            onConfirmAndSend = viewModel::submitHandoverProtocol
        )
    }

    // Handover HTML / Print Preview, mailto: Email Launch & PDF Share Dialog
    val handoverPreview = uiState.handoverPreview
    if (handoverPreview != null) {
        val activeTemplate = uiState.portalDb.handoverTemplate
        HandoverPreviewDialog(
            payload = handoverPreview,
            liveTemplate = activeTemplate,
            liveChipsById = uiState.portalDb.cipyById,
            liveAllCipy = uiState.portalDb.cipy,
            onLaunchEmail = {
                viewModel.markHandoverEmailLaunched()
                onBeforeExternalActivity()
                HandoverProtocolExporter.launchEmailClient(
                    context = context,
                    to = handoverPreview.record.emailPrijemce,
                    cc = activeTemplate.kopieEmail,
                    subject = HandoverProtocolFormatter.buildEmailSubject(activeTemplate, handoverPreview.record),
                    body = HandoverProtocolFormatter.buildEmailBodyText(
                        record = handoverPreview.record,
                        template = activeTemplate,
                        chipsById = uiState.portalDb.cipyById,
                        allCipy = uiState.portalDb.cipy
                    )
                ).onFailure {
                    scope.launch {
                        snackbarHostState.showSnackbar("V zařízení není nastavený e-mailový klient pro mailto:.")
                    }
                }
            },
            onSharePdf = {
                onBeforeExternalActivity()
                HandoverProtocolExporter.generateAndSharePdf(
                    context = context,
                    record = handoverPreview.record,
                    template = activeTemplate,
                    chipsById = uiState.portalDb.cipyById,
                    allCipy = uiState.portalDb.cipy
                ).onFailure { err ->
                    scope.launch {
                        snackbarHostState.showSnackbar(err.localizedMessage ?: "Sdílení PDF se nezdařilo.")
                    }
                }
            },
            onPrintOrSavePdf = { webView ->
                onBeforeExternalActivity()
                val jobName = "Protokol_${handoverPreview.record.bytId.ifBlank { "BDS" }}"
                HandoverProtocolExporter.printOrSavePdfWithWebView(
                    context = context,
                    webView = webView,
                    jobName = jobName
                ).onFailure { err ->
                    scope.launch {
                        snackbarHostState.showSnackbar(err.localizedMessage ?: "Tisk / uložení do PDF se nezdařilo.")
                    }
                }
            },
            onDismiss = viewModel::dismissHandoverPreview
        )
    }

    // Excel Column Mapping Dialog
    val pendingImport = uiState.pendingImport
    if (pendingImport != null) {
        val (guessedId, guessedName) = remember(pendingImport) {
            viewModel.guessImportColumns(pendingImport.headers)
        }
        ImportMappingDialog(
            table = pendingImport,
            initialIdCol = guessedId,
            initialNameCol = guessedName,
            onConfirm = viewModel::confirmExcelImport,
            onDismiss = viewModel::cancelExcelImport
        )
    }

    // Manual UID / ID Lookup Dialog
    if (showManualDialog) {
        ManualLookupDialog(
            onLookup = viewModel::onManualLookup,
            onDismiss = { showManualDialog = false }
        )
    }

    // Add / Edit Chip Record Dialog
    val editorState = editorDialogState
    if (editorState != null) {
        ChipEditorDialog(
            initialChipId = editorState.initialChipId,
            prefillBytId = editorState.prefillBytId,
            prefillCp = editorState.prefillCp,
            existingCip = editorState.existingCip,
            obyvatele = uiState.portalDb.obyvatele,
            isAdmin = portal.isSignedIn && portal.isAdmin,
            onSave = viewModel::saveOrUpdateCip,
            onDelete = viewModel::deleteChip,
            onDismiss = { editorDialogState = null }
        )
    }

    // Service Restriction Dialog
    val restrictedFeature = restrictedFeaturePrompt
    if (restrictedFeature != null) {
        val effectiveStatus = portal.effectiveServices[restrictedFeature]
        val isNfcDailyLimit = restrictedFeature == AppServiceFeature.NFC_SCAN &&
            !portal.globalPolicy.requireRegNfcScan &&
            !portal.hasUnlimitedNfc
        AlertDialog(
            onDismissRequest = { restrictedFeaturePrompt = null },
            title = {
                Text(
                    if (isNfcDailyLimit) {
                        "Denní limit skenování vyčerpán"
                    } else {
                        "Funkce je bez registrace omezená"
                    }
                )
            },
            text = {
                Text(
                    if (isNfcDailyLimit) {
                        "Bez schválené registrace lze naskenovat pouze ${portal.dailyNfcLimit} čip denně (${effectiveStatus?.statusLabel ?: "Denní limit vyčerpán"}).\n\n" +
                            "Pro neomezené skenování přejděte do registračního menu a odešlete žádost o registraci ke schválení správcem."
                    } else {
                        "Služba „${restrictedFeature.titleCs}“ je v aktuálním režimu omezena (${effectiveStatus?.statusLabel ?: "Vyžaduje registraci"}).\n\n" +
                            "Pro odemčení přejděte do registračního menu a odešlete registraci ke schválení."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        restrictedFeaturePrompt = null
                        viewModel.openRegistrationScreen()
                    }
                ) {
                    Text("Otevřít registraci")
                }
            },
            dismissButton = {
                TextButton(onClick = { restrictedFeaturePrompt = null }) {
                    Text("Zavřít")
                }
            }
        )
    }

    // Security, Password Change, Auto-lock & Rotation Lock Dialog
    if (showSecurityDialog) {
        SecuritySettingsDialog(
            username = localOwnerName,
            hasLocalAccount = uiState.auth.isAccountConfigured,
            isFirebaseSignedIn = portal.isSignedIn,
            firebaseEmail = portal.googleEmail,
            registrationStatusLabel = regStatusLabel,
            isRestrictedMode = !portal.globalPolicy.openAccessInitialBuild,
            portalDb = uiState.portalDb,
            settings = uiState.auth.securitySettings,
            isBiometricAvailable = uiState.auth.isBiometricAvailable,
            onUpdateSettings = viewModel::updateSecuritySettings,
            onChangePassword = viewModel::changePassword,
            onOpenRegistration = viewModel::openRegistrationScreen,
            onReconnectPortal = viewModel::reconnectPortalStreams,
            onLockApp = viewModel::logout,
            onDismiss = { showSecurityDialog = false }
        )
    }

    // App Info Dialog
    if (showAppInfoDialog) {
        AppInfoDialog(
            portalDb = uiState.portalDb,
            onDismiss = { showAppInfoDialog = false }
        )
    }
}
