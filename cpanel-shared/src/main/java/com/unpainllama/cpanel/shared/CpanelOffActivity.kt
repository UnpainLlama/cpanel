package com.unpainllama.cpanel.shared

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Library-owned blocked-state surface. It intentionally has no restore action.
 * The only restore path is a new validated launch from the app launcher.
 */
class CpanelOffActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val state = CpanelGate.snapshot()
        val blockReason = intent.getStringExtra(EXTRA_BLOCK_REASON) ?: "UNKNOWN"

        val heading = when {
            state.storageResult == StorageResult.UNSUPPORTED_SCHEMA -> "GATE DATA INCOMPATIBLE"
            state.storageResult == StorageResult.UNAVAILABLE -> "GATE STORAGE UNAVAILABLE"
            state.persistedState == PersistedState.OFF -> "APP IS OFF"
            else -> "APP BLOCKED"
        }
        val message = when {
            state.storageResult == StorageResult.UNSUPPORTED_SCHEMA ->
                "This app's saved gate record uses a schema this library version cannot read. Update the app; do not clear its data."
            state.storageResult == StorageResult.UNAVAILABLE ->
                "The shared gate could not read or initialize its saved state. The app remains blocked rather than assuming NORMAL."
            state.persistedState == PersistedState.OFF &&
                blockReason == "LAUNCH_VALIDATION_REJECTED" ->
                "The app is OFF. This launch did not satisfy the launcher validation rules. Close this screen, then launch the app directly from its home-screen or app-drawer icon."
            state.persistedState == PersistedState.OFF ->
                "The app is OFF. Launch it directly from its own home-screen or app-drawer icon to request restoration."
            else ->
                "The runtime gate is closed, but a readable NORMAL state was not established. The app remains blocked for safety."
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 40, 32, 40)
            setBackgroundColor(android.graphics.Color.rgb(12, 16, 22))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        layout.addView(TextView(this).apply {
            text = heading
            textSize = 13f
            setTextColor(android.graphics.Color.rgb(255, 201, 107))
            gravity = Gravity.CENTER
        })
        layout.addView(TextView(this).apply {
            text = message
            textSize = 18f
            setTextColor(android.graphics.Color.rgb(243, 246, 250))
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 20)
        })
        layout.addView(TextView(this).apply {
            text = "Launch check: $blockReason\n\n" + CpanelGate.diagnosticDetails()
            textSize = 12f
            setTextColor(android.graphics.Color.rgb(169, 180, 194))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 24)
        })
        layout.addView(Button(this).apply {
            text = "Close"
            setOnClickListener { finishAndRemoveTask() }
        })
        setContentView(layout)
    }

    companion object {
        const val EXTRA_BLOCK_REASON = "com.unpainllama.cpanel.extra.GATE_BLOCK_REASON"
    }
}
