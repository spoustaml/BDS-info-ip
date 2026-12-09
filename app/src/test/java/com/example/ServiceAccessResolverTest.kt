package com.example

import com.example.data.firebase.AppServiceFeature
import com.example.data.firebase.GlobalServicePolicy
import com.example.data.firebase.ServiceAccessResolver
import com.example.data.firebase.ServicePermissions
import com.example.data.firebase.UserAccountStatus
import com.example.data.firebase.UserRegistrationRecord
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceAccessResolverTest {

    @Test
    fun initialBuildOpenAccess_allowsAllFeaturesWithoutRegistration() {
        val policy = GlobalServicePolicy(openAccessInitialBuild = true)
        val result = ServiceAccessResolver.resolveAll(
            isSignedIn = false,
            isAdmin = false,
            registration = null,
            policy = policy
        )
        AppServiceFeature.entries.forEach { feature ->
            assertTrue("Expected $feature to be allowed in initial build", result[feature]?.allowed == true)
        }
    }

    @Test
    fun restrictedPolicy_deniesUnregisteredUserAndPendingUser() {
        val policy = GlobalServicePolicy(
            openAccessInitialBuild = false,
            requireRegNfcScan = true,
            requireRegExcelImport = true,
            requireRegExcelExport = false,
            requireRegDatabaseEdit = true,
            requireRegManualLookup = false,
            requireRegFullHistory = true
        )

        val guestResult = ServiceAccessResolver.resolveAll(
            isSignedIn = false,
            isAdmin = false,
            registration = null,
            policy = policy
        )
        assertFalse(guestResult[AppServiceFeature.NFC_SCAN]!!.allowed)
        assertFalse(guestResult[AppServiceFeature.EXCEL_IMPORT]!!.allowed)
        assertTrue(guestResult[AppServiceFeature.EXCEL_EXPORT]!!.allowed)
        assertTrue(guestResult[AppServiceFeature.MANUAL_LOOKUP]!!.allowed)

        val pendingReg = UserRegistrationRecord(
            userId = "u1",
            accountStatus = UserAccountStatus.PENDING.rawValue,
            services = ServicePermissions.allEnabled()
        )
        val pendingResult = ServiceAccessResolver.resolveAll(
            isSignedIn = true,
            isAdmin = false,
            registration = pendingReg,
            policy = policy
        )
        assertFalse(pendingResult[AppServiceFeature.NFC_SCAN]!!.allowed)
    }

    @Test
    fun restrictedPolicy_enforcesGranularPerUserPermissionsWhenApproved() {
        val policy = GlobalServicePolicy(
            openAccessInitialBuild = false,
            requireRegNfcScan = true,
            requireRegExcelImport = true,
            requireRegExcelExport = true,
            requireRegDatabaseEdit = true,
            requireRegManualLookup = true,
            requireRegFullHistory = true
        )
        val approvedPartial = UserRegistrationRecord(
            userId = "u2",
            accountStatus = UserAccountStatus.APPROVED.rawValue,
            services = ServicePermissions(
                nfcScan = true,
                excelImport = false,
                excelExport = true,
                databaseEdit = false,
                manualLookup = true,
                fullHistory = false
            )
        )

        val result = ServiceAccessResolver.resolveAll(
            isSignedIn = true,
            isAdmin = false,
            registration = approvedPartial,
            policy = policy
        )
        assertTrue(result[AppServiceFeature.NFC_SCAN]!!.allowed)
        assertFalse(result[AppServiceFeature.EXCEL_IMPORT]!!.allowed)
        assertTrue(result[AppServiceFeature.EXCEL_EXPORT]!!.allowed)
        assertFalse(result[AppServiceFeature.DATABASE_EDIT]!!.allowed)
        assertTrue(result[AppServiceFeature.MANUAL_LOOKUP]!!.allowed)
        assertFalse(result[AppServiceFeature.FULL_HISTORY]!!.allowed)
    }

    @Test
    fun authorDefaultPolicy_allowsOneDailyNfcScanAndRestrictsAllOtherServices() {
        val defaultPolicy = GlobalServicePolicy()

        val firstScanResult = ServiceAccessResolver.resolveAll(
            isSignedIn = false,
            isAdmin = false,
            registration = null,
            policy = defaultPolicy,
            todayNfcScanCount = 0
        )
        assertTrue(firstScanResult[AppServiceFeature.NFC_SCAN]!!.allowed)
        assertFalse(firstScanResult[AppServiceFeature.MANUAL_LOOKUP]!!.allowed)
        assertFalse(firstScanResult[AppServiceFeature.EXCEL_IMPORT]!!.allowed)
        assertFalse(firstScanResult[AppServiceFeature.EXCEL_EXPORT]!!.allowed)
        assertFalse(firstScanResult[AppServiceFeature.DATABASE_EDIT]!!.allowed)
        assertFalse(firstScanResult[AppServiceFeature.FULL_HISTORY]!!.allowed)

        val secondScanResult = ServiceAccessResolver.resolveAll(
            isSignedIn = false,
            isAdmin = false,
            registration = null,
            policy = defaultPolicy,
            todayNfcScanCount = 1
        )
        assertFalse(secondScanResult[AppServiceFeature.NFC_SCAN]!!.allowed)
    }

    @Test
    fun adminWithoutApprovedRegistration_stillRequiresApprovalForServices() {
        val defaultPolicy = GlobalServicePolicy()
        val adminUnregistered = ServiceAccessResolver.resolveAll(
            isSignedIn = true,
            isAdmin = true,
            registration = null,
            policy = defaultPolicy,
            todayNfcScanCount = 1
        )
        assertFalse(adminUnregistered[AppServiceFeature.NFC_SCAN]!!.allowed)
        assertFalse(adminUnregistered[AppServiceFeature.EXCEL_IMPORT]!!.allowed)

        val pendingAdmin = UserRegistrationRecord(
            userId = "admin_1",
            accountStatus = UserAccountStatus.PENDING.rawValue,
            services = ServicePermissions.allDisabled()
        )
        val pendingResult = ServiceAccessResolver.resolveAll(
            isSignedIn = true,
            isAdmin = true,
            registration = pendingAdmin,
            policy = defaultPolicy,
            todayNfcScanCount = 1
        )
        assertFalse(pendingResult[AppServiceFeature.NFC_SCAN]!!.allowed)
        assertFalse(pendingResult[AppServiceFeature.DATABASE_EDIT]!!.allowed)
    }

    @Test
    fun suspendedUser_cannotScanEvenOnce() {
        val defaultPolicy = GlobalServicePolicy()
        val suspended = UserRegistrationRecord(
            userId = "u_susp",
            accountStatus = UserAccountStatus.SUSPENDED.rawValue,
            services = ServicePermissions.allEnabled()
        )
        val result = ServiceAccessResolver.resolveAll(
            isSignedIn = true,
            isAdmin = false,
            registration = suspended,
            policy = defaultPolicy,
            todayNfcScanCount = 0
        )
        AppServiceFeature.entries.forEach { feature ->
            assertFalse("Suspended user must not use $feature", result[feature]!!.allowed)
        }
    }
}
