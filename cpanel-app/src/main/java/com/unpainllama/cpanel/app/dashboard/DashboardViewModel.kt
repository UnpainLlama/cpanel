package com.unpainllama.cpanel.app.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.unpainllama.cpanel.app.participant.InstalledParticipant
import com.unpainllama.cpanel.app.participant.ParticipantRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DashboardUiState(
    val participants: List<InstalledParticipant> = emptyList(),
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

    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            mutableUiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    repository.discoverInstalledParticipants()
                }
                mutableUiState.value = DashboardUiState(
                    participants = snapshot.participants,
                    controlPermissionGranted = snapshot.controlPermissionGranted,
                    isLoading = false,
                    hasLoaded = true
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableUiState.update {
                    it.copy(
                        isLoading = false,
                        hasLoaded = true,
                        errorMessage = error.message ?: "Unable to scan installed apps."
                    )
                }
            }
        }
    }
}
