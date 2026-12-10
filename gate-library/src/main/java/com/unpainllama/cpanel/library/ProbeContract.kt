package com.unpainllama.cpanel.library

/**
 * Transport constants selected for this prototype.
 *
 * Section 4 defines the command fields and semantics. These Android action and
 * permission names are package-level implementation choices, not new protocol enums.
 */
object ProbeContract {
    const val CONTROL_PERMISSION = "com.unpainllama.cpanel.permission.CONTROL"

    const val ACTION_TURN_OFF = "com.unpainllama.cpanel.action.TURN_OFF"
    const val ACTION_REPORT_STATE = "com.unpainllama.cpanel.action.REPORT_STATE"

    const val PROTOCOL_VERSION = 1

    const val EXTRA_PROTOCOL_VERSION = "protocol_version"
    const val EXTRA_COMMAND_ID = "command_id"
    const val EXTRA_QUERY_ID = "query_id"
    const val EXTRA_PANEL_INSTANCE_ID = "panel_instance_id"
    const val EXTRA_RECOVERY_RECEIPT_ID = "recovery_receipt_id"
}

sealed interface ProbeCommand {
    val correlationId: String
    val panelInstanceId: String

    data class TurnOff(
        override val correlationId: String,
        override val panelInstanceId: String
    ) : ProbeCommand

    data class ReportState(
        override val correlationId: String,
        override val panelInstanceId: String,
        val recoveryReceiptId: String?
    ) : ProbeCommand
}

sealed interface ProbeParseResult {
    data class Accepted(val command: ProbeCommand) : ProbeParseResult
    data class Rejected(val reason: String) : ProbeParseResult
}

/**
 * Pure envelope validation so the field requirements can be tested without
 * Android framework or device dependencies.
 */
object ProbeCommandParser {
    fun parse(
        action: String?,
        protocolVersion: Int,
        commandId: String?,
        queryId: String?,
        panelInstanceId: String?,
        recoveryReceiptId: String?,
        recoveryReceiptWasProvided: Boolean,
        explicitComponentMatches: Boolean
    ): ProbeParseResult {
        if (action != ProbeContract.ACTION_TURN_OFF &&
            action != ProbeContract.ACTION_REPORT_STATE
        ) {
            return ProbeParseResult.Rejected("UNKNOWN_ACTION")
        }

        if (!explicitComponentMatches) {
            return ProbeParseResult.Rejected("INVALID_PAYLOAD")
        }

        if (protocolVersion != ProbeContract.PROTOCOL_VERSION) {
            return ProbeParseResult.Rejected("UNSUPPORTED_PROTOCOL")
        }

        if (panelInstanceId.isNullOrBlank()) {
            return ProbeParseResult.Rejected("INVALID_PAYLOAD")
        }

        return when (action) {
            ProbeContract.ACTION_TURN_OFF -> {
                if (commandId.isNullOrBlank()) {
                    ProbeParseResult.Rejected("INVALID_PAYLOAD")
                } else {
                    ProbeParseResult.Accepted(
                        ProbeCommand.TurnOff(
                            correlationId = commandId,
                            panelInstanceId = panelInstanceId
                        )
                    )
                }
            }

            ProbeContract.ACTION_REPORT_STATE -> {
                if (queryId.isNullOrBlank() ||
                    (recoveryReceiptWasProvided && recoveryReceiptId.isNullOrBlank())
                ) {
                    ProbeParseResult.Rejected("INVALID_PAYLOAD")
                } else {
                    ProbeParseResult.Accepted(
                        ProbeCommand.ReportState(
                            correlationId = queryId,
                            panelInstanceId = panelInstanceId,
                            recoveryReceiptId = recoveryReceiptId
                        )
                    )
                }
            }

            else -> ProbeParseResult.Rejected("UNKNOWN_ACTION")
        }
    }
}
