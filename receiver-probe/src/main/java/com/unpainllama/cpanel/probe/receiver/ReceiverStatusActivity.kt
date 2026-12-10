package com.unpainllama.cpanel.probe.receiver

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.unpainllama.cpanel.library.ProbeEventStore

class ReceiverStatusActivity : Activity() {
    private lateinit var statusText: TextView
    private var resetNotice: String? = null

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
            text = "Protected receiver delivery probe"
            textSize = 22f
        })

        statusText = TextView(this).apply {
            textSize = 16f
            setPadding(0, 24, 0, 24)
        }
        layout.addView(statusText)

        layout.addView(Button(this).apply {
            text = "Refresh delivery record"
            setOnClickListener { refreshStatus() }
        })

        layout.addView(Button(this).apply {
            text = "Reset delivery record"
            setOnClickListener {
                val resetCommitted = ProbeEventStore.clear(this@ReceiverStatusActivity)
                resetNotice = if (resetCommitted) {
                    "BASELINE RESET COMMITTED: SharedPreferences.commit() returned true."
                } else {
                    "BASELINE UNVERIFIED: SharedPreferences.commit() returned false."
                }
                refreshStatus()
            }
        })

        setContentView(layout)
        refreshStatus()
    }

    private fun refreshStatus() {
        statusText.text = listOfNotNull(
            resetNotice,
            ProbeEventStore.summary(this),
            "For persistence evidence, force-stop this package and reopen it before reading the count."
        ).joinToString("\n\n")
    }
}
