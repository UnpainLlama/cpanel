package com.unpainllama.cpanel.demo

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.unpainllama.cpanel.shared.CpanelGate
import com.unpainllama.cpanel.shared.CpanelGateActivity
import com.unpainllama.cpanel.shared.PersistedState

class DemoActivity : CpanelGateActivity() {
    private lateinit var stateView: TextView

    override fun onGateContentReady(savedInstanceState: Bundle?) {
        stateView = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(24, 16, 24, 16)
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 36, 28, 36)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        layout.addView(TextView(this).apply {
            text = "CPANEL GATE TEST PARTICIPANT"
            textSize = 20f
            gravity = Gravity.CENTER
        })
        layout.addView(stateView)
        layout.addView(Button(this).apply {
            text = "Refresh gate snapshot"
            setOnClickListener { renderSnapshot() }
        })
        setContentView(layout)
        renderSnapshot()
    }

    private fun renderSnapshot() {
        val snapshot = CpanelGate.snapshot()
        stateView.text = buildString {
            appendLine("Persisted state: ${snapshot.persistedState}")
            appendLine("Execution gate closed: ${snapshot.executionGateClosed}")
            appendLine("Storage: ${snapshot.storageResult}")
            append("Initialized: ${snapshot.initialized}")
        }
        if (snapshot.persistedState == PersistedState.OFF || snapshot.executionGateClosed) {
            finish()
        }
    }
}
