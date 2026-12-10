package com.unpainllama.cpanel.app.participant

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import androidx.core.graphics.drawable.toBitmap
import com.unpainllama.cpanel.contract.ParticipantCandidate
import com.unpainllama.cpanel.contract.ParticipantContract
import com.unpainllama.cpanel.contract.ParticipantDiscoveryPolicy

class ParticipantRepository(private val context: Context) {
    private val packageManager: PackageManager
        get() = context.packageManager

    fun discoverInstalledParticipants(): ParticipantDiscoverySnapshot {
        val receivers = queryDiscoveryReceivers()
        val appInfoByPackage = LinkedHashMap<String, ApplicationInfo>()
        val candidates = receivers.mapNotNull { resolveInfo ->
            val receiver = resolveInfo.activityInfo ?: return@mapNotNull null
            val applicationInfo = receiver.applicationInfo ?: return@mapNotNull null
            appInfoByPackage.putIfAbsent(receiver.packageName, applicationInfo)

            ParticipantCandidate(
                packageName = receiver.packageName,
                label = packageManager.getApplicationLabel(applicationInfo).toString(),
                receiverPermission = receiver.permission,
                receiverExported = receiver.exported,
                receiverEnabled = receiver.enabled,
                applicationEnabled = applicationInfo.enabled,
                controlPermissionGranted = packageManager.checkPermission(
                    ParticipantContract.CONTROL_PERMISSION,
                    receiver.packageName
                ) == PackageManager.PERMISSION_GRANTED,
                contractVersion = receiver.metaData?.getInt(
                    ParticipantContract.META_CONTRACT_VERSION,
                    -1
                ) ?: -1
            )
        }

        val accepted = ParticipantDiscoveryPolicy.filter(candidates, context.packageName)
        val participants = accepted.map { candidate ->
            val appInfo = appInfoByPackage.getValue(candidate.packageName)
            InstalledParticipant(
                packageName = candidate.packageName,
                label = candidate.label,
                icon = runCatching {
                    packageManager.getApplicationIcon(appInfo).toBitmap(96, 96)
                }.getOrNull()
            )
        }

        val panelPermissionGranted = packageManager.checkPermission(
            ParticipantContract.CONTROL_PERMISSION,
            context.packageName
        ) == PackageManager.PERMISSION_GRANTED

        return ParticipantDiscoverySnapshot(participants, panelPermissionGranted)
    }

    private fun queryDiscoveryReceivers(): List<ResolveInfo> {
        val intent = Intent(ParticipantContract.DISCOVERY_ACTION)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryBroadcastReceivers(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.GET_META_DATA.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryBroadcastReceivers(intent, PackageManager.GET_META_DATA)
        }
    }
}
