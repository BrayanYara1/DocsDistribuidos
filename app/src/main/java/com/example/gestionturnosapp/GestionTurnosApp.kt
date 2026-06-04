package com.example.gestionturnosapp

import android.app.Application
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
import javax.inject.Inject

@HiltAndroidApp
class GestionTurnosApp : Application(), androidx.work.Configuration.Provider {

    @Inject
    lateinit var workerFactory: androidx.hilt.work.HiltWorkerFactory

    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder()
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
        super.onCreate()
        instance = this
        
        try {
            DynamicColors.applyToActivitiesIfAvailable(this)
        } catch (_: Exception) {}

        try {
            com.example.gestionturnosapp.notifications.NotificationHelper.createNotificationChannels(this)
        } catch (_: Exception) {}
    }
}
