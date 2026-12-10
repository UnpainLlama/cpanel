package com.unpainllama.cpanel.shared

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * No-op manifest marker used by CPANEL's PackageManager intent query.
 * CPANEL discovers this component through its intent-filter; it does not
 * broadcast the discovery action. Actual commands use the Section 4 protocol.
 */
class ParticipantDiscoveryMarkerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}
