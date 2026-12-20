package com.example.ui

import com.example.data.excel.ParsedTable
import com.example.data.firebase.AppServiceFeature
import com.example.data.firebase.CipDocument
import com.example.data.firebase.EffectiveServiceStatus
import com.example.data.firebase.GlobalServicePolicy
import com.example.data.firebase.HandoverActionType
import com.example.data.firebase.ObyvatelDocument
import com.example.data.firebase.PortalDatabaseUiState
import com.example.data.firebase.PredavaciFormularTemplate
import com.example.data.firebase.PredavaciProtokolRecord
import com.example.data.firebase.ServiceAccessResolver
import com.example.data.firebase.UserRegistrationRecord
import com.example.data.local.ScanHistoryEntity
import com.example.domain.NfcCalculationResult
import com.example.security.RegisteredUserProfile
import com.example.security.SecuritySettings

enum class NfcHardwareStatus {
    READY,
    DISABLED,
    UNSUPPORTED
}

enum class HistoryFilter {
    ALL,
    MATCHED,
    UNMATCHED
}

enum class DatabaseViewMode(val labelCs: String) {
    RESIDENTS("Obyvatelé a byty"),
    CHIPS("Čipy (cipy)")
}

enum class ChipStatusFilter(val labelCs: String) {
    ALL("Vše"),
    ACTIVE("Aktivní"),
    INACTIVE("Deaktivované"),
    SERVICE_RESERVE("Servis / Rezerva")
}

sealed interface ChipDoorFilter {
    data object AllDoors : ChipDoorFilter
    data object ExtendedAccessOnly : ChipDoorFilter
    data class SpecificDoor(val doorId: String) : ChipDoorFilter
}

data class ScanPopupState(
    val calculation: NfcCalculationResult?,
    val queriedId: String,
    val matchedCip: CipDocument?,
    val matchedObyvatel: ObyvatelDocument?,
    val activeChipsForByt: List<CipDocument> = emptyList(),
    val scanSource: String,
    val timestamp: Long,
    val lookupError: String? = null,
    val isFromCache: Boolean = false,
    val hasPendingWrites: Boolean = false
)

data class ResidentPopupState(
    val obyvatel: ObyvatelDocument,
    val activeChips: List<CipDocument>,
    val allChips: List<CipDocument>,
    val handoverProtocols: List<PredavaciProtokolRecord> = emptyList(),
    val isFromCache: Boolean = false,
    val hasPendingWrites: Boolean = false
)

data class HandoverProtocolDraft(
    val bytId: String,
    val cp: String,
    val prostor: String,
    val uzivatel: String,
    val emailPrijemce: String,
    val availableChips: List<CipDocument>,
    val initialSelectedChipIds: Set<String>,
    val initialActionType: HandoverActionType = HandoverActionType.PREDANI
)

data class HandoverPreviewPayload(
    val record: PredavaciProtokolRecord,
    val template: PredavaciFormularTemplate,
    val htmlContent: String,
    val emailSubject: String,
    val emailBodyText: String,
    val autoLaunchEmail: Boolean = false
)

data class AuthUiState(
    val isAccountConfigured: Boolean = false,
    val isAuthenticated: Boolean = false,
    val isGuestMode: Boolean = true,
    val showRegistrationModal: Boolean = false,
    val storedUsername: String = "",
    val profile: RegisteredUserProfile? = null,
    val errorMessage: String? = null,
    val lockoutSecondsRemaining: Int = 0,
    val isBiometricAvailable: Boolean = false,
    val securitySettings: SecuritySettings = SecuritySettings()
) {
    val isRegistered: Boolean
        get() = isAccountConfigured && !isGuestMode
}

sealed interface FirebaseStreamState<out T> {
    data object Loading : FirebaseStreamState<Nothing>
    data class Success<T>(val data: T) : FirebaseStreamState<T>
    data class Error(
        val message: String,
        val isPermissionDenied: Boolean = false
    ) : FirebaseStreamState<Nothing>
}

data class FirebasePortalUiState(
    val isSignedIn: Boolean = false,
    val firebaseUid: String? = null,
    val googleDisplayName: String = "",
    val googleEmail: String = "",
    val isEmailVerified: Boolean = false,
    val isAdmin: Boolean = false,
    val myRegistration: UserRegistrationRecord? = null,
    val myRegistrationLoading: Boolean = false,
    val globalPolicy: GlobalServicePolicy = GlobalServicePolicy(),
    val effectiveServices: Map<AppServiceFeature, EffectiveServiceStatus> = ServiceAccessResolver.resolveAll(
        isSignedIn = false,
        isAdmin = false,
        registration = null,
        policy = GlobalServicePolicy()
    ),
    val allRegistrations: List<UserRegistrationRecord> = emptyList(),
    val adminListLoading: Boolean = false,
    val isSubmitting: Boolean = false,
    val todayNfcScanCount: Int = 0,
    val dailyNfcLimit: Int = ServiceAccessResolver.UNREGISTERED_DAILY_NFC_LIMIT,
    val hasUnlimitedNfc: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null
) {
    fun canUse(feature: AppServiceFeature): Boolean =
        effectiveServices[feature]?.allowed ?: false

    val remainingDailyNfcScans: Int
        get() = (dailyNfcLimit - todayNfcScanCount).coerceAtLeast(0)
}

