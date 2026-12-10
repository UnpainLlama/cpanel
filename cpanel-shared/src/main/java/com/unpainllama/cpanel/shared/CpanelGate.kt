package com.unpainllama.cpanel.shared

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Process-wide gate owned by cpanel-shared. The persisted state is only NORMAL
 * or OFF; runtime closure is a separate fail-closed enforcement latch.
 */
object CpanelGate : BackgroundGate {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val activities = CopyOnWriteArraySet<android.app.Activity>()
    private val callbackRunner = GateCallbackRunner()
    private val transitionMutex = Mutex()
    private val callbackMutex = Mutex()

    @Volatile private var store: GateRecordStore? = null
    @Volatile private var runtimeGateClosed = true
    @Volatile private var storePackageName: String? = null
    @Volatile private var initializationError: String? = null

    internal fun initialize(context: Context) {
        try {
            val newStore = GateRecordStore(context)
            val stored = newStore.initialize()
            store = newStore
            initializationError = newStore.lastFailure
            runtimeGateClosed = stored.storageResult != StorageResult.AVAILABLE ||
                stored.record?.state != PersistedState.NORMAL
            if (initializationError != null) {
                Log.e(TAG, "Gate storage initialized with a failure: $initializationError")
            }
        } catch (error: Exception) {
            // Initialization uncertainty is a closed gate, never an app crash
            // that allows foreground/background code to proceed unchecked.
            initializationError = error.javaClass.simpleName + ": " +
                (error.message ?: "No exception message")
            Log.e(TAG, "Gate storage initialization failed", error)
            store = null
            runtimeGateClosed = true
        }
    }

    internal fun diagnosticDetails(): String {
        val current = snapshot()
        val failure = initializationError ?: store?.lastFailure
        return buildString {
            append("persistedState=").append(current.persistedState)
            append("; storageResult=").append(current.storageResult)
            append("; executionGateClosed=").append(current.executionGateClosed)
            append("; initialized=").append(current.initialized)
            append("; storageDiagnostic=").append(failure ?: "none")
            append("; callbackDiagnostic=").append(callbackRunner.lastFailure ?: "none")
        }
    }

    internal fun setPackageName(packageName: String) {
        storePackageName = packageName
    }

    internal fun registerCallbacks(value: GateCallbacks) {
        callbackRunner.register(value)
        // Registration is deliberately separate from attachBaseContext().
        // It may trigger retries, but never blocks ordinary app startup.
        scope.launch { retryPendingCallbacks() }
    }

    /**
     * Called by library-owned adapters only after callback registration.
     * Inventory lookup is never part of synchronous gate initialization.
     */
    internal suspend fun declaredAlarmInventory(): Set<AlarmIdentity>? =
        callbackRunner.declaredAlarmInventory()

    override fun isOff(): Boolean = runtimeGateClosed

    override fun snapshot(): GateSnapshot {
        val stored = store?.snapshot()
        if (stored == null) {
            return GateSnapshot(
                executionGateClosed = true,
                persistedState = PersistedState.UNKNOWN,
                storageResult = StorageResult.UNAVAILABLE,
                initialized = false
            )
        }
        return GateSnapshot(
            executionGateClosed = runtimeGateClosed,
            persistedState = stored.record?.state ?: PersistedState.UNKNOWN,
            storageResult = stored.storageResult,
            initialized = stored.initialized
        )
    }

    override fun isInitialized(): Boolean = store?.snapshot()?.initialized == true

    override suspend fun turnOff(commandId: String): TurnOffResult =
        transitionMutex.withLock {
            turnOffLocked(commandId)
        }

