package com.example.gestionturnosapp.data.repository

import com.example.gestionturnosapp.data.local.HealthRecordDao
import com.example.gestionturnosapp.data.model.HealthRecord
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HealthRepository @Inject constructor(
    private val healthRecordDao: HealthRecordDao
) {
    fun getRecordsByType(type: String): Flow<List<HealthRecord>> = 
        healthRecordDao.getRecordsByType(type)

    suspend fun insertRecord(record: HealthRecord) = 
        healthRecordDao.insertRecord(record)

    suspend fun deleteRecord(id: Long) = 
        healthRecordDao.deleteRecord(id)
}
