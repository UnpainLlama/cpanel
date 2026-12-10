package com.unpainllama.cpanel.app.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.unpainllama.cpanel.app.participant.InstalledParticipant
import com.unpainllama.cpanel.app.participant.ParticipantRepository
import com.unpainllama.cpanel.app.protocol.PanelProtocolClient
import com.unpainllama.cpanel.contract.ParticipantProtocolPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class DashboardUiState(
    val participants: List<InstalledParticipant> = emptyList(),
    val controlStates: Map<String, ParticipantControlState> = emptyMap(),
    val controlPermissionGranted: Boolean = false,
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null
)

class DashboardViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ParticipantRepository(application)
    private val mutableUiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = mutableUiState.asStateFlow()
    private var refreshJob: Job? = null
    private var periodicRefreshJob: Job? = null

    fun setPanelActive(active: Boolean) {
        if (active) {
            if (periodicRefreshJob?.isActive == true) return
            periodicRefreshJob = viewModelScope.launch {
                while (isActive) {
                    delay(5 * 60 * 1_000L)
                    refresh()
                }
            }
        } else {
            periodicRefreshJob?.cancel()
            periodicRefreshJob = null
        }
    }

    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            mutableUiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    repository.discoverInstalledParticipants()
                }
                mutableUiState.update { current ->
                    current.copy(
                        participants = snapshot.participants,
                        controlPermissionGranted = snapshot.controlPermissionGranted,
                        hasLoaded = true
                    )
                }

                mutableUiState.update { current ->
                    val inFlight = current.controlStates.toMutableMap()
                    snapshot.participants.forEach { participant ->
                        val previous = inFlight[participant.packageName] ?: ParticipantControlState()
                        inFlight[participant.packageName] = previous.copy(
                            reachability = "NO_RESPONSE_YET",
                            isBusy = true
                        )
                    }
                    current.copy(controlStates = inFlight)
                }

                val panelId = PanelProtocolClient.persistentPanelInstanceId(getApplication())
                val responses = coroutineScope {
                    snapshot.participants.map { participant ->
                        async(Dispatchers.IO) {
                            participant.packageName to PanelProtocolClient.reportState(
                                getApplication(),
                                participant.packageName,
                                panelId
                            )
                        }
                    }.awaitAll()
                }

                mutableUiState.update { current ->
                    val next = current.controlStates.toMutableMap()
                    responses.forEach { (packageName, response) ->
                        val previous = next[packageName]
                        next[packageName] = response?.let {
                            mapResponse(packageName, it, previous, allowIdentityAdoption = true)
                        } ?: ParticipantControlStateMapper.noResponse(previous)
                    }
                    current.copy(
                        controlStates = next,
                        isLoading = false,
                        hasLoaded = true
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update {
                    it.copy(
                        controlStates = it.controlStates.mapValues { (_, previous) ->
                            ParticipantControlStateMapper.noResponse(previous)
                        },
                        isLoading = false,
                        hasLoaded = true,
                        errorMessage = error.message ?: "Unable to discover or query participating apps."
                    )
                }
            }
        }
    }

    fun turnOff(packageName: String) {
        if (mutableUiState.value.controlStates[packageName]?.isBusy == true) return
        viewModelScope.launch {
            mutableUiState.update { current ->
                val previous = current.controlStates[packageName] ?: ParticipantControlState()
                current.copy(
                    controlStates = current.controlStates +
                        (packageName to previous.copy(isBusy = true))
                )
            }
            try {
                val panelId = PanelProtocolClient.persistentPanelInstanceId(getApplication())
                val response = withContext(Dispatchers.IO) {
                    PanelProtocolClient.turnOff(getApplication(), packageName, panelId)
                }
                mutableUiState.update { current ->
                    val previous = current.controlStates[packageName]
                    val updated = response?.let {
                        mapResponse(packageName, it, previous, allowIdentityAdoption = false)
                    } ?: ParticipantControlStateMapper.noResponse(previous)
                    current.copy(controlStates = current.controlStates + (packageName to updated))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update { current ->
                    val previous = current.controlStates[packageName]
                    val failed = ParticipantControlStateMapper.noResponse(previous).copy(
                        detail = error.message ?: "Unable to send the OFF request."
                    )
                    current.copy(controlStates = current.controlStates + (packageName to failed))
                }
            }
        }
    }

    private fun mapResponse(
        packageName: String,
        response: JSONObject,
        previous: ParticipantControlState?,
        allowIdentityAdoption: Boolean
    ): ParticipantControlState {
        val prefs = getApplication<Application>()
            .getSharedPreferences("cpanel_participant_identity", Application.MODE_PRIVATE)
        val incomingId = response.optString("installation_id").takeIf {
            !response.isNull("installation_id") && it.isNotBlank() && it != "null"
        }
        val pinnedId = prefs.getString(packageName, null)
        val authority = ParticipantProtocolPolicy.authority(
            storageResult = response.optString("storage_result"),
            journalAligned = if (response.isNull("journal_aligned")) null
                else response.optBoolean("journal_aligned"),
            ackSequenceDurable = response.optBoolean("ack_sequence_durable")
        )
        val unfamiliar = pinnedId != null && incomingId != null && pinnedId != incomingId
        if (allowIdentityAdoption && authority == "AUTHORITATIVE" && incomingId != null) {
            prefs.edit().putString(packageName, incomingId).apply()
        }
        return ParticipantControlStateMapper.fromResponse(
            response = response,
            expectedPackage = packageName,
            previous = previous,
            unfamiliarInstallation = unfamiliar && !allowIdentityAdoption
        ) ?: ParticipantControlStateMapper.noResponse(previous).copy(
            detail = "The response did not match the expected participant or protocol."
        )
    }
}
