package com.unpainllama.cpanel.app.protocol

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Manifest receiver is protected by the CPANEL signature permission. Only a
 * correlated response is consumed by the in-flight client request.
 */
class PanelProtocolResponseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        PanelProtocolClient.receive(intent)
    }
}
