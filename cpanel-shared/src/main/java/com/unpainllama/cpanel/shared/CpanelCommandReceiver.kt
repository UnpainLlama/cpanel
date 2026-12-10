package com.unpainllama.cpanel.shared

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Same-signature protected receiver for the two Section 4 panel commands.
 * It records the outcome in the shared library and sends a correlated response.
 */
class CpanelCommandReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        receiverScope.launch {
            try {
                val response = when (intent.action) {
                    CpanelProtocol.ACTION_TURN_OFF -> {
                        val commandId = intent.getStringExtra(CpanelProtocol.EXTRA_COMMAND_ID)
                        val parsed = validateEnvelope(context, intent, commandId, null)
                        if (parsed != null) {
                            rejection(context, "COMMAND_REJECTION", commandId, null, parsed)
                        } else {
                            CpanelGate.turnOff(commandId!!).protocolResponseJson
                        }
                    }

                    CpanelProtocol.ACTION_REPORT_STATE -> {
                        val queryId = intent.getStringExtra(CpanelProtocol.EXTRA_QUERY_ID)
                        val panelId = intent.getStringExtra(CpanelProtocol.EXTRA_PANEL_INSTANCE_ID)
                        val receipt = intent.getStringExtra(CpanelProtocol.EXTRA_RECOVERY_RECEIPT_ID)
                        val parsed = validateEnvelope(context, intent, null, queryId)
                        if (parsed != null) {
                            rejection(context, "QUERY_REJECTION", null, queryId, parsed)
                        } else if (queryId.isNullOrBlank() || panelId.isNullOrBlank() ||
                            (intent.hasExtra(CpanelProtocol.EXTRA_RECOVERY_RECEIPT_ID) && receipt.isNullOrBlank())
                        ) {
                            rejection(context, "QUERY_REJECTION", null, queryId, "INVALID_PAYLOAD")
                        } else {
                            CpanelGate.reportState(queryId, panelId, receipt).protocolResponseJson
                        }
                    }

                    else -> rejection(
                        context,
                        "COMMAND_REJECTION",
                        intent.getStringExtra(CpanelProtocol.EXTRA_COMMAND_ID),
                        null,
                        "UNKNOWN_ACTION"
                    )
                }
                sendResponse(context, response)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Do not misreport an internal execution failure as a malformed
                // command. A missing response leaves the panel with a timeout
                // and its last known state, not a false rejection.
                Log.e(TAG, "CPANEL command processing failed", error)
            } finally {
                pending.finish()
            }
        }
    }

    private fun validateEnvelope(
        context: Context,
        intent: Intent,
        commandId: String?,
        queryId: String?
    ): String? {
        if (intent.component?.packageName != context.packageName) return "INVALID_PAYLOAD"
        if (intent.getIntExtra(CpanelProtocol.EXTRA_PROTOCOL_VERSION, -1) !=
            CpanelProtocol.PROTOCOL_VERSION
        ) return "UNSUPPORTED_PROTOCOL"
        if (intent.getStringExtra(CpanelProtocol.EXTRA_PANEL_INSTANCE_ID).isNullOrBlank()) {
            return "INVALID_PAYLOAD"
        }
        if (intent.action == CpanelProtocol.ACTION_TURN_OFF && commandId.isNullOrBlank()) {
            return "INVALID_PAYLOAD"
        }
        if (intent.action == CpanelProtocol.ACTION_REPORT_STATE && queryId.isNullOrBlank()) {
            return "INVALID_PAYLOAD"
        }
        return null
    }

    private fun rejection(
        context: Context,
        kind: String,
        commandId: String?,
        queryId: String?,
        reason: String
    ): String {
        val storage = CpanelGate.snapshot().storageResult
        return JSONObject()
            .put("protocol_version", CpanelProtocol.PROTOCOL_VERSION)
            .put("library_version", CpanelProtocol.LIBRARY_VERSION)
            .put("response_kind", kind)
            .put("app_package", context.packageName)
            .put("command_id", commandId ?: JSONObject.NULL)
            .put("query_id", queryId ?: JSONObject.NULL)
            .put("command_result", JSONObject.NULL)
            .put("rejection_reason", reason)
            .put("transition_type", JSONObject.NULL)
            .put("persisted_state", JSONObject.NULL)
            .put("storage_result", storage.name)
            .put("journal_aligned", JSONObject.NULL)
            .put("persistence_result", JSONObject.NULL)
            .put("runtime_gate_closed", JSONObject.NULL)
            .put("callback_result", JSONObject.NULL)
            .put("cleanup_result", JSONObject.NULL)
            .put("off_callback_pending", JSONObject.NULL)
            .put("cleanup_pending", JSONObject.NULL)
            .put("restore_pending", JSONObject.NULL)
            .put("installation_id", JSONObject.NULL)
            .put("state_revision", JSONObject.NULL)
            .put("ack_sequence", JSONObject.NULL)
            .put("ack_sequence_durable", JSONObject.NULL)
            .put("last_state_change_at", JSONObject.NULL)
            .put("recovery_result", "NONE")
            .put("recovery_event_id", JSONObject.NULL)
            .put("recovery_severity", JSONObject.NULL)
            .put("receipt_result", JSONObject.NULL)
            .put("panel_instance_id", JSONObject.NULL)
            .put("acknowledged_at", System.currentTimeMillis())
            .toString()
    }

    private fun sendResponse(context: Context, json: String) {
        val responseIntent = Intent(CpanelProtocol.ACTION_PROTOCOL_RESPONSE).apply {
            component = ComponentName(
                CpanelProtocol.PANEL_PACKAGE,
                CpanelProtocol.PANEL_RESPONSE_COMPONENT
            )
            putExtra(CpanelProtocol.EXTRA_PROTOCOL_RESPONSE_JSON, json)
        }
        context.sendBroadcast(responseIntent, CpanelProtocol.CONTROL_PERMISSION)
    }

    private companion object {
        const val TAG = "CpanelCommandReceiver"
        val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
