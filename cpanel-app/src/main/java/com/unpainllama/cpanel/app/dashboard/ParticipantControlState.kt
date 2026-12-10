package com.unpainllama.cpanel.app.dashboard

import org.json.JSONObject
import com.unpainllama.cpanel.contract.ParticipantProtocolPolicy

data class ParticipantControlState(
    val primaryStatus: String = "NEVER_REPORTED",
    val persistedState: String? = null,
    val authority: String = "NOT_ESTABLISHED",
    val reachability: String = "NEVER_REPORTED",
    val detail: String? = null,
    val isBusy: Boolean = false,
    val hasValidResponse: Boolean = false,
    val hasProtocolResponse: Boolean = false,
    val installationId: String? = null,
    val stateRevision: Long? = null,
    val acknowledgedAt: Long? = null
)

object ParticipantControlStateMapper {
    fun fromResponse(
        response: JSONObject,
        expectedPackage: String,
        previous: ParticipantControlState?,
        unfamiliarInstallation: Boolean
    ): ParticipantControlState? {
        if (response.optInt("protocol_version", -1) != 1) return null
        if (response.optString("app_package") != expectedPackage) return null
        val responseKind = response.optString("response_kind")
        if (responseKind == "COMMAND_REJECTION" || responseKind == "QUERY_REJECTION") {
            return ParticipantControlState(
                primaryStatus = previous?.takeIf { it.hasValidResponse }?.primaryStatus
                    ?: "NO_STATE_REPORT",
                persistedState = previous?.persistedState,
                authority = previous?.authority ?: "NOT_ESTABLISHED",
                reachability = "REACHABLE",
                detail = "Request rejected: " + response.optString("rejection_reason"),
                isBusy = false,
                hasValidResponse = previous?.hasValidResponse ?: false,
                hasProtocolResponse = true,
                installationId = previous?.installationId,
                stateRevision = previous?.stateRevision,
                acknowledgedAt = previous?.acknowledgedAt
            )
        }
        if (responseKind !in setOf("COMMAND_ACK", "STATE_REPORT", "UNSOLICITED_STATE")) {
            return null
        }

        val storage = response.optString("storage_result")
        val authority = ParticipantProtocolPolicy.authority(
            storageResult = storage,
            journalAligned = if (response.isNull("journal_aligned")) null
                else response.optBoolean("journal_aligned"),
            ackSequenceDurable = response.optBoolean("ack_sequence_durable")
        )
        val state = response.optString("persisted_state").takeIf {
            it == "NORMAL" || it == "OFF"
        }
        val transition = response.optString("transition_type")
        val persistence = response.optString("persistence_result")
        val offPending = !response.isNull("off_callback_pending") &&
            response.optBoolean("off_callback_pending")
        val cleanupPending = !response.isNull("cleanup_pending") &&
            response.optBoolean("cleanup_pending")
        val restorePending = !response.isNull("restore_pending") &&
            response.optBoolean("restore_pending")
        val primary = ParticipantProtocolPolicy.primaryStatus(
            storageResult = storage,
            authority = authority,
            unfamiliarInstallation = unfamiliarInstallation,
            transitionType = transition,
            persistenceResult = persistence,
            offCallbackPending = offPending,
            restorePending = restorePending,
            cleanupPending = cleanupPending,
            persistedState = state
        )

        return ParticipantControlState(
            primaryStatus = primary,
            persistedState = state,
            authority = authority,
            reachability = "REACHABLE",
            detail = buildList {
                if (persistence == "FAILED") add("State persistence failed.")
                if (offPending) add("OFF callback remains pending.")
                if (cleanupPending) add("Library cleanup remains pending.")
                if (restorePending) add("Restore callback remains pending.")
                if (!response.isNull("recovery_severity")) {
                    add("Recovery: " + response.optString("recovery_severity") + ".")
                }
                if (response.optString("receipt_result") == "WRITE_FAILED") {
                    add("Recovery receipt could not be saved.")
                }
            }.takeIf { it.isNotEmpty() }?.joinToString(" "),
            isBusy = false,
            hasValidResponse = true,
            hasProtocolResponse = true,
            installationId = response.optString("installation_id").takeIf {
                !response.isNull("installation_id") && it != "null"
            } ?: previous?.installationId,
            stateRevision = if (response.isNull("state_revision")) previous?.stateRevision
                else response.optLong("state_revision"),
            acknowledgedAt = if (response.isNull("acknowledged_at")) previous?.acknowledgedAt
                else response.optLong("acknowledged_at")
        )
    }

    fun noResponse(previous: ParticipantControlState?): ParticipantControlState =
        (previous ?: ParticipantControlState()).copy(
            primaryStatus = when {
                previous != null && previous.hasValidResponse && previous.persistedState != null ->
                    "LAST_REPORTED_" + previous.persistedState
                previous != null && previous.hasProtocolResponse -> previous.primaryStatus
                else -> "NEVER_REPORTED"
            },
            reachability = if (previous?.hasProtocolResponse == true) "NO_RESPONSE" else "NEVER_REPORTED",
            isBusy = false
        )
}
