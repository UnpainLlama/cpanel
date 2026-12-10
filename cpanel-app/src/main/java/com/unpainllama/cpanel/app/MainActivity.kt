package com.unpainllama.cpanel.app

import android.content.ActivityNotFoundException
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import com.unpainllama.cpanel.app.dashboard.DashboardViewModel
import com.unpainllama.cpanel.app.ui.dashboard.DashboardScreen
import com.unpainllama.cpanel.ui.theme.CpanelColors
import com.unpainllama.cpanel.ui.theme.CpanelTheme

class MainActivity : ComponentActivity() {
    private val dashboardViewModel: DashboardViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(12, 16, 22)
        window.navigationBarColor = android.graphics.Color.rgb(12, 16, 22)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        setContent {
            CpanelTheme(accentColor = CpanelColors.PanelAccent) {
                DashboardScreen(
                    viewModel = dashboardViewModel,
                    onOpenApp = ::openParticipantApp
                )
            }
        }
    }

    private fun openParticipantApp(packageName: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent == null) {
            Toast.makeText(this, "This app does not expose a launcher activity.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(launchIntent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Unable to open this app.", Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, "Android did not allow this app to be opened.", Toast.LENGTH_SHORT).show()
        }
    }
}
