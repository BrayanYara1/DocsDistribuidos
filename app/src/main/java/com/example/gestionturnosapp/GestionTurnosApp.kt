package com.example.gestionturnosapp

import android.app.Application
import androidx.work.Configuration
import com.example.gestionturnosapp.data.local.PreferenceManager
import com.google.android.material.color.DynamicColors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class GestionTurnosApp : Application(), Configuration.Provider {

    @javax.inject.Inject
    lateinit var workerFactory: androidx.hilt.work.HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface GestionTurnosAppEntryPoint {
        fun preferenceManager(): PreferenceManager
        fun achievementManager(): com.example.gestionturnosapp.util.AchievementManager
    }

    companion object {
        lateinit var instance: GestionTurnosApp
            private set
    }

    override fun onCreate() {
        instance = this
        super.onCreate()
        
        // Aplicar Colores Dinámicos de Material 3
        DynamicColors.applyToActivitiesIfAvailable(this)

        // Aplicar tema guardado inmediatamente
        try {
            val entryPoint = EntryPointAccessors.fromApplication(this, GestionTurnosAppEntryPoint::class.java)
            val preferenceManager = entryPoint.preferenceManager()
            val isDark = preferenceManager.isDarkMode()
            preferenceManager.applyTheme(isDark)
        } catch (e: Exception) {
            android.util.Log.e("GestionTurnosApp", "Error applying theme", e)
        }

        // Inicializar SQLCipher libs lo antes posible
        try {
            System.loadLibrary("sqlcipher")
        } catch (t: Throwable) {
            android.util.Log.e("GestionTurnosApp", "Error loading SQLCipher native library.", t)
        }

        // Crear canales de notificación
        try {
            com.example.gestionturnosapp.notifications.NotificationHelper.createNotificationChannels(this)
        } catch (e: Exception) {
            android.util.Log.e("GestionTurnosApp", "Error creating notification channels", e)
        }

        // Inicializar Logros
        try {
            val entryPoint = EntryPointAccessors.fromApplication(this, GestionTurnosAppEntryPoint::class.java)
            val achievementManager = entryPoint.achievementManager()
            applicationScope.launch {
                achievementManager.initAchievements()
            }
        } catch (e: Exception) {
            android.util.Log.e("GestionTurnosApp", "Error initializing achievements", e)
        }
    }
}
