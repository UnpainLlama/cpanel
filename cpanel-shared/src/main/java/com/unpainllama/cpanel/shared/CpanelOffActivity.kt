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
        val message = when {
            state.storageResult == StorageResult.UNSUPPORTED_SCHEMA ->
                "This app's stored gate format is newer than this app version. Update this app to continue; do not reinstall."
            state.storageResult == StorageResult.UNAVAILABLE ->
                "The app is not currently available and its stored state could not be confirmed. Restart the device, or update this app, then try again."
            else ->
                "This app is OFF. Launch it from its home-screen icon to restore it. This screen does not provide a restore control."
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
            text = "APP UNAVAILABLE"
            textSize = 13f
            setTextColor(android.graphics.Color.rgb(255, 201, 107))
            gravity = Gravity.CENTER
        })
        layout.addView(TextView(this).apply {
            text = message
            textSize = 18f
            setTextColor(android.graphics.Color.rgb(243, 246, 250))
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 28)
        })
        layout.addView(Button(this).apply {
            text = "Close"
            setOnClickListener { finishAndRemoveTask() }
        })
        setContentView(layout)
    }
}
