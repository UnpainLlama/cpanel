package com.unpainllama.cpanel.shared

import java.util.concurrent.atomic.AtomicBoolean

object CpanelProtocol {
    const val CONTROL_PERMISSION = "com.unpainllama.cpanel.permission.CONTROL"

    const val ACTION_TURN_OFF = "com.unpainllama.cpanel.action.TURN_OFF"
    const val ACTION_REPORT_STATE = "com.unpainllama.cpanel.action.REPORT_STATE"
    const val ACTION_PROTOCOL_RESPONSE = "com.unpainllama.cpanel.action.PROTOCOL_RESPONSE"

    const val PROTOCOL_VERSION = 1
    const val LIBRARY_VERSION = "0.2.0"

    const val EXTRA_PROTOCOL_VERSION = "protocol_version"
    const val EXTRA_COMMAND_ID = "command_id"
    const val EXTRA_QUERY_ID = "query_id"
    const val EXTRA_PANEL_INSTANCE_ID = "panel_instance_id"
    const val EXTRA_RECOVERY_RECEIPT_ID = "recovery_receipt_id"
    const val EXTRA_PROTOCOL_RESPONSE_JSON = "protocol_response_json"

    const val PANEL_PACKAGE = "com.unpainllama.cpanel.app"
    const val PANEL_RESPONSE_COMPONENT =
        "com.unpainllama.cpanel.app.protocol.PanelProtocolResponseReceiver"
    const val COMMAND_RECEIVER_COMPONENT =
        "com.unpainllama.cpanel.shared.CpanelCommandReceiver"
}

enum class PersistedState { NORMAL, OFF, UNKNOWN }
enum class StorageResult { AVAILABLE, UNAVAILABLE, UNSUPPORTED_SCHEMA }
enum class CleanupResult { NOT_REQUIRED, COMPLETE, INCOMPLETE }

enum class PendingIntentKind {
    BROADCAST,
    SERVICE,
    ACTIVITY,
    FOREGROUND_SERVICE
}

data class AlarmIdentity(
    val key: String,
    val pendingIntentKind: PendingIntentKind,
    val requestCode: Int,
    val action: String?,
    val dataUri: String?,
    val mimeType: String?,
    val intentIdentifier: String?,
    val packageName: String?,
    val componentName: String?,
    val categories: Set<String>
)

enum class AlarmRegistrationResult {
    GATE_CLOSED,
    SCHEDULED,
    IDENTITY_NOT_DECLARED,
    INVENTORY_UNAVAILABLE,
    REGISTRY_WRITE_FAILED,
    REGISTRY_REBUILD_PENDING,
    REGISTRY_UNSUPPORTED,
    PLATFORM_SCHEDULING_FAILED
}

data class GateSnapshot(
    val executionGateClosed: Boolean,
    val persistedState: PersistedState,
    val storageResult: StorageResult,
    val initialized: Boolean
)

interface GateCallbacks {
    fun declaredAlarmInventory(): Set<AlarmIdentity>
    suspend fun onTurnedOff()
    suspend fun onRestored()
}

data class TurnOffResult(
    val commandResult: String,
    val persistenceResult: String,
    val callbackResult: String,
    val cleanupResult: CleanupResult,
    val snapshot: GateSnapshot,
    val protocolResponseJson: String
)

data class RestoreResult(
    val persistenceResult: String,
    val callbackResult: String,
    val snapshot: GateSnapshot,
    val protocolResponseJson: String
)

data class StateReport(
    val snapshot: GateSnapshot,
    val protocolResponseJson: String
)

/**
 * A one-use capability produced only by GateLaunchValidator.
 * The constructor is internal so app code cannot manufacture a restore token.
 */
class ValidatedUserLaunch internal constructor() {
    private val consumed = AtomicBoolean(false)

    internal fun consume(): Boolean = consumed.compareAndSet(false, true)
}


/**
 * Public API contract for a participating app. CpanelGate is the process-wide
 * implementation; apps should depend on this interface rather than storage.
 */
interface BackgroundGate {
    fun isOff(): Boolean
    fun snapshot(): GateSnapshot
    fun isInitialized(): Boolean

    suspend fun turnOff(commandId: String): TurnOffResult
    suspend fun restore(validatedLaunch: ValidatedUserLaunch): RestoreResult
    suspend fun retryPendingCleanup(): CleanupResult
    suspend fun reportState(
        queryId: String,
        panelInstanceId: String,
        recoveryReceiptId: String? = null
    ): StateReport
}
