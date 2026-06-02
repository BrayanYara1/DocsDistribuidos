package com.example.gestionturnosapp.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.example.gestionturnosapp.R
import com.example.gestionturnosapp.data.model.*
import com.example.gestionturnosapp.data.remote.dto.*
import com.example.gestionturnosapp.data.repository.*
import com.example.gestionturnosapp.data.local.*
import com.example.gestionturnosapp.data.UserManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    application: Application,
    private val turnoRepository: TurnoRepository,
    private val medRepository: MedicamentoRepository,
    private val healthRepository: HealthRepository,
    private val achievementManager: com.example.gestionturnosapp.util.AchievementManager,
    private val userManager: UserManager,
    private val offlineCacheManager: OfflineCacheManager,
    private val reminderManager: com.example.gestionturnosapp.notifications.ReminderManager
) : AndroidViewModel(application) {

    private val _userName = MutableLiveData<String>()
    val userName: LiveData<String> = _userName

    private val _turnosCount = MutableLiveData<Int>()
    val turnosCount: LiveData<Int> = _turnosCount

    private val _nextTurno = MutableLiveData<Turno?>()
    val nextTurno: LiveData<Turno?> = _nextTurno

    private val _allTurnos = MutableLiveData<List<Turno>>(emptyList())
    val allTurnos: LiveData<List<Turno>> = _allTurnos

    private val _medicamentos = MutableLiveData<List<Medicamento>>(emptyList())
    val medicamentos: LiveData<List<Medicamento>> = _medicamentos

    val weightRecords = healthRepository.getRecordsByType("WEIGHT").asLiveData()
    val glucoseRecords = healthRepository.getRecordsByType("GLUCOSE").asLiveData()
    val bloodPressureRecords = healthRepository.getRecordsByType("BLOOD_PRESSURE").asLiveData()
    val waterRecords = healthRepository.getRecordsByType("WATER").asLiveData()

    private val _pdfFile = MutableLiveData<java.io.File?>()
    val pdfFile: LiveData<java.io.File?> = _pdfFile

    private val _isLoading = MutableLiveData<Boolean>()
    val isLoading: LiveData<Boolean> = _isLoading

    private val _healthTipResId = MutableLiveData<Int>()
    val healthTipResId: LiveData<Int> = _healthTipResId

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    private var refreshJob: Job? = null

    init {
        loadRandomHealthTip()
        updateUserName()
        // Carga inmediata de cache al iniciar
        refreshLocalData()
        // Iniciar sync y refresh
        syncAll()
    }

    fun updateUserName() {
        val user = userManager.getUser()
        val rawName = user?.nombre ?: getApplication<Application>().getString(R.string.label_anonymous)
        val cleanName = rawName.replace(Regex("\\s*\\(v?\\d+(\\.\\d+)*\\)\\s*"), "")
            .split("\n")[0]
            .trim()
        _userName.value = cleanName
    }

    private fun refreshLocalData() {
        viewModelScope.launch {
            val local = offlineCacheManager.getCachedMedicamentos()
            val pending = offlineCacheManager.getPendingMeds()
            val combined = (local + pending).distinctBy { it.nombre.lowercase().trim() }
            _medicamentos.postValue(combined)
            
            val cachedTurnos = offlineCacheManager.getCachedTurnos()
            if (cachedTurnos.isNotEmpty()) updateTurnosUI(cachedTurnos)
        }
    }

    fun refreshData() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _isLoading.postValue(true)
            _errorMessage.postValue(null)

            try {
                // Paso 1: Mostrar lo local de inmediato
                refreshLocalData()

                // Paso 2: El repositorio ahora maneja la lógica de Server -> Cache -> Local
                val serverTurnos = turnoRepository.getTurnos()
                val serverMeds = medRepository.getMedicamentos()

                // Paso 3: Actualizar UI
                updateTurnosUI(serverTurnos)
                
                val currentPending = medRepository.getPendingMeds()
                val finalMeds = (serverMeds + currentPending).distinctBy { it.nombre.lowercase().trim() }
                _medicamentos.postValue(finalMeds)

            } catch (e: Exception) {
                if (e !is kotlinx.coroutines.CancellationException) {
                    android.util.Log.e("HomeViewModel", "Refresh Error", e)
                }
            } finally {
                _isLoading.postValue(false)
            }
        }
    }

    private fun updateTurnosUI(turnos: List<Turno>) {
        _allTurnos.value = turnos
        _turnosCount.value = turnos.size
        
        _nextTurno.value = turnos.asSequence()
            .filter { it.estado.lowercase() in listOf("pendiente", "pending") }
            .minByOrNull { turno ->
                try {
                    // Normalizar hora para ordenamiento lexicográfico correcto (HH:mm)
                    val horaNormalizada = com.example.gestionturnosapp.util.DateUtils.formatTo24h(turno.hora)
                    "${turno.fecha} $horaNormalizada"
                } catch (e: Exception) {
                    "${turno.fecha} ${turno.hora}"
                }
            }
    }

    fun syncAll() {
        viewModelScope.launch {
            val pendingMeds = offlineCacheManager.getPendingMeds()
            if (pendingMeds.isNotEmpty()) {
                val syncedMeds = mutableListOf<Medicamento>()
                for (med in pendingMeds) {
                    try {
                        val request = NuevoMedicamentoRequest(med.nombre, med.dosis, med.frecuencia, med.proximaToma, med.stockActual, med.stockMinimo, med.notas)
                        val res = medRepository.agregarMedicamento(request)
                        if (res != null) syncedMeds.add(med)
                    } catch (e: Exception) {
                        break // Si falla uno, paramos este ciclo
                    }
                }
                if (syncedMeds.isNotEmpty()) {
                    offlineCacheManager.removePendingMeds(syncedMeds)
                }
            }
            // Después de intentar sincronizar, pedimos los datos frescos
            refreshData()
        }
    }

    fun marcarComoTomado(med: Medicamento) {
        viewModelScope.launch {
            try {
                // Lógica simple: Extraer horas de la frecuencia (ej: "Cada 8 horas" -> 8)
                val hoursToAdd = med.frecuencia.filter { it.isDigit() }.toIntOrNull() ?: 8
                
                val calendar = java.util.Calendar.getInstance()
                
                // Intentar parsear la hora actual del medicamento
                val proximaDate = com.example.gestionturnosapp.util.DateUtils.parseTime(med.proximaToma)
                if (proximaDate != null) {
                    val pCal = java.util.Calendar.getInstance().apply { time = proximaDate }
                    // Solo actualizamos la hora/minuto en el calendario de "hoy"
                    calendar.set(java.util.Calendar.HOUR_OF_DAY, pCal.get(java.util.Calendar.HOUR_OF_DAY))
                    calendar.set(java.util.Calendar.MINUTE, pCal.get(java.util.Calendar.MINUTE))
                }
                
                calendar.add(java.util.Calendar.HOUR_OF_DAY, hoursToAdd)
                
                // Guardar en formato AM/PM para consistencia visual
                val sdf = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault())
                val nuevaProximaToma = sdf.format(calendar.time)
                
                val medActualizado = med.copy(proximaToma = nuevaProximaToma)
                
                // Actualizar en el servidor
                medRepository.updateMedicamento(med.id, medActualizado)
                
                // Guardar log
                medRepository.addMedicationLog(
                    MedicationLog(
                        medId = med.id,
                        medName = med.nombre,
                        dose = med.dosis
                    )
                )

                // Registrar para logros
                achievementManager.onMedicationTaken()
                
                // Refrescar datos
                refreshData()
            } catch (e: Exception) {
                android.util.Log.e("HomeViewModel", "Error marking as taken", e)
            }
        }
    }

    private fun loadRandomHealthTip() {
        val tips = listOf(R.string.tip_health_1, R.string.tip_health_2, R.string.tip_health_3, R.string.tip_health_4, R.string.tip_health_5, R.string.tip_health_6, R.string.tip_health_7, R.string.tip_health_8, R.string.tip_health_9, R.string.tip_health_10)
        val dayOfYear = Calendar.getInstance()[Calendar.DAY_OF_YEAR]
        _healthTipResId.value = tips[dayOfYear % tips.size]
    }

    fun generateHealthPdf(context: android.content.Context) {
        viewModelScope.launch {
            val name = userName.value ?: "Usuario"
            val meds = _medicamentos.value ?: emptyList()
            val appts = _allTurnos.value ?: emptyList()
            
            val w = weightRecords.value ?: emptyList()
            val g = glucoseRecords.value ?: emptyList()
            val p = bloodPressureRecords.value ?: emptyList()
            val combined = w + g + p

            val file = com.example.gestionturnosapp.util.PdfGenerator.generateHealthReport(
                context, name, combined, meds, appts
            )
            _pdfFile.postValue(file)
        }
    }

    fun clearPdfState() {
        _pdfFile.value = null
    }

    fun addWater(ml: Int) {
        viewModelScope.launch {
            val record = HealthRecord(
                type = "WATER",
                value = ml.toFloat(),
                date = System.currentTimeMillis()
            )
            healthRepository.insertRecord(record)
            achievementManager.onHealthRecordAdded() // Aprovechar para el logro de registro
        }
    }
}
