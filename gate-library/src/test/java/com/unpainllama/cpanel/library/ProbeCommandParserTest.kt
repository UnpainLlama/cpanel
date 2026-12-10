package com.unpainllama.cpanel.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeCommandParserTest {
    private fun parse(
        action: String? = ProbeContract.ACTION_TURN_OFF,
        protocolVersion: Int = ProbeContract.PROTOCOL_VERSION,
        commandId: String? = "command-1",
        queryId: String? = null,
        panelInstanceId: String? = "panel-installation-1",
        recoveryReceiptId: String? = null,
        recoveryReceiptWasProvided: Boolean = false,
        explicitComponentMatches: Boolean = true
    ) = ProbeCommandParser.parse(
        action = action,
        protocolVersion = protocolVersion,
        commandId = commandId,
        queryId = queryId,
        panelInstanceId = panelInstanceId,
        recoveryReceiptId = recoveryReceiptId,
        recoveryReceiptWasProvided = recoveryReceiptWasProvided,
        explicitComponentMatches = explicitComponentMatches
    )

    @Test
    fun acceptsTurnOffWithRequiredEnvelope() {
        val result = parse()
        assertTrue(result is ProbeParseResult.Accepted)
        val command = (result as ProbeParseResult.Accepted).command
        assertEquals("command-1", command.correlationId)
        assertEquals("panel-installation-1", command.panelInstanceId)
    }

    @Test
    fun acceptsReportStateWithOptionalReceipt() {
        val result = parse(
            action = ProbeContract.ACTION_REPORT_STATE,
            commandId = null,
            queryId = "query-1",
            recoveryReceiptId = "recovery-1",
            recoveryReceiptWasProvided = true
        )
        assertTrue(result is ProbeParseResult.Accepted)
        val command = (result as ProbeParseResult.Accepted).command
        assertEquals("query-1", command.correlationId)
        assertTrue(command is ProbeCommand.ReportState)
        assertEquals("recovery-1", (command as ProbeCommand.ReportState).recoveryReceiptId)
    }

    @Test
    fun rejectsUnknownAction() {
        val result = parse(action = "com.example.UNKNOWN")
        assertEquals("UNKNOWN_ACTION", (result as ProbeParseResult.Rejected).reason)
    }

    @Test
    fun rejectsUnsupportedProtocolVersion() {
        val result = parse(protocolVersion = 99)
        assertEquals("UNSUPPORTED_PROTOCOL", (result as ProbeParseResult.Rejected).reason)
    }

    @Test
    fun rejectsMissingRequiredCommandId() {
        val result = parse(commandId = " ")
        assertEquals("INVALID_PAYLOAD", (result as ProbeParseResult.Rejected).reason)
    }

    @Test
    fun rejectsBlankReceiptWhenReceiptExtraWasPresent() {
        val result = parse(
            action = ProbeContract.ACTION_REPORT_STATE,
            commandId = null,
            queryId = "query-1",
            recoveryReceiptId = " ",
            recoveryReceiptWasProvided = true
        )
        assertEquals("INVALID_PAYLOAD", (result as ProbeParseResult.Rejected).reason)
    }

    @Test
    fun rejectsNonExplicitTarget() {
        val result = parse(explicitComponentMatches = false)
        assertEquals("INVALID_PAYLOAD", (result as ProbeParseResult.Rejected).reason)
    }
}