enum class RevisionFeedbackOutcome {
    VERIFIED,
    READY_TO_VERIFY,
    ALREADY_VERIFIED,
    DEACTIVATED_WARNING,
    UNKNOWN_CHIP,
    NO_PERMISSION,
    ERROR
}

enum class RevisionSyncState(val labelCs: String) {
    SYNCED("Synchronizováno s BDS Portálem"),
    QUEUED_OFFLINE("Uloženo lokálně – čeká na synchronizaci"),
    NOT_SAVED("Neuloženo")
}

data class RevisionScanEntry(
    val id: Long,
    val kartaCislo: String,
    val cip: CipDocument?,
    val obyvatel: ObyvatelDocument?,
    val outcome: RevisionFeedbackOutcome,
    val syncState: RevisionSyncState = RevisionSyncState.NOT_SAVED,
    val scannedAtMillis: Long,
    val scanSource: String,
    val note: String = "",
    val message: String = "",
    val previouslyVerifiedAtMillis: Long? = null,
    val previouslyVerifiedBy: String = ""
)

data class RevisionModeUiState(
    val isActive: Boolean = false,
    val autoVerifyOnScan: Boolean = true,
    val noteInput: String = "",
    val lastResult: RevisionScanEntry? = null,
    val sessionEntries: List<RevisionScanEntry> = emptyList(),
    val verifiedCount: Int = 0,
    val isProcessingScan: Boolean = false
)

data class MainUiState(
    val auth: AuthUiState = AuthUiState(),
    val firebasePortal: FirebasePortalUiState = FirebasePortalUiState(),
    val portalDb: PortalDatabaseUiState = PortalDatabaseUiState(),
    val nfcStatus: NfcHardwareStatus = NfcHardwareStatus.UNSUPPORTED,
    val databaseViewMode: DatabaseViewMode = DatabaseViewMode.RESIDENTS,
    val cpFilter: String = "Vše",
    val chipStatusFilter: ChipStatusFilter = ChipStatusFilter.ALL,
    val chipDoorFilter: ChipDoorFilter = ChipDoorFilter.AllDoors,
    val filteredCipy: List<CipDocument> = emptyList(),
    val filteredObyvatele: List<ObyvatelDocument> = emptyList(),
    val searchQuery: String = "",
    val history: List<ScanHistoryEntity> = emptyList(),
    val filteredHistory: List<ScanHistoryEntity> = emptyList(),
    val historyFilter: HistoryFilter = HistoryFilter.ALL,
    val chipCount: Int = 0,
    val residentCount: Int = 0,
    val todayScanCount: Int = 0,
    val recentScans: List<ScanHistoryEntity> = emptyList(),
    val activeScanPopup: ScanPopupState? = null,
    val activeResidentPopup: ResidentPopupState? = null,
    val handoverDraft: HandoverProtocolDraft? = null,
    val handoverPreview: HandoverPreviewPayload? = null,
    val pendingImport: ParsedTable? = null,
    val availableUpdate: com.example.data.firebase.InfocipVerzeDocument? = null,
    val revisionMode: RevisionModeUiState = RevisionModeUiState(),
    val isBusy: Boolean = false
) {
    val canPerformChipRevision: Boolean
        get() {
            if (!firebasePortal.isSignedIn) return false
            if (firebasePortal.isAdmin) return true
            if (portalDb.portalUserRole?.canVerifyChipRevision == true) return true
            val regRole = firebasePortal.myRegistration?.role?.trim()?.lowercase().orEmpty()
            if (regRole == "admin" || regRole == "spravce" || regRole == "správce") return true
            return firebasePortal.canUse(AppServiceFeature.DATABASE_EDIT)
        }

    val canManageDoorAccess: Boolean
        get() {
            if (!firebasePortal.isSignedIn) return false
            if (firebasePortal.isAdmin) return true
            if (portalDb.portalUserRole?.canManageDoorAccess == true) return true
            val regRole = firebasePortal.myRegistration?.role?.trim()?.lowercase().orEmpty()
            if (regRole == "admin") return true
            return firebasePortal.canUse(AppServiceFeature.DATABASE_EDIT) &&
                (regRole == "spravce" || regRole == "správce")
        }
}
