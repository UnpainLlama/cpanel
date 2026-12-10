package com.unpainllama.cpanel.library

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Exported only behind the same-signature CONTROL permission in the library
 * manifest. This probe validates and records transport only; it does not run
 * TURN_OFF/REPORT_STATE business logic or emit a protocol response.
 */
class ProtectedCommandReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val parsed = ProbeCommandParser.parse(
            action = action,
            protocolVersion = intent.getIntExtra(
                ProbeContract.EXTRA_PROTOCOL_VERSION,
                -1
            ),
            commandId = intent.getStringExtra(ProbeContract.EXTRA_COMMAND_ID),
            queryId = intent.getStringExtra(ProbeContract.EXTRA_QUERY_ID),
            panelInstanceId = intent.getStringExtra(ProbeContract.EXTRA_PANEL_INSTANCE_ID),
            recoveryReceiptId = intent.getStringExtra(ProbeContract.EXTRA_RECOVERY_RECEIPT_ID),
            recoveryReceiptWasProvided = intent.hasExtra(
                ProbeContract.EXTRA_RECOVERY_RECEIPT_ID
            ),
            explicitComponentMatches = intent.component?.packageName == context.packageName
        )

        val event = when (parsed) {
            is ProbeParseResult.Accepted -> ProbeDeliveryEvent(
                action = action,
                outcome = "ACCEPTED:${parsed.command.javaClass.simpleName}",
                correlationId = parsed.command.correlationId,
                panelInstanceId = parsed.command.panelInstanceId
            )

            is ProbeParseResult.Rejected -> ProbeDeliveryEvent(
                action = action,
                outcome = "REJECTED:${parsed.reason}",
                correlationId = when (action) {
                    ProbeContract.ACTION_TURN_OFF ->
                        intent.getStringExtra(ProbeContract.EXTRA_COMMAND_ID)
                    ProbeContract.ACTION_REPORT_STATE ->
                        intent.getStringExtra(ProbeContract.EXTRA_QUERY_ID)
                    else -> null
                },
                panelInstanceId = intent.getStringExtra(
                    ProbeContract.EXTRA_PANEL_INSTANCE_ID
                )
            )
        }

        val commitSucceeded = ProbeEventStore.record(context, event)
        val evidence = "RECORD_COMMIT_RESULT=$commitSucceeded " +
            "outcome=${event.outcome} action=$action correlationId=${event.correlationId}"
        if (commitSucceeded) {
            Log.i(TAG, evidence)
        } else {
            Log.e(TAG, evidence + " (no durable receipt is established)")
        }
    }

    private companion object {
        const val TAG = "CpanelReceiverProbe"
    }
}
