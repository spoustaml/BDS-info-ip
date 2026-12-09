package com.example.data.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserAccountStatus(val rawValue: String, val labelCs: String) {
    PENDING("pending", "Čeká na schválení"),
    APPROVED("approved", "Schváleno"),
    SUSPENDED("suspended", "Pozastaveno");

    companion object {
        fun fromRaw(raw: String?): UserAccountStatus =
            entries.firstOrNull { it.rawValue.equals(raw, ignoreCase = true) } ?: PENDING
    }
}

enum class AppServiceFeature(
    val key: String,
    val titleCs: String,
    val descriptionCs: String
) {
    NFC_SCAN(
        key = "nfcScan",
        titleCs = "Skenování NFC čipů",
        descriptionCs = "Čtení přístupových čipů přiložením k telefonu"
    ),
    EXCEL_IMPORT(
        key = "excelImport",
        titleCs = "Import Excel / CSV",
        descriptionCs = "Hromadné nahrání databáze čipů ze souboru"
    ),
    EXCEL_EXPORT(
        key = "excelExport",
        titleCs = "Export dat a šablon",
        descriptionCs = "Ukládání databáze a historie do Excelu nebo CSV"
    ),
    DATABASE_EDIT(
        key = "databaseEdit",
        titleCs = "Úprava databáze čipů",
        descriptionCs = "Přidávání, úprava a mazání záznamů v databázi"
    ),
    MANUAL_LOOKUP(
        key = "manualLookup",
        titleCs = "Ruční vyhledání čipu",
        descriptionCs = "Ruční vyhledání a ověření čipu podle čísla karty"
    ),
    FULL_HISTORY(
        key = "fullHistory",
        titleCs = "Plná historie skenů",
        descriptionCs = "Prohlížení a správa kompletní historie skenování"
    );

    fun requiresRegistration(policy: GlobalServicePolicy): Boolean = when (this) {
        NFC_SCAN -> policy.requireRegNfcScan
        EXCEL_IMPORT -> policy.requireRegExcelImport
        EXCEL_EXPORT -> policy.requireRegExcelExport
        DATABASE_EDIT -> policy.requireRegDatabaseEdit
        MANUAL_LOOKUP -> policy.requireRegManualLookup
        FULL_HISTORY -> policy.requireRegFullHistory
    }

    fun isEnabledForUser(services: ServicePermissions): Boolean = when (this) {
        NFC_SCAN -> services.nfcScan
        EXCEL_IMPORT -> services.excelImport
        EXCEL_EXPORT -> services.excelExport
        DATABASE_EDIT -> services.databaseEdit
        MANUAL_LOOKUP -> services.manualLookup
        FULL_HISTORY -> services.fullHistory
    }

    fun toggleIn(services: ServicePermissions, enabled: Boolean): ServicePermissions = when (this) {
        NFC_SCAN -> services.copy(nfcScan = enabled)
        EXCEL_IMPORT -> services.copy(excelImport = enabled)
        EXCEL_EXPORT -> services.copy(excelExport = enabled)
        DATABASE_EDIT -> services.copy(databaseEdit = enabled)
        MANUAL_LOOKUP -> services.copy(manualLookup = enabled)
        FULL_HISTORY -> services.copy(fullHistory = enabled)
    }

    fun toggleRequirementIn(policy: GlobalServicePolicy, required: Boolean): GlobalServicePolicy = when (this) {
        NFC_SCAN -> policy.copy(requireRegNfcScan = required)
        EXCEL_IMPORT -> policy.copy(requireRegExcelImport = required)
        EXCEL_EXPORT -> policy.copy(requireRegExcelExport = required)
        DATABASE_EDIT -> policy.copy(requireRegDatabaseEdit = required)
        MANUAL_LOOKUP -> policy.copy(requireRegManualLookup = required)
        FULL_HISTORY -> policy.copy(requireRegFullHistory = required)
    }
}

@Keep
@IgnoreExtraProperties
data class ServicePermissions(
    val nfcScan: Boolean = false,
    val excelImport: Boolean = false,
    val excelExport: Boolean = false,
    val databaseEdit: Boolean = false,
    val manualLookup: Boolean = false,
    val fullHistory: Boolean = false
) {
    fun toMap(): Map<String, Boolean> = mapOf(
        "nfcScan" to nfcScan,
        "excelImport" to excelImport,
        "excelExport" to excelExport,
        "databaseEdit" to databaseEdit,
        "manualLookup" to manualLookup,
        "fullHistory" to fullHistory
    )

    companion object {
        fun allDisabled(): ServicePermissions = ServicePermissions()

        fun allEnabled(): ServicePermissions = ServicePermissions(
            nfcScan = true,
            excelImport = true,
            excelExport = true,
            databaseEdit = true,
            manualLookup = true,
            fullHistory = true
        )
    }
}

