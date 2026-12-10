package com.unpainllama.cpanel.app.protocol

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.unpainllama.cpanel.contract.PanelProtocolContract
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Explicit, package-targeted Section 4 command client. A broadcast submission
 * is never treated as success; only a correlated protocol response completes it.
 */
object PanelProtocolClient {
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()

    fun persistentPanelInstanceId(context: Context): String {
        val preferences = context.getSharedPreferences("cpanel_protocol", Context.MODE_PRIVATE)
        val existing = preferences.getString("panel_instance_id", null)
        if (!existing.isNullOrBlank()) return existing

        val generated = UUID.randomUUID().toString()
        if (!preferences.edit().putString("panel_instance_id", generated).commit()) {
            throw IllegalStateException("Unable to persist the CPANEL installation identity.")
        }
        return generated
    }

    fun receive(intent: Intent) {
        val payload = intent.getStringExtra(PanelProtocolContract.EXTRA_PROTOCOL_RESPONSE_JSON)
            ?: return
        val response = runCatching { JSONObject(payload) }.getOrNull() ?: return
        val correlationId = when {
            !response.isNull("command_id") -> response.optString("command_id")
            !response.isNull("query_id") -> response.optString("query_id")
            else -> return
        }
        if (correlationId.isBlank() || correlationId == "null") return
        pending[correlationId]?.complete(response)
    }

    suspend fun reportState(
        context: Context,
        packageName: String,
        panelInstanceId: String
    ): JSONObject? {
        val queryId = UUID.randomUUID().toString()
        val intent = commandIntent(packageName, PanelProtocolContract.ACTION_REPORT_STATE).apply {
            putExtra(PanelProtocolContract.EXTRA_PROTOCOL_VERSION, PanelProtocolContract.PROTOCOL_VERSION)
            putExtra(PanelProtocolContract.EXTRA_QUERY_ID, queryId)
            putExtra(PanelProtocolContract.EXTRA_PANEL_INSTANCE_ID, panelInstanceId)
        }
        return dispatch(context, queryId, intent)
    }

    suspend fun turnOff(
        context: Context,
        packageName: String,
        panelInstanceId: String
    ): JSONObject? {
        val commandId = UUID.randomUUID().toString()
        val intent = commandIntent(packageName, PanelProtocolContract.ACTION_TURN_OFF).apply {
            putExtra(PanelProtocolContract.EXTRA_PROTOCOL_VERSION, PanelProtocolContract.PROTOCOL_VERSION)
            putExtra(PanelProtocolContract.EXTRA_COMMAND_ID, commandId)
            putExtra(PanelProtocolContract.EXTRA_PANEL_INSTANCE_ID, panelInstanceId)
        }
        return dispatch(context, commandId, intent)
    }

    private suspend fun dispatch(
        context: Context,
        correlationId: String,
        intent: Intent
    ): JSONObject? {
        val deferred = CompletableDeferred<JSONObject>()
        pending[correlationId] = deferred
        return try {
            context.sendBroadcast(intent)
            withTimeoutOrNull(15_000L) { deferred.await() }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } finally {
            pending.remove(correlationId, deferred)
        }
    }

    private fun commandIntent(packageName: String, action: String): Intent =
        Intent(action).setComponent(
            ComponentName(packageName, PanelProtocolContract.COMMAND_RECEIVER_COMPONENT)
        )
}
