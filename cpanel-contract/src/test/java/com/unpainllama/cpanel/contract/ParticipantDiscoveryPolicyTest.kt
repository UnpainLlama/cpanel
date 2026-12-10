package com.unpainllama.cpanel.contract

import org.junit.Assert.assertEquals
import org.junit.Test

class ParticipantDiscoveryPolicyTest {
    private fun candidate(
        packageName: String,
        label: String = packageName,
        receiverPermission: String? = ParticipantContract.CONTROL_PERMISSION,
        receiverExported: Boolean = true,
        receiverEnabled: Boolean = true,
        applicationEnabled: Boolean = true,
        controlPermissionGranted: Boolean = true,
        contractVersion: Int = ParticipantContract.SUPPORTED_CONTRACT_VERSION
    ) = ParticipantCandidate(
        packageName, label, receiverPermission, receiverExported,
        receiverEnabled, applicationEnabled, controlPermissionGranted, contractVersion
    )

    @Test
    fun acceptsOnlyEnabledExportedSignedCompatibleParticipants() {
        val accepted = ParticipantDiscoveryPolicy.filter(
            listOf(
                candidate("com.example.good", "Good"),
                candidate("com.example.not-exported", receiverExported = false),
                candidate("com.example.disabled-receiver", receiverEnabled = false),
                candidate("com.example.disabled-app", applicationEnabled = false),
                candidate("com.example.wrong-permission", receiverPermission = "android.permission.INTERNET"),
                candidate("com.example.wrong-signature", controlPermissionGranted = false),
                candidate("com.example.old-contract", contractVersion = 0)
            ),
            "com.unpainllama.cpanel.app"
        )
        assertEquals(listOf("com.example.good"), accepted.map { it.packageName })
    }

    @Test
    fun excludesPanelAndDeduplicatesPackages() {
        val accepted = ParticipantDiscoveryPolicy.filter(
            listOf(
                candidate("com.unpainllama.cpanel.app", "CPANEL"),
                candidate("com.example.alpha", "Alpha"),
                candidate("com.example.alpha", "Alpha duplicate"),
                candidate("com.example.beta", "Beta")
            ),
            "com.unpainllama.cpanel.app"
        )
        assertEquals(listOf("com.example.alpha", "com.example.beta"), accepted.map { it.packageName })
        assertEquals("Alpha", accepted.first().label)
    }

    @Test
    fun sortsCaseInsensitivelyWithPackageTieBreaker() {
        val accepted = ParticipantDiscoveryPolicy.filter(
            listOf(
                candidate("com.example.zeta", "beta"),
                candidate("com.example.alpha", "Beta"),
                candidate("com.example.gamma", "Alpha")
            ),
            "com.unpainllama.cpanel.app"
        )
        assertEquals(
            listOf("com.example.gamma", "com.example.alpha", "com.example.zeta"),
            accepted.map { it.packageName }
        )
    }
}