    private suspend fun turnOffLocked(commandId: String): TurnOffResult {
        require(commandId.isNotBlank()) { "commandId must not be blank" }
        runtimeGateClosed = true

        val stateStore = store
        if (stateStore == null) {
            // Best-effort app-side stop still runs while fail-closed storage
            // recovery is unavailable. No durable OFF claim is made.
            val callbackResult = callbackMutex.withLock {
                callbackRunner.onTurnedOff()
            }
            closeTrackedActivities()
            val response = buildResponse(
                responseKind = "COMMAND_ACK",
                commandId = commandId,
                queryId = null,
                transitionType = "TURN_OFF",
                commandResult = "FAILED",
                persistenceResult = "FAILED",
                callbackResult = callbackResult,
                cleanupResult = "NOT_REQUIRED",
                ackSequence = null,
                ackDurable = false,
                receiptResult = null
            )
            return TurnOffResult(
                "FAILED", "FAILED", callbackResult, CleanupResult.NOT_REQUIRED,
                snapshot(), response.toString()
            )
        }

        val before = stateStore.snapshot().record
        val alreadyOff = before?.state == PersistedState.OFF

        // Make the initial write attempt first. If it fails, the app callback
        // and the bounded read/write retry below run concurrently as required
        // by Section 4.15.
        val initialPersistenceSucceeded = if (alreadyOff) {
            true
        } else {
            withTimeoutOrNull(500L) {
                withContext(Dispatchers.IO) {
                    stateStore.updateGate { record ->
                        record.copy(
                            state = PersistedState.OFF,
                            stateRevision = record.stateRevision + 1L,
                            lastTransitionId = commandId,
                            lastStateChangeAt = System.currentTimeMillis(),
                            offCallbackPending = true
                        )
                    }
                }
            } ?: false
        }

        val (persistenceSucceeded, callbackResult) = callbackMutex.withLock {
            coroutineScope {
                val persistence = async {
                    if (initialPersistenceSucceeded) {
                        true
                    } else {
                        retryOffPersistence(stateStore, commandId)
                    }
                }
                val callbackRequired = !alreadyOff || before?.offCallbackPending == true
                val callback = async {
                    if (callbackRequired) callbackRunner.onTurnedOff()
                    else "NOT_REQUIRED"
                }

                val persisted = persistence.await()
                val callbackOutcome = callback.await()

                // The callback may complete before the retry write establishes
                // the durable OFF record. Clear the pending flag only after
                // both conditions are true and the clear itself is durable.
                if (persisted && callbackOutcome == "COMPLETE") {
                    withContext(Dispatchers.IO) {
                        stateStore.updateGate {
                            if (it.offCallbackPending) it.copy(offCallbackPending = false) else it
                        }
                    }
                }
                persisted to callbackOutcome
            }
        }

        closeTrackedActivities()
        val ackSequence = withContext(Dispatchers.IO) { stateStore.reserveAckSequence() }
        val resultSnapshot = stateStore.snapshot()
        val commandResult = if (
            persistenceSucceeded && resultSnapshot.record?.state == PersistedState.OFF
        ) "SUCCEEDED" else "FAILED"

        val response = buildResponse(
            responseKind = "COMMAND_ACK",
            commandId = commandId,
            queryId = null,
            transitionType = "TURN_OFF",
            commandResult = commandResult,
            persistenceResult = if (persistenceSucceeded) "SUCCEEDED" else "FAILED",
            callbackResult = callbackResult,
            cleanupResult = "NOT_REQUIRED",
            ackSequence = ackSequence,
            ackDurable = ackSequence != null,
            receiptResult = null
        )

        return TurnOffResult(
            commandResult = commandResult,
            persistenceResult = if (persistenceSucceeded) "SUCCEEDED" else "FAILED",
            callbackResult = callbackResult,
            cleanupResult = CleanupResult.NOT_REQUIRED,
            snapshot = snapshot(),
            protocolResponseJson = response.toString()
        )
    }

    private suspend fun retryOffPersistence(
        stateStore: GateRecordStore,
        commandId: String
    ): Boolean {
        // The retry cycle is read-then-write at the defined elapsed targets.
        // Each bounded attempt refreshes the durable view before writing.
        val retryStart = System.nanoTime()
        for (targetMillis in listOf(100L, 500L, 2_000L)) {
            val elapsed = (System.nanoTime() - retryStart) / 1_000_000L
            val waitFor = targetMillis - elapsed
            if (waitFor > 0L) delay(waitFor)
            val retrySucceeded = withTimeoutOrNull(250L) {
                withContext(Dispatchers.IO) {
                    val refreshed = stateStore.initialize()
                    val record = refreshed.record
                    if (refreshed.storageResult != StorageResult.AVAILABLE || record == null) {
                        false
                    } else if (record.state == PersistedState.OFF) {
                        true
                    } else {
                        stateStore.updateGate {
                            it.copy(
                                state = PersistedState.OFF,
                                stateRevision = it.stateRevision + 1L,
                                lastTransitionId = commandId,
                                lastStateChangeAt = System.currentTimeMillis(),
                                offCallbackPending = true
                            )
                        }
                    }
                }
            } ?: false
            if (retrySucceeded) return true
        }
        return stateStore.snapshot().record?.state == PersistedState.OFF
    }

