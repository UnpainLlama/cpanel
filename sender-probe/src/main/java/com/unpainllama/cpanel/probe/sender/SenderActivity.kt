package com.unpainllama.cpanel.probe.sender

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.UUID

private object SenderContract {
    const val ACTION_TURN_OFF = "com.unpainllama.cpanel.action.TURN_OFF"
    const val ACTION_REPORT_STATE = "com.unpainllama.cpanel.action.REPORT_STATE"
    const val PROTOCOL_VERSION = 1
    const val EXTRA_PROTOCOL_VERSION = "protocol_version"
    const val EXTRA_COMMAND_ID = "command_id"
    const val EXTRA_QUERY_ID = "query_id"
    const val EXTRA_PANEL_INSTANCE_ID = "panel_instance_id"
}

class SenderActivity : Activity() {
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        layout.addView(TextView(this).apply {
            text = "Protected receiver sender probe"
            textSize = 22f
        })

        layout.addView(TextView(this).apply {
            text = "Each button sends an explicit, package-targeted broadcast. Submission is not proof of receiver delivery."
            textSize = 15f
            setPadding(0, 16, 0, 16)
        })

        layout.addView(Button(this).apply {
            text = "Send TURN_OFF test command"
            setOnClickListener { dispatch(SenderContract.ACTION_TURN_OFF) }
        })

        layout.addView(Button(this).apply {
            text = "Send REPORT_STATE test query"
            setOnClickListener { dispatch(SenderContract.ACTION_REPORT_STATE) }
        })

        statusText = TextView(this).apply {
            textSize = 15f
            setPadding(0, 24, 0, 0)
        }
        layout.addView(statusText)

        setContentView(layout)
        statusText.text = "Receiver package: $RECEIVER_PACKAGE"
    }

    private fun dispatch(action: String) {
        val correlationId = UUID.randomUUID().toString()
        val panelInstanceId = persistentPanelInstanceId()
        val stoppedBeforeSend = targetStoppedFlag()

        val message = Intent(action).apply {
            component = ComponentName(RECEIVER_PACKAGE, RECEIVER_COMPONENT)
            putExtra(SenderContract.EXTRA_PROTOCOL_VERSION, SenderContract.PROTOCOL_VERSION)
            putExtra(SenderContract.EXTRA_PANEL_INSTANCE_ID, panelInstanceId)

            when (action) {
                SenderContract.ACTION_TURN_OFF ->
                    putExtra(SenderContract.EXTRA_COMMAND_ID, correlationId)

                SenderContract.ACTION_REPORT_STATE ->
                    putExtra(SenderContract.EXTRA_QUERY_ID, correlationId)
            }
        }

        try {
            sendBroadcast(message)
            statusText.text = buildString {
                appendLine("Broadcast submitted; delivery not confirmed.")
                appendLine("Action: $action")
                appendLine("Correlation ID: $correlationId")
                appendLine("Panel instance ID: $panelInstanceId")
                append("Target FLAG_STOPPED before send: ")
                append(stoppedBeforeSend?.toString() ?: "unknown")
            }
        } catch (error: SecurityException) {
            statusText.text = "Broadcast submission failed: ${error.message}"
        }
    }

    private fun persistentPanelInstanceId(): String {
        val preferences = getSharedPreferences("sender_probe", MODE_PRIVATE)
        val existing = preferences.getString("panel_instance_id", null)
        if (!existing.isNullOrBlank()) return existing

        val generated = UUID.randomUUID().toString()
        preferences.edit().putString("panel_instance_id", generated).commit()
        return generated
    }

    private fun targetStoppedFlag(): Boolean? {
        return try {
            val info = packageManager.getApplicationInfo(RECEIVER_PACKAGE, 0)
            (info.flags and ApplicationInfo.FLAG_STOPPED) != 0
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    private companion object {
        const val RECEIVER_PACKAGE = "com.unpainllama.cpanel.probe.receiver"
        const val RECEIVER_COMPONENT =
            "com.unpainllama.cpanel.library.ProtectedCommandReceiver"
    }
}
