package com.example.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.BuildConfig
import com.example.R
import com.example.data.excel.ColumnAutoDetector
import com.example.data.excel.ImportColumnMapping
import com.example.data.excel.ParsedTable
import com.example.data.excel.SpreadsheetCodec
import com.example.data.firebase.AppServiceFeature
import com.example.data.firebase.BdsPortalRepository
import com.example.data.firebase.CHIP_REVISION_SOURCE_APP
import com.example.data.firebase.CipDocument
import com.example.data.firebase.CipKategorie
import com.example.data.firebase.FirebaseRegistrationRepository
import com.example.data.firebase.FirestoreOfflineSupport
import com.example.data.firebase.GlobalServicePolicy
import com.example.data.firebase.HandoverActionType
import com.example.data.firebase.InfocipVerzeDocument
import com.example.data.firebase.NetworkConnectivityMonitor
import com.example.data.firebase.ObyvatelDocument
import com.example.data.firebase.PortalCollectionBatch
import com.example.data.firebase.PortalConnectionStatus
import com.example.data.firebase.PortalDatabaseUiState
import com.example.data.firebase.PortalUserRoleInfo
import com.example.data.firebase.PredavaciFormularTemplate
import com.example.data.firebase.PredavaciProtokolRecord
import com.example.data.firebase.PristupoveDvereConfig
import com.example.data.firebase.RevizeCipuCampaignDocument
import com.example.data.firebase.ServiceAccessResolver
import com.example.data.firebase.ServicePermissions
import com.example.data.firebase.UserAccountStatus
import com.example.data.firebase.UserRegistrationRecord
import com.example.data.firebase.CONTROLLER_SYNC_DIRTY_NOTICE
import com.example.data.firebase.buildActivateChipUpdates
import com.example.data.firebase.buildChangeChipCategoryUpdates
import com.example.data.firebase.buildDeactivateChipUpdates
import com.example.data.firebase.formatChipDesignation
import com.example.data.firebase.localTodayIsoDate
import com.example.data.firebase.normalizeKartaCislo
import com.example.data.firebase.requiresControllerSyncDirty
import com.example.data.firebase.withControllerSyncDirtyIfNeeded
import com.example.data.local.AppDatabase
import com.example.data.local.ChipEntity
import com.example.data.local.ChipField
import com.example.data.local.ChipRepository
import com.example.data.local.ScanHistoryEntity
import com.example.domain.HandoverProtocolFormatter
import com.example.domain.NfcCalculationResult
import com.example.domain.NfcScanDeduplicator
import com.example.domain.NfcUidCalculator
import com.example.domain.RevisionFeedbackHelper
import com.example.domain.RevisionToneType
import com.example.security.AuthManager
import com.example.security.SecuritySettings
import com.example.security.authStateFlow
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    application: Application,
    private val firebaseRepository: FirebaseRegistrationRepository,
    private val portalRepository: BdsPortalRepository
) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val repository = ChipRepository(database.chipDao(), database.scanHistoryDao())
    private val authManager = AuthManager(application)
    private val networkMonitor = NetworkConnectivityMonitor(application)
    private val revisionFeedbackHelper = RevisionFeedbackHelper(application)
    private val isDeviceOnlineFlow: StateFlow<Boolean> = networkMonitor.isOnline
    private val queuedWritePendingFlow = MutableStateFlow(false)
    private var pendingWritesMonitorJob: Job? = null

    private val authStateFlow = MutableStateFlow(
        run {
            val autoAuthenticated = authManager.shouldAutoAuthenticateOnLaunch(BuildConfig.DEBUG)
            AuthUiState(
                isAccountConfigured = authManager.isAccountConfigured(),
                isAuthenticated = autoAuthenticated,
                isGuestMode = !autoAuthenticated,
                showRegistrationModal = false,
                storedUsername = authManager.getStoredUsername().orEmpty(),
                profile = authManager.getRegisteredProfile(),
                securitySettings = authManager.getSettings()
            )
        }
    )

    private var failedLoginAttempts = 0
    private var lockoutJob: Job? = null

    private val nfcStatusFlow = MutableStateFlow(NfcHardwareStatus.UNSUPPORTED)
    private val searchQueryFlow = MutableStateFlow("")
    private val databaseViewModeFlow = MutableStateFlow(DatabaseViewMode.RESIDENTS)
    private val cpFilterFlow = MutableStateFlow("Vše")
    private val chipStatusFilterFlow = MutableStateFlow(ChipStatusFilter.ALL)
    private val chipDoorFilterFlow = MutableStateFlow<ChipDoorFilter>(ChipDoorFilter.AllDoors)
    private val historyFilterFlow = MutableStateFlow(HistoryFilter.ALL)

    private data class ActiveScanMeta(
        val queriedId: String,
        val calculation: NfcCalculationResult?,
        val scanSource: String,
        val timestamp: Long,
        val lookupError: String? = null
    )

    private val activeScanMetaFlow = MutableStateFlow<ActiveScanMeta?>(null)
    private val activeResidentBytIdFlow = MutableStateFlow<String?>(null)
    private val handoverDraftFlow = MutableStateFlow<HandoverProtocolDraft?>(null)
    private val handoverPreviewFlow = MutableStateFlow<HandoverPreviewPayload?>(null)
    private val pendingImportFlow = MutableStateFlow<ParsedTable?>(null)
    private val revisionModeFlow = MutableStateFlow(RevisionModeUiState())
    private val isBusyFlow = MutableStateFlow(false)
    private val portalReconnectNonce = MutableStateFlow(0)
    private val nfcScanDeduplicator = NfcScanDeduplicator()
    private val remoteVersionFlow = MutableStateFlow<InfocipVerzeDocument?>(null)
    private val dismissedUpdateVersionCodeFlow = MutableStateFlow<Int?>(null)

    private val prefsTodayNfcCountFlow = MutableStateFlow(
        authManager.getTodayNfcScanCount(currentDateKey())
    )
    private val effectiveTodayNfcCountFlow = combine(
        repository.getTodayNfcScanCount(),
        prefsTodayNfcCountFlow
    ) { roomCount, prefsCount ->
        maxOf(roomCount, prefsCount)
    }

    private val firebaseSubmittingFlow = MutableStateFlow(false)
    private val firebaseErrorFlow = MutableStateFlow<String?>(null)
    private val firebaseStatusFlow = MutableStateFlow<String?>(null)

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _restrictedFeatureEvents = MutableSharedFlow<AppServiceFeature>()
    val restrictedFeatureEvents: SharedFlow<AppServiceFeature> = _restrictedFeatureEvents.asSharedFlow()

    private val firebaseUserFlow: StateFlow<FirebaseUser?> = Firebase.auth.authStateFlow()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = Firebase.auth.currentUser
        )

    private val myRegistrationStream: StateFlow<FirebaseStreamState<UserRegistrationRecord?>> =
        firebaseUserFlow
            .flatMapLatest { user ->
                val uid = user?.uid
                if (uid.isNullOrBlank()) {
                    flowOf<FirebaseStreamState<UserRegistrationRecord?>>(FirebaseStreamState.Success(null))
                } else {
                    firebaseRepository.observeMyRegistration(uid)
                        .map<UserRegistrationRecord?, FirebaseStreamState<UserRegistrationRecord?>> {
                            FirebaseStreamState.Success(it)
                        }
                        .catch { error ->
                            val rootError = unwrapFirestoreException(error) ?: error
                            if (rootError is CancellationException) throw rootError
                            Log.w(TAG, "Chyba při načítání registrace uživatele", rootError)
                            emit(
                                FirebaseStreamState.Error(
                                    rootError.localizedMessage ?: "Nepodařilo se načíst registraci."
                                )
                            )
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = FirebaseStreamState.Success(null)
            )

    private val globalPolicyStream: StateFlow<GlobalServicePolicy> =
        firebaseUserFlow
            .flatMapLatest { user ->
                if (user == null || user.uid.isBlank()) {
                    flowOf(GlobalServicePolicy())
                } else {
                    firebaseRepository.observeGlobalServicePolicy()
                        .catch { error ->
                            val rootError = unwrapFirestoreException(error) ?: error
                            if (rootError is CancellationException) throw rootError
                            Log.w(TAG, "Chyba při načítání globální politiky služeb", rootError)
                            emit(GlobalServicePolicy())
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = GlobalServicePolicy()
            )

    private val isAdminFlow: StateFlow<Boolean> =
        firebaseUserFlow
            .flatMapLatest { user ->
                val uid = user?.uid
                if (uid.isNullOrBlank()) {
                    flowOf(false)
                } else {
                    val isBootstrapped = user.isEmailVerified &&
                        user.email.equals(
                            FirebaseRegistrationRepository.BOOTSTRAPPED_ADMIN_EMAIL,
                            ignoreCase = true
                        )
                    if (isBootstrapped) {
                        flowOf(true)
                    } else {
                        firebaseRepository.observeIsAdminDoc(uid)
                    }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = false
            )

    private val adminRegistrationsStream: StateFlow<FirebaseStreamState<List<UserRegistrationRecord>>> =
        combine(firebaseUserFlow, isAdminFlow) { user, isAdmin -> user to isAdmin }
            .flatMapLatest { (user, isAdmin) ->
                val uid = user?.uid
                if (uid.isNullOrBlank() || !isAdmin) {
                    flowOf<FirebaseStreamState<List<UserRegistrationRecord>>>(
                        FirebaseStreamState.Success(emptyList())
                    )
                } else {
                    firebaseRepository.observeAllRegistrations(uid)
                        .map<List<UserRegistrationRecord>, FirebaseStreamState<List<UserRegistrationRecord>>> {
                            FirebaseStreamState.Success(it)
                        }
                        .catch { error ->
                            val rootError = unwrapFirestoreException(error) ?: error
                            if (rootError is CancellationException) throw rootError
                            Log.w(TAG, "Chyba při načítání seznamu registrovaných uživatelů", rootError)
                            emit(
                                FirebaseStreamState.Error(
                                    rootError.localizedMessage ?: "Nepodařilo se načíst seznam uživatelů."
                                )
                            )
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = FirebaseStreamState.Success(emptyList())
            )

    // --- LIVE SHARED CLOUD FIRESTORE STREAMS (`cipy` & `obyvatele` in `bds-portal-b2278`) ---
    // Eagerly started on app launch so all documents cache locally in Firestore persistent cache.

    private val portalCipyStream: StateFlow<FirebaseStreamState<PortalCollectionBatch<CipDocument>>> =
        combine(firebaseUserFlow, portalReconnectNonce) { user, nonce -> user to nonce }
            .flatMapLatest { (user, _) ->
                if (user == null || user.uid.isBlank()) {
                    flowOf(
                        FirebaseStreamState.Error(
                            message = "Pro přístup do sdílené databáze se přihlaste Google účtem.",
                            isPermissionDenied = true
                        )
                    )
                } else {
                    portalRepository.observeAllCipy()
                        .map<PortalCollectionBatch<CipDocument>, FirebaseStreamState<PortalCollectionBatch<CipDocument>>> {
                            FirebaseStreamState.Success(it)
                        }
                        .onStart { emit(FirebaseStreamState.Loading) }
                        .catch { error ->
                            val fsErr = unwrapFirestoreException(error)
                            if (fsErr == null && error is CancellationException) throw error
                            val rootError = fsErr ?: error
                            Log.w(TAG, "Chyba odběru kolekce cipy", rootError)
                            val isPerm = fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                            emit(
                                FirebaseStreamState.Error(
                                    message = rootError.localizedMessage ?: "Chyba připojení ke kolekci cipy.",
                                    isPermissionDenied = isPerm
                                )
                            )
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = FirebaseStreamState.Loading
            )

    private val portalObyvateleStream: StateFlow<FirebaseStreamState<PortalCollectionBatch<ObyvatelDocument>>> =
        combine(firebaseUserFlow, portalReconnectNonce) { user, nonce -> user to nonce }
            .flatMapLatest { (user, _) ->
                if (user == null || user.uid.isBlank()) {
                    flowOf(
                        FirebaseStreamState.Error(
                            message = "Pro přístup do sdílené databáze se přihlaste Google účtem.",
                            isPermissionDenied = true
                        )
                    )
                } else {
                    portalRepository.observeAllObyvatele()
                        .map<PortalCollectionBatch<ObyvatelDocument>, FirebaseStreamState<PortalCollectionBatch<ObyvatelDocument>>> {
                            FirebaseStreamState.Success(it)
                        }
                        .onStart { emit(FirebaseStreamState.Loading) }
                        .catch { error ->
                            val fsErr = unwrapFirestoreException(error)
                            if (fsErr == null && error is CancellationException) throw error
                            val rootError = fsErr ?: error
                            Log.w(TAG, "Chyba odběru kolekce obyvatele", rootError)
                            val isPerm = fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                            emit(
                                FirebaseStreamState.Error(
                                    message = rootError.localizedMessage ?: "Chyba připojení ke kolekci obyvatele.",
                                    isPermissionDenied = isPerm
                                )
                            )
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = FirebaseStreamState.Loading
            )

    private val portalHandoverTemplateStream: StateFlow<PredavaciFormularTemplate> =
        combine(firebaseUserFlow, portalReconnectNonce) { user, nonce -> user to nonce }
            .flatMapLatest { (user, _) ->
                if (user == null || user.uid.isBlank()) {
                    flowOf(PredavaciFormularTemplate())
                } else {
                    portalRepository.observePredavaciFormular()
                        .catch { error ->
                            val fsErr = unwrapFirestoreException(error)
                            if (fsErr == null && error is CancellationException) throw error
                            Log.w(TAG, "Chyba odběru šablony předávacího formuláře", fsErr ?: error)
                            emit(PredavaciFormularTemplate())
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = PredavaciFormularTemplate()
            )

    private val portalVersionStream: StateFlow<InfocipVerzeDocument?> =
        combine(firebaseUserFlow, portalReconnectNonce) { user, nonce -> user to nonce }
            .flatMapLatest { _ ->
                portalRepository.observeInfocipVerze()
                    .catch { error ->
                        val fsErr = unwrapFirestoreException(error)
                        if (fsErr == null && error is CancellationException) throw error
                        Log.w(TAG, "Chyba odběru verze aplikace (nastaveni/infocip_verze)", fsErr ?: error)
                        emit(remoteVersionFlow.value)
                    }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = null
            )

    private val availableUpdateFlow: Flow<InfocipVerzeDocument?> = combine(
        portalVersionStream,
        remoteVersionFlow,
        dismissedUpdateVersionCodeFlow
    ) { liveVersion, fetchedVersion, dismissedCode ->
        val candidate = listOfNotNull(liveVersion, fetchedVersion)
            .maxByOrNull { it.versionCode }
        if (candidate != null &&
            candidate.isNewerThan(BuildConfig.VERSION_CODE) &&
            candidate.versionCode != dismissedCode
        ) {
            candidate
        } else {
            null
        }
    }

    private val portalProtokolyPendingStream: StateFlow<Boolean> =
        combine(firebaseUserFlow, portalReconnectNonce) { user, nonce -> user to nonce }
            .flatMapLatest { (user, _) ->
                if (user == null || user.uid.isBlank()) {
                    flowOf(false)
                } else {
                    portalRepository.observeProtokolyPendingWrites()
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = false
            )

    private val portalRevisionCampaignStream: StateFlow<RevizeCipuCampaignDocument?> =
        combine(firebaseUserFlow, portalReconnectNonce) { user, nonce -> user to nonce }
            .flatMapLatest { (user, _) ->
                if (user == null || user.uid.isBlank()) {
                    flowOf(null)
                } else {
                    portalRepository.observeRevizeCipuCampaign()
                        .catch { error ->
                            val fsErr = unwrapFirestoreException(error)
                            if (fsErr == null && error is CancellationException) throw error
                            Log.w(TAG, "Chyba odběru aktivní revize (nastaveni/revize_cipu)", fsErr ?: error)
                            emit(null)
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = null
            )

    private val portalUserRoleStream: StateFlow<PortalUserRoleInfo?> =
        combine(firebaseUserFlow, portalReconnectNonce) { user, nonce -> user to nonce }
            .flatMapLatest { (user, _) ->
                val uid = user?.uid
                if (uid.isNullOrBlank()) {
                    flowOf(null)
                } else {
                    portalRepository.observePortalUserRole(uid)
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = null
            )

    private val portalPristupoveDvereStream: StateFlow<PristupoveDvereConfig> =
        combine(firebaseUserFlow, portalReconnectNonce) { user, nonce -> user to nonce }
            .flatMapLatest { (user, _) ->
                if (user == null || user.uid.isBlank()) {
                    flowOf(PristupoveDvereConfig.defaultConfig())
                } else {
                    portalRepository.observePristupoveDvere()
                        .catch { error ->
                            val fsErr = unwrapFirestoreException(error)
                            if (fsErr == null && error is CancellationException) throw error
                            Log.w(TAG, "Chyba odběru konfigurace dveří (nastaveni/pristupove_dvere)", fsErr ?: error)
                            emit(PristupoveDvereConfig.defaultConfig())
                        }
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = PristupoveDvereConfig.defaultConfig()
            )

    private val latestRemoteVersionFlow: Flow<InfocipVerzeDocument?> = combine(
        portalVersionStream,
        remoteVersionFlow
    ) { liveVersion, fetchedVersion ->
        listOfNotNull(liveVersion, fetchedVersion).maxByOrNull { it.versionCode }
    }

    private data class PortalSyncMetadata(
        val isOnline: Boolean,
        val protokolyPending: Boolean,
        val queuedPending: Boolean,
        val latestVersionInfo: InfocipVerzeDocument?,
        val revisionCampaign: RevizeCipuCampaignDocument?,
        val portalUserRole: PortalUserRoleInfo?,
        val pristupoveDvereConfig: PristupoveDvereConfig
    )

    private val portalSyncMetadataFlow = combine(
        isDeviceOnlineFlow,
        portalProtokolyPendingStream,
        queuedWritePendingFlow,
        latestRemoteVersionFlow,
        portalRevisionCampaignStream,
        portalUserRoleStream,
        portalPristupoveDvereStream
    ) { values ->
        val isOnline = values[0] as Boolean
        val protokolyPending = values[1] as Boolean
        val queuedPending = values[2] as Boolean
        val latestVersion = values[3] as InfocipVerzeDocument?
        val revisionCampaign = values[4] as RevizeCipuCampaignDocument?
        val portalUserRole = values[5] as PortalUserRoleInfo?
        val pristupoveDvereConfig = values[6] as PristupoveDvereConfig
        PortalSyncMetadata(
            isOnline = isOnline,
            protokolyPending = protokolyPending,
            queuedPending = queuedPending,
            latestVersionInfo = latestVersion,
            revisionCampaign = revisionCampaign,
            portalUserRole = portalUserRole,
            pristupoveDvereConfig = pristupoveDvereConfig
        )
    }

    private val portalDbStateFlow: StateFlow<PortalDatabaseUiState> = combine(
        firebaseUserFlow,
        portalCipyStream,
        portalObyvateleStream,
        portalHandoverTemplateStream,
        portalSyncMetadataFlow
    ) { user, cipyState, obyvateleState, handoverTemplate, syncMeta ->
        val cipyBatch = (cipyState as? FirebaseStreamState.Success)?.data
        val obyvateleBatch = (obyvateleState as? FirebaseStreamState.Success)?.data
        val cipy = cipyBatch?.items.orEmpty()
        val obyvatele = obyvateleBatch?.items.orEmpty()

        val cipyErr = (cipyState as? FirebaseStreamState.Error)?.message
        val obyvateleErr = (obyvateleState as? FirebaseStreamState.Error)?.message
        val firstError = (cipyState as? FirebaseStreamState.Error)
            ?: (obyvateleState as? FirebaseStreamState.Error)
        val connectionStatus = when {
            firstError != null && firstError.isPermissionDenied && user == null ->
                PortalConnectionStatus.AUTH_REQUIRED
            firstError != null -> PortalConnectionStatus.ERROR
            cipyState is FirebaseStreamState.Loading || obyvateleState is FirebaseStreamState.Loading ->
                PortalConnectionStatus.CONNECTING
            else -> PortalConnectionStatus.CONNECTED
        }

        val isDeviceOffline = !syncMeta.isOnline
        val isFromCache = (cipyBatch?.isFromCache == true) || (obyvateleBatch?.isFromCache == true)
        val hasPendingWrites = (cipyBatch?.hasPendingWrites == true) ||
            (obyvateleBatch?.hasPendingWrites == true) ||
            syncMeta.protokolyPending ||
            syncMeta.queuedPending

        PortalDatabaseUiState(
            projectId = portalRepository.projectId,
            databaseName = portalRepository.databaseName,
            connectionStatus = connectionStatus,
            isDeviceOffline = isDeviceOffline,
            isFromCache = isFromCache,
            hasPendingWrites = hasPendingWrites,
            pendingChipIds = cipyBatch?.pendingIds.orEmpty(),
            errorMessage = firstError?.message,
            cipyError = cipyErr,
            obyvateleError = obyvateleErr,
            cipy = cipy,
            obyvatele = obyvatele,
            cipyById = cipy.associateBy { it.kartaCislo },
            obyvateleById = obyvatele.associateBy { it.bytId },
            activeChipsByBytId = cipy
                .filter { it.aktivni && !it.bytId.isNullOrBlank() }
                .groupBy { it.bytId!! },
            handoverTemplate = handoverTemplate,
            latestVersionInfo = syncMeta.latestVersionInfo,
            revisionCampaign = syncMeta.revisionCampaign,
            portalUserRole = syncMeta.portalUserRole,
            pristupoveDvereConfig = syncMeta.pristupoveDvereConfig
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = PortalDatabaseUiState(projectId = portalRepository.projectId)
    )

    // Real-time popup stream: subscribes to the opened chip, its resident, and all active chips for that apartment
    private val activeScanPopupFlow: Flow<ScanPopupState?> = combine(
        activeScanMetaFlow,
        portalDbStateFlow,
        firebaseUserFlow
    ) { meta, portalDb, user -> Triple(meta, portalDb, user) }
        .flatMapLatest { (meta, portalDb, user) ->
            if (meta == null) {
                flowOf(null)
            } else if (user == null || user.uid.isBlank()) {
                val cachedCip = portalDb.cipyById[meta.queriedId]
                val cachedBytId = cachedCip?.bytId
                flowOf(
                    ScanPopupState(
                        calculation = meta.calculation,
                        queriedId = meta.queriedId,
                        matchedCip = cachedCip,
                        matchedObyvatel = cachedBytId?.let { portalDb.obyvateleById[it] },
                        activeChipsForByt = cachedBytId?.let { portalDb.activeChipsByBytId[it] }.orEmpty(),
                        scanSource = meta.scanSource,
                        timestamp = meta.timestamp,
                        lookupError = meta.lookupError,
                        isFromCache = portalDb.isOfflineMode,
                        hasPendingWrites = portalDb.pendingChipIds.contains(meta.queriedId)
                    )
                )
            } else {
                portalRepository.observeCip(meta.queriedId)
                    .catch { emit(portalDb.cipyById[meta.queriedId]) }
                    .flatMapLatest { liveCip ->
                        val resolvedCip = liveCip ?: portalDb.cipyById[meta.queriedId]
                        val bytId = resolvedCip?.bytId
                        val chipPending = portalDb.pendingChipIds.contains(meta.queriedId)
                        if (bytId.isNullOrBlank()) {
                            flowOf(
                                ScanPopupState(
                                    calculation = meta.calculation,
                                    queriedId = meta.queriedId,
                                    matchedCip = resolvedCip,
                                    matchedObyvatel = null,
                                    activeChipsForByt = emptyList(),
                                    scanSource = meta.scanSource,
                                    timestamp = meta.timestamp,
                                    lookupError = meta.lookupError,
                                    isFromCache = portalDb.isOfflineMode,
                                    hasPendingWrites = chipPending
                                )
                            )
                        } else {
                            combine(
                                portalRepository.observeObyvatel(bytId)
                                    .catch { emit(portalDb.obyvateleById[bytId]) },
                                portalRepository.observeActiveChipsForByt(bytId)
                                    .catch { emit(portalDb.activeChipsByBytId[bytId].orEmpty()) }
                            ) { liveObyvatel, liveActiveChips ->
                                ScanPopupState(
                                    calculation = meta.calculation,
                                    queriedId = meta.queriedId,
                                    matchedCip = resolvedCip,
                                    matchedObyvatel = liveObyvatel ?: portalDb.obyvateleById[bytId],
                                    activeChipsForByt = liveActiveChips,
                                    scanSource = meta.scanSource,
                                    timestamp = meta.timestamp,
                                    lookupError = meta.lookupError,
                                    isFromCache = portalDb.isOfflineMode,
                                    hasPendingWrites = chipPending || liveActiveChips.any {
                                        portalDb.pendingChipIds.contains(it.kartaCislo)
                                    }
                                )
                            }
                        }
                    }
            }
        }

    // Real-time reverse-lookup popup stream for selected resident / apartment + handover history
    private val activeResidentPopupFlow: Flow<ResidentPopupState?> = combine(
        activeResidentBytIdFlow,
        portalDbStateFlow,
        firebaseUserFlow
    ) { bytId, portalDb, user -> Triple(bytId, portalDb, user) }
        .flatMapLatest { (bytId, portalDb, user) ->
            if (bytId.isNullOrBlank()) {
                flowOf(null)
            } else if (user == null || user.uid.isBlank()) {
                val cachedObyvatel = portalDb.obyvateleById[bytId]
                if (cachedObyvatel == null) {
                    flowOf(null)
                } else {
                    val cachedAll = portalDb.cipy.filter { it.bytId == bytId }
                    flowOf(
                        ResidentPopupState(
                            obyvatel = cachedObyvatel,
                            activeChips = cachedAll.filter { it.aktivni },
                            allChips = cachedAll,
                            handoverProtocols = emptyList(),
                            isFromCache = portalDb.isOfflineMode,
                            hasPendingWrites = cachedAll.any { portalDb.pendingChipIds.contains(it.kartaCislo) }
                        )
                    )
                }
            } else {
                combine(
                    portalRepository.observeObyvatel(bytId)
                        .catch { emit(portalDb.obyvateleById[bytId]) },
                    portalRepository.observeActiveChipsForByt(bytId)
                        .catch { emit(portalDb.activeChipsByBytId[bytId].orEmpty()) },
                    portalRepository.observeAllChipsForByt(bytId)
                        .catch { emit(portalDb.cipy.filter { it.bytId == bytId }) },
                    portalRepository.observeProtokolyForByt(bytId)
                        .catch { emit(emptyList()) }
                ) { liveObyvatel, liveActive, liveAll, liveProtocols ->
                    val resolvedObyvatel = liveObyvatel ?: portalDb.obyvateleById[bytId]
                    if (resolvedObyvatel == null) {
                        null
                    } else {
                        ResidentPopupState(
                            obyvatel = resolvedObyvatel,
                            activeChips = liveActive,
                            allChips = liveAll,
                            handoverProtocols = liveProtocols,
                            isFromCache = portalDb.isOfflineMode,
                            hasPendingWrites = portalDb.hasPendingWrites ||
                                liveAll.any { portalDb.pendingChipIds.contains(it.kartaCislo) }
                        )
                    }
                }
            }
        }

    private val firebasePortalActionFlow = combine(
        firebaseSubmittingFlow,
        firebaseErrorFlow,
        firebaseStatusFlow
    ) { submitting, err, status ->
        Triple(submitting, err, status)
    }

    private val firebasePortalFlow: StateFlow<FirebasePortalUiState> = combine(
        firebaseUserFlow,
        myRegistrationStream,
        globalPolicyStream,
        isAdminFlow,
        adminRegistrationsStream,
        firebasePortalActionFlow,
        effectiveTodayNfcCountFlow
    ) { values ->
        val user = values[0] as FirebaseUser?
        @Suppress("UNCHECKED_CAST")
        val myRegState = values[1] as FirebaseStreamState<UserRegistrationRecord?>
        val policy = values[2] as GlobalServicePolicy
        val isAdmin = values[3] as Boolean
        @Suppress("UNCHECKED_CAST")
        val adminRegState = values[4] as FirebaseStreamState<List<UserRegistrationRecord>>
        @Suppress("UNCHECKED_CAST")
        val actionTriple = values[5] as Triple<Boolean, String?, String?>
        val todayNfcCount = values[6] as Int

        val myRegistration = (myRegState as? FirebaseStreamState.Success)?.data
        val streamError = (myRegState as? FirebaseStreamState.Error)?.message
            ?: (adminRegState as? FirebaseStreamState.Error)?.message

        val effective = ServiceAccessResolver.resolveAll(
            isSignedIn = user != null,
            isAdmin = isAdmin,
            registration = myRegistration,
            policy = policy,
            todayNfcScanCount = todayNfcCount
        )

        FirebasePortalUiState(
            isSignedIn = user != null,
            firebaseUid = user?.uid,
            googleDisplayName = user?.displayName.orEmpty(),
            googleEmail = user?.email.orEmpty(),
            isEmailVerified = user?.isEmailVerified == true,
            isAdmin = isAdmin,
            myRegistration = myRegistration,
            myRegistrationLoading = myRegState is FirebaseStreamState.Loading,
            globalPolicy = policy,
            effectiveServices = effective,
            allRegistrations = (adminRegState as? FirebaseStreamState.Success)?.data.orEmpty(),
            adminListLoading = adminRegState is FirebaseStreamState.Loading,
            isSubmitting = actionTriple.first,
            todayNfcScanCount = todayNfcCount,
            dailyNfcLimit = ServiceAccessResolver.UNREGISTERED_DAILY_NFC_LIMIT,
            hasUnlimitedNfc = ServiceAccessResolver.hasApprovedUnlimitedNfc(myRegistration, policy),
            errorMessage = actionTriple.second ?: streamError,
            statusMessage = actionTriple.third
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = FirebasePortalUiState()
    )

    private val historyDataFlow = combine(
        repository.allHistory,
        repository.getTodayScanCount(),
        repository.recentScans
    ) { history, todayScans, recentScans ->
        Triple(history, todayScans, recentScans)
    }

    private val filterControlsFlow = combine(
        searchQueryFlow,
        databaseViewModeFlow,
        cpFilterFlow,
        chipStatusFilterFlow,
        chipDoorFilterFlow,
        historyFilterFlow
    ) { values ->
        FilterControlsSnapshot(
            searchQuery = values[0] as String,
            viewMode = values[1] as DatabaseViewMode,
            cpFilter = values[2] as String,
            chipStatusFilter = values[3] as ChipStatusFilter,
            chipDoorFilter = values[4] as ChipDoorFilter,
            historyFilter = values[5] as HistoryFilter
        )
    }

    private val handoverDialogsFlow = combine(
        handoverDraftFlow,
        handoverPreviewFlow
    ) { draft, preview -> draft to preview }

    private val dialogStateFlow = combine(
        nfcStatusFlow,
        activeScanPopupFlow,
        activeResidentPopupFlow,
        handoverDialogsFlow,
        pendingImportFlow,
        availableUpdateFlow,
        revisionModeFlow,
        isBusyFlow
    ) { values ->
        val nfcStatus = values[0] as NfcHardwareStatus
        val scanPopup = values[1] as ScanPopupState?
        val residentPopup = values[2] as ResidentPopupState?
        @Suppress("UNCHECKED_CAST")
        val handoverPair = values[3] as Pair<HandoverProtocolDraft?, HandoverPreviewPayload?>
        val pendingImport = values[4] as ParsedTable?
        val availableUpdate = values[5] as InfocipVerzeDocument?
        val revisionMode = values[6] as RevisionModeUiState
        val isBusy = values[7] as Boolean
        DialogSnapshot(
            nfcStatus = nfcStatus,
            scanPopup = scanPopup,
            residentPopup = residentPopup,
            handoverDraft = handoverPair.first,
            handoverPreview = handoverPair.second,
            pendingImport = pendingImport,
            availableUpdate = availableUpdate,
            revisionMode = revisionMode,
            isBusy = isBusy
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        authStateFlow,
        firebasePortalFlow,
        portalDbStateFlow,
        historyDataFlow,
        filterControlsFlow,
        dialogStateFlow
    ) { values ->
        val auth = values[0] as AuthUiState
        val firebasePortal = values[1] as FirebasePortalUiState
        val portalDb = values[2] as PortalDatabaseUiState
        @Suppress("UNCHECKED_CAST")
        val historyTriple = values[3] as Triple<List<ScanHistoryEntity>, Int, List<ScanHistoryEntity>>
        val filters = values[4] as FilterControlsSnapshot
        val dialogs = values[5] as DialogSnapshot

        val query = filters.searchQuery.trim().lowercase()
        val normalizedDigitQuery = normalizeKartaCislo(filters.searchQuery)
        val cpFilter = filters.cpFilter

        val filteredObyvatele = portalDb.obyvatele.filter { ob ->
            val matchesCp = cpFilter == "Vše" || ob.cp.equals(cpFilter, ignoreCase = true)
            val matchesQuery = query.isEmpty() ||
                ob.uzivatel.lowercase().contains(query) ||
                ob.prostor.lowercase().contains(query) ||
                ob.bytId.lowercase().contains(query) ||
                ob.cp.lowercase().contains(query) ||
                ob.telefon.lowercase().contains(query) ||
                ob.email.lowercase().contains(query) ||
                ob.dalsiTelefony.any { it.lowercase().contains(query) }
            matchesCp && matchesQuery
        }

        val filteredCipy = portalDb.cipy.filter { cip ->
            val matchesCp = cpFilter == "Vše" || cip.cp.equals(cpFilter, ignoreCase = true)
            val matchesStatus = when (filters.chipStatusFilter) {
                ChipStatusFilter.ALL -> true
                ChipStatusFilter.ACTIVE -> cip.aktivni
                ChipStatusFilter.INACTIVE -> !cip.aktivni
                ChipStatusFilter.SERVICE_RESERVE -> cip.bytId == null ||
                    cip.kategorie.equals(CipKategorie.SERVIS.rawValue, ignoreCase = true) ||
                    cip.kategorie.equals(CipKategorie.REZERVA.rawValue, ignoreCase = true) ||
                    cip.kategorie.equals(CipKategorie.OSTATNI.rawValue, ignoreCase = true)
            }
            val matchesDoor = when (val doorFilter = filters.chipDoorFilter) {
                ChipDoorFilter.AllDoors -> true
                ChipDoorFilter.ExtendedAccessOnly ->
                    portalDb.pristupoveDvereConfig.resolveChipDoorAccess(cip).hasExtendedAccess
                is ChipDoorFilter.SpecificDoor ->
                    doorFilter.doorId in portalDb.pristupoveDvereConfig.resolveChipDoorAccess(cip).effectiveDoorIds
            }
            val linkedResident = cip.bytId?.let { portalDb.obyvateleById[it] }
            val matchesQuery = query.isEmpty() ||
                cip.kartaCislo.lowercase().contains(query) ||
                (normalizedDigitQuery.isNotEmpty() && cip.kartaCislo.contains(normalizedDigitQuery)) ||
                cip.puvodniOznaceni.lowercase().contains(query) ||
                cip.cp.lowercase().contains(query) ||
                (cip.bytId?.lowercase()?.contains(query) == true) ||
                cip.kategorie.lowercase().contains(query) ||
                cip.poznamka.lowercase().contains(query) ||
                (linkedResident?.uzivatel?.lowercase()?.contains(query) == true) ||
                (linkedResident?.prostor?.lowercase()?.contains(query) == true)
            matchesCp && matchesStatus && matchesDoor && matchesQuery
        }

        val filteredHistory = when (filters.historyFilter) {
            HistoryFilter.ALL -> historyTriple.first
            HistoryFilter.MATCHED -> historyTriple.first.filter { it.isMatched }
            HistoryFilter.UNMATCHED -> historyTriple.first.filter { !it.isMatched }
        }

        fun resolveLiveRevisionEntry(entry: RevisionScanEntry): RevisionScanEntry {
            val liveCip = portalDb.cipyById[entry.kartaCislo] ?: entry.cip
            val liveResident = liveCip?.bytId?.let { portalDb.obyvateleById[it] } ?: entry.obyvatel
            val resolvedSync = if (entry.syncState == RevisionSyncState.QUEUED_OFFLINE &&
                !portalDb.isDeviceOffline &&
                !portalDb.pendingChipIds.contains(entry.kartaCislo) &&
                !portalDb.hasPendingWrites
            ) {
                RevisionSyncState.SYNCED
            } else {
                entry.syncState
            }
            return entry.copy(
                cip = liveCip,
                obyvatel = liveResident,
                syncState = resolvedSync
            )
        }

        val resolvedRevisionMode = dialogs.revisionMode.copy(
            lastResult = dialogs.revisionMode.lastResult?.let(::resolveLiveRevisionEntry),
            sessionEntries = dialogs.revisionMode.sessionEntries.map(::resolveLiveRevisionEntry)
        )

        MainUiState(
            auth = auth,
            firebasePortal = firebasePortal,
            portalDb = portalDb,
            nfcStatus = dialogs.nfcStatus,
            databaseViewMode = filters.viewMode,
            cpFilter = cpFilter,
            chipStatusFilter = filters.chipStatusFilter,
            chipDoorFilter = filters.chipDoorFilter,
            filteredCipy = filteredCipy,
            filteredObyvatele = filteredObyvatele,
            searchQuery = filters.searchQuery,
            history = historyTriple.first,
            filteredHistory = filteredHistory,
            historyFilter = filters.historyFilter,
            chipCount = portalDb.cipy.size,
            residentCount = portalDb.obyvatele.size,
            todayScanCount = historyTriple.second,
            recentScans = historyTriple.third,
            activeScanPopup = dialogs.scanPopup,
            activeResidentPopup = dialogs.residentPopup,
            handoverDraft = dialogs.handoverDraft,
            handoverPreview = dialogs.handoverPreview,
            pendingImport = dialogs.pendingImport,
            availableUpdate = dialogs.availableUpdate,
            revisionMode = resolvedRevisionMode,
            isBusy = dialogs.isBusy
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(
            auth = authStateFlow.value,
            portalDb = PortalDatabaseUiState(projectId = portalRepository.projectId)
        )
    )

    // --- FIREBASE PORTAL RETRY & REGISTRATION SYSTEM ---

    fun reconnectPortalStreams() {
        viewModelScope.launch {
            try {
                Firebase.auth.currentUser?.getIdToken(true)?.await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Nepodařilo se obnovit Firebase ID token před znovupřipojením", e)
            }
            portalReconnectNonce.value += 1
        }
    }

    fun clearFirebaseMessages() {
        firebaseErrorFlow.value = null
        firebaseStatusFlow.value = null
    }

    fun reportFirebaseAuthSuccess() {
        firebaseErrorFlow.value = null
        val email = Firebase.auth.currentUser?.email.orEmpty()
        firebaseStatusFlow.value = if (email.isNotBlank()) {
            "Google účet připojen ($email). Pro odemčení služeb odešlete nebo vyčkejte na schválení registrace."
        } else {
            "Google účet připojen k projektu ${portalRepository.projectId}."
        }
        reconnectPortalStreams()
    }

    fun reportFirebaseAuthError(message: String) {
        firebaseErrorFlow.value = message
    }

    fun submitFirebaseRegistration(
        fullName: String,
        email: String,
        organization: String,
        phone: String
    ) {
        firebaseErrorFlow.value = null
        firebaseStatusFlow.value = null
        viewModelScope.launch {
            firebaseSubmittingFlow.value = true
            val result = firebaseRepository.submitOrUpdateMyRegistration(
                fullName = fullName,
                email = email,
                organization = organization,
                phone = phone
            )
            firebaseSubmittingFlow.value = false
            result.onSuccess {
                firebaseStatusFlow.value =
                    "Žádost o registraci byla uložena do Firebase (kolekce users) a čeká na schválení správcem."
                _events.emit("Žádost o registraci byla odeslána do Firebase.")
            }.onFailure { err ->
                firebaseErrorFlow.value = err.message ?: "Nepodařilo se uložit registraci."
            }
        }
    }

    fun cancelMyPendingRegistration() {
        firebaseErrorFlow.value = null
        firebaseStatusFlow.value = null
        viewModelScope.launch {
            firebaseSubmittingFlow.value = true
            val result = firebaseRepository.cancelMyPendingRegistration()
            firebaseSubmittingFlow.value = false
            result.onSuccess {
                firebaseStatusFlow.value = "Vaše žádost o registraci byla zrušena a odstraněna z Firebase."
                _events.emit("Žádost o registraci byla zrušena.")
            }.onFailure { err ->
                firebaseErrorFlow.value = err.message ?: "Žádost se nepodařilo zrušit."
            }
        }
    }

    fun adminUpdateUserAccess(
        targetUserId: String,
        accountStatus: UserAccountStatus,
        services: ServicePermissions
    ) {
        firebaseErrorFlow.value = null
        firebaseStatusFlow.value = null
        viewModelScope.launch {
            firebaseSubmittingFlow.value = true
            val result = firebaseRepository.adminUpdateUserAccess(
                targetUserId = targetUserId,
                accountStatus = accountStatus,
                services = services
            )
            firebaseSubmittingFlow.value = false
            result.onSuccess {
                firebaseStatusFlow.value = "Oprávnění uživatele byla aktualizována."
            }.onFailure { err ->
                firebaseErrorFlow.value = err.message ?: "Aktualizace oprávnění se nezdařila."
            }
        }
    }

    fun adminDeleteUserRegistration(targetUserId: String) {
        firebaseErrorFlow.value = null
        firebaseStatusFlow.value = null
        viewModelScope.launch {
            firebaseSubmittingFlow.value = true
            val result = firebaseRepository.adminDeleteUserRegistration(targetUserId)
            firebaseSubmittingFlow.value = false
            result.onSuccess {
                firebaseStatusFlow.value = "Registrace byla zrušena a záznam smazán z databáze Firebase."
                _events.emit("Registrace uživatele byla odstraněna z databáze.")
            }.onFailure { err ->
                firebaseErrorFlow.value = err.message ?: "Odstranění registrace se nezdařilo."
            }
        }
    }

    fun adminSaveGlobalPolicy(policy: GlobalServicePolicy) {
        firebaseErrorFlow.value = null
        firebaseStatusFlow.value = null
        viewModelScope.launch {
            firebaseSubmittingFlow.value = true
            val result = firebaseRepository.adminSaveGlobalPolicy(policy)
            firebaseSubmittingFlow.value = false
            result.onSuccess {
                firebaseStatusFlow.value = "Globální politika služeb byla uložena."
                _events.emit("Nastavení systému povolování služeb bylo uloženo.")
            }.onFailure { err ->
                firebaseErrorFlow.value = err.message ?: "Nepodařilo se uložit politiku služeb."
            }
        }
    }

    suspend fun prepareForFirebaseSignOut() {
        firebaseErrorFlow.value = null
        firebaseStatusFlow.value = null
    }

    private fun checkServiceAllowed(feature: AppServiceFeature): Boolean {
        val status = uiState.value.firebasePortal.effectiveServices[feature]
        if (status == null || status.allowed) return true
        viewModelScope.launch {
            _restrictedFeatureEvents.emit(feature)
            _events.emit("${feature.titleCs}: ${status.statusLabel}")
        }
        return false
    }

    // --- LOCAL SECURITY & NAVIGATION ---

    fun openRegistrationScreen() {
        clearFirebaseMessages()
        authStateFlow.value = authStateFlow.value.copy(
            showRegistrationModal = true,
            errorMessage = null
        )
    }

    fun closeRegistrationScreen() {
        clearFirebaseMessages()
        authStateFlow.value = authStateFlow.value.copy(
            showRegistrationModal = false,
            errorMessage = null
        )
    }

    fun setupAccount(username: String, password: String, confirmPassword: String) {
        if (password != confirmPassword) {
            authStateFlow.value = authStateFlow.value.copy(
                errorMessage = "Zadaná hesla se neshodují."
            )
            return
        }

        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                authManager.createOrUpdateAccount(username, password)
            }
            result.onSuccess {
                failedLoginAttempts = 0
                authManager.setSessionActive(true)
                authStateFlow.value = authStateFlow.value.copy(
                    isAccountConfigured = true,
                    isAuthenticated = true,
                    isGuestMode = false,
                    showRegistrationModal = false,
                    storedUsername = username.trim(),
                    profile = authManager.getRegisteredProfile(),
                    errorMessage = null,
                    lockoutSecondsRemaining = 0
                )
            }.onFailure { err ->
                authStateFlow.value = authStateFlow.value.copy(
                    errorMessage = err.message ?: "Účet se nepodařilo vytvořit."
                )
            }
        }
    }

    fun login(username: String, password: String) {
        if (authStateFlow.value.lockoutSecondsRemaining > 0) return

        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                authManager.verifyLogin(username, password)
            }
            if (ok) {
                failedLoginAttempts = 0
                authManager.setSessionActive(true)
                authStateFlow.value = authStateFlow.value.copy(
                    isAuthenticated = true,
                    isGuestMode = false,
                    showRegistrationModal = false,
                    storedUsername = authManager.getStoredUsername().orEmpty(),
                    profile = authManager.getRegisteredProfile(),
                    errorMessage = null,
                    lockoutSecondsRemaining = 0
                )
            } else {
                failedLoginAttempts++
                if (failedLoginAttempts >= 5) {
                    failedLoginAttempts = 0
                    startLockoutCooldown()
                } else {
                    val remaining = 5 - failedLoginAttempts
                    authStateFlow.value = authStateFlow.value.copy(
                        errorMessage = "Nesprávné uživatelské jméno nebo heslo (zbývá pokusů: $remaining)."
                    )
                }
            }
        }
    }

    fun quickDevLogin() {
        viewModelScope.launch {
            withContext(Dispatchers.Default) {
                authManager.ensureDefaultDevAccount(true)
                authManager.setSessionActive(true)
            }
            lockoutJob?.cancel()
            failedLoginAttempts = 0
            authStateFlow.value = authStateFlow.value.copy(
                isAccountConfigured = authManager.isAccountConfigured(),
                isAuthenticated = true,
                isGuestMode = false,
                showRegistrationModal = false,
                storedUsername = authManager.getStoredUsername().orEmpty(),
                profile = authManager.getRegisteredProfile(),
                errorMessage = null,
                lockoutSecondsRemaining = 0
            )
        }
    }

    private fun startLockoutCooldown() {
        lockoutJob?.cancel()
        lockoutJob = viewModelScope.launch {
            for (sec in 30 downTo 1) {
                authStateFlow.value = authStateFlow.value.copy(
                    errorMessage = null,
                    lockoutSecondsRemaining = sec
                )
                delay(1000)
            }
            authStateFlow.value = authStateFlow.value.copy(
                lockoutSecondsRemaining = 0,
                errorMessage = null
            )
        }
    }

    fun updateBiometricAvailability(available: Boolean) {
        if (authStateFlow.value.isBiometricAvailable != available) {
            authStateFlow.value = authStateFlow.value.copy(isBiometricAvailable = available)
        }
    }

    fun onBiometricAuthenticated() {
        if (!authStateFlow.value.isAccountConfigured) return
        lockoutJob?.cancel()
        failedLoginAttempts = 0
        authManager.setSessionActive(true)
        authStateFlow.value = authStateFlow.value.copy(
            isAuthenticated = true,
            isGuestMode = false,
            showRegistrationModal = false,
            storedUsername = authManager.getStoredUsername().orEmpty(),
            profile = authManager.getRegisteredProfile(),
            errorMessage = null,
            lockoutSecondsRemaining = 0
        )
    }

    fun reportBiometricError(message: String) {
        authStateFlow.value = authStateFlow.value.copy(errorMessage = message)
    }

    fun logout() {
        if (!authStateFlow.value.isAccountConfigured) return
        authManager.setSessionActive(false)
        activeScanMetaFlow.value = null
        activeResidentBytIdFlow.value = null
        handoverDraftFlow.value = null
        handoverPreviewFlow.value = null
        authStateFlow.value = authStateFlow.value.copy(
            isAuthenticated = false,
            showRegistrationModal = false,
            errorMessage = null
        )
    }

    fun lockIfAutoLockEnabled() {
        val current = authStateFlow.value
        if (current.isAccountConfigured &&
            current.isAuthenticated &&
            current.securitySettings.autoLockOnBackground &&
            !current.securitySettings.stayLoggedIn
        ) {
            logout()
        }
    }

    fun setRememberUsername(remember: Boolean) {
        val updated = authStateFlow.value.securitySettings.copy(rememberUsername = remember)
        authManager.updateSettings(updated)
        authStateFlow.value = authStateFlow.value.copy(securitySettings = updated)
    }

    fun setStayLoggedIn(stayLoggedIn: Boolean) {
        val updated = authStateFlow.value.securitySettings.copy(
            stayLoggedIn = stayLoggedIn,
            autoLockOnBackground = if (stayLoggedIn) false else authStateFlow.value.securitySettings.autoLockOnBackground
        )
        authManager.updateSettings(updated)
        authStateFlow.value = authStateFlow.value.copy(securitySettings = updated)
    }

    fun updateSecuritySettings(settings: SecuritySettings) {
        authManager.updateSettings(settings)
        authStateFlow.value = authStateFlow.value.copy(securitySettings = settings)
    }

    fun changePassword(current: String, next: String, confirm: String): Result<Unit> {
        if (next != confirm) {
            return Result.failure(IllegalArgumentException("Nová hesla se neshodují."))
        }
        return authManager.changePassword(current, next)
    }

    // --- NFC, FIRESTORE LOOKUP, RESIDENTS & CHIPS ---

    fun updateNfcStatus(status: NfcHardwareStatus) {
        nfcStatusFlow.value = status
    }

    fun updateSearchQuery(query: String) {
        searchQueryFlow.value = query
    }

    fun updateDatabaseViewMode(mode: DatabaseViewMode) {
        databaseViewModeFlow.value = mode
    }

    fun updateCpFilter(cp: String) {
        cpFilterFlow.value = cp
    }

    fun updateChipStatusFilter(filter: ChipStatusFilter) {
        chipStatusFilterFlow.value = filter
    }

    fun updateChipDoorFilter(filter: ChipDoorFilter) {
        chipDoorFilterFlow.value = filter
    }

    fun updateHistoryFilter(filter: HistoryFilter) {
        historyFilterFlow.value = filter
    }

    fun dismissScanPopup() {
        activeScanMetaFlow.value = null
        nfcScanDeduplicator.resetCooldownTimer()
    }

    fun openChipDetail(kartaCislo: String, source: String = ScanHistoryEntity.SOURCE_MANUAL, timestamp: Long = System.currentTimeMillis()) {
        val cleanId = normalizeKartaCislo(kartaCislo).ifEmpty { kartaCislo.trim() }
        if (cleanId.isEmpty()) return
        activeScanMetaFlow.value = ActiveScanMeta(
            queriedId = cleanId,
            calculation = null,
            scanSource = source,
            timestamp = timestamp
        )
    }

    fun openResidentDetail(bytId: String) {
        if (bytId.isBlank()) return
        activeResidentBytIdFlow.value = bytId.trim()
    }

    fun dismissResidentDetail() {
        activeResidentBytIdFlow.value = null
    }

    // --- HANDOVER PROTOCOL (`nastaveni/predavaci_formular` & `predavaci_protokoly`) ---

    fun openHandoverFromScan(popup: ScanPopupState) {
        val portalDb = uiState.value.portalDb
        val cip = popup.matchedCip
        val ob = popup.matchedObyvatel
        val bytId = cip?.bytId?.takeIf { it.isNotBlank() } ?: ob?.bytId.orEmpty()
        val availableChips = if (bytId.isNotBlank()) {
            val aptChips = portalDb.cipy.filter { it.bytId == bytId }
            when {
                cip != null && aptChips.none { it.kartaCislo == cip.kartaCislo } -> listOf(cip) + aptChips
                aptChips.isNotEmpty() -> aptChips
                cip != null -> listOf(cip)
                else -> emptyList()
            }
        } else {
            listOfNotNull(cip)
        }
        val selectedId = cip?.kartaCislo ?: popup.queriedId
        handoverDraftFlow.value = HandoverProtocolDraft(
            bytId = bytId,
            cp = ob?.cp?.takeIf { it.isNotBlank() } ?: cip?.cp.orEmpty(),
            prostor = ob?.prostor.orEmpty(),
            uzivatel = ob?.uzivatel.orEmpty(),
            emailPrijemce = ob?.email.orEmpty(),
            availableChips = availableChips,
            initialSelectedChipIds = if (selectedId.isNotBlank()) setOf(selectedId) else emptySet(),
            initialActionType = HandoverActionType.PREDANI
        )
    }

    fun openHandoverFromResident(popup: ResidentPopupState) {
        val ob = popup.obyvatel
        val defaultChecked = popup.activeChips.map { it.kartaCislo }.toSet()
        handoverDraftFlow.value = HandoverProtocolDraft(
            bytId = ob.bytId,
            cp = ob.cp,
            prostor = ob.prostor,
            uzivatel = ob.uzivatel,
            emailPrijemce = ob.email,
            availableChips = popup.allChips,
            initialSelectedChipIds = defaultChecked,
            initialActionType = HandoverActionType.PREDANI
        )
    }

    fun dismissHandoverDraft() {
        handoverDraftFlow.value = null
    }

    fun dismissHandoverPreview() {
        handoverPreviewFlow.value = null
    }

    fun markHandoverEmailLaunched() {
        val current = handoverPreviewFlow.value ?: return
        if (current.autoLaunchEmail) {
            handoverPreviewFlow.value = current.copy(autoLaunchEmail = false)
        }
    }

    fun openHandoverHistoryPreview(record: PredavaciProtokolRecord) {
        val portalDb = uiState.value.portalDb
        val template = portalDb.handoverTemplate
        val resident = portalDb.obyvateleById[record.bytId]
        val enrichedRecord = record.copy(
            cp = record.cp.ifBlank { resident?.cp.orEmpty() },
            prostor = record.prostor.ifBlank { resident?.prostor.orEmpty() },
            uzivatel = PredavaciProtokolRecord.deduplicateUserName(
                record.uzivatel.ifBlank { resident?.uzivatel.orEmpty() }
            )
        )
        val html = HandoverProtocolFormatter.buildHtmlDocument(
            record = enrichedRecord,
            template = template,
            chipsById = portalDb.cipyById,
            allCipy = portalDb.cipy
        )
        val subject = HandoverProtocolFormatter.buildEmailSubject(template, enrichedRecord)
        val body = HandoverProtocolFormatter.buildEmailBodyText(
            record = enrichedRecord,
            template = template,
            chipsById = portalDb.cipyById,
            allCipy = portalDb.cipy
        )
        handoverPreviewFlow.value = HandoverPreviewPayload(
            record = enrichedRecord,
            template = template,
            htmlContent = html,
            emailSubject = subject,
            emailBodyText = body,
            autoLaunchEmail = false
        )
    }

    fun submitHandoverProtocol(
        bytId: String,
        cp: String,
        prostor: String,
        uzivatel: String,
        emailPrijemce: String,
        predaneCipy: List<String>,
        actionType: HandoverActionType,
        poznamka: String
    ) {
        if (!ensurePortalSignedInForWrite()) return
        val portalDb = uiState.value.portalDb
        val template = portalDb.handoverTemplate
        val cleanChips = predaneCipy.mapNotNull {
            normalizeKartaCislo(it).ifEmpty { it.trim() }.takeIf { id -> id.isNotEmpty() }
        }.distinct()
        if (cleanChips.isEmpty()) {
            viewModelScope.launch {
                _events.emit("Vyberte alespoň jeden čip k předání nebo vrácení.")
            }
            return
        }

        val cleanUser = PredavaciProtokolRecord.deduplicateUserName(uzivatel)
        val record = PredavaciProtokolRecord(
            nazevProtokolu = template.nazev.ifBlank { PredavaciFormularTemplate.DEFAULT_TITLE },
            bytId = bytId.trim(),
            cp = cp.trim(),
            prostor = prostor.trim(),
            uzivatel = cleanUser,
            emailPrijemce = emailPrijemce.trim(),
            predaneCipy = cleanChips,
            typUkonu = actionType.rawValue,
            poznamka = poznamka.trim(),
            odeslanoZ = PredavaciProtokolRecord.SOURCE_APP,
            datumOdeslani = Timestamp.now()
        )

        viewModelScope.launch {
            val isOnline = networkMonitor.refresh()
            if (isOnline) isBusyFlow.value = true
            val result = try {
                portalRepository.addPredavaciProtokol(record, isOnline = isOnline)
            } finally {
                isBusyFlow.value = false
            }
            result.onSuccess { writeResult ->
                val savedRecord = record.copy(id = writeResult.docId)
                val html = HandoverProtocolFormatter.buildHtmlDocument(
                    record = savedRecord,
                    template = template,
                    chipsById = portalDb.cipyById,
                    allCipy = portalDb.cipy
                )
                val subject = HandoverProtocolFormatter.buildEmailSubject(template, savedRecord)
                val body = HandoverProtocolFormatter.buildEmailBodyText(
                    record = savedRecord,
                    template = template,
                    chipsById = portalDb.cipyById,
                    allCipy = portalDb.cipy
                )
                handoverDraftFlow.value = null
                handoverPreviewFlow.value = HandoverPreviewPayload(
                    record = savedRecord,
                    template = template,
                    htmlContent = html,
                    emailSubject = subject,
                    emailBodyText = body,
                    autoLaunchEmail = true
                )
                if (writeResult.outcome.isQueuedOffline) {
                    markWriteQueuedOffline()
                    _events.emit("Protokol uložen (čeká na odeslání po připojení k síti).")
                } else {
                    _events.emit("Protokol uložen do Firestore (predavaci_protokoly).")
                }
            }.onFailure { err ->
                _events.emit(err.message ?: "Uložení předávacího protokolu do Firestore se nezdařilo.")
            }
        }
    }

    fun onNfcTagScanned(uidBytes: ByteArray) {
        if (!authStateFlow.value.isAuthenticated) return
        val activeMeta = activeScanMetaFlow.value
        val incomingHex = uidBytes.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
        val isSameChipPopupOpen = activeMeta != null &&
            activeMeta.calculation?.rawHexColon == incomingHex
        if (!nfcScanDeduplicator.shouldProcessScan(uidBytes, isSameChipPopupOpen = isSameChipPopupOpen)) {
            return
        }
        val todayKey = currentDateKey()
        val prefsCount = authManager.getTodayNfcScanCount(todayKey)
        if (prefsTodayNfcCountFlow.value != prefsCount) {
            prefsTodayNfcCountFlow.value = prefsCount
        }
        val portal = uiState.value.firebasePortal
        val freshStatus = ServiceAccessResolver.resolveOne(
            feature = AppServiceFeature.NFC_SCAN,
            isSignedIn = portal.isSignedIn,
            isAdmin = portal.isAdmin,
            registration = portal.myRegistration,
            policy = portal.globalPolicy,
            todayNfcScanCount = maxOf(portal.todayNfcScanCount, prefsCount)
        )
        if (!freshStatus.allowed) {
            viewModelScope.launch {
                _restrictedFeatureEvents.emit(AppServiceFeature.NFC_SCAN)
                _events.emit("${AppServiceFeature.NFC_SCAN.titleCs}: ${freshStatus.statusLabel}")
            }
            return
        }
        viewModelScope.launch {
            val calcResult = NfcUidCalculator.calculateFromBytes(uidBytes)
            calcResult.onSuccess { calc ->
                val cleanId = normalizeKartaCislo(calc.calculatedId).ifEmpty { calc.calculatedId }
                if (revisionModeFlow.value.isActive && activeScanMetaFlow.value == null) {
                    processRevisionScan(
                        calculation = calc,
                        queriedId = cleanId,
                        source = ScanHistoryEntity.SOURCE_NFC
                    )
                } else {
                    processLookupAndShowPopup(
                        calculation = calc,
                        queriedId = cleanId,
                        source = ScanHistoryEntity.SOURCE_NFC
                    )
                }
            }.onFailure { err ->
                _events.emit(err.message ?: "Nepodařilo se přečíst UID čipu.")
            }
        }
    }

    fun onManualLookup(rawInput: String) {
        if (!checkServiceAllowed(AppServiceFeature.MANUAL_LOOKUP)) return
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            val isHexUid = trimmed.contains(":") ||
                trimmed.any { it in 'a'..'f' || it in 'A'..'F' }

            if (isHexUid) {
                val hexBytes = NfcUidCalculator.parseHexUid(trimmed)
                if (hexBytes != null) {
                    val calcResult = NfcUidCalculator.calculateFromBytes(hexBytes)
                    calcResult.onSuccess { calc ->
                        val cleanId = normalizeKartaCislo(calc.calculatedId).ifEmpty { calc.calculatedId }
                        processLookupAndShowPopup(
                            calculation = calc,
                            queriedId = cleanId,
                            source = ScanHistoryEntity.SOURCE_MANUAL
                        )
                    }.onFailure { err ->
                        _events.emit(err.message ?: "Neplatné UID.")
                    }
                } else {
                    _events.emit("Neplatný formát hex UID.")
                }
            } else {
                val cleanDigits = normalizeKartaCislo(trimmed)
                if (cleanDigits.isEmpty()) {
                    _events.emit("Zadejte číselné ID čipu (kartaCislo).")
                    return@launch
                }
                processLookupAndShowPopup(
                    calculation = null,
                    queriedId = cleanDigits,
                    source = ScanHistoryEntity.SOURCE_MANUAL
                )
            }
        }
    }

    private suspend fun processLookupAndShowPopup(
        calculation: NfcCalculationResult?,
        queriedId: String,
        source: String
    ) {
        val now = System.currentTimeMillis()
        val isFirebaseSignedIn = firebaseUserFlow.value != null
        val matchedCip: CipDocument?
        val lookupErr: String?
        val matchedObyvatel: ObyvatelDocument?

        if (isFirebaseSignedIn) {
            val isOnline = networkMonitor.refresh()
            val portalDbSnapshot = uiState.value.portalDb
            val preloadedCip = portalDbSnapshot.cipyById[queriedId]
            if (preloadedCip != null &&
                (!isOnline || portalDbSnapshot.connectionStatus == PortalConnectionStatus.CONNECTED)
            ) {
                matchedCip = preloadedCip
                lookupErr = null
                matchedObyvatel = preloadedCip.bytId?.let { portalDbSnapshot.obyvateleById[it] }
            } else {
                if (isOnline) isBusyFlow.value = true
                try {
                    val lookupResult = portalRepository.getCip(queriedId, isOnline = isOnline)
                    matchedCip = lookupResult.getOrNull() ?: preloadedCip
                    lookupErr = lookupResult.exceptionOrNull()?.localizedMessage
                    matchedObyvatel = matchedCip?.bytId?.let { bytId ->
                        portalDbSnapshot.obyvateleById[bytId]
                            ?: portalRepository.getObyvatel(bytId, isOnline = isOnline).getOrNull()
                    }
                } finally {
                    isBusyFlow.value = false
                }
            }
        } else {
            matchedCip = uiState.value.portalDb.cipyById[queriedId]
            matchedObyvatel = matchedCip?.bytId?.let { uiState.value.portalDb.obyvateleById[it] }
            lookupErr = if (matchedCip == null) {
                "Pro ověření čipu v databázi BDS portál se nejprve přihlaste Google účtem."
            } else {
                null
            }
        }

        val displayTitle = when {
            matchedCip == null -> null
            matchedObyvatel != null -> "${matchedObyvatel.cpAndProstorLabel} (${matchedObyvatel.uzivatel})"
            matchedCip.puvodniOznaceni.isNotBlank() -> matchedCip.puvodniOznaceni
            else -> "Čip ${matchedCip.kartaCislo}"
        }

        val summaryFields = buildList {
            if (matchedCip != null) {
                add(ChipField("Stav", if (matchedCip.aktivni) "AKTIVNÍ" else "DEAKTIVOVÁN"))
                add(ChipField("Kategorie", matchedCip.kategorie))
                add(ChipField("Vchod (č.p.)", matchedCip.cp))
                if (matchedObyvatel != null) {
                    add(ChipField("Prostor", matchedObyvatel.prostor))
                    add(ChipField("Uživatel", matchedObyvatel.uzivatel))
                } else if (matchedCip.puvodniOznaceni.isNotBlank()) {
                    add(ChipField("Označení", matchedCip.puvodniOznaceni))
                }
            }
        }

        val historyEntry = ScanHistoryEntity(
            timestamp = now,
            rawUidHex = calculation?.rawHexColon ?: "Ruční zadání",
            reversedUidHex = calculation?.reversedHexSpaced ?: "—",
            facilityCode = calculation?.facilityCode ?: 0,
            cardNumber = calculation?.cardNumberPadded ?: "—",
            calculatedId = queriedId,
            isMatched = matchedCip != null,
            matchedDisplayName = displayTitle,
            matchedFieldsJson = ChipEntity.encodeFieldsJson(summaryFields),
            scanSource = source
        )

        withContext(Dispatchers.IO) {
            repository.logScan(historyEntry)
        }
        if (source == ScanHistoryEntity.SOURCE_NFC) {
            prefsTodayNfcCountFlow.value = authManager.incrementTodayNfcScanCount(currentDateKey())
        }

        activeScanMetaFlow.value = ActiveScanMeta(
            queriedId = queriedId,
            calculation = calculation,
            scanSource = source,
            timestamp = now,
            lookupError = lookupErr
        )
    }

    // --- REŽIM REVIZE ČIPŮ & JEDNOTLIVÉ OVĚŘENÍ ČIPU ---

    fun openRevisionMode() {
        revisionModeFlow.value = revisionModeFlow.value.copy(isActive = true)
    }

    fun closeRevisionMode() {
        revisionModeFlow.value = revisionModeFlow.value.copy(
            isActive = false,
            isProcessingScan = false
        )
    }

    fun setRevisionAutoVerify(enabled: Boolean) {
        revisionModeFlow.value = revisionModeFlow.value.copy(autoVerifyOnScan = enabled)
    }

    fun updateRevisionNote(note: String) {
        revisionModeFlow.value = revisionModeFlow.value.copy(noteInput = note.take(500))
    }

    fun clearRevisionSession() {
        revisionModeFlow.value = revisionModeFlow.value.copy(
            lastResult = null,
            sessionEntries = emptyList(),
            verifiedCount = 0
        )
    }

    fun onRevisionManualLookup(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val isHexUid = trimmed.contains(":") ||
                trimmed.any { it in 'a'..'f' || it in 'A'..'F' }
            if (isHexUid) {
                val hexBytes = NfcUidCalculator.parseHexUid(trimmed)
                if (hexBytes != null) {
                    NfcUidCalculator.calculateFromBytes(hexBytes)
                        .onSuccess { calc ->
                            val cleanId = normalizeKartaCislo(calc.calculatedId).ifEmpty { calc.calculatedId }
                            processRevisionScan(
                                calculation = calc,
                                queriedId = cleanId,
                                source = ScanHistoryEntity.SOURCE_MANUAL
                            )
                        }
                        .onFailure { err ->
                            _events.emit(err.message ?: "Neplatné UID čipu.")
                        }
                } else {
                    _events.emit("Neplatný formát hex UID.")
                }
            } else {
                val cleanDigits = normalizeKartaCislo(trimmed)
                if (cleanDigits.isEmpty()) {
                    _events.emit("Zadejte číselné ID čipu (kartaCislo).")
                    return@launch
                }
                processRevisionScan(
                    calculation = null,
                    queriedId = cleanDigits,
                    source = ScanHistoryEntity.SOURCE_MANUAL
                )
            }
        }
    }

    fun confirmVerifyRevisionEntry(
        cip: CipDocument,
        obyvatel: ObyvatelDocument?,
        note: String = revisionModeFlow.value.noteInput,
        scanSource: String = ScanHistoryEntity.SOURCE_NFC
    ) {
        if (!ensurePortalSignedInForWrite()) return
        if (!uiState.value.canPerformChipRevision) {
            viewModelScope.launch {
                _events.emit("K ověření čipu v revizi je vyžadována role správce nebo administrátora.")
            }
            return
        }
        viewModelScope.launch {
            revisionModeFlow.value = revisionModeFlow.value.copy(isProcessingScan = true)
            try {
                performRevisionVerificationWrite(
                    cip = cip,
                    obyvatel = obyvatel,
                    note = note,
                    scanSource = scanSource,
                    updateRevisionSession = true
                )
            } finally {
                revisionModeFlow.value = revisionModeFlow.value.copy(isProcessingScan = false)
            }
        }
    }

    fun verifyChipFromDetail(cip: CipDocument, note: String = "") {
        if (!ensurePortalSignedInForWrite()) return
        if (!uiState.value.canPerformChipRevision) {
            viewModelScope.launch {
                _events.emit("K ověření čipu v revizi je vyžadována role správce nebo administrátora.")
            }
            return
        }
        val resident = cip.bytId?.let { uiState.value.portalDb.obyvateleById[it] }
        viewModelScope.launch {
            performRevisionVerificationWrite(
                cip = cip,
                obyvatel = resident,
                note = note,
                scanSource = ScanHistoryEntity.SOURCE_MANUAL,
                updateRevisionSession = revisionModeFlow.value.isActive
            )
        }
    }

    fun setChipRevisionRequiredFromDetail(cip: CipDocument, revizeNutna: Boolean) {
        if (!ensurePortalSignedInForWrite()) return
        if (!uiState.value.canPerformChipRevision) {
            viewModelScope.launch {
                _events.emit("Ke změně požadavku na revizi je vyžadována role správce nebo administrátora.")
            }
            return
        }
        viewModelScope.launch {
            val isOnline = networkMonitor.refresh()
            val result = portalRepository.setChipRevisionRequired(
                kartaCislo = cip.kartaCislo,
                revizeNutna = revizeNutna,
                isOnline = isOnline
            )
            result.onSuccess { outcome ->
                val verb = if (revizeNutna) {
                    "Požadavek na revizi byl nastaven pro čip ${cip.kartaCislo}"
                } else {
                    "Požadavek na revizi byl zrušen pro čip ${cip.kartaCislo}"
                }
                if (outcome.isQueuedOffline) {
                    markWriteQueuedOffline()
                    _events.emit("$verb – uloženo lokálně (čeká na synchronizaci).")
                } else {
                    _events.emit("$verb (synchronizováno s BDS Portálem).")
                }
            }.onFailure { err ->
                _events.emit(
                    formatRevisionErrorMessage(
                        err,
                        "Nepodařilo se uložit stav požadavku na revizi."
                    )
                )
            }
        }
    }

    private suspend fun processRevisionScan(
        calculation: NfcCalculationResult?,
        queriedId: String,
        source: String
    ) {
        val now = System.currentTimeMillis()
        revisionModeFlow.value = revisionModeFlow.value.copy(isProcessingScan = true)
        try {
            val isFirebaseSignedIn = firebaseUserFlow.value != null
            val portalDbSnapshot = uiState.value.portalDb
            val matchedCip: CipDocument?
            val matchedObyvatel: ObyvatelDocument?
            val lookupErr: String?

            if (isFirebaseSignedIn) {
                val isOnline = networkMonitor.refresh()
                val preloadedCip = portalDbSnapshot.cipyById[queriedId]
                if (preloadedCip != null &&
                    (!isOnline || portalDbSnapshot.connectionStatus == PortalConnectionStatus.CONNECTED)
                ) {
                    matchedCip = preloadedCip
                    lookupErr = null
                    matchedObyvatel = preloadedCip.bytId?.let { portalDbSnapshot.obyvateleById[it] }
                } else {
                    val lookupResult = portalRepository.getCip(queriedId, isOnline = isOnline)
                    matchedCip = lookupResult.getOrNull() ?: preloadedCip
                    lookupErr = lookupResult.exceptionOrNull()?.localizedMessage
                    matchedObyvatel = matchedCip?.bytId?.let { bytId ->
                        portalDbSnapshot.obyvateleById[bytId]
                            ?: portalRepository.getObyvatel(bytId, isOnline = isOnline).getOrNull()
                    }
                }
            } else {
                matchedCip = portalDbSnapshot.cipyById[queriedId]
                matchedObyvatel = matchedCip?.bytId?.let { portalDbSnapshot.obyvateleById[it] }
                lookupErr = if (matchedCip == null) {
                    "Pro revizi čipů se přihlaste Google účtem."
                } else {
                    null
                }
            }

            // Record scan in local history so field activity is always auditable
            val displayTitle = when {
                matchedCip == null -> null
                matchedObyvatel != null -> "${matchedObyvatel.cpAndProstorLabel} (${matchedObyvatel.uzivatel})"
                matchedCip.puvodniOznaceni.isNotBlank() -> matchedCip.puvodniOznaceni
                else -> "Čip ${matchedCip.kartaCislo}"
            }
            val summaryFields = buildList {
                if (matchedCip != null) {
                    add(ChipField("Stav", if (matchedCip.aktivni) "AKTIVNÍ" else "DEAKTIVOVÁN"))
                    add(ChipField("Režim", "Revize čipů"))
                    add(ChipField("Vchod (č.p.)", matchedCip.cp))
                    if (matchedObyvatel != null) {
                        add(ChipField("Prostor", matchedObyvatel.prostor))
                        add(ChipField("Uživatel", matchedObyvatel.uzivatel))
                    }
                }
            }
            withContext(Dispatchers.IO) {
                repository.logScan(
                    ScanHistoryEntity(
                        timestamp = now,
                        rawUidHex = calculation?.rawHexColon ?: "Ruční zadání (revize)",
                        reversedUidHex = calculation?.reversedHexSpaced ?: "—",
                        facilityCode = calculation?.facilityCode ?: 0,
                        cardNumber = calculation?.cardNumberPadded ?: "—",
                        calculatedId = queriedId,
                        isMatched = matchedCip != null,
                        matchedDisplayName = displayTitle,
                        matchedFieldsJson = ChipEntity.encodeFieldsJson(summaryFields),
                        scanSource = source
                    )
                )
            }
            if (source == ScanHistoryEntity.SOURCE_NFC) {
                prefsTodayNfcCountFlow.value = authManager.incrementTodayNfcScanCount(currentDateKey())
            }

            // Branch by chip state
            if (matchedCip == null) {
                revisionFeedbackHelper.playFeedback(RevisionToneType.ERROR_UNKNOWN)
                recordRevisionSessionEntry(
                    RevisionScanEntry(
                        id = System.nanoTime(),
                        kartaCislo = queriedId,
                        cip = null,
                        obyvatel = null,
                        outcome = RevisionFeedbackOutcome.UNKNOWN_CHIP,
                        syncState = RevisionSyncState.NOT_SAVED,
                        scannedAtMillis = now,
                        scanSource = source,
                        message = lookupErr ?: "Čip s kódem $queriedId nebyl nalezen v kolekci cipy."
                    )
                )
                return
            }

            if (!matchedCip.aktivni) {
                revisionFeedbackHelper.playFeedback(RevisionToneType.WARNING_DEACTIVATED)
                recordRevisionSessionEntry(
                    RevisionScanEntry(
                        id = System.nanoTime(),
                        kartaCislo = matchedCip.kartaCislo,
                        cip = matchedCip,
                        obyvatel = matchedObyvatel,
                        outcome = RevisionFeedbackOutcome.DEACTIVATED_WARNING,
                        syncState = RevisionSyncState.NOT_SAVED,
                        scannedAtMillis = now,
                        scanSource = source,
                        message = "Čip je v evidenci označen jako deaktivovaný. Nebyl automaticky ověřen."
                    )
                )
                return
            }

            if (!matchedCip.revizeNutna && matchedCip.posledniRevize != null) {
                revisionFeedbackHelper.playFeedback(RevisionToneType.INFO_ALREADY_VERIFIED)
                recordRevisionSessionEntry(
                    RevisionScanEntry(
                        id = System.nanoTime(),
                        kartaCislo = matchedCip.kartaCislo,
                        cip = matchedCip,
                        obyvatel = matchedObyvatel,
                        outcome = RevisionFeedbackOutcome.ALREADY_VERIFIED,
                        syncState = RevisionSyncState.NOT_SAVED,
                        scannedAtMillis = now,
                        scanSource = source,
                        previouslyVerifiedAtMillis = matchedCip.posledniRevize.toDate().time,
                        previouslyVerifiedBy = matchedCip.reviziProvedl.ifBlank { "Správce" },
                        message = "Čip už byl dříve ověřen. Můžete jedním klepnutím aktualizovat datum revize na dnešní."
                    )
                )
                return
            }

            if (!uiState.value.canPerformChipRevision) {
                revisionFeedbackHelper.playFeedback(RevisionToneType.ERROR_UNKNOWN)
                recordRevisionSessionEntry(
                    RevisionScanEntry(
                        id = System.nanoTime(),
                        kartaCislo = matchedCip.kartaCislo,
                        cip = matchedCip,
                        obyvatel = matchedObyvatel,
                        outcome = RevisionFeedbackOutcome.NO_PERMISSION,
                        syncState = RevisionSyncState.NOT_SAVED,
                        scannedAtMillis = now,
                        scanSource = source,
                        message = "Nemáte oprávnění zapisovat revizi čipů (vyžadována role admin nebo správce)."
                    )
                )
                return
            }

            val currentRevState = revisionModeFlow.value
            if (currentRevState.autoVerifyOnScan) {
                performRevisionVerificationWrite(
                    cip = matchedCip,
                    obyvatel = matchedObyvatel,
                    note = currentRevState.noteInput,
                    scanSource = source,
                    updateRevisionSession = true
                )
            } else {
                revisionFeedbackHelper.playFeedback(RevisionToneType.INFO_ALREADY_VERIFIED)
                recordRevisionSessionEntry(
                    RevisionScanEntry(
                        id = System.nanoTime(),
                        kartaCislo = matchedCip.kartaCislo,
                        cip = matchedCip,
                        obyvatel = matchedObyvatel,
                        outcome = RevisionFeedbackOutcome.READY_TO_VERIFY,
                        syncState = RevisionSyncState.NOT_SAVED,
                        scannedAtMillis = now,
                        scanSource = source,
                        message = if (matchedCip.revizeNutna) {
                            "Čip čeká na fyzické ověření v revizi. Potvrďte klepnutím."
                        } else {
                            "Aktivní čip připraven k ověření v revizi."
                        }
                    )
                )
            }
        } finally {
            revisionModeFlow.value = revisionModeFlow.value.copy(isProcessingScan = false)
        }
    }

    private suspend fun performRevisionVerificationWrite(
        cip: CipDocument,
        obyvatel: ObyvatelDocument?,
        note: String,
        scanSource: String,
        updateRevisionSession: Boolean
    ) {
        val now = System.currentTimeMillis()
        val performedBy = resolveCurrentReviewerLabel()
        val performedByEmail = firebaseUserFlow.value?.email.orEmpty()
        val cleanNote = note.trim().take(500)
        val isOnline = networkMonitor.refresh()

        val result = portalRepository.verifyChipRevision(
            kartaCislo = cip.kartaCislo,
            performedBy = performedBy,
            note = cleanNote,
            isOnline = isOnline
        )

        result.onSuccess { writeOutcome ->
            val isQueued = writeOutcome.isQueuedOffline || !isOnline
            if (writeOutcome.isQueuedOffline) {
                markWriteQueuedOffline()
            }
            val syncState = if (isQueued) {
                RevisionSyncState.QUEUED_OFFLINE
            } else {
                RevisionSyncState.SYNCED
            }
            val updatedCipPreview = cip.copy(
                revizeNutna = false,
                posledniRevize = Timestamp.now(),
                reviziProvedl = performedBy,
                revizeZdroj = CHIP_REVISION_SOURCE_APP,
                revizePoznamka = cleanNote
            )

            // Best-effort audit log entry (non-blocking, never breaks verification)
            viewModelScope.launch {
                portalRepository.addRevisionAuditLog(
                    cip = updatedCipPreview,
                    performedBy = performedBy,
                    performedByEmail = performedByEmail,
                    note = cleanNote,
                    isOnline = isOnline
                )
            }

            if (updateRevisionSession) {
                revisionFeedbackHelper.playFeedback(RevisionToneType.SUCCESS_VERIFIED)
                recordRevisionSessionEntry(
                    RevisionScanEntry(
                        id = System.nanoTime(),
                        kartaCislo = cip.kartaCislo,
                        cip = updatedCipPreview,
                        obyvatel = obyvatel,
                        outcome = RevisionFeedbackOutcome.VERIFIED,
                        syncState = syncState,
                        scannedAtMillis = now,
                        scanSource = scanSource,
                        note = cleanNote,
                        message = syncState.labelCs
                    ),
                    replaceMatchingTopEntry = true
                )
            } else {
                revisionFeedbackHelper.playFeedback(RevisionToneType.SUCCESS_VERIFIED)
                val suffix = if (isQueued) {
                    "Uloženo lokálně – čeká na synchronizaci."
                } else {
                    "Synchronizováno s BDS Portálem."
                }
                _events.emit("Čip ${cip.kartaCislo} byl ověřen v revizi. $suffix")
            }
        }.onFailure { err ->
            val errMessage = formatRevisionErrorMessage(
                err,
                "Nepodařilo se uložit ověření čipu do Firestore."
            )
            revisionFeedbackHelper.playFeedback(RevisionToneType.ERROR_UNKNOWN)
            if (updateRevisionSession) {
                recordRevisionSessionEntry(
                    RevisionScanEntry(
                        id = System.nanoTime(),
                        kartaCislo = cip.kartaCislo,
                        cip = cip,
                        obyvatel = obyvatel,
                        outcome = RevisionFeedbackOutcome.ERROR,
                        syncState = RevisionSyncState.NOT_SAVED,
                        scannedAtMillis = now,
                        scanSource = scanSource,
                        message = errMessage
                    )
                )
            }
            _events.emit(errMessage)
        }
    }

    private fun recordRevisionSessionEntry(
        entry: RevisionScanEntry,
        replaceMatchingTopEntry: Boolean = false
    ) {
        val current = revisionModeFlow.value
        val existingList = current.sessionEntries
        val updatedList = if (replaceMatchingTopEntry &&
            existingList.firstOrNull()?.kartaCislo == entry.kartaCislo &&
            existingList.firstOrNull()?.outcome != RevisionFeedbackOutcome.VERIFIED
        ) {
            listOf(entry) + existingList.drop(1)
        } else {
            listOf(entry) + existingList
        }.take(100)
        val verifiedTotal = updatedList
            .filter { it.outcome == RevisionFeedbackOutcome.VERIFIED }
            .map { it.kartaCislo }
            .distinct()
            .size
        revisionModeFlow.value = current.copy(
            lastResult = entry,
            sessionEntries = updatedList,
            verifiedCount = verifiedTotal
        )
    }

    private fun resolveCurrentReviewerLabel(): String {
        val user = firebaseUserFlow.value
        val regName = uiState.value.firebasePortal.myRegistration?.fullName?.trim().orEmpty()
        return user?.displayName?.trim()?.takeIf { it.isNotEmpty() }
            ?: regName.takeIf { it.isNotEmpty() }
            ?: user?.email?.trim()?.takeIf { it.isNotEmpty() }
            ?: authStateFlow.value.storedUsername.trim().takeIf { it.isNotEmpty() }
            ?: "Správce"
    }

    private fun formatRevisionErrorMessage(err: Throwable, fallback: String): String {
        val fsErr = unwrapFirestoreException(err)
        return if (fsErr?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            "Nedostatečná oprávnění v BDS Portálu pro zápis revize čipu (vyžadována role admin nebo správce)."
        } else {
            err.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
        }
    }

    private fun currentDateKey(): String = localTodayIsoDate()

    private fun todayIsoDate(): String = localTodayIsoDate()

    fun saveOrUpdateCip(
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
    ) {
        if (!checkServiceAllowed(AppServiceFeature.DATABASE_EDIT)) return
        if (!ensurePortalSignedInForWrite()) return
        val cleanId = normalizeKartaCislo(kartaCislo)
        if (cleanId.isEmpty()) {
            viewModelScope.launch {
                _events.emit("Číslo čipu (kartaCislo) musí obsahovat číslice.")
            }
            return
        }

        val cleanBytId = bytId?.trim()?.takeIf { it.isNotEmpty() }
        val cleanCp = cp.trim().ifEmpty { "UNI" }
        val cleanKat = kategorie.trim().lowercase().ifEmpty {
            if (cleanBytId != null) CipKategorie.BYT.rawValue else CipKategorie.REZERVA.rawValue
        }
        val todayIso = localTodayIsoDate()
        val linkedResident = cleanBytId?.let { portalDbStateFlow.value.obyvateleById[it] }
        val formattedDesignation = formatChipDesignation(
            aktivni = aktivni,
            bytId = cleanBytId,
            cp = cleanCp,
            systemId = systemId,
            obyvatel = linkedResident,
            rawLabel = puvodniOznaceni
        )
        val doorConfig = portalDbStateFlow.value.pristupoveDvereConfig

        viewModelScope.launch {
            val isOnline = networkMonitor.refresh()
            if (isOnline) isBusyFlow.value = true
            var markedControllerDirty = false
            val result = try {
                if (existingCip == null) {
                    val initialDoors = if (aktivni) {
                        val defaultDoors = doorConfig.resolveDefaultDoorIds(cleanCp, cleanKat)
                        if (defaultDoors.isEmpty()) {
                            _events.emit("Aktivní čip musí mít povoleny alespoň jedny dveře. Pro vchod $cleanCp nejsou nastaveny žádné aktivní dveře.")
                            return@launch
                        }
                        defaultDoors
                    } else {
                        emptyList()
                    }
                    markedControllerDirty = true
                    val newCip = CipDocument(
                        kartaCislo = cleanId,
                        systemId = systemId,
                        bytId = cleanBytId,
                        cp = cleanCp,
                        puvodniOznaceni = formattedDesignation,
                        kategorie = cleanKat,
                        aktivni = aktivni,
                        platnostOd = todayIso,
                        platnostDo = platnostDo.trim(),
                        poznamka = poznamka.trim(),
                        revizeNutna = revizeNutna,
                        povoleneDvere = initialDoors
                    )
                    portalRepository.upsertCipMerge(newCip, isOnline = isOnline)
                } else {
                    val changes = linkedMapOf<String, Any?>()
                    val systemIdChanged = existingCip.systemId != systemId
                    val bytIdChanged = existingCip.bytId != cleanBytId
                    val cpChanged = existingCip.cp != cleanCp
                    val katChanged = !existingCip.kategorie.equals(cleanKat, ignoreCase = true)
                    val aktivniChanged = existingCip.aktivni != aktivni
                    val rawLabelChanged = existingCip.puvodniOznaceni != puvodniOznaceni.trim()

                    if (systemIdChanged) changes["systemId"] = systemId
                    if (bytIdChanged) changes["bytId"] = cleanBytId
                    if (cpChanged) changes["cp"] = cleanCp
                    val portal = uiState.value.firebasePortal
                    if (katChanged) {
                        if (!portal.isSignedIn || !portal.isAdmin) {
                            _events.emit("Změnu kategorie čipu může provést pouze administrátor.")
                            return@launch
                        }
                        changes["kategorie"] = cleanKat
                    }
                    if (aktivniChanged) changes["aktivni"] = aktivni

                    val accessFieldsChanged = systemIdChanged || bytIdChanged || cpChanged ||
                        katChanged || aktivniChanged || rawLabelChanged
                    if (accessFieldsChanged && existingCip.puvodniOznaceni != formattedDesignation) {
                        changes["puvodniOznaceni"] = formattedDesignation
                    }

                    if (!aktivni) {
                        if (aktivniChanged || !existingCip.povoleneDvere.isNullOrEmpty() || existingCip.povoleneDvere == null) {
                            changes["povoleneDvere"] = emptyList<String>()
                        }
                        if (existingCip.puvodniOznaceni != "deaktivován") {
                            changes["puvodniOznaceni"] = "deaktivován"
                        }
                    } else if (aktivniChanged || (accessFieldsChanged && existingCip.povoleneDvere.isNullOrEmpty())) {
                        val existingDoors = existingCip.povoleneDvere.orEmpty()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .distinct()
                        if (existingDoors.isEmpty()) {
                            val defaultDoors = doorConfig.resolveDefaultDoorIds(cleanCp, cleanKat)
                            if (defaultDoors.isEmpty()) {
                                _events.emit("Aktivní čip musí mít povoleny alespoň jedny dveře. Pro vchod $cleanCp nejsou nastaveny žádné aktivní dveře.")
                                return@launch
                            }
                            changes["povoleneDvere"] = defaultDoors
                        }
                    }

                    // Keep platnostDo untouched on existing chip updates per BDS Portál rules.
                    if (existingCip.poznamka != poznamka.trim()) changes["poznamka"] = poznamka.trim()
                    if (existingCip.revizeNutna != revizeNutna) changes["revizeNutna"] = revizeNutna

                    if (changes.isEmpty()) {
                        Result.success(com.example.data.firebase.FirestoreWriteOutcome.COMMITTED)
                    } else {
                        markedControllerDirty = requiresControllerSyncDirty(changes.keys)
                        if (markedControllerDirty) {
                            changes["platnostOd"] = todayIso
                        }
                        val payload = withControllerSyncDirtyIfNeeded(changes)
                        portalRepository.updateCipFields(cleanId, payload, isOnline = isOnline)
                    }
                }
            } finally {
                isBusyFlow.value = false
            }
            result.onSuccess { outcome ->
                val message = when {
                    markedControllerDirty && outcome.isQueuedOffline ->
                        "$CONTROLLER_SYNC_DIRTY_NOTICE (Čeká na odeslání po připojení k síti.)"
                    markedControllerDirty ->
                        CONTROLLER_SYNC_DIRTY_NOTICE
                    outcome.isQueuedOffline ->
                        "Uloženo (čeká na odeslání po připojení k síti)."
                    else ->
                        "Čip $cleanId byl uložen do Firestore (cipy)."
                }
                if (outcome.isQueuedOffline) {
                    markWriteQueuedOffline()
                }
                _events.emit(message)
            }.onFailure { err ->
                _events.emit(err.message ?: "Uložení čipu do Firebase se nezdařilo.")
            }
        }
    }

    fun deactivateChipWithDesignation(cip: CipDocument) {
        if (!checkServiceAllowed(AppServiceFeature.DATABASE_EDIT)) return
        if (!ensurePortalSignedInForWrite()) return
        viewModelScope.launch {
            val isOnline = networkMonitor.refresh()
            val result = portalRepository.updateCipFields(
                kartaCislo = cip.kartaCislo,
                changes = buildDeactivateChipUpdates(),
                isOnline = isOnline
            )
            result.onSuccess { outcome ->
                if (outcome.isQueuedOffline) {
                    markWriteQueuedOffline()
                    _events.emit("$CONTROLLER_SYNC_DIRTY_NOTICE (Čeká na odeslání po připojení k síti.)")
                } else {
                    _events.emit(CONTROLLER_SYNC_DIRTY_NOTICE)
                }
            }.onFailure { err ->
                _events.emit(err.message ?: "Deaktivaci čipu se nepodařilo uložit.")
            }
        }
    }

    fun activateChipWithDesignation(
        cip: CipDocument,
        obyvatel: ObyvatelDocument?,
        selectedDoorIds: List<String>? = null
    ) {
        if (!checkServiceAllowed(AppServiceFeature.DATABASE_EDIT)) return
        if (!ensurePortalSignedInForWrite()) return
        val effectiveDoors = (selectedDoorIds ?: portalDbStateFlow.value.pristupoveDvereConfig.resolveChipDoorAccess(cip).effectiveDoorIds)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(CipDocument.MAX_ALLOWED_DOORS)
        if (effectiveDoors.isEmpty()) {
            viewModelScope.launch {
                _events.emit("Aktivní čip musí mít povoleny alespoň jedny dveře.")
            }
            return
        }
        val changes = buildActivateChipUpdates(
            currentDesignation = cip.puvodniOznaceni,
            obyvatel = obyvatel,
            bytId = cip.bytId,
            cp = cip.cp,
            systemId = cip.systemId,
            selectedDoorIds = effectiveDoors
        )
        viewModelScope.launch {
            val isOnline = networkMonitor.refresh()
            val result = portalRepository.updateCipFields(
                kartaCislo = cip.kartaCislo,
                changes = changes,
                isOnline = isOnline
            )
            result.onSuccess { outcome ->
                if (outcome.isQueuedOffline) {
                    markWriteQueuedOffline()
                    _events.emit("$CONTROLLER_SYNC_DIRTY_NOTICE (Čeká na odeslání po připojení k síti.)")
                } else {
                    _events.emit(CONTROLLER_SYNC_DIRTY_NOTICE)
                }
            }.onFailure { err ->
                _events.emit(err.message ?: "Aktivaci čipu se nepodařilo uložit.")
            }
        }
    }

    fun changeChipCategory(
        cip: CipDocument,
        targetKategorie: CipKategorie,
        selectedObyvatel: ObyvatelDocument?,
        customCp: String,
        customDesignation: String,
        customAktivni: Boolean
    ) {
        val portal = uiState.value.firebasePortal
        if (!portal.isSignedIn || !portal.isAdmin) {
            viewModelScope.launch {
                _events.emit("Změnu kategorie čipu může provést pouze přihlášený administrátor.")
            }
            return
        }
        val targetCp = when (targetKategorie) {
            CipKategorie.SERVIS -> "UNI"
            CipKategorie.BYT, CipKategorie.NEBYT -> selectedObyvatel?.cp?.trim()?.ifEmpty { "UNI" } ?: cip.cp
            else -> customCp.trim().ifEmpty { cip.cp.ifBlank { "UNI" } }
        }
        val defaultDoorIds = portalDbStateFlow.value.pristupoveDvereConfig.resolveDefaultDoorIds(
            cp = targetCp,
            kategorie = targetKategorie.rawValue
        )
        val changes = try {
            buildChangeChipCategoryUpdates(
                cip = cip,
                targetKategorie = targetKategorie,
                selectedObyvatel = selectedObyvatel,
                customCp = customCp,
                customDesignation = customDesignation,
                customAktivni = customAktivni,
                defaultDoorIds = defaultDoorIds
            )
        } catch (e: IllegalArgumentException) {
            viewModelScope.launch {
                _events.emit(e.message ?: "Neplatné údaje pro změnu kategorie.")
            }
            return
        }

        viewModelScope.launch {
            val isOnline = networkMonitor.refresh()
            val result = portalRepository.updateCipFields(
                kartaCislo = cip.kartaCislo,
                changes = changes,
                isOnline = isOnline
            )
            result.onSuccess { outcome ->
                if (outcome.isQueuedOffline) {
                    markWriteQueuedOffline()
                    _events.emit("$CONTROLLER_SYNC_DIRTY_NOTICE (Čeká na odeslání po připojení k síti.)")
                } else {
                    _events.emit(CONTROLLER_SYNC_DIRTY_NOTICE)
                }
            }.onFailure { err ->
                _events.emit(err.message ?: "Změnu kategorie čipu se nepodařilo uložit.")
            }
        }
    }

    fun deleteChip(kartaCislo: String) {
        if (!checkServiceAllowed(AppServiceFeature.DATABASE_EDIT)) return
        if (!ensurePortalSignedInForWrite()) return
        viewModelScope.launch {
            val isOnline = networkMonitor.refresh()
            val result = portalRepository.deleteCip(kartaCislo, isOnline = isOnline)
            result.onSuccess { outcome ->
                if (outcome.isQueuedOffline) {
                    markWriteQueuedOffline()
                    _events.emit("Čip $kartaCislo smazán – uloženo (čeká na odeslání po připojení k síti).")
                } else {
                    _events.emit("Čip $kartaCislo byl odstraněn z databáze.")
                }
            }.onFailure { err ->
                _events.emit(err.message ?: "Odstranění čipu se nezdařilo.")
            }
        }
    }

    fun clearHistory() {
        if (!checkServiceAllowed(AppServiceFeature.FULL_HISTORY)) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.clearHistory()
            }
            _events.emit("Historie skenování byla vymazána.")
        }
    }

    fun prepareExcelImport(uri: Uri) {
        if (!checkServiceAllowed(AppServiceFeature.EXCEL_IMPORT)) return
        viewModelScope.launch {
            isBusyFlow.value = true
            val result = try {
                val fileName = resolveFileName(uri) ?: "seznam.xlsx"
                withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                        SpreadsheetCodec.parseFile(stream, fileName)
                    } ?: Result.failure(IllegalStateException("Soubor se nepodařilo otevřít."))
                }
            } finally {
                isBusyFlow.value = false
            }

            result.onSuccess { table ->
                if (table.rows.isEmpty()) {
                    _events.emit("Tabulka neobsahuje žádné datové řádky k importu.")
                } else {
                    pendingImportFlow.value = table
                }
            }.onFailure { err ->
                _events.emit(err.message ?: "Chyba při čtení souboru.")
            }
        }
    }

    fun cancelExcelImport() {
        pendingImportFlow.value = null
    }

    private fun ensurePortalSignedInForWrite(): Boolean {
        if (firebaseUserFlow.value != null) return true
        viewModelScope.launch {
            _events.emit("Pro zápis do sdílené databáze se nejprve přihlaste Google účtem.")
        }
        return false
    }

    fun confirmExcelImport(mapping: ImportColumnMapping) {
        if (!checkServiceAllowed(AppServiceFeature.EXCEL_IMPORT)) return
        if (!ensurePortalSignedInForWrite()) return
        val table = pendingImportFlow.value ?: return
        pendingImportFlow.value = null

        viewModelScope.launch {
            isBusyFlow.value = true
            var skipped = 0
            val cipyToMerge = mutableListOf<CipDocument>()
            val headersLower = table.headers.map { it.trim().lowercase() }

            fun findCol(vararg candidates: String): Int =
                headersLower.indexOfFirst { h -> candidates.any { c -> h == c || h.contains(c) } }

            val cpCol = findCol("cp", "č.p.", "vchod")
            val bytIdCol = findCol("bytid", "byt_id")
            val kategorieCol = findCol("kategorie")
            val aktivniCol = findCol("aktivni", "aktivní", "stav")
            val poznamkaCol = findCol("poznamka", "poznámka")
            val platnostOdCol = findCol("platnostod", "platnost od")
            val platnostDoCol = findCol("platnostdo", "platnost do")

            val today = todayIsoDate()
            table.rows.forEach { row ->
                val rawId = row.getOrElse(mapping.idColumnIndex) { "" }
                val cleanId = normalizeKartaCislo(rawId)
                if (cleanId.isEmpty()) {
                    skipped++
                    return@forEach
                }
                val rawName = row.getOrElse(mapping.nameColumnIndex) { "" }.trim()
                val cpVal = if (cpCol >= 0) row.getOrElse(cpCol) { "" }.trim().ifEmpty { "UNI" } else "UNI"
                val bytIdVal = if (bytIdCol >= 0) row.getOrElse(bytIdCol) { "" }.trim().takeIf { it.isNotEmpty() } else null
                val katVal = if (kategorieCol >= 0) {
                    row.getOrElse(kategorieCol) { "" }.trim().lowercase()
                } else {
                    if (bytIdVal != null) CipKategorie.BYT.rawValue else CipKategorie.REZERVA.rawValue
                }
                val aktivniVal = if (aktivniCol >= 0) {
                    val raw = row.getOrElse(aktivniCol) { "" }.trim().lowercase()
                    raw != "false" && raw != "0" && raw != "ne" && raw != "neaktivní"
                } else {
                    true
                }
                val poznamkaVal = if (poznamkaCol >= 0) row.getOrElse(poznamkaCol) { "" }.trim() else ""
                val odVal = today
                val doVal = if (platnostDoCol >= 0) row.getOrElse(platnostDoCol) { "" }.trim() else ""
                val linkedRes = bytIdVal?.let { portalDbStateFlow.value.obyvateleById[it] }
                val effectiveKat = katVal.ifEmpty { CipKategorie.REZERVA.rawValue }
                val doorConfig = portalDbStateFlow.value.pristupoveDvereConfig
                val formattedName = formatChipDesignation(
                    aktivni = aktivniVal,
                    bytId = bytIdVal,
                    cp = cpVal,
                    systemId = 0L,
                    obyvatel = linkedRes,
                    rawLabel = rawName
                )
                val initialDoors = if (aktivniVal) {
                    doorConfig.resolveDefaultDoorIds(cpVal, effectiveKat)
                } else {
                    emptyList()
                }

                cipyToMerge.add(
                    CipDocument(
                        kartaCislo = cleanId,
                        systemId = 0L,
                        bytId = bytIdVal,
                        cp = cpVal,
                        puvodniOznaceni = formattedName,
                        kategorie = effectiveKat,
                        aktivni = aktivniVal,
                        platnostOd = odVal,
                        platnostDo = doVal,
                        poznamka = poznamkaVal,
                        revizeNutna = false,
                        povoleneDvere = initialDoors
                    )
                )
            }

            val isOnline = networkMonitor.refresh()
            val importRes = try {
                portalRepository.importCipyMergeBatch(cipyToMerge, isOnline = isOnline)
            } finally {
                isBusyFlow.value = false
            }
            importRes.onSuccess { (count, outcome) ->
                val skippedMsg = if (skipped > 0) " (přeskočeno: $skipped)" else ""
                if (outcome.isQueuedOffline) {
                    markWriteQueuedOffline()
                    _events.emit("Importováno $count čipů$skippedMsg. $CONTROLLER_SYNC_DIRTY_NOTICE (Čeká na odeslání po připojení k síti.)")
                } else {
                    _events.emit("Importováno $count čipů$skippedMsg. $CONTROLLER_SYNC_DIRTY_NOTICE")
                }
            }.onFailure { err ->
                _events.emit(err.message ?: "Import do Firestore se nezdařil.")
            }
        }
    }

    fun exportDatabase(uri: Uri, asXlsx: Boolean) {
        if (!checkServiceAllowed(AppServiceFeature.EXCEL_EXPORT)) return
        viewModelScope.launch {
            isBusyFlow.value = true
            val portalDb = uiState.value.portalDb
            val result = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val headers = listOf(
                            "kartaCislo",
                            "aktivni",
                            "kategorie",
                            "cp",
                            "bytId",
                            "prostor",
                            "uzivatel",
                            "telefon",
                            "puvodniOznaceni",
                            "platnostOd",
                            "platnostDo",
                            "revizeNutna",
                            "poznamka"
                        )
                        val rows = portalDb.cipy.map { cip ->
                            val res = cip.bytId?.let { portalDb.obyvateleById[it] }
                            listOf(
                                cip.kartaCislo,
                                if (cip.aktivni) "true" else "false",
                                cip.kategorie,
                                cip.cp,
                                cip.bytId.orEmpty(),
                                res?.prostor.orEmpty(),
                                res?.uzivatel.orEmpty(),
                                res?.telefon.orEmpty(),
                                cip.puvodniOznaceni,
                                cip.platnostOd,
                                cip.platnostDo,
                                if (cip.revizeNutna) "true" else "false",
                                cip.poznamka
                            )
                        }

                        getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                            if (asXlsx) {
                                SpreadsheetCodec.writeXlsx(out, "cipy", headers, rows)
                            } else {
                                SpreadsheetCodec.writeCsv(out, headers, rows)
                            }
                        } ?: throw IllegalStateException("Nepodařilo se zapsat do souboru.")
                    }
                }
            } finally {
                isBusyFlow.value = false
            }
            result.onSuccess {
                _events.emit("Databáze čipů byla exportována.")
            }.onFailure { err ->
                _events.emit(err.message ?: "Export databáze se nezdařil.")
            }
        }
    }

    fun exportHistory(uri: Uri, asXlsx: Boolean) {
        if (!checkServiceAllowed(AppServiceFeature.EXCEL_EXPORT)) return
        viewModelScope.launch {
            isBusyFlow.value = true
            val result = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val history = uiState.value.history
                        val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.forLanguageTag("cs-CZ"))
                        val headers = listOf(
                            "Datum a čas",
                            "Zdroj",
                            "Číslo čipu (kartaCislo)",
                            "Stav",
                            "Byt / Uživatel",
                            "Další údaje"
                        )
                        val rows = history.map { item ->
                            val details = item.parsedFields().joinToString(" | ") { "${it.key}: ${it.value}" }
                            listOf(
                                dateFormat.format(Date(item.timestamp)),
                                item.scanSource,
                                item.calculatedId,
                                if (item.isMatched) "Nalezeno" else "Nenalezeno",
                                item.matchedDisplayName ?: "",
                                details
                            )
                        }

                        getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                            if (asXlsx) {
                                SpreadsheetCodec.writeXlsx(out, "Historie skenování", headers, rows)
                            } else {
                                SpreadsheetCodec.writeCsv(out, headers, rows)
                            }
                        } ?: throw IllegalStateException("Nepodařilo se zapsat do souboru.")
                    }
                }
            } finally {
                isBusyFlow.value = false
            }
            result.onSuccess {
                _events.emit("Historie skenování byla exportována.")
            }.onFailure { err ->
                _events.emit(err.message ?: "Export historie se nezdařil.")
            }
        }
    }

    fun exportTemplateXlsx(uri: Uri) {
        if (!checkServiceAllowed(AppServiceFeature.EXCEL_EXPORT)) return
        viewModelScope.launch {
            isBusyFlow.value = true
            val result = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val headers = listOf(
                            "kartaCislo",
                            "puvodniOznaceni",
                            "cp",
                            "bytId",
                            "kategorie",
                            "aktivni",
                            "platnostOd",
                            "platnostDo",
                            "poznamka"
                        )
                        getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                            SpreadsheetCodec.writeXlsx(out, "cipy", headers, emptyList())
                        } ?: throw IllegalStateException("Nepodařilo se zapsat šablonu.")
                    }
                }
            } finally {
                isBusyFlow.value = false
            }
            result.onSuccess {
                _events.emit("Šablona pro kolekci cipy (.xlsx) byla uložena.")
            }.onFailure { err ->
                _events.emit(err.message ?: "Uložení šablony se nezdařilo.")
            }
        }
    }

    fun guessImportColumns(headers: List<String>): Pair<Int, Int> {
        val idIdx = ColumnAutoDetector.guessIdColumn(headers)
        val nameIdx = ColumnAutoDetector.guessNameColumn(headers, idIdx)
        return idIdx to nameIdx
    }

    private fun resolveFileName(uri: Uri): String? {
        val resolver = getApplication<Application>().contentResolver
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment
    }

    private fun unwrapFirestoreException(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private fun markWriteQueuedOffline() {
        queuedWritePendingFlow.value = true
        pendingWritesMonitorJob?.cancel()
        pendingWritesMonitorJob = viewModelScope.launch {
            portalRepository.awaitPendingWrites()
            queuedWritePendingFlow.value = false
        }
    }

    override fun onCleared() {
        networkMonitor.stop()
        super.onCleared()
    }

    fun updateChipDoorAccess(
        cip: CipDocument,
        selectedDoorIds: List<String>,
        activateChip: Boolean = false
    ) {
        viewModelScope.launch {
            if (firebaseUserFlow.value == null) {
                _events.emit("Pro úpravu přístupů ke dveřím se nejprve přihlaste Google účtem.")
                return@launch
            }
            if (!uiState.value.canManageDoorAccess) {
                _events.emit("Nedostatečná oprávnění pro úpravu přístupů ke dveřím čipu.")
                return@launch
            }
            val cleanedIds = selectedDoorIds
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(CipDocument.MAX_ALLOWED_DOORS)
            if (activateChip && cleanedIds.isEmpty()) {
                _events.emit("Aktivní čip musí mít povoleny alespoň jedny dveře.")
                return@launch
            }
            val isOnline = networkMonitor.refresh()
            val performedBy = resolveCurrentReviewerLabel()
            val performedByEmail = firebaseUserFlow.value?.email.orEmpty()
            val currentConfig = portalDbStateFlow.value.pristupoveDvereConfig
            val obyvatel = cip.bytId?.let { portalDbStateFlow.value.obyvateleById[it] }

            val result = portalRepository.updateChipAllowedDoors(
                kartaCislo = cip.kartaCislo,
                selectedDoorIds = cleanedIds,
                cip = cip,
                obyvatel = obyvatel,
                activateChip = activateChip,
                isOnline = isOnline
            )
            result.onSuccess { writeOutcome ->
                val isQueued = writeOutcome.isQueuedOffline || !isOnline
                if (writeOutcome.isQueuedOffline) {
                    markWriteQueuedOffline()
                }
                val autoDeactivated = cleanedIds.isEmpty() && !activateChip
                viewModelScope.launch {
                    portalRepository.addDoorAccessAuditLog(
                        cip = cip.copy(
                            povoleneDvere = cleanedIds,
                            aktivni = if (autoDeactivated) false else if (activateChip) true else cip.aktivni
                        ),
                        selectedDoorIds = cleanedIds,
                        config = currentConfig,
                        performedBy = performedBy,
                        performedByEmail = performedByEmail,
                        isOnline = isOnline
                    )
                }
                val baseMsg = if (autoDeactivated) {
                    "Čip byl uložen s 0 dveřmi a automaticky deaktivován. $CONTROLLER_SYNC_DIRTY_NOTICE"
                } else {
                    CONTROLLER_SYNC_DIRTY_NOTICE
                }
                val message = if (isQueued) {
                    "$baseMsg (Čeká na odeslání po připojení k síti.)"
                } else {
                    baseMsg
                }
                _events.emit(message)
            }.onFailure { err ->
                val raw = err.message.orEmpty()
                val msg = if (raw.contains("PERMISSION_DENIED", ignoreCase = true)) {
                    "Nedostatečná oprávnění pro úpravu přístupů ke dveřím čipu (vyžadována role admin nebo správce s právem zápisu)."
                } else {
                    "Nepodařilo se uložit přístupy ke dveřím: ${raw.ifBlank { "Neznámá chyba Firestore." }}"
                }
                _events.emit(msg)
            }
        }
    }

    private data class FilterControlsSnapshot(
        val searchQuery: String,
        val viewMode: DatabaseViewMode,
        val cpFilter: String,
        val chipStatusFilter: ChipStatusFilter,
        val chipDoorFilter: ChipDoorFilter,
        val historyFilter: HistoryFilter
    )

    init {
        checkForAppUpdate()
    }

    fun checkForAppUpdate() {
        viewModelScope.launch {
            val isOnline = networkMonitor.refresh()
            portalRepository.getInfocipVerze(isOnline = isOnline)
                .onSuccess { doc ->
                    if (doc != null) {
                        remoteVersionFlow.value = doc
                    }
                }
        }
    }

    fun dismissUpdateDialog() {
        val currentAvailable = portalVersionStream.value ?: remoteVersionFlow.value
        if (currentAvailable != null) {
            dismissedUpdateVersionCodeFlow.value = currentAvailable.versionCode
        }
    }

    private data class DialogSnapshot(
        val nfcStatus: NfcHardwareStatus,
        val scanPopup: ScanPopupState?,
        val residentPopup: ResidentPopupState?,
        val handoverDraft: HandoverProtocolDraft?,
        val handoverPreview: HandoverPreviewPayload?,
        val pendingImport: ParsedTable?,
        val availableUpdate: InfocipVerzeDocument?,
        val revisionMode: RevisionModeUiState,
        val isBusy: Boolean
    )

    companion object {
        private const val TAG = "MainViewModel"

        fun factory(application: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val regDatabaseId = application.getString(R.string.firestore_database_id)
                val regDb = FirebaseFirestore.getInstance(regDatabaseId)
                FirestoreOfflineSupport.ensurePersistentCache(regDb, "bds-registration-db")

                val portalDb = FirebaseFirestore.getInstance(
                    PortalDatabaseUiState.BDS_PORTAL_DATABASE_NAME
                )
                FirestoreOfflineSupport.ensurePersistentCache(
                    portalDb,
                    PortalDatabaseUiState.BDS_PORTAL_DATABASE_NAME
                )

                MainViewModel(
                    application = application,
                    firebaseRepository = FirebaseRegistrationRepository(regDb),
                    portalRepository = BdsPortalRepository(
                        db = portalDb,
                        databaseName = PortalDatabaseUiState.BDS_PORTAL_DATABASE_NAME
                    )
                )
            }
        }
    }
}
