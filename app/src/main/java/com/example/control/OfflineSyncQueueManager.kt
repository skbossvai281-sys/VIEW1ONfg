package com.example.control

import com.example.data.security.SecuritySanitizer
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class SyncStatusSnapshot(
    val pendingCount: Int = 0,
    val isSyncing: Boolean = false,
    val lastSyncedAtMs: Long = 0L,
    val lastSyncSummary: String = "Up to date"
)

/**
 * Persistent Offline Data Queue, Auto-Save State Coordinator, Background State Preserver,
 * and Deterministic Conflict Resolver.
 */
class OfflineSyncQueueManager(
    private val vault: SecureSessionVault,
    private val networkManager: NetworkRecoveryManager,
    private val firestoreProvider: () -> FirebaseFirestore?,
    private val currentUidProvider: () -> String?,
    private val errorReporter: GlobalErrorAndCrashReporter
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + errorReporter.coroutineExceptionHandler)
    private val syncMutex = Mutex()

    private val _pendingQueue = MutableStateFlow(vault.getOfflineQueue())
    val pendingQueue: StateFlow<List<PendingSyncAction>> = _pendingQueue.asStateFlow()

    private val _conflictLogs = MutableStateFlow(vault.getConflictLogs())
    val conflictLogs: StateFlow<List<ConflictResolutionRecord>> = _conflictLogs.asStateFlow()

    private val _syncStatus = MutableStateFlow(
        SyncStatusSnapshot(
            pendingCount = vault.getOfflineQueue().size,
            lastSyncedAtMs = vault.preservedState.value.lastSyncAtMs
        )
    )
    val syncStatus: StateFlow<SyncStatusSnapshot> = _syncStatus.asStateFlow()

    private var observingReconnects = false

    fun startAutoSync() {
        if (observingReconnects) return
        observingReconnects = true
        scope.launch {
            networkManager.reconnectEvents.collect {
                syncPendingQueue()
            }
        }
    }

    fun preserveNavigationState(routeKey: String, category: String? = null) {
        vault.savePreservedState { current ->
            current.copy(
                lastRoute = routeKey.take(60),
                selectedCategory = category?.take(40) ?: current.selectedCategory
            )
        }
    }

    fun preserveUploadDraft(title: String, caption: String) {
        vault.savePreservedState { current ->
            current.copy(
                draftTitle = SecuritySanitizer.sanitizePlainText(title, 120),
                draftCaption = SecuritySanitizer.sanitizePlainText(caption, 500)
            )
        }
    }

    fun enqueueAction(
        userId: String,
        type: SyncActionType,
        payload: Map<String, String>,
        strategy: ConflictStrategy = ConflictStrategy.CLIENT_LATEST_WINS
    ): PendingSyncAction? {
        if (userId.isBlank()) return null
        val sanitizedPayload = payload.mapValues { (_, v) -> SecuritySanitizer.sanitizePlainText(v, 1000) }
        val action = PendingSyncAction(
            id = "sync_${UUID.randomUUID().toString().replace("-", "").take(14)}",
            userId = userId,
            type = type,
            payloadJson = sanitizedPayload,
            clientTimestampMs = System.currentTimeMillis(),
            conflictStrategy = strategy
        )
        val current = vault.getOfflineQueue().toMutableList()
        current.add(action)
        val bounded = current.takeLast(100)
        vault.saveOfflineQueue(bounded)
        _pendingQueue.value = bounded
        _syncStatus.value = _syncStatus.value.copy(
            pendingCount = bounded.size,
            lastSyncSummary = "${bounded.size} action(s) queued for automatic sync"
        )
        if (networkManager.status.value.isOnline) {
            scope.launch { syncPendingQueue() }
        }
        return action
    }

    /**
     * Resolves an edit conflict between client queued timestamp and server updatedAt timestamp.
     * Returns true if the client mutation should be applied, false if server wins.
     */
    fun resolveConflict(
        entityPath: String,
        strategy: ConflictStrategy,
        clientTimestampMs: Long,
        serverTimestampMs: Long
    ): Boolean {
        val (clientWins, winnerLabel) = when (strategy) {
            ConflictStrategy.SERVER_WINS -> (serverTimestampMs == 0L) to if (serverTimestampMs == 0L) "CLIENT" else "SERVER"
            ConflictStrategy.CLIENT_LATEST_WINS -> {
                val win = clientTimestampMs >= serverTimestampMs
                win to if (win) "CLIENT" else "SERVER"
            }
            ConflictStrategy.MERGE_SETS -> true to "MERGED"
        }
        if (serverTimestampMs > 0L && (serverTimestampMs > clientTimestampMs || strategy == ConflictStrategy.MERGE_SETS)) {
            val record = ConflictResolutionRecord(
                id = "cfl_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                entityPath = entityPath.take(120),
                strategyApplied = strategy,
                winner = winnerLabel,
                clientTimestampMs = clientTimestampMs,
                serverTimestampMs = serverTimestampMs,
                resolvedAtMs = System.currentTimeMillis()
            )
            _conflictLogs.value = vault.appendConflictLog(record)
        }
        return clientWins
    }

    suspend fun syncPendingQueue(): Int = syncMutex.withLock {
        val uid = currentUidProvider()?.takeIf { it.isNotBlank() } ?: return@withLock 0
        val db = firestoreProvider() ?: return@withLock 0
        val queue = vault.getOfflineQueue()
        if (queue.isEmpty()) {
            _syncStatus.value = _syncStatus.value.copy(pendingCount = 0, isSyncing = false)
            return@withLock 0
        }
        if (!networkManager.status.value.isOnline) {
            _syncStatus.value = _syncStatus.value.copy(
                pendingCount = queue.size,
                isSyncing = false,
                lastSyncSummary = "Waiting for network (${queue.size} queued)"
            )
            return@withLock 0
        }

        _syncStatus.value = _syncStatus.value.copy(isSyncing = true, lastSyncSummary = "Syncing ${queue.size} item(s)...")
        var syncedCount = 0
        val remaining = mutableListOf<PendingSyncAction>()

        for (action in queue) {
            if (action.userId != uid) {
                // Keep actions scoped strictly to their creator UID or drop stale mismatched items
                continue
            }
            val result = NetworkRecoveryManager.retryWithExponentialBackoff(maxAttempts = 2) {
                executeQueuedAction(db, uid, action)
            }
            if (result.isSuccess) {
                syncedCount++
            } else {
                val err = result.exceptionOrNull()
                if (err != null) {
                    errorReporter.reportNonFatal("OfflineSync:${action.type}", err, showBanner = false)
                }
                if (action.retryCount < 4) {
                    remaining.add(action.copy(retryCount = action.retryCount + 1))
                }
            }
        }

        val now = System.currentTimeMillis()
        vault.saveOfflineQueue(remaining)
        vault.savePreservedState { it.copy(lastSyncAtMs = if (syncedCount > 0) now else it.lastSyncAtMs) }
        _pendingQueue.value = remaining
        _syncStatus.value = SyncStatusSnapshot(
            pendingCount = remaining.size,
            isSyncing = false,
            lastSyncedAtMs = if (syncedCount > 0) now else _syncStatus.value.lastSyncedAtMs,
            lastSyncSummary = when {
                remaining.isEmpty() && syncedCount > 0 -> "Synced $syncedCount queued item(s)"
                remaining.isNotEmpty() -> "${remaining.size} item(s) still awaiting retry"
                else -> "Up to date"
            }
        )
        syncedCount
    }

    private suspend fun executeQueuedAction(db: FirebaseFirestore, uid: String, action: PendingSyncAction) {
        when (action.type) {
            SyncActionType.MARK_NOTIFICATION_READ -> {
                val notifId = action.payloadJson["notificationId"].orEmpty()
                if (notifId.isBlank()) return
                val ref = db.collection("users").document(uid).collection("notifications").document(notifId)
                val snap = ref.get().await()
                if (snap.exists()) {
                    ref.update("isRead", true).await()
                }
            }

            SyncActionType.TOGGLE_SAVE_VIDEO -> {
                val videoId = action.payloadJson["videoId"].orEmpty()
                val desiredSaved = action.payloadJson["saved"]?.toBooleanStrictOrNull() ?: true
                if (videoId.isBlank()) return
                val userRef = db.collection("users").document(uid)
                val snap = userRef.get().await()
                val serverTs = snap.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                resolveConflict("users/$uid/savedVideoIds", ConflictStrategy.MERGE_SETS, action.clientTimestampMs, serverTs)
                val existingList = (snap.get("savedVideoIds") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                val merged = if (desiredSaved) {
                    (listOf(videoId) + existingList).distinct().take(100)
                } else {
                    existingList.filterNot { it == videoId }
                }
                userRef.update(
                    mapOf(
                        "savedVideoIds" to merged,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            SyncActionType.ADD_SEARCH_HISTORY -> {
                val query = action.payloadJson["query"].orEmpty()
                if (query.isBlank()) return
                val userRef = db.collection("users").document(uid)
                val snap = userRef.get().await()
                val serverTs = snap.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                resolveConflict("users/$uid/recentSearches", ConflictStrategy.MERGE_SETS, action.clientTimestampMs, serverTs)
                val existingList = (snap.get("recentSearches") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                val merged = (listOf(query) + existingList.filterNot { it.equals(query, ignoreCase = true) }).take(15)
                userRef.update(
                    mapOf(
                        "recentSearches" to merged,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            SyncActionType.UPDATE_PROFILE_BIO -> {
                val bio = action.payloadJson["bio"].orEmpty().take(300)
                val userRef = db.collection("users").document(uid)
                val snap = userRef.get().await()
                val serverTs = snap.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                val applyClient = resolveConflict(
                    entityPath = "users/$uid/bio",
                    strategy = action.conflictStrategy,
                    clientTimestampMs = action.clientTimestampMs,
                    serverTimestampMs = serverTs
                )
                if (applyClient) {
                    userRef.update(
                        mapOf(
                            "bio" to bio,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            SyncActionType.SUBMIT_SUPPORT_TICKET -> {
                val subject = action.payloadJson["subject"].orEmpty().take(120)
                val message = action.payloadJson["message"].orEmpty().take(1000)
                val category = action.payloadJson["category"].orEmpty().ifBlank { "support" }
                val userName = action.payloadJson["userName"].orEmpty().ifBlank { "VIEW1ON User" }
                if (subject.length < 2 || message.length < 2) return
                val ticketRef = db.collection("supportTickets").document(action.id)
                val existing: DocumentSnapshot = ticketRef.get().await()
                if (!existing.exists()) {
                    ticketRef.set(
                        mapOf(
                            "userId" to uid,
                            "userName" to userName.take(80),
                            "ticketCategory" to category,
                            "subject" to subject,
                            "message" to message,
                            "status" to "open",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
        }
    }
}
