package com.example.data.firebase

import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

enum class FirestoreWriteOutcome {
    COMMITTED,
    QUEUED_OFFLINE;

    val isQueuedOffline: Boolean
        get() = this == QUEUED_OFFLINE
}

object FirestoreOfflineSupport {
    private const val TAG = "FirestoreOfflineSupport"
    private const val DEFAULT_SERVER_ACK_TIMEOUT_MS = 2000L
    private val lock = Any()
    private val configuredDatabaseKeys = mutableSetOf<String>()

    fun buildPersistentFirestoreSettings(): FirebaseFirestoreSettings {
        val persistentCache = PersistentCacheSettings.newBuilder()
            .setSizeBytes(FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED)
            .build()
        return FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(persistentCache)
            .build()
    }

    /**
     * Enables persistent unlimited local Firestore cache before any read/write operation is issued.
     * Safe to invoke multiple times for the same database instance.
     */
    fun ensurePersistentCache(db: FirebaseFirestore, databaseKey: String) {
        synchronized(lock) {
            if (configuredDatabaseKeys.contains(databaseKey)) return
            runCatching {
                db.firestoreSettings = buildPersistentFirestoreSettings()
                configuredDatabaseKeys.add(databaseKey)
            }.onFailure { err ->
                // If Firestore was already started (e.g. across test/recreation), keep existing settings safely
                configuredDatabaseKeys.add(databaseKey)
                Log.w(TAG, "Nastavení persistentní cache pro '$databaseKey': ${err.message}")
            }
        }
    }

    /**
     * Executes a Firestore write optimistically against local cache:
     * - When offline, returns [FirestoreWriteOutcome.QUEUED_OFFLINE] immediately without blocking on server ACK.
     * - When online, awaits server confirmation up to [serverAckTimeoutMs] and falls back to
     *   [FirestoreWriteOutcome.QUEUED_OFFLINE] if connectivity stalls.
     */
    suspend fun awaitOptimisticWrite(
        task: Task<*>,
        isOnline: Boolean,
        serverAckTimeoutMs: Long = DEFAULT_SERVER_ACK_TIMEOUT_MS,
        onAsyncFailure: (Throwable) -> Unit = {}
    ): FirestoreWriteOutcome = resolveOptimisticWrite(
        isOnline = isOnline,
        attachFailureListener = { task.addOnFailureListener { err -> onAsyncFailure(err) } },
        awaitServerCommit = { task.await() },
        serverAckTimeoutMs = serverAckTimeoutMs
    )

    internal suspend fun resolveOptimisticWrite(
        isOnline: Boolean,
        attachFailureListener: () -> Unit = {},
        awaitServerCommit: suspend () -> Unit,
        serverAckTimeoutMs: Long = DEFAULT_SERVER_ACK_TIMEOUT_MS
    ): FirestoreWriteOutcome {
        if (!isOnline) {
            attachFailureListener()
            return FirestoreWriteOutcome.QUEUED_OFFLINE
        }
        return try {
            val completedInTime = withTimeoutOrNull(serverAckTimeoutMs) {
                awaitServerCommit()
                true
            }
            if (completedInTime == true) {
                FirestoreWriteOutcome.COMMITTED
            } else {
                attachFailureListener()
                FirestoreWriteOutcome.QUEUED_OFFLINE
            }
        } catch (e: CancellationException) {
            throw e
        }
    }
}
