package com.example.gestionturnosapp.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.gestionturnosapp.MainActivity
import com.example.gestionturnosapp.R

object NotificationHelper {

    private const val TAG = "NotificationHelper"

    const val CHANNEL_GENERAL = "general_channel"
    const val CHANNEL_REMINDERS = "reminders_channel"
    const val CHANNEL_MEDICATION = "medication_channel"
    const val CHANNEL_CHAT = "chat_channel"

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val channels = listOf(
                NotificationChannel(
                    CHANNEL_GENERAL,
                    context.getString(R.string.label_general_channel),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Notificaciones generales de la aplicación"
                },
                NotificationChannel(
                    CHANNEL_REMINDERS,
                    context.getString(R.string.label_reminders_channel),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    enableVibration(true)
                    description = "Recordatorios de citas médicas"
                },
                NotificationChannel(
                    CHANNEL_MEDICATION,
                    context.getString(R.string.label_medication_channel),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 500, 200, 500)
                    description = "Avisos para toma de medicamentos"
                },
                NotificationChannel(
                    CHANNEL_CHAT,
                    context.getString(R.string.label_chat_channel),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    enableVibration(true)
                    description = "Mensajes del asistente médico"
                }
            )
            notificationManager.createNotificationChannels(channels)
            Log.d(TAG, "Canales de notificación creados")
        }
    }

    private fun formatAllTimesInString(input: String): String {
        // Busca patrones HH:mm como 02:00, 14:30, etc.
        val pattern = Regex("([01]?[0-9]|2[0-3]):([0-5][0-9])")
        return try {
            pattern.replace(input) { matchResult ->
                val hora24 = matchResult.value
                com.example.gestionturnosapp.util.DateUtils.formatDisplayTime(hora24)
            }
        } catch (e: Exception) {
            input
        }
    }

    fun showNotification(
        context: Context,
        title: String,
        body: String,
        channelId: String = CHANNEL_GENERAL,
        notificationId: Int = (System.currentTimeMillis() % 10000).toInt(),
        data: Map<String, String>? = null
    ) {
        Log.d(TAG, "Intentando mostrar notificación: $title - Channel: $channelId")

        if (!com.example.gestionturnosapp.data.local.PreferenceManager.areNotificationsEnabled(context)) {
            Log.w(TAG, "Notificaciones desactivadas en ajustes de la app")
            return
        }

        // 1. REFORMATEAR TODO EL TEXTO PARA USAR AM/PM (GENERAL)
        val formattedBody = formatAllTimesInString(body)
        
        // 2. Obtener hora actual en formato AM/PM para el título
        val currentTime = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault()).format(java.util.Date())
        val displayTitle = if (title.contains(currentTime)) title else "$title ($currentTime)"

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data?.forEach { (key, value) -> putExtra(key, value) }
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Definir colores para cada tipo
        val color = when (channelId) {
            CHANNEL_MEDICATION -> androidx.core.content.ContextCompat.getColor(context, R.color.accent)
            CHANNEL_REMINDERS -> androidx.core.content.ContextCompat.getColor(context, R.color.primary)
            else -> androidx.core.content.ContextCompat.getColor(context, R.color.secondary)
        }

        // Usar iconos del proyecto si existen, si no, fallback
        val icon = when (channelId) {
            CHANNEL_MEDICATION -> R.drawable.ic_medical_logo
            CHANNEL_REMINDERS -> R.drawable.ic_nav_calendar
            CHANNEL_CHAT -> android.R.drawable.stat_notify_chat
            else -> R.drawable.ic_medical_logo
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(icon)
            .setColor(color)
            .setContentTitle(displayTitle)
            .setContentText(formattedBody)
            .setAutoCancel(true)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(pendingIntent)
            .setPriority(
                if (channelId == CHANNEL_GENERAL) NotificationCompat.PRIORITY_DEFAULT 
                else NotificationCompat.PRIORITY_HIGH
            )
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setStyle(NotificationCompat.BigTextStyle().bigText(formattedBody))
            
        // ... (resto del código igual)

        // Acciones para medicamentos
        if (channelId == CHANNEL_MEDICATION && data?.get("TYPE") == "MEDICAMENTO") {
            val medId = data["MED_ID"]
            
            // Acción: Tomar
            val takeIntent = Intent(context, ReminderReceiver::class.java).apply {
                action = "ACTION_TAKE_MED"
                putExtra("MED_ID", medId)
                putExtra("NOTIFICATION_ID", notificationId)
            }
            val takePendingIntent = PendingIntent.getBroadcast(
                context, notificationId + 1, takeIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(R.drawable.ic_edit, context.getString(R.string.label_take), takePendingIntent)
            
            // Acción: Posponer
            val snoozeIntent = Intent(context, ReminderReceiver::class.java).apply {
                action = "ACTION_SNOOZE"
                putExtra("MED_ID", medId)
                putExtra("NOTIFICATION_ID", notificationId)
            }
            val snoozePendingIntent = PendingIntent.getBroadcast(
                context, notificationId + 2, snoozeIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(R.drawable.ic_clock, context.getString(R.string.label_snooze), snoozePendingIntent)
        }

        // Acción para Turnos
        if (channelId == CHANNEL_REMINDERS && data?.get("TYPE") == "TURNO") {
            val turnoId = data["TURNO_ID"]
            val viewIntent = Intent(context, MainActivity::class.java).apply {
                putExtra("TURNO_ID", turnoId)
                putExtra("NAVIGATE_TO", "TURNO_DETAIL")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val viewPendingIntent = PendingIntent.getActivity(
                context, notificationId + 3, viewIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(R.drawable.ic_nav_search, context.getString(R.string.title_appointment_detail), viewPendingIntent)
        }

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        
        // Verificar permiso en runtime (Opcional aquí, pero ayuda al diagnóstico)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Log.e(TAG, "No hay permiso POST_NOTIFICATIONS concedido")
                // No podemos hacer mucho aquí más que loguear
            }
        }

        notificationManager.notify(notificationId, builder.build())
        Log.d(TAG, "Notificación enviada al sistema")
    }
}
