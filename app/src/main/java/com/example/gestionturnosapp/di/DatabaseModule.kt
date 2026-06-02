package com.example.gestionturnosapp.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.gestionturnosapp.data.local.AppDatabase
import com.example.gestionturnosapp.data.local.EstudioDao
import com.example.gestionturnosapp.data.local.MedicamentoDao
import com.example.gestionturnosapp.data.local.TurnoDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.util.concurrent.Executors
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase {
        val passphrase = "SaludActiva_Secret_Key_2024".toByteArray(Charsets.UTF_8)
        val factory = SupportOpenHelperFactory(passphrase)

        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            AppDatabase.DB_NAME
        )
        .openHelperFactory(factory)
        .setQueryExecutor(Executors.newSingleThreadExecutor())
        .setTransactionExecutor(Executors.newSingleThreadExecutor())
        .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
        .fallbackToDestructiveMigration()
        .build()
    }

    @Provides
    fun provideTurnoDao(database: AppDatabase): TurnoDao = database.turnoDao()

    @Provides
    fun provideMedicamentoDao(database: AppDatabase): MedicamentoDao = database.medicamentoDao()

    @Provides
    fun provideEstudioDao(database: AppDatabase): EstudioDao = database.estudioDao()
    
    @Provides
    fun provideMensajeDao(database: AppDatabase): com.example.gestionturnosapp.data.local.MensajeDao = database.mensajeDao()

    @Provides
    fun provideHealthRecordDao(database: AppDatabase): com.example.gestionturnosapp.data.local.HealthRecordDao = database.healthRecordDao()

    @Provides
    fun provideAchievementDao(database: AppDatabase): com.example.gestionturnosapp.data.local.AchievementDao = database.achievementDao()

    @Provides
    fun provideMedicationLogDao(database: AppDatabase): com.example.gestionturnosapp.data.local.MedicationLogDao = database.medicationLogDao()

    @Provides
    fun provideSymptomDao(database: AppDatabase): com.example.gestionturnosapp.data.local.SymptomDao = database.symptomDao()
}
