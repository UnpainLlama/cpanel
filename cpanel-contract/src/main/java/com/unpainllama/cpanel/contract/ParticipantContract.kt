package com.unpainllama.cpanel.contract

object ParticipantContract {
    const val CONTROL_PERMISSION = "com.unpainllama.cpanel.permission.CONTROL"
    const val DISCOVERY_ACTION = "com.unpainllama.cpanel.action.DISCOVER_PARTICIPANT"
    const val META_CONTRACT_VERSION = "com.unpainllama.cpanel.PARTICIPANT_CONTRACT_VERSION"
    const val SUPPORTED_CONTRACT_VERSION = 1
}

data class ParticipantCandidate(
    val packageName: String,
    val label: String,
    val receiverPermission: String?,
    val receiverExported: Boolean,
    val receiverEnabled: Boolean,
    val applicationEnabled: Boolean,
    val controlPermissionGranted: Boolean,
    val contractVersion: Int
)

object ParticipantDiscoveryPolicy {
    fun filter(candidates: Iterable<ParticipantCandidate>, panelPackageName: String): List<ParticipantCandidate> =
        candidates
            .filter { candidate ->
                candidate.packageName.isNotBlank() &&
                    candidate.packageName != panelPackageName &&
                    candidate.receiverPermission == ParticipantContract.CONTROL_PERMISSION &&
                    candidate.receiverExported &&
                    candidate.receiverEnabled &&
                    candidate.applicationEnabled &&
                    candidate.controlPermissionGranted &&
                    candidate.contractVersion == ParticipantContract.SUPPORTED_CONTRACT_VERSION
            }
            .distinctBy(ParticipantCandidate::packageName)
            .sortedWith(Comparator { first: ParticipantCandidate, second: ParticipantCandidate ->
                val labelOrder = first.label.compareTo(second.label, ignoreCase = true)
                if (labelOrder != 0) labelOrder
                else first.packageName.compareTo(second.packageName)
            })
}