    override suspend fun reportState(
        queryId: String,
        panelInstanceId: String,
        recoveryReceiptId: String?
    ): StateReport {
        require(queryId.isNotBlank()) { "queryId must not be blank" }
        require(panelInstanceId.isNotBlank()) { "panelInstanceId must not be blank" }
        require(recoveryReceiptId == null || recoveryReceiptId.isNotBlank()) {
            "recoveryReceiptId must not be blank"
        }

        val stateStore = store
        if (stateStore == null) {
            val response = buildResponse(
                responseKind = "STATE_REPORT",
                commandId = null,
                queryId = queryId,
                transitionType = "NONE",
                commandResult = null,
                persistenceResult = "NOT_ATTEMPTED",
                callbackResult = "NOT_REQUIRED",
                cleanupResult = "NOT_REQUIRED",
                ackSequence = null,
                ackDurable = false,
                receiptResult = if (recoveryReceiptId != null) "IGNORED" else null
            )
            return StateReport(snapshot(), response.toString())
        }

        val receiptResult = withContext(Dispatchers.IO) {
            stateStore.expireRecoveryEventIfRequired()
            stateStore.bindPanelAndProcessReceipt(panelInstanceId, recoveryReceiptId)
        }
        val ackSequence = withContext(Dispatchers.IO) { stateStore.reserveAckSequence() }
        val response = buildResponse(
            responseKind = "STATE_REPORT",
            commandId = null,
            queryId = queryId,
            transitionType = "NONE",
            commandResult = null,
            persistenceResult = "NOT_ATTEMPTED",
            callbackResult = "NOT_REQUIRED",
            cleanupResult = "NOT_REQUIRED",
            ackSequence = ackSequence,
            ackDurable = ackSequence != null,
            receiptResult = if (recoveryReceiptId != null) receiptResult?.name else null
        )
        return StateReport(snapshot(), response.toString())
    }

    override suspend fun restore(validatedLaunch: ValidatedUserLaunch): RestoreResult =
        transitionMutex.withLock {
            restoreLocked(validatedLaunch)
        }

    private suspend fun restoreLocked(validatedLaunch: ValidatedUserLaunch): RestoreResult {
        if (!validatedLaunch.consume()) return restoreFailure("NOT_ATTEMPTED")
        val stateStore = store ?: return restoreFailure("FAILED")
        val current = stateStore.snapshot()
        val record = current.record ?: return restoreFailure("FAILED")
        if (current.storageResult != StorageResult.AVAILABLE ||
            record.state != PersistedState.OFF
        ) return restoreFailure("NOT_ATTEMPTED")

        val transitionId = UUID.randomUUID().toString()
        val persisted = withContext(Dispatchers.IO) {
            stateStore.updateGate {
                it.copy(
                    state = PersistedState.NORMAL,
                    stateRevision = it.stateRevision + 1L,
                    lastTransitionId = transitionId,
                    lastStateChangeAt = System.currentTimeMillis(),
                    restorePending = true
                )
            }
        }
        if (!persisted) return restoreFailure("FAILED")

        // Open only after the NORMAL write is durable. Hold the callback lock
        // through its pending-flag write so a startup retry cannot execute the
        // same app callback twice between completion and flag clearing.
        runtimeGateClosed = false
        val callbackResult = callbackMutex.withLock {
            val outcome = callbackRunner.onRestored()
            if (outcome == "COMPLETE") {
                withContext(Dispatchers.IO) {
                    stateStore.updateGate {
                        if (it.restorePending) it.copy(restorePending = false) else it
                    }
                }
            }
            outcome
        }

        val ackSequence = withContext(Dispatchers.IO) { stateStore.reserveAckSequence() }
        val response = buildResponse(
            responseKind = "UNSOLICITED_STATE",
            commandId = null,
            queryId = null,
            transitionType = "RESTORE",
            commandResult = null,
            persistenceResult = "SUCCEEDED",
            callbackResult = callbackResult,
            cleanupResult = "NOT_REQUIRED",
            ackSequence = ackSequence,
            ackDurable = ackSequence != null,
            receiptResult = null
        )
        return RestoreResult(
            persistenceResult = "SUCCEEDED",
            callbackResult = callbackResult,
            snapshot = snapshot(),
            protocolResponseJson = response.toString()
        )
    }

    override suspend fun retryPendingCleanup(): CleanupResult {
        val current = store?.snapshot()?.record ?: return CleanupResult.INCOMPLETE
        return if (current.cleanupPending) CleanupResult.INCOMPLETE else CleanupResult.NOT_REQUIRED
    }

    internal fun trackActivity(activity: android.app.Activity) {
        if (activity !is CpanelOffActivity) activities.add(activity)
    }

