package com.unpainllama.cpanel.shared

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Participating apps must extend this class so gate initialization happens
 * synchronously in attachBaseContext, before providers and app components.
 */
abstract class CpanelGateApplication : Application() {
    /**
     * Return the app-owned callback contract. This factory runs in onCreate(),
     * after synchronous gate initialization and before app activity startup.
     * It must only construct the callback object; alarm inventory is invoked
     * later by the library's bounded worker, never during initialization.
     */
    protected abstract fun createGateCallbacks(): GateCallbacks

    final override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        CpanelGate.setPackageName(base.packageName)
        CpanelGate.initialize(base)
    }

    final override fun onCreate() {
        super.onCreate()
        CpanelGate.registerCallbacks(createGateCallbacks())
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                CpanelGate.trackActivity(activity)
                if (CpanelGate.isOff() && activity !is CpanelOffActivity &&
                    activity !is CpanelGateActivity
                ) {
                    activity.window?.decorView?.post { activity.finish() }
                }
            }

            override fun onActivityDestroyed(activity: Activity) {
                CpanelGate.untrackActivity(activity)
            }

            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        })
        onGateApplicationReady()
    }

    /**
     * App-specific Application initialization belongs here. GateCallbacks has
     * already been registered before this hook is invoked.
     */
    protected open fun onGateApplicationReady() = Unit
}
