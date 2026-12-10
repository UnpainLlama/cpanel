package com.unpainllama.cpanel.shared

import android.app.Activity
import android.content.Intent

internal object GateLaunchValidator {
    fun validate(
        activity: Activity,
        intent: Intent,
        savedInstanceState: android.os.Bundle?
    ): ValidatedUserLaunch? {
        if (savedInstanceState != null) return null
        if (intent.action != Intent.ACTION_MAIN) return null
        if (!intent.hasCategory(Intent.CATEGORY_LAUNCHER)) return null
        if (intent.extras?.isEmpty == false) return null

        val expectedLauncher = activity.packageManager
            .getLaunchIntentForPackage(activity.packageName)
            ?.component ?: return null
        val currentComponent = activity.componentName
        val resolved = intent.resolveActivity(activity.packageManager)
        val explicitlyTargeted = intent.component
        if (currentComponent != expectedLauncher || resolved != expectedLauncher) return null
        if (explicitlyTargeted != null && explicitlyTargeted != expectedLauncher) return null

        // FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY is deliberately not used as
        // sufficient proof; the complete launcher-intent contract is required.
        return ValidatedUserLaunch()
    }
}
