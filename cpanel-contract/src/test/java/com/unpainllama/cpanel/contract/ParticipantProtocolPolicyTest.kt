package com.unpainllama.cpanel.contract

import org.junit.Assert.assertEquals
import org.junit.Test

class ParticipantProtocolPolicyTest {
    @Test
    fun authorityUsesRequiredPrecedence() {
        assertEquals(
            "NOT_ESTABLISHED",
            ParticipantProtocolPolicy.authority("UNAVAILABLE", false, false)
        )
        assertEquals(
            "NOT_ESTABLISHED",
            ParticipantProtocolPolicy.authority("UNSUPPORTED_SCHEMA", true, true)
        )
        assertEquals(
            "ORDERING_UNCONFIRMED",
            ParticipantProtocolPolicy.authority("AVAILABLE", false, false)
        )
        assertEquals(
            "PROVISIONAL",
            ParticipantProtocolPolicy.authority("AVAILABLE", true, false)
        )
        assertEquals(
            "AUTHORITATIVE",
            ParticipantProtocolPolicy.authority("AVAILABLE", true, true)
        )
    }

    @Test
    fun readableNonAuthoritativeStateIsNeverConfirmed() {
        assertEquals(
            "LAST_REPORTED_OFF",
            ParticipantProtocolPolicy.primaryStatus(
                storageResult = "AVAILABLE",
                authority = "PROVISIONAL",
                unfamiliarInstallation = false,
                transitionType = "NONE",
                persistenceResult = "NOT_ATTEMPTED",
                offCallbackPending = false,
                restorePending = false,
                cleanupPending = false,
                persistedState = "OFF"
            )
        )
    }

    @Test
    fun operationAndPendingStatusesPrecedeLastReported() {
        assertEquals(
            "OFF_NOT_CONFIRMED",
            ParticipantProtocolPolicy.primaryStatus(
                "AVAILABLE", "AUTHORITATIVE", false, "TURN_OFF", "FAILED",
                false, false, false, "NORMAL"
            )
        )
        assertEquals(
            "OFF_CALLBACK_INCOMPLETE",
            ParticipantProtocolPolicy.primaryStatus(
                "AVAILABLE", "AUTHORITATIVE", false, "TURN_OFF", "SUCCEEDED",
                true, false, false, "OFF"
            )
        )
        assertEquals(
            "RESTORATION_INCOMPLETE",
            ParticipantProtocolPolicy.primaryStatus(
                "AVAILABLE", "AUTHORITATIVE", false, "RESTORE", "SUCCEEDED",
                false, true, false, "NORMAL"
            )
        )
    }
}
