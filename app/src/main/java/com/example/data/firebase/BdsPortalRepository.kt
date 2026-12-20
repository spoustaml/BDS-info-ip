package com.example.data.firebase

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class BdsPortalRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        PortalDatabaseUiState.BDS_PORTAL_DATABASE_NAME
    ),
    val projectId: String = FirebaseApp.getInstance().options.projectId
        ?.takeIf { it.isNotBlank() }
        ?: PortalDatabaseUiState.BDS_PORTAL_PROJECT_ID,
    val databaseName: String = PortalDatabaseUiState.BDS_PORTAL_DATABASE_NAME,
    private val auth: FirebaseAuth = Firebase.auth
) {
    init {
        FirestoreOfflineSupport.ensurePersistentCache(db, databaseName)
    }

    private fun safeParseCip(doc: DocumentSnapshot): CipDocument? =
        runCatching { CipDocument.fromSnapshot(doc) }
            .onFailure { err ->
                Log.w(TAG, "Přeskočen nečitelný dokument cipy/${doc.id}: ${err.message}", err)
            }
            .getOrNull()

    private fun safeParseObyvatel(doc: DocumentSnapshot): ObyvatelDocument? =
        runCatching { ObyvatelDocument.fromSnapshot(doc) }
            .onFailure { err ->
                Log.w(TAG, "Přeskočen nečitelný dokument obyvatele/${doc.id}: ${err.message}", err)
            }
            .getOrNull()

    fun observeAllCipy(): Flow<PortalCollectionBatch<CipDocument>> {
        val colRef = db.collection(COLLECTION_CIPY)
        return colRef.snapshots(MetadataChanges.INCLUDE)
            .map { snapshot ->
                val items = snapshot.documents.mapNotNull(::safeParseCip)
                    .sortedWith(
                        compareBy<CipDocument> { it.cp }
                            .thenBy { it.bytId ?: "ZZZ" }
                            .thenBy { it.kartaCislo }
                    )
                val pendingIds = snapshot.documents
                    .filter { it.metadata.hasPendingWrites() }
                    .map { doc ->
                        val raw = coerceFirestoreString(doc.data?.get("kartaCislo")).ifEmpty { doc.id.trim() }
                        normalizeKartaCislo(raw).ifEmpty { doc.id.trim() }
                    }
                    .filter { it.isNotEmpty() }
                    .toSet()
                PortalCollectionBatch(
                    items = items,
                    isFromCache = snapshot.metadata.isFromCache,
                    hasPendingWrites = snapshot.metadata.hasPendingWrites() || pendingIds.isNotEmpty(),
                    pendingIds = pendingIds
                )
            }
            .catch { error ->
                unwrapAndLogFirestoreError(error, OperationType.LIST, COLLECTION_CIPY)
                throw error
            }
    }

    fun observeAllObyvatele(): Flow<PortalCollectionBatch<ObyvatelDocument>> {
        val colRef = db.collection(COLLECTION_OBYVATELE)
        return colRef.snapshots(MetadataChanges.INCLUDE)
            .map { snapshot ->
                val items = snapshot.documents.mapNotNull(::safeParseObyvatel)
                    .sortedWith(
                        compareBy<ObyvatelDocument> { it.cp }
                            .thenBy { it.typProstoru }
                            .thenBy { it.cisloProstoru }
                            .thenBy { it.bytId }
                    )
                PortalCollectionBatch(
                    items = items,
                    isFromCache = snapshot.metadata.isFromCache,
                    hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                    pendingIds = emptySet()
                )
            }
            .catch { error ->
                unwrapAndLogFirestoreError(error, OperationType.LIST, COLLECTION_OBYVATELE)
                throw error
            }
    }

    fun observeCip(kartaCislo: String): Flow<CipDocument?> {
        val cleanId = normalizeKartaCislo(kartaCislo).ifEmpty { kartaCislo.trim() }
        val docRef = db.collection(COLLECTION_CIPY).document(cleanId)
        return docRef.snapshots(MetadataChanges.INCLUDE)
            .map(::safeParseCip)
            .catch { error ->
                unwrapAndLogFirestoreError(error, OperationType.GET, docRef.path)
                throw error
            }
    }

    fun observeObyvatel(bytId: String): Flow<ObyvatelDocument?> {
        val cleanBytId = bytId.trim()
        val docRef = db.collection(COLLECTION_OBYVATELE).document(cleanBytId)
        return docRef.snapshots(MetadataChanges.INCLUDE)
            .map(::safeParseObyvatel)
            .catch { error ->
                unwrapAndLogFirestoreError(error, OperationType.GET, docRef.path)
                throw error
            }
    }

    /**
     * Real-time query for all active chips belonging to a specific apartment (bytId).
     */
    fun observeActiveChipsForByt(bytId: String): Flow<List<CipDocument>> {
        val cleanBytId = bytId.trim()
        return db.collection(COLLECTION_CIPY)
            .whereEqualTo("bytId", cleanBytId)
            .whereEqualTo("aktivni", true)
            .snapshots(MetadataChanges.INCLUDE)
            .map { snapshot ->
                snapshot.documents.mapNotNull(::safeParseCip)
                    .sortedBy { it.kartaCislo }
            }
            .catch { error ->
                unwrapAndLogFirestoreError(error, OperationType.LIST, "$COLLECTION_CIPY?bytId=$cleanBytId&aktivni=true")
                throw error
            }
    }

    fun observeAllChipsForByt(bytId: String): Flow<List<CipDocument>> {
        val cleanBytId = bytId.trim()
        return db.collection(COLLECTION_CIPY)
            .whereEqualTo("bytId", cleanBytId)
            .snapshots(MetadataChanges.INCLUDE)
            .map { snapshot ->
                snapshot.documents.mapNotNull(::safeParseCip)
                    .sortedWith(
                        compareByDescending<CipDocument> { it.aktivni }
                            .thenBy { it.kartaCislo }
                    )
            }
            .catch { error ->
                unwrapAndLogFirestoreError(error, OperationType.LIST, "$COLLECTION_CIPY?bytId=$cleanBytId")
                throw error
            }
    }

    private fun safeParsePredavaciFormular(doc: DocumentSnapshot): PredavaciFormularTemplate =
        runCatching { PredavaciFormularTemplate.fromSnapshot(doc) }
            .onFailure { err ->
                Log.w(TAG, "Nepodařilo se načíst šablonu $COLLECTION_NASTAVENI/$DOC_PREDAVACI_FORMULAR: ${err.message}", err)
            }
            .getOrDefault(PredavaciFormularTemplate())

    private fun safeParseProtokol(doc: DocumentSnapshot): PredavaciProtokolRecord? =
        runCatching { PredavaciProtokolRecord.fromSnapshot(doc) }
            .onFailure { err ->
                Log.w(TAG, "Přeskočen nečitelný dokument $COLLECTION_PREDAVACI_PROTOKOLY/${doc.id}: ${err.message}", err)
            }
            .getOrNull()

    private fun safeParseInfocipVerze(doc: DocumentSnapshot): InfocipVerzeDocument? =
        runCatching { InfocipVerzeDocument.fromSnapshot(doc) }
            .onFailure { err ->
                Log.w(TAG, "Nepodařilo se načíst verzi aplikace $COLLECTION_NASTAVENI/$DOC_INFOCIP_VERZE: ${err.message}", err)
            }
            .getOrNull()

    private fun safeParseRevizeCampaign(doc: DocumentSnapshot): RevizeCipuCampaignDocument? =
        runCatching { RevizeCipuCampaignDocument.fromSnapshot(doc) }
            .onFailure { err ->
                Log.w(TAG, "Nepodařilo se načíst stav revize $COLLECTION_NASTAVENI/$DOC_REVIZE_CIPU: ${err.message}", err)
            }
            .getOrNull()

    private fun safeParsePortalUserRole(doc: DocumentSnapshot): PortalUserRoleInfo? =
        runCatching { PortalUserRoleInfo.fromSnapshot(doc) }
            .onFailure { err ->
                Log.w(TAG, "Nepodařilo se načíst roli uživatele $COLLECTION_USERS/${doc.id}: ${err.message}", err)
            }
            .getOrNull()

    private fun safeParsePristupoveDvere(doc: DocumentSnapshot): PristupoveDvereConfig =
        runCatching { PristupoveDvereConfig.fromSnapshot(doc) }
            .onFailure { err ->
                Log.w(TAG, "Nepodařilo se načíst konfiguraci dveří $COLLECTION_NASTAVENI/$DOC_PRISTUPOVE_DVERE: ${err.message}", err)
            }
            .getOrDefault(PristupoveDvereConfig.defaultConfig())

    /**
     * Real-time listener for shared handover form configuration & appearance (`nastaveni/predavaci_formular`).
     */
    fun observePredavaciFormular(): Flow<PredavaciFormularTemplate> {
        val docRef = db.collection(COLLECTION_NASTAVENI).document(DOC_PREDAVACI_FORMULAR)
        return docRef.snapshots(MetadataChanges.INCLUDE)
            .map(::safeParsePredavaciFormular)
            .catch { error ->
                unwrapAndLogFirestoreError(error, OperationType.GET, docRef.path)
                throw error
            }
    }

    /**
     * Real-time listener for shared controllers & doors config (`nastaveni/pristupove_dvere`).
     * Falls back seamlessly to the default 5 controllers / 10 doors when absent or empty.
     */
    fun observePristupoveDvere(): Flow<PristupoveDvereConfig> {
        val docRef = db.collection(COLLECTION_NASTAVENI).document(DOC_PRISTUPOVE_DVERE)
        return docRef.snapshots(MetadataChanges.INCLUDE)
            .map(::safeParsePristupoveDvere)
            .catch { error ->
                val fsErr = unwrapFirestoreException(error)
                if (fsErr == null && error is CancellationException) throw error
                unwrapAndLogFirestoreError(error, OperationType.GET, docRef.path)
                emit(PristupoveDvereConfig.defaultConfig())
            }
    }

    /**
     * Real-time listener for active chip revision campaign (`nastaveni/revize_cipu`).
     */
    fun observeRevizeCipuCampaign(): Flow<RevizeCipuCampaignDocument?> {
        val docRef = db.collection(COLLECTION_NASTAVENI).document(DOC_REVIZE_CIPU)
        return docRef.snapshots(MetadataChanges.INCLUDE)
            .map(::safeParseRevizeCampaign)
            .catch { error ->
                unwrapAndLogFirestoreError(error, OperationType.GET, docRef.path)
                throw error
            }
    }

    /**
     * Best-effort real-time listener for the signed-in user's BDS Portál role (`users/{uid}`).
     */
    fun observePortalUserRole(uid: String): Flow<PortalUserRoleInfo?> {
        val cleanUid = uid.trim()
        val docRef = db.collection(COLLECTION_USERS).document(cleanUid)
        return docRef.snapshots(MetadataChanges.INCLUDE)
            .map(::safeParsePortalUserRole)
            .catch { error ->
                val fsErr = unwrapFirestoreException(error)
                if (fsErr == null && error is CancellationException) throw error
                if (fsErr?.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    Log.w(TAG, "Nepodařilo se sledovat roli v $COLLECTION_USERS/$cleanUid", fsErr ?: error)
                }
                emit(null)
            }
    }

    /**
     * Real-time listener for latest published APK version metadata (`nastaveni/infocip_verze`).
     */
    fun observeInfocipVerze(): Flow<InfocipVerzeDocument?> {
        val docRef = db.collection(COLLECTION_NASTAVENI).document(DOC_INFOCIP_VERZE)
        return docRef.snapshots(MetadataChanges.INCLUDE)
            .map(::safeParseInfocipVerze)
            .catch { error ->
                unwrapAndLogFirestoreError(error, OperationType.GET, docRef.path)
                throw error
            }
    }

    suspend fun getInfocipVerze(isOnline: Boolean = true): Result<InfocipVerzeDocument?> {
        val docRef = db.collection(COLLECTION_NASTAVENI).document(DOC_INFOCIP_VERZE)
        return try {
            val snap = if (!isOnline) {
                getFromCacheOrNull(docRef)
            } else {
                withTimeoutOrNull(ONLINE_READ_TIMEOUT_MS) {
                    docRef.get(Source.DEFAULT).await()
                } ?: getFromCacheOrNull(docRef)
            }
            Result.success(snap?.let(::safeParseInfocipVerze))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logPortalFirestoreError(e, OperationType.GET, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Real-time listener for all handover protocols belonging to a specific apartment (`bytId`).
     */
    fun observeProtokolyForByt(bytId: String): Flow<List<PredavaciProtokolRecord>> {
        val cleanBytId = bytId.trim()
        return db.collection(COLLECTION_PREDAVACI_PROTOKOLY)
            .whereEqualTo("bytId", cleanBytId)
            .snapshots(MetadataChanges.INCLUDE)
            .map { snapshot ->
                snapshot.documents.mapNotNull(::safeParseProtokol)
                    .sortedByDescending { it.sentAtMillis }
            }
            .catch { error ->
                unwrapAndLogFirestoreError(
                    error,
                    OperationType.LIST,
                    "$COLLECTION_PREDAVACI_PROTOKOLY?bytId=$cleanBytId"
                )
                throw error
            }
    }

    /**
     * Observes whether any queued handover protocol documents are waiting to flush to Cloud Firestore.
     */
    fun observeProtokolyPendingWrites(): Flow<Boolean> =
        db.collection(COLLECTION_PREDAVACI_PROTOKOLY)
            .snapshots(MetadataChanges.INCLUDE)
            .map { snapshot -> snapshot.metadata.hasPendingWrites() }
            .catch { error ->
                val fsErr = unwrapFirestoreException(error)
                if (fsErr == null && error is CancellationException) throw error
                emit(false)
            }

    suspend fun awaitPendingWrites() {
        runCatching { db.waitForPendingWrites().await() }
    }

    suspend fun getCip(kartaCislo: String, isOnline: Boolean = true): Result<CipDocument?> {
        val cleanId = normalizeKartaCislo(kartaCislo).ifEmpty { kartaCislo.trim() }
        val docRef = db.collection(COLLECTION_CIPY).document(cleanId)
        return try {
            val snap = if (!isOnline) {
                getFromCacheOrNull(docRef)
            } else {
                withTimeoutOrNull(ONLINE_READ_TIMEOUT_MS) {
                    docRef.get(Source.DEFAULT).await()
                } ?: getFromCacheOrNull(docRef)
            }
            Result.success(snap?.let(::safeParseCip))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logPortalFirestoreError(e, OperationType.GET, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun getObyvatel(bytId: String, isOnline: Boolean = true): Result<ObyvatelDocument?> {
        val cleanBytId = bytId.trim()
        val docRef = db.collection(COLLECTION_OBYVATELE).document(cleanBytId)
        return try {
            val snap = if (!isOnline) {
                getFromCacheOrNull(docRef)
            } else {
                withTimeoutOrNull(ONLINE_READ_TIMEOUT_MS) {
                    docRef.get(Source.DEFAULT).await()
                } ?: getFromCacheOrNull(docRef)
            }
            Result.success(snap?.let(::safeParseObyvatel))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logPortalFirestoreError(e, OperationType.GET, docRef.path)
            Result.failure(e)
        }
    }

    private suspend fun getFromCacheOrNull(
        docRef: com.google.firebase.firestore.DocumentReference
    ): DocumentSnapshot? = try {
        docRef.get(Source.CACHE).await()
    } catch (e: FirebaseFirestoreException) {
        if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) {
            null
        } else {
            throw e
        }
    }

    suspend fun getActiveChipsForByt(bytId: String, isOnline: Boolean = true): Result<List<CipDocument>> {
        val cleanBytId = bytId.trim()
        val query = db.collection(COLLECTION_CIPY)
            .whereEqualTo("bytId", cleanBytId)
            .whereEqualTo("aktivni", true)
        return try {
            val snap = if (!isOnline) {
                query.get(Source.CACHE).await()
            } else {
                withTimeoutOrNull(ONLINE_READ_TIMEOUT_MS) {
                    query.get(Source.DEFAULT).await()
                } ?: query.get(Source.CACHE).await()
            }
            val list = snap.documents.mapNotNull(::safeParseCip)
                .sortedBy { it.kartaCislo }
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logPortalFirestoreError(e, OperationType.LIST, "$COLLECTION_CIPY?bytId=$cleanBytId&aktivni=true")
            Result.failure(e)
        }
    }

    /**
     * Creates or safely merges a chip document into collection `cipy` using document ID `kartaCislo`.
     * Writes immediately to local cache and returns [FirestoreWriteOutcome.QUEUED_OFFLINE] without
     * blocking when offline.
     */
    suspend fun upsertCipMerge(
        cip: CipDocument,
        isOnline: Boolean = true
    ): Result<FirestoreWriteOutcome> {
        val cleanId = normalizeKartaCislo(cip.kartaCislo)
        require(cleanId.isNotEmpty()) { "Číslo čipu (kartaCislo) musí obsahovat číslice." }
        val normalizedCip = cip.copy(kartaCislo = cleanId)
        val docRef = db.collection(COLLECTION_CIPY).document(cleanId)
        return try {
            val task = docRef.set(normalizedCip.toFullMap(markDirty = true), SetOptions.merge())
            val outcome = FirestoreOfflineSupport.awaitOptimisticWrite(
                task = task,
                isOnline = isOnline,
                onAsyncFailure = { err -> logPortalFirestoreError(err, OperationType.WRITE, docRef.path) }
            )
            Result.success(outcome)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logPortalFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Updates only the specified fields on an existing chip document via Firestore update (updateDoc),
     * always stamping `updatedAt` with `FieldValue.serverTimestamp()` and leaving untouched fields intact.
     * Non-blocking when offline (updates local cache & local `onSnapshot` immediately).
     */
    suspend fun updateCipFields(
        kartaCislo: String,
        changes: Map<String, Any?>,
        isOnline: Boolean = true
    ): Result<FirestoreWriteOutcome> {
        val cleanId = normalizeKartaCislo(kartaCislo).ifEmpty { kartaCislo.trim() }
        require(cleanId.isNotEmpty()) { "Chybí číslo čipu (kartaCislo)." }
        require(changes.isNotEmpty()) { "Nebyla zadána žádná změna k uložení." }
        val payload = LinkedHashMap<String, Any?>(changes.size + 1).apply {
            putAll(changes)
            remove("last_synced_at")
            put("updatedAt", FieldValue.serverTimestamp())
        }
        val docRef = db.collection(COLLECTION_CIPY).document(cleanId)
        return try {
            val task = docRef.update(payload)
            val outcome = FirestoreOfflineSupport.awaitOptimisticWrite(
                task = task,
                isOnline = isOnline,
                onAsyncFailure = { err -> logPortalFirestoreError(err, OperationType.UPDATE, docRef.path) }
            )
            Result.success(outcome)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logPortalFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun importCipyMergeBatch(
        cipy: List<CipDocument>,
        isOnline: Boolean = true
    ): Result<Pair<Int, FirestoreWriteOutcome>> {
        if (cipy.isEmpty()) return Result.success(0 to FirestoreWriteOutcome.COMMITTED)
        return try {
            var count = 0
            var overallOutcome = FirestoreWriteOutcome.COMMITTED
            cipy.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { cip ->
                    val cleanId = normalizeKartaCislo(cip.kartaCislo)
                    if (cleanId.isNotEmpty()) {
                        val docRef = db.collection(COLLECTION_CIPY).document(cleanId)
                        batch.set(
                            docRef,
                            cip.copy(kartaCislo = cleanId).toFullMap(markDirty = true),
                            SetOptions.merge()
                        )
                        count++
                    }
                }
                val outcome = FirestoreOfflineSupport.awaitOptimisticWrite(
                    task = batch.commit(),
                    isOnline = isOnline,
                    onAsyncFailure = { err -> logPortalFirestoreError(err, OperationType.WRITE, COLLECTION_CIPY) }
                )
                if (outcome.isQueuedOffline) overallOutcome = FirestoreWriteOutcome.QUEUED_OFFLINE
            }
            Result.success(count to overallOutcome)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logPortalFirestoreError(e, OperationType.WRITE, COLLECTION_CIPY)
            Result.failure(e)
        }
    }

    suspend fun addPredavaciProtokol(
        record: PredavaciProtokolRecord,
        isOnline: Boolean = true
    ): Result<HandoverWriteResult> {
        val colRef = db.collection(COLLECTION_PREDAVACI_PROTOKOLY)
        val docRef = colRef.document()
        return try {
            val task = docRef.set(record.toFirestoreCreateMap())
            val outcome = FirestoreOfflineSupport.awaitOptimisticWrite(
                task = task,
                isOnline = isOnline,
                onAsyncFailure = { err ->
                    logPortalFirestoreError(err, OperationType.CREATE, docRef.path)
                }
            )
            Result.success(HandoverWriteResult(docId = docRef.id, outcome = outcome))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logPortalFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    /**
     * Marks a chip as physically verified in revision using ONLY the 6 fields allowed by
     * BDS Portál `firestore.rules` (`revizeNutna`, `posledniRevize`, `reviziProvedl`, `revizeZdroj`,
     * `revizePoznamka`, `updatedAt`). Never modifies `kartaCislo` or sends undocumented keys.
     */
    suspend fun verifyChipRevision(
        kartaCislo: String,
        performedBy: String,
        note: String = "",
        isOnline: Boolean = true
    ): Result<FirestoreWriteOutcome> = updateCipFields(
        kartaCislo = kartaCislo,
        changes = buildVerifyChipRevisionUpdates(performedBy = performedBy, note = note),
        isOnline = isOnline
    )

    /**
     * Requests or cancels chip revision by updating ONLY `revizeNutna` and `updatedAt`.
     */
    suspend fun setChipRevisionRequired(
        kartaCislo: String,
        revizeNutna: Boolean,
        isOnline: Boolean = true
    ): Result<FirestoreWriteOutcome> = updateCipFields(
        kartaCislo = kartaCislo,
        changes = buildSetChipRevisionRequiredUpdates(revizeNutna = revizeNutna),
        isOnline = isOnline
    )

    /**
     * Best-effort audit log entry in `auditLogs` after chip verification.
     * Failures are logged softly and never block or fail the chip verification itself.
     */
    suspend fun addRevisionAuditLog(
        cip: CipDocument,
        performedBy: String,
        performedByEmail: String = "",
        note: String = "",
        isOnline: Boolean = true
    ) {
        val docRef = db.collection(COLLECTION_AUDIT_LOGS).document()
        val payload = buildChipRevisionAuditLogMap(
            cip = cip,
            performedBy = performedBy,
            performedByEmail = performedByEmail,
            note = note
        )
        try {
            val task = docRef.set(payload)
            FirestoreOfflineSupport.awaitOptimisticWrite(
                task = task,
                isOnline = isOnline,
                onAsyncFailure = { err ->
                    Log.w(TAG, "Volitelný zápis do $COLLECTION_AUDIT_LOGS nebyl přijat: ${err.message}")
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Volitelný zápis do $COLLECTION_AUDIT_LOGS selhal: ${e.message}")
        }
    }

    /**
     * Updates `povoleneDvere` (max 50 unique door IDs), `platnostOd` (local YYYY-MM-DD),
     * `sync_status = "dirty"`, `sync_error = ""`, and `updatedAt` on `cipy/{kartaCislo}`.
     * Saving 0 doors automatically deactivates the chip (`aktivni = false`, `puvodniOznaceni = "deaktivován"`).
     * Never alters `kartaCislo`, `bytId`, `cp`, `kategorie`, `platnostDo`, or `last_synced_at`.
     */
    suspend fun updateChipAllowedDoors(
        kartaCislo: String,
        selectedDoorIds: List<String>,
        cip: CipDocument? = null,
        obyvatel: ObyvatelDocument? = null,
        activateChip: Boolean = false,
        isOnline: Boolean = true
    ): Result<FirestoreWriteOutcome> = updateCipFields(
        kartaCislo = kartaCislo,
        changes = buildUpdateChipAllowedDoorsUpdates(
            selectedDoorIds = selectedDoorIds,
            cip = cip,
            obyvatel = obyvatel,
            activateChip = activateChip
        ),
        isOnline = isOnline
    )

    /**
     * Best-effort audit log entry in `audit_logs` after updating a chip's allowed doors.
     */
    suspend fun addDoorAccessAuditLog(
        cip: CipDocument,
        selectedDoorIds: List<String>,
        config: PristupoveDvereConfig,
        performedBy: String,
        performedByEmail: String = "",
        isOnline: Boolean = true
    ) {
        val docRef = db.collection(COLLECTION_DOOR_AUDIT_LOGS).document()
        val payload = buildDoorAccessAuditLogMap(
            cip = cip,
            selectedDoorIds = selectedDoorIds,
            config = config,
            performedBy = performedBy,
            performedByEmail = performedByEmail
        )
        try {
            val task = docRef.set(payload)
            FirestoreOfflineSupport.awaitOptimisticWrite(
                task = task,
                isOnline = isOnline,
                onAsyncFailure = { err ->
                    Log.w(TAG, "Volitelný zápis do $COLLECTION_DOOR_AUDIT_LOGS nebyl přijat: ${err.message}")
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Volitelný zápis do $COLLECTION_DOOR_AUDIT_LOGS selhal: ${e.message}")
        }
    }

    suspend fun deleteCip(
        kartaCislo: String,
        isOnline: Boolean = true
    ): Result<FirestoreWriteOutcome> {
        val cleanId = normalizeKartaCislo(kartaCislo).ifEmpty { kartaCislo.trim() }
        val docRef = db.collection(COLLECTION_CIPY).document(cleanId)
        return try {
            val task = docRef.delete()
            val outcome = FirestoreOfflineSupport.awaitOptimisticWrite(
                task = task,
                isOnline = isOnline,
                onAsyncFailure = { err -> logPortalFirestoreError(err, OperationType.DELETE, docRef.path) }
            )
            Result.success(outcome)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logPortalFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    private fun logPortalFirestoreError(
        exception: Throwable,
        operationType: OperationType,
        path: String
    ) {
        if (auth.currentUser != null) {
            handleFirestoreError(exception, operationType, path)
        } else {
            Log.w(TAG, "Přístup k $path ($operationType) bez přihlášeného Google účtu: ${exception.message}")
        }
    }

    private fun unwrapAndLogFirestoreError(
        error: Throwable,
        operationType: OperationType,
        path: String
    ) {
        val firestoreError = unwrapFirestoreException(error)
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null) {
            logPortalFirestoreError(exceptionToLog, operationType, path)
        }
    }

    private fun unwrapFirestoreException(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    companion object {
        private const val TAG = "BdsPortalRepository"
        private const val ONLINE_READ_TIMEOUT_MS = 1800L
        const val COLLECTION_CIPY = "cipy"
        const val COLLECTION_OBYVATELE = "obyvatele"
        const val COLLECTION_NASTAVENI = "nastaveni"
        const val COLLECTION_USERS = "users"
        const val COLLECTION_AUDIT_LOGS = "auditLogs"
        const val COLLECTION_DOOR_AUDIT_LOGS = "audit_logs"
        const val DOC_PREDAVACI_FORMULAR = "predavaci_formular"
        const val DOC_INFOCIP_VERZE = "infocip_verze"
        const val DOC_REVIZE_CIPU = "revize_cipu"
        const val DOC_PRISTUPOVE_DVERE = "pristupove_dvere"
        const val COLLECTION_PREDAVACI_PROTOKOLY = "predavaci_protokoly"
    }
}
