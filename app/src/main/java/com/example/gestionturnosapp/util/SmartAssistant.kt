package com.example.gestionturnosapp.util

import android.content.Context
import com.example.gestionturnosapp.R
import com.example.gestionturnosapp.data.model.HealthRecord
import com.example.gestionturnosapp.data.model.Medicamento
import com.example.gestionturnosapp.data.model.Turno
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SmartAssistant @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun generateResponse(
        query: String, 
        turnos: List<Turno>, 
        meds: List<Medicamento>,
        records: List<HealthRecord> = emptyList()
    ): String {
        val q = query.lowercase().trim()

        return when {
            q.isEmpty() -> context.getString(R.string.ai_welcome)
            
            q.contains("hola") || q.contains("buenos días") || q.contains("buenas tardes") || q.contains("buenas noches") -> 
                context.getString(R.string.ai_welcome)

            q.contains("cita") || q.contains("turno") || q.contains("cuando") || q.contains("cuándo") || q.contains("agenda") -> {
                val next = turnos.asSequence()
                    .filter { it.estado.lowercase() in listOf("pendiente", "pending") }
                    .minByOrNull { "${it.fecha} ${it.hora}" }

                if (next != null) {
                    context.getString(R.string.ai_next_appointment, 
                        next.especialidad ?: context.getString(R.string.label_default_specialty), 
                        next.doctor ?: context.getString(R.string.label_default_doctor), 
                        next.fecha, 
                        next.hora)
                } else {
                    context.getString(R.string.ai_no_appointments)
                }
            }

            q.contains("medicamento") || q.contains("pastilla") || q.contains("toma") || q.contains("remedio") -> {
                if (meds.isNotEmpty()) {
                    val medList = meds.joinToString("\n") { "- ${it.nombre} (${it.dosis}): ${it.frecuencia}" }
                    context.getString(R.string.ai_meds_list, medList)
                } else {
                    context.getString(R.string.ai_no_meds)
                }
            }

            // --- SALUD Y SIGNOS VITALES ---
            q.contains("como estoy") || q.contains("cómo estoy") || q.contains("mi salud") || q.contains("progreso") || q.contains("estado") -> {
                generateHealthSummaryAdvice(records)
            }

            q.contains("presión") || q.contains("tensión") -> {
                val lastBP = records.filter { it.type == "BLOOD_PRESSURE" }.lastOrNull()
                if (lastBP != null) {
                    val sys = lastBP.value.toInt()
                    val dia = lastBP.valueSecondary?.toInt() ?: 0
                    val status = when {
                        sys > 140 || dia > 90 -> "está un poco alta"
                        sys < 90 || dia < 60 -> "está baja"
                        else -> "está en rangos normales"
                    }
                    "Tu última presión registrada fue $sys/$dia mmHg, lo cual $status. Recuerda llevar un registro diario si eres hipertenso."
                } else {
                    "No tengo registros recientes de tu presión. Puedes agregarlos en la sección de estadísticas para que pueda ayudarte mejor."
                }
            }

            q.contains("glucosa") || q.contains("azúcar") -> {
                val lastG = records.filter { it.type == "GLUCOSE" }.lastOrNull()
                if (lastG != null) {
                    val valG = lastG.value.toInt()
                    val advice = when {
                        valG > 180 -> "está elevada. Si no has comido recientemente, consulta con tu médico."
                        valG < 70 -> "está baja (hipoglucemia). Consume algo de azúcar rápido y descansa."
                        else -> "está en un rango saludable."
                    }
                    "Tu nivel de glucosa más reciente es de $valG mg/dL, lo cual $advice"
                } else {
                    "Aún no has registrado niveles de glucosa. Es importante hacerlo si llevas un control de diabetes."
                }
            }

            q.contains("peso") || q.contains("gordo") || q.contains("flaco") || q.contains("adelgazar") -> {
                val weights = records.filter { it.type == "WEIGHT" }
                if (weights.size >= 2) {
                    val diff = weights.last().value - weights[weights.size - 2].value
                    val trend = if (diff > 0) "has subido ${String.format(java.util.Locale.US, "%.1f", diff)} kg" else "has bajado ${String.format(java.util.Locale.US, "%.1f", Math.abs(diff))} kg"
                    "Desde tu registro anterior $trend. Tu peso actual es ${weights.last().value} kg. ¡Sigue con tus hábitos saludables!"
                } else if (weights.isNotEmpty()) {
                    "Tu peso actual es de ${weights.last().value} kg. Registra tu peso semanalmente para ver tu progreso."
                } else {
                    "No tengo registros de tu peso. Agregarlos te ayudará a ver tu evolución física."
                }
            }

            // --- TRIAGE Y SÍNTOMAS ---
            q.contains("pecho") || q.contains("corazón") || q.contains("infarto") ->
                context.getString(R.string.ai_symptom_chest_pain)
            
            q.contains("piel") || q.contains("mancha") || q.contains("rasquiña") || q.contains("picazón") || q.contains("acné") ->
                context.getString(R.string.ai_symptom_skin)
            
            q.contains("niño") || q.contains("hijo") || q.contains("bebé") || q.contains("vacuna") ->
                context.getString(R.string.ai_symptom_child)
            
            q.contains("hueso") || q.contains("espalda") || q.contains("rodilla") || q.contains("fractura") || q.contains("golpe") ->
                context.getString(R.string.ai_symptom_bones)
            
            q.contains("cabeza") || q.contains("migraña") || q.contains("mareo") || q.contains("convulsión") ->
                context.getString(R.string.ai_symptom_headache)

            q.contains("qué es") || q.contains("que es") || q.contains("significa") || q.contains("que significa") -> {
                explainMedicalTerm(q)
            }

            q.contains("gracias") || q.contains("gracia") || q.contains("ok") || q.contains("listo") -> 
                context.getString(R.string.ai_thanks_reply)
            
            q.contains("ayuda") || q.contains("asistencia") ->
                context.getString(R.string.ai_welcome)

            else -> context.getString(R.string.ai_generic_recommendation)
        }
    }

    private fun generateHealthSummaryAdvice(records: List<HealthRecord>): String {
        if (records.isEmpty()) return "Aún no tengo datos de salud para analizar. Comienza registrando tu peso o presión en la sección de estadísticas."
        
        val lastBP = records.filter { it.type == "BLOOD_PRESSURE" }.lastOrNull()
        val lastG = records.filter { it.type == "GLUCOSE" }.lastOrNull()
        
        val summary = StringBuilder("Basado en tus registros actuales:\n")
        
        lastBP?.let {
            val status = if (it.value > 135 || (it.valueSecondary ?: 0f) > 85) "alta" else "normal"
            summary.append("- Tu presión arterial está $status (${it.value.toInt()}/${it.valueSecondary?.toInt()}).\n")
        }
        
        lastG?.let {
            val status = if (it.value > 140) "elevada" else "estable"
            summary.append("- Tu glucosa está $status (${it.value.toInt()} mg/dL).\n")
        }
        
        summary.append("\nEn general, te recomiendo mantener una dieta baja en sodio y realizar actividad física. ¿Te gustaría agendar una cita de control?")
        return summary.toString()
    }

    private fun explainMedicalTerm(query: String): String {
        return when {
            query.contains("ecografía") || query.contains("eco") -> context.getString(R.string.ai_term_ecografia)
            query.contains("ayunas") || query.contains("ayuna") -> context.getString(R.string.ai_term_ayunas)
            query.contains("presión") || query.contains("tensión") || query.contains("hipertensión") -> context.getString(R.string.ai_term_presion)
            query.contains("diabetes") || query.contains("glucosa") || query.contains("azúcar") -> context.getString(R.string.ai_term_diabetes)
            query.contains("ayuda") -> context.getString(R.string.ai_welcome)
            else -> context.getString(R.string.ai_term_generic)
        }
    }
}
