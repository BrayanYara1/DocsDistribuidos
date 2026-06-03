package com.example.gestionturnosapp.ui.turnos

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.gestionturnosapp.R
import com.example.gestionturnosapp.data.model.Turno
import com.example.gestionturnosapp.data.repository.TurnoRepository
import com.example.gestionturnosapp.data.remote.dto.NuevoTurnoRequest
import com.example.gestionturnosapp.data.local.OfflineCacheManager
import com.example.gestionturnosapp.util.DateUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TurnosListViewModel @Inject constructor(
    application: Application,
    private val repository: TurnoRepository,
    private val achievementManager: com.example.gestionturnosapp.util.AchievementManager,
    private val offlineCacheManager: OfflineCacheManager
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(TurnosUiState())
    val uiState: StateFlow<TurnosUiState> = _uiState.asStateFlow()

    private var availabilityJob: Job? = null

    init {
        fetchTurnos()
    }

    fun fetchTurnos() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val serverList = repository.getTurnos()
                val pending = offlineCacheManager.getPendingTurnos().map { req ->
                    Turno("pending_${req.fecha}_${req.hora}", req.nombre, req.fecha, req.hora, req.motivo, getApplication<Application>().getString(R.string.status_pending_offline), req.especialidad, req.doctor)
                }
                val combined = (serverList + pending).distinctBy { "${it.fecha}_${it.hora}" }
                _uiState.update { it.copy(allTurnos = combined, isLoading = false) }
                applyFilters()
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = e.localizedMessage) }
            }
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        applyFilters()
    }

    fun setFilterStatus(status: String) {
        _uiState.update { it.copy(filterStatus = status) }
        applyFilters()
    }

    private fun applyFilters() {
        val state = _uiState.value
        val query = state.searchQuery.lowercase()
        val status = state.filterStatus

        val filtered = state.allTurnos.filter { turno ->
            val matchesQuery = turno.pacienteNombre.lowercase().contains(query) || turno.motivo.lowercase().contains(query)
            val matchesStatus = when (status) {
                "PENDIENTE" -> turno.estado.lowercase().contains("pend")
                "COMPLETADO" -> turno.estado.lowercase().contains("compl")
                else -> true
            }
            matchesQuery && matchesStatus
        }
        _uiState.update { it.copy(filteredTurnos = filtered) }
    }

    fun eliminarTurno(id: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                repository.eliminarTurno(id)
                _uiState.update { it.copy(isDeleteSuccessful = true) }
                fetchTurnos()
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = e.localizedMessage) }
            }
        }
    }

    fun crearTurno(nombre: String, fecha: String, hora: String, motivo: String, especialidad: String?, doctor: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val req = NuevoTurnoRequest(nombre, fecha.replace("/", "-"), DateUtils.formatTo24h(hora), motivo, especialidad ?: "General", doctor ?: "Dr. Asignado")
            try {
                if (repository.crearTurno(req) != null) {
                    achievementManager.onAppointmentCreated()
                    _uiState.update { it.copy(isCreateSuccessful = true) }
                    fetchTurnos()
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = e.localizedMessage) }
            }
        }
    }

    fun resetState() {
        _uiState.update { it.copy(isDeleteSuccessful = false, isCreateSuccessful = false, errorMessage = null) }
    }

    fun checkAvailability(fecha: String, hora: String) {
        if (fecha.isEmpty() || hora.isEmpty()) return
        availabilityJob?.cancel()
        availabilityJob = viewModelScope.launch {
            try {
                val available = repository.checkAvailability(fecha.replace("/", "-"), DateUtils.formatTo24h(hora))
                _uiState.update { it.copy(isSlotAvailable = available) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isSlotAvailable = true) }
            }
        }
    }
}