@Keep
@IgnoreExtraProperties
data class UserRegistrationRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val email: String = "",
    val organization: String = "",
    val phone: String = "",
    val accountStatus: String = UserAccountStatus.PENDING.rawValue,
    val role: String = "user",
    val services: ServicePermissions = ServicePermissions(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val resolvedStatus: UserAccountStatus
        get() = UserAccountStatus.fromRaw(accountStatus)
}

@Keep
@IgnoreExtraProperties
data class GlobalServicePolicy(
    @DocumentId val id: String = "",
    val openAccessInitialBuild: Boolean = false,
    val requireRegNfcScan: Boolean = false,
    val requireRegExcelImport: Boolean = true,
    val requireRegExcelExport: Boolean = true,
    val requireRegDatabaseEdit: Boolean = true,
    val requireRegManualLookup: Boolean = true,
    val requireRegFullHistory: Boolean = true,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class EffectiveServiceStatus(
    val feature: AppServiceFeature,
    val allowed: Boolean,
    val statusLabel: String
)

object ServiceAccessResolver {
    const val UNREGISTERED_DAILY_NFC_LIMIT = 1

    fun hasApprovedUnlimitedNfc(
        registration: UserRegistrationRecord?,
        policy: GlobalServicePolicy
    ): Boolean {
        if (policy.openAccessInitialBuild) return true
        return registration?.resolvedStatus == UserAccountStatus.APPROVED &&
            registration.services.nfcScan
    }

    fun resolveAll(
        isSignedIn: Boolean,
        isAdmin: Boolean,
        registration: UserRegistrationRecord?,
        policy: GlobalServicePolicy,
        todayNfcScanCount: Int = 0
    ): Map<AppServiceFeature, EffectiveServiceStatus> {
        return AppServiceFeature.entries.associateWith { feature ->
            resolveOne(
                feature = feature,
                isSignedIn = isSignedIn,
                isAdmin = isAdmin,
                registration = registration,
                policy = policy,
                todayNfcScanCount = todayNfcScanCount
            )
        }
    }

    fun resolveOne(
        feature: AppServiceFeature,
        isSignedIn: Boolean,
        @Suppress("UNUSED_PARAMETER") isAdmin: Boolean,
        registration: UserRegistrationRecord?,
        policy: GlobalServicePolicy,
        todayNfcScanCount: Int = 0
    ): EffectiveServiceStatus {
        if (policy.openAccessInitialBuild) {
            val label = if (isSignedIn && registration?.resolvedStatus == UserAccountStatus.APPROVED &&
                feature.isEnabledForUser(registration.services)
            ) {
                "Povoleno účtem i otevřeným režimem"
            } else {
                "Povoleno bez registrace (otevřený režim)"
            }
            return EffectiveServiceStatus(feature, allowed = true, statusLabel = label)
        }

        if (isSignedIn && registration?.resolvedStatus == UserAccountStatus.SUSPENDED) {
            return EffectiveServiceStatus(
                feature = feature,
                allowed = false,
                statusLabel = "Účet pozastaven"
            )
        }

        if (isSignedIn && registration?.resolvedStatus == UserAccountStatus.APPROVED) {
            return if (feature.isEnabledForUser(registration.services)) {
                val label = if (feature == AppServiceFeature.NFC_SCAN) {
                    "Povoleno účtem (neomezeně)"
                } else {
                    "Povoleno účtem"
                }
                EffectiveServiceStatus(feature, allowed = true, statusLabel = label)
            } else {
                EffectiveServiceStatus(feature, allowed = false, statusLabel = "Služba nepovolena")
            }
        }

        if (feature == AppServiceFeature.NFC_SCAN) {
            if (policy.requireRegNfcScan) {
                val label = if (isSignedIn && registration?.resolvedStatus == UserAccountStatus.PENDING) {
                    "Čeká na schválení správcem"
                } else {
                    "Vyžaduje schválenou registraci"
                }
                return EffectiveServiceStatus(feature, allowed = false, statusLabel = label)
            }
            val remaining = (UNREGISTERED_DAILY_NFC_LIMIT - todayNfcScanCount).coerceAtLeast(0)
            return if (remaining > 0) {
                EffectiveServiceStatus(
                    feature = feature,
                    allowed = true,
                    statusLabel = "Bez registrace: max. 1 čip denně (zbývá $remaining)"
                )
            } else {
                EffectiveServiceStatus(
                    feature = feature,
                    allowed = false,
                    statusLabel = "Denní limit vyčerpán (1 čip denně bez registrace)"
                )
            }
        }

        if (!feature.requiresRegistration(policy)) {
            return EffectiveServiceStatus(feature, allowed = true, statusLabel = "Volně dostupná služba")
        }

        if (!isSignedIn || registration == null) {
            return EffectiveServiceStatus(feature, allowed = false, statusLabel = "Vyžaduje registraci")
        }

        return EffectiveServiceStatus(
            feature = feature,
            allowed = false,
            statusLabel = "Čeká na schválení správcem"
        )
    }
}
