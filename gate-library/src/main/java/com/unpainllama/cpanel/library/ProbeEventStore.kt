package com.unpainllama.cpanel.library

import android.content.Context
import android.os.SystemClock

data class ProbeDeliveryEvent(
    val action: String?,
    val outcome: String,
    val correlationId: String?,
    val panelInstanceId: String?
)

/**
 * Synchronous, device-protected event recorder used only to prove whether the
 * manifest receiver ran. This is not GateRecord storage.
 *
 * The Boolean returned by record()/clear() is the commit() result. Callers
 * must surface it; a SharedPreferences read in the same process may otherwise
 * reflect an update that has not been durably written.
 */
object ProbeEventStore {
    private const val PREFERENCES_NAME = "protected_receiver_delivery_probe"
    private const val KEY_COUNT = "count"
    private const val KEY_LAST_ACTION = "last_action"
    private const val KEY_LAST_OUTCOME = "last_outcome"
    private const val KEY_LAST_CORRELATION_ID = "last_correlation_id"
    private const val KEY_LAST_PANEL_INSTANCE_ID = "last_panel_instance_id"
    private const val KEY_LAST_ELAPSED_REALTIME = "last_elapsed_realtime_ms"

    @Synchronized
    fun record(context: Context, event: ProbeDeliveryEvent): Boolean {
        val deviceProtectedContext = context.createDeviceProtectedStorageContext()
        val preferences = deviceProtectedContext.getSharedPreferences(
            PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )
        val nextCount = preferences.getInt(KEY_COUNT, 0) + 1

        return preferences.edit()
            .putInt(KEY_COUNT, nextCount)
            .putString(KEY_LAST_ACTION, event.action)
            .putString(KEY_LAST_OUTCOME, event.outcome)
            .putString(KEY_LAST_CORRELATION_ID, event.correlationId)
            .putString(KEY_LAST_PANEL_INSTANCE_ID, event.panelInstanceId)
            .putLong(KEY_LAST_ELAPSED_REALTIME, SystemClock.elapsedRealtime())
            .commit()
    }

    fun summary(context: Context): String {
        val deviceProtectedContext = context.createDeviceProtectedStorageContext()
        val preferences = deviceProtectedContext.getSharedPreferences(
            PREFERENCES_NAME,
            Context.MODE_PRIVATE
        )
        val count = preferences.getInt(KEY_COUNT, 0)
        if (count == 0) {
            return "SharedPreferences delivery count: 0\nNo matching delivery receipt is currently stored."
        }

        return buildString {
            appendLine("SharedPreferences delivery count: $count")
            appendLine("Last stored outcome: ${preferences.getString(KEY_LAST_OUTCOME, "unknown")}")
            appendLine("Last stored action: ${preferences.getString(KEY_LAST_ACTION, "unknown")}")
            appendLine("Last stored correlation ID: ${preferences.getString(KEY_LAST_CORRELATION_ID, "none")}")
            appendLine("Last stored panel instance ID: ${preferences.getString(KEY_LAST_PANEL_INSTANCE_ID, "none")}")
            append("Last receiver elapsed realtime (ms): ")
            append(preferences.getLong(KEY_LAST_ELAPSED_REALTIME, 0L))
        }
    }

    @Synchronized
    fun clear(context: Context): Boolean {
        val deviceProtectedContext = context.createDeviceProtectedStorageContext()
        return deviceProtectedContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }
}
