package com.unpainllama.cpanel.contract

/**
 * Pure display policy. Reachability is tracked separately by CPANEL and never
 * upgrades protocol authority or a Last reported value into a confirmed state.
 */
object ParticipantProtocolPolicy {
    fun authority(
        storageResult: String,
        journalAligned: Boolean?,
        ackSequenceDurable: Boolean
    ): String = when {
        storageResult == "UNAVAILABLE" || storageResult == "UNSUPPORTED_SCHEMA" ->
            "NOT_ESTABLISHED"
        journalAligned != true -> "ORDERING_UNCONFIRMED"
        !ackSequenceDurable -> "PROVISIONAL"
        else -> "AUTHORITATIVE"
    }

    fun primaryStatus(
        storageResult: String,
        authority: String,
        unfamiliarInstallation: Boolean,
        transitionType: String,
        persistenceResult: String,
        offCallbackPending: Boolean,
        restorePending: Boolean,
        cleanupPending: Boolean,
        persistedState: String?
    ): String = when {
        storageResult == "UNSUPPORTED_SCHEMA" -> "UNSUPPORTED_SCHEMA"
        storageResult == "UNAVAILABLE" -> "STATE_UNAVAILABLE"
        authority == "ORDERING_UNCONFIRMED" -> "IDENTITY_CHANGED_ORDERING_UNCONFIRMED"
        unfamiliarInstallation -> "UNFAMILIAR_INSTALLATION_ID"
        transitionType == "TURN_OFF" && persistenceResult == "FAILED" -> "OFF_NOT_CONFIRMED"
        transitionType == "RESTORE" && persistenceResult == "FAILED" -> "RESTORE_NOT_CONFIRMED"
        offCallbackPending -> "OFF_CALLBACK_INCOMPLETE"
        restorePending -> "RESTORATION_INCOMPLETE"
        cleanupPending -> "CLEANUP_INCOMPLETE"
        authority != "AUTHORITATIVE" && persistedState != null -> "LAST_REPORTED_" + persistedState
        authority == "AUTHORITATIVE" && persistedState != null -> "CONFIRMED_" + persistedState
        else -> "STATE_UNAVAILABLE"
    }
}
