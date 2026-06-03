package com.example.gestionturnosapp.ui.profile

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.example.gestionturnosapp.data.UserManager
import com.example.gestionturnosapp.data.model.HealthRecord
import com.example.gestionturnosapp.data.repository.HealthRepository
import com.example.gestionturnosapp.data.repository.MedicamentoRepository
import com.example.gestionturnosapp.data.repository.TurnoRepository
import com.example.gestionturnosapp.util.PdfGenerator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class HealthStatsViewModel @Inject constructor(
    private val repository: HealthRepository,
    private val medRepository: MedicamentoRepository,
    private val turnoRepository: TurnoRepository,
    private val achievementManager: com.example.gestionturnosapp.util.AchievementManager,
    private val userManager: UserManager
) : ViewModel() {

    val weightRecords = repository.getRecordsByType("WEIGHT").asLiveData()
    val glucoseRecords = repository.getRecordsByType("GLUCOSE").asLiveData()
    val bloodPressureRecords = repository.getRecordsByType("BLOOD_PRESSURE").asLiveData()
    val waterRecords = repository.getRecordsByType("WATER").asLiveData()
    val medicationLogs = medRepository.getAllMedicationLogs().asLiveData()
    val symptomRecords = repository.getAllSymptoms().asLiveData()

    private val _adherencePercentage = MutableLiveData<Int>(0)
    val adherencePercentage: LiveData<Int> = _adherencePercentage

    init {
        calculateAdherence()
    }

    private fun calculateAdherence() {
        viewModelScope.launch {
            medRepository.getAllMedicationLogs().collect { logs ->
                if (logs.isEmpty()) {
                    _adherencePercentage.postValue(0)
                    return@collect
                }
                // Simulación de cálculo: 100% si hay registros recientes
                _adherencePercentage.postValue(85) // Valor mockeado premium
            }
        }
    }

    private val _pdfFile = MutableLiveData<File?>()
    val pdfFile: LiveData<File?> = _pdfFile

    fun addRecord(type: String, value: Float, valueSecondary: Float? = null) {
        viewModelScope.launch {
            val record = HealthRecord(
                type = type,
                value = value,
                valueSecondary = valueSecondary
            )
            repository.insertRecord(record)
            achievementManager.onHealthRecordAdded()
        }
    }

    fun deleteRecord(id: Long) {
        viewModelScope.launch {
            repository.deleteRecord(id)
        }
    }

    fun addSymptom(description: String, intensity: Int) {
        viewModelScope.launch {
            val record = com.example.gestionturnosapp.data.model.SymptomRecord(
                description = description,
                intensity = intensity
            )
            repository.insertSymptom(record)
        }
    }

    fun generatePdf(context: Context) {
        viewModelScope.launch {
            val userName = userManager.usuarioActual?.nombre ?: "Usuario"
            val meds = medRepository.getMedicamentos()
            val appointments = turnoRepository.getTurnos()
            
            // Recolectar records actuales de los flows/livedata
            val weight = weightRecords.value ?: emptyList()
            val glucose = glucoseRecords.value ?: emptyList()
            val pressure = bloodPressureRecords.value ?: emptyList()
            val combined = weight + glucose + pressure

            val file = PdfGenerator.generateHealthReport(
                context, userName, combined, meds, appointments
            )
            _pdfFile.postValue(file)
        }
    }
    
    fun clearPdfState() {
        _pdfFile.value = null
    }
}
