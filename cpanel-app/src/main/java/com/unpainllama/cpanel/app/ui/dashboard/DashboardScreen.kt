package com.unpainllama.cpanel.app.ui.dashboard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.unpainllama.cpanel.app.dashboard.DashboardViewModel
import com.unpainllama.cpanel.app.dashboard.ParticipantControlState
import com.unpainllama.cpanel.app.participant.InstalledParticipant
import com.unpainllama.cpanel.ui.theme.CpanelColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(viewModel: DashboardViewModel, onOpenApp: (String) -> Unit) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var pendingOffPackage by rememberSaveable { mutableStateOf<String?>(null) }

    DisposableEffect(context, lifecycleOwner, viewModel) {
        val packageEvents = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        val packageReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                viewModel.refresh()
            }
        }
        ContextCompat.registerReceiver(
            context, packageReceiver, packageEvents, ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.setPanelActive(true)
                    viewModel.refresh()
                }
                Lifecycle.Event.ON_PAUSE -> viewModel.setPanelActive(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        // The screen may enter composition after ON_RESUME has already fired.
        // Perform an initial scan here as well as on subsequent resumes.
        viewModel.setPanelActive(true)
        viewModel.refresh()

        onDispose {
            viewModel.setPanelActive(false)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            runCatching { context.unregisterReceiver(packageReceiver) }
        }
    }

    val filteredParticipants = remember(uiState.participants, searchQuery) {
        if (searchQuery.isBlank()) uiState.participants
        else uiState.participants.filter {
            it.label.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true)
        }
    }

    if (pendingOffPackage != null) {
        val pendingParticipant = uiState.participants.firstOrNull {
            it.packageName == pendingOffPackage
        }
        AlertDialog(
            onDismissRequest = { pendingOffPackage = null },
            title = { Text("Turn OFF " + (pendingParticipant?.label ?: "this app") + "?") },
            text = {
                Text("The participating app will close its activities and block normal entry. It can only return to NORMAL when you deliberately launch it from its own home-screen icon or its launcher entry. CPANEL cannot remotely restore it.")
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingOffPackage?.let(viewModel::turnOff)
                    pendingOffPackage = null
                }) { Text("Turn OFF") }
            },
            dismissButton = {
                TextButton(onClick = { pendingOffPackage = null }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("CPANEL", fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                        Text(
                            "APP CONTROL",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp,
                            letterSpacing = 1.4.sp
                        )
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::refresh, enabled = !uiState.isLoading) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh installed apps")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 20.dp, top = 12.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { OverviewHeader(uiState.participants.size, uiState.isLoading) }

            if (uiState.participants.isNotEmpty() && !uiState.controlPermissionGranted) {
                item { PermissionWarning() }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text("Search participating apps") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp)
                )
            }

            if (uiState.errorMessage != null) item { ErrorNotice(uiState.errorMessage.orEmpty()) }

            when {
                uiState.isLoading && !uiState.hasLoaded -> item { LoadingNotice() }
                filteredParticipants.isEmpty() -> item {
                    EmptyState(searchQuery.isNotBlank(), uiState.isLoading)
                }
                else -> items(filteredParticipants, key = InstalledParticipant::packageName) { participant ->
                    ParticipantCard(
                        participant = participant,
                        controlState = uiState.controlStates[participant.packageName] ?: ParticipantControlState(),
                        onOpenApp = { onOpenApp(participant.packageName) },
                        onTurnOff = { pendingOffPackage = participant.packageName }
                    )
                }
            }
        }
    }
}

@Composable
private fun OverviewHeader(appCount: Int, isRefreshing: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(CpanelColors.Surface)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Installed integrations", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    if (appCount == 1) "1 participating app detected" else "$appCount participating apps detected",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isRefreshing) CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            else AppGridGlyph(modifier = Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(
            "Apps that include the CPANEL shared library appear here automatically.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun PermissionWarning() {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(CpanelColors.OffContainer).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Signature permission unavailable", color = CpanelColors.OffText, fontWeight = FontWeight.SemiBold)
        Text(
            "Discovery is working, but CPANEL does not currently hold the shared signature permission. Verify that CPANEL and participating apps use the same signing certificate.",
            color = CpanelColors.PrimaryText,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun ParticipantCard(
    participant: InstalledParticipant,
    controlState: ParticipantControlState,
    onOpenApp: () -> Unit,
    onTurnOff: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = CpanelColors.ElevatedSurface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (participant.icon != null) {
                    Image(
                        bitmap = participant.icon.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(13.dp))
                            .background(MaterialTheme.colorScheme.surface)
                    )
                } else {
                    Box(
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(13.dp))
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        AppGridGlyph(modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        participant.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        participant.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (controlState.isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.Default.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                color = when {
                    controlState.primaryStatus == "CONFIRMED_NORMAL" ->
                        CpanelColors.NormalContainer
                    controlState.primaryStatus == "CONFIRMED_OFF" ->
                        CpanelColors.OffContainer
                    controlState.primaryStatus.contains("UNAVAILABLE") ||
                        controlState.primaryStatus.contains("UNSUPPORTED") ->
                        CpanelColors.ErrorContainer
                    else -> MaterialTheme.colorScheme.surface
                },
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        controlState.primaryStatus.replace('_', ' '),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Authority: " + controlState.authority.replace('_', ' ') +
                            "  •  Reachability: " + controlState.reachability.replace('_', ' '),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    controlState.detail?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    controlState.acknowledgedAt?.let { timestamp ->
                        Text(
                            "Last response: " +
                                java.text.DateFormat.getDateTimeInstance()
                                    .format(java.util.Date(timestamp)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onTurnOff,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !controlState.isBusy && controlState.primaryStatus != "CONFIRMED_OFF"
                ) {
                    Text("Turn OFF")
                }
            }
            if (controlState.primaryStatus == "CONFIRMED_NORMAL") {
                TextButton(onClick = onOpenApp, enabled = !controlState.isBusy) {
                    Text("Open app")
                }
            } else {
                Text(
                    "To restore this app, launch it from its own home-screen icon. CPANEL has no remote ON command.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun EmptyState(isSearchResult: Boolean, isRefreshing: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(CpanelColors.Surface).padding(horizontal = 22.dp, vertical = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        AppGridGlyph(modifier = Modifier.size(38.dp), tint = MaterialTheme.colorScheme.primary)
        Text(
            if (isSearchResult) "No matching apps" else "No participating apps found",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        val message = when {
            isSearchResult -> "Try a different app name or package search."
            isRefreshing -> "Checking installed apps…"
            else -> "Install an app that includes the CPANEL shared library. It will appear here automatically; no manual app registration is required."
        }
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun AppGridGlyph(
    modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        repeat(3) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(3) {
                    Box(
                        modifier = Modifier.size(5.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(tint)
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadingNotice() {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(CpanelColors.Surface).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Text("Discovering installed participating apps…")
    }
}

@Composable
private fun ErrorNotice(message: String) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(CpanelColors.ErrorContainer).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("App discovery failed", color = CpanelColors.ErrorText, fontWeight = FontWeight.SemiBold)
        Text(message, color = CpanelColors.PrimaryText, style = MaterialTheme.typography.bodySmall)
    }
}