    internal fun untrackActivity(activity: android.app.Activity) {
        activities.remove(activity)
    }

    private fun closeTrackedActivities() {
        mainHandler.post {
            activities.toList().forEach { activity ->
                if (!activity.isFinishing && activity !is CpanelOffActivity) {
                    runCatching { activity.finishAndRemoveTask() }
                }
            }
            activities.clear()
        }
    }

    private suspend fun retryPendingCallbacks() {
        callbackMutex.withLock {
            val stateStore = store ?: return@withLock
            val record = stateStore.snapshot().record ?: return@withLock
            if (record.offCallbackPending && record.state == PersistedState.OFF) {
                val outcome = callbackRunner.onTurnedOff()
                if (outcome == "COMPLETE") {
                    withContext(Dispatchers.IO) {
                        stateStore.updateGate {
                            if (it.offCallbackPending) it.copy(offCallbackPending = false) else it
                        }
                    }
                }
            } else if (record.restorePending && record.state == PersistedState.NORMAL) {
                val outcome = callbackRunner.onRestored()
                if (outcome == "COMPLETE") {
                    withContext(Dispatchers.IO) {
                        stateStore.updateGate {
                            if (it.restorePending) it.copy(restorePending = false) else it
                        }
                    }
                }
            }
        }
    }

    private suspend fun restoreFailure(persistence: String): RestoreResult {
        val sequence = withContext(Dispatchers.IO) { store?.reserveAckSequence() }
        val response = buildResponse(
            responseKind = "UNSOLICITED_STATE",
            commandId = null,
            queryId = null,
            transitionType = "RESTORE",
            commandResult = null,
            persistenceResult = persistence,
            callbackResult = "NOT_REQUIRED",
            cleanupResult = "NOT_REQUIRED",
            ackSequence = sequence,
            ackDurable = sequence != null,
            receiptResult = null
        )
        return RestoreResult(persistence, "NOT_REQUIRED", snapshot(), response.toString())
    }

    private fun buildResponse(
        responseKind: String,
        commandId: String?,
        queryId: String?,
        transitionType: String,
        commandResult: String?,
        persistenceResult: String,
        callbackResult: String,
        cleanupResult: String,
        ackSequence: Long?,
        ackDurable: Boolean,
        receiptResult: String?
    ): JSONObject {
        val stored = store?.snapshot()
        val record = stored?.record
        fun nullableString(value: String?) = value ?: JSONObject.NULL
        fun nullableLong(value: Long?) = value ?: JSONObject.NULL
        val storage = stored?.storageResult ?: StorageResult.UNAVAILABLE
        return JSONObject()
            .put("protocol_version", CpanelProtocol.PROTOCOL_VERSION)
            .put("library_version", CpanelProtocol.LIBRARY_VERSION)
            .put("response_kind", responseKind)
            .put("app_package", storePackageName ?: "unknown")
            .put("command_id", nullableString(commandId))
            .put("query_id", nullableString(queryId))
            .put("command_result", nullableString(commandResult))
            .put("rejection_reason", JSONObject.NULL)
            .put("transition_type", transitionType)
            .put("persisted_state", record?.state?.name ?: "UNKNOWN")
            .put("storage_result", storage.name)
            .put(
                "journal_aligned",
                if (storage == StorageResult.AVAILABLE) stored?.journalAligned ?: false
                else JSONObject.NULL
            )
            .put("persistence_result", persistenceResult)
            .put("runtime_gate_closed", runtimeGateClosed)
            .put("callback_result", callbackResult)
            .put("cleanup_result", cleanupResult)
            .put("off_callback_pending", record?.offCallbackPending ?: JSONObject.NULL)
            .put("cleanup_pending", record?.cleanupPending ?: JSONObject.NULL)
            .put("restore_pending", record?.restorePending ?: JSONObject.NULL)
            .put("installation_id", nullableString(record?.installationId))
            .put("state_revision", nullableLong(record?.stateRevision))
            .put("ack_sequence", nullableLong(ackSequence))
            .put("ack_sequence_durable", ackDurable)
            .put("last_state_change_at", nullableLong(record?.lastStateChangeAt))
            .put("recovery_result", record?.recoveryResult ?: "NONE")
            .put("recovery_event_id", nullableString(record?.recoveryEventId))
            .put("recovery_severity", nullableString(record?.recoverySeverity))
            .put("receipt_result", nullableString(receiptResult))
            .put("panel_instance_id", nullableString(stored?.panelInstanceId))
            .put("acknowledged_at", System.currentTimeMillis())
    }
    private const val TAG = "CpanelGate"
}
