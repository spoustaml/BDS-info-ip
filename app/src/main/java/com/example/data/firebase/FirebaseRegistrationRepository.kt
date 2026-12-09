package com.example.data.firebase

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirebaseRegistrationRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    init {
        FirestoreOfflineSupport.ensurePersistentCache(db, "bds-registration-db")
    }

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) {
            "Uživatel musí být před prací s Firebase přihlášen přes Google."
        }
        return uid
    }

    fun observeMyRegistration(uid: String): Flow<UserRegistrationRecord?> {
        require(uid.isNotBlank()) { "UID nesmí být prázdné." }
        val docRef = db.collection(COLLECTION_USERS).document(uid)
        val path = docRef.path
        return docRef.snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(
                        UserRegistrationRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else {
                    null
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(exceptionToLog, OperationType.GET, path)
                }
                throw error
            }
    }

    fun observeGlobalServicePolicy(): Flow<GlobalServicePolicy> {
        val docRef = db.collection(COLLECTION_APP_CONFIG).document(DOC_SERVICE_POLICY)
        val path = docRef.path
        return docRef.snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(
                        GlobalServicePolicy::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: GlobalServicePolicy()
                } else {
                    GlobalServicePolicy()
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser != null) {
                    handleFirestoreError(exceptionToLog, OperationType.GET, path)
                }
                throw error
            }
    }

    fun observeIsAdminDoc(uid: String): Flow<Boolean> {
        require(uid.isNotBlank()) { "UID nesmí být prázdné." }
        val docRef = db.collection(COLLECTION_ADMINS).document(uid)
        val path = docRef.path
        return docRef.snapshots()
            .map { it.exists() }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (firestoreError != null &&
                    firestoreError.code != FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                    auth.currentUser?.uid == uid
                ) {
                    handleFirestoreError(firestoreError, OperationType.GET, path)
                }
                emit(false)
            }
    }

    fun observeAllRegistrations(uid: String): Flow<List<UserRegistrationRecord>> {
        require(uid.isNotBlank()) { "UID nesmí být prázdné." }
        val colRef = db.collection(COLLECTION_USERS)
        return colRef.snapshots()
            .map { querySnapshot ->
                querySnapshot.toObjects(
                    UserRegistrationRecord::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, COLLECTION_USERS)
                }
                throw error
            }
    }

    suspend fun submitOrUpdateMyRegistration(
        fullName: String,
        email: String,
        organization: String,
        phone: String
    ): Result<Unit> {
        var docPath = "$COLLECTION_USERS/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val cleanName = fullName.trim()
            val cleanEmail = email.trim()
            val cleanOrg = organization.trim()
            val cleanPhone = phone.trim()

            require(cleanName.length in 2..100) { "Jméno a příjmení musí mít 2 až 100 znaků." }
            require(cleanEmail.length in 3..150 && EMAIL_REGEX.matches(cleanEmail)) {
                "Zadejte platnou e-mailovou adresu."
            }
            require(cleanOrg.length <= 120) { "Název firmy může mít nejvýše 120 znaků." }
            require(cleanPhone.length <= 40) { "Telefon může mít nejvýše 40 znaků." }

            val docRef = db.collection(COLLECTION_USERS).document(uid)
            docPath = docRef.path
            val existingSnapshot = docRef.get().await()

            if (!existingSnapshot.exists()) {
                val createPayload = mapOf(
                    "userId" to uid,
                    "fullName" to cleanName,
                    "email" to cleanEmail,
                    "organization" to cleanOrg,
                    "phone" to cleanPhone,
                    "accountStatus" to UserAccountStatus.PENDING.rawValue,
                    "role" to "user",
                    "services" to ServicePermissions.allDisabled().toMap(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf(
                    "fullName" to cleanName,
                    "email" to cleanEmail,
                    "organization" to cleanOrg,
                    "phone" to cleanPhone,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateUserAccess(
        targetUserId: String,
        accountStatus: UserAccountStatus,
        services: ServicePermissions
    ): Result<Unit> {
        var docPath = "$COLLECTION_USERS/$targetUserId"
        return try {
            requireUserId()
            require(targetUserId.isNotBlank()) { "Chybí ID uživatele." }
            val docRef = db.collection(COLLECTION_USERS).document(targetUserId)
            docPath = docRef.path
            val payload = mapOf(
                "accountStatus" to accountStatus.rawValue,
                "services" to services.toMap(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminDeleteUserRegistration(targetUserId: String): Result<Unit> {
        var docPath = "$COLLECTION_USERS/$targetUserId"
        return try {
            requireUserId()
            require(targetUserId.isNotBlank()) { "Chybí ID uživatele." }
            val docRef = db.collection(COLLECTION_USERS).document(targetUserId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun cancelMyPendingRegistration(): Result<Unit> {
        var docPath = "$COLLECTION_USERS/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection(COLLECTION_USERS).document(uid)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adminSaveGlobalPolicy(policy: GlobalServicePolicy): Result<Unit> {
        val docRef = db.collection(COLLECTION_APP_CONFIG).document(DOC_SERVICE_POLICY)
        val docPath = docRef.path
        return try {
            val uid = requireUserId()
            val payload = mapOf(
                "openAccessInitialBuild" to policy.openAccessInitialBuild,
                "requireRegNfcScan" to policy.requireRegNfcScan,
                "requireRegExcelImport" to policy.requireRegExcelImport,
                "requireRegExcelExport" to policy.requireRegExcelExport,
                "requireRegDatabaseEdit" to policy.requireRegDatabaseEdit,
                "requireRegManualLookup" to policy.requireRegManualLookup,
                "requireRegFullHistory" to policy.requireRegFullHistory,
                "updatedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    companion object {
        const val COLLECTION_USERS = "users"
        const val COLLECTION_APP_CONFIG = "app_config"
        const val COLLECTION_ADMINS = "admins"
        const val DOC_SERVICE_POLICY = "service_policy"
        const val BOOTSTRAPPED_ADMIN_EMAIL = "spoustaml@gmail.com"
        private val EMAIL_REGEX = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}
