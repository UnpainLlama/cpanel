package com.unpainllama.cpanel.shared

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Launcher activities in participating apps must extend this class and put
 * their normal UI creation in onGateContentReady.
 */
abstract class CpanelGateActivity : ComponentActivity() {
    final override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!CpanelGate.isOff()) {
            onGateContentReady(savedInstanceState)
            return
        }

        val token = GateLaunchValidator.validate(this, intent, savedInstanceState)
        if (token == null) {
            showOffScreen("LAUNCH_VALIDATION_REJECTED")
            return
        }

        lifecycleScope.launch {
            val result = CpanelGate.restore(token)
            val current = result.snapshot
            if (!current.executionGateClosed &&
                current.storageResult == StorageResult.AVAILABLE &&
                current.persistedState == PersistedState.NORMAL
            ) {
                onGateContentReady(null)
            } else {
                showOffScreen("LAUNCH_RESTORE_FAILED")
            }
        }
    }

    protected abstract fun onGateContentReady(savedInstanceState: Bundle?)

    private fun showOffScreen(reason: String) {
        if (isFinishing) return
        val blocker = Intent(this, CpanelOffActivity::class.java).apply {
            putExtra(CpanelOffActivity.EXTRA_BLOCK_REASON, reason)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        runCatching { startActivity(blocker) }
        finish()
    }
}
