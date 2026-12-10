package com.unpainllama.cpanel.app.participant

import android.graphics.Bitmap

data class InstalledParticipant(
    val packageName: String,
    val label: String,
    val icon: Bitmap?
)

data class ParticipantDiscoverySnapshot(
    val participants: List<InstalledParticipant>,
    val controlPermissionGranted: Boolean
)
