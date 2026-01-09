package com.wensomt.projekt

import android.content.Context
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.IOException

/**
 * A simple singleton object to hold the application's data and state.
 * This acts as the single source of truth.
 */
object HeartRateRepository {

    private const val HISTORY_FILE_NAME = "heart_rate_history.json"
    private const val TAG = "HeartRateRepository"

    private val gson = Gson()
    private lateinit var historyFile: File

    // LiveData to be observed by the UI
    private val _connectionStatus = MutableLiveData<String>("Initializing...")
    val connectionStatus: LiveData<String> = _connectionStatus

    private val _currentHeartRate = MutableLiveData<Int?>()
    val currentHeartRate: LiveData<Int?> = _currentHeartRate

    private val _history = MutableLiveData<List<HeartRateRecord>>(emptyList())
    val history: LiveData<List<HeartRateRecord>> = _history

    fun initialize(context: Context) {
        historyFile = File(context.filesDir, HISTORY_FILE_NAME)
        loadHistoryFromFile()
    }

    fun updateConnectionStatus(status: String) {
        Log.d(TAG, "Updating status: $status")
        _connectionStatus.postValue(status)
    }

    fun updateHeartRate(heartRate: Int) {
        Log.d(TAG, "Updating heart rate: $heartRate")
        _currentHeartRate.postValue(heartRate)
        
        // Add the new record to our history list and save it
        val newRecord = HeartRateRecord(System.currentTimeMillis(), heartRate)
        val updatedHistory = _history.value.orEmpty().toMutableList()
        updatedHistory.add(0, newRecord) // Add to the top of the list
        _history.postValue(updatedHistory)
        saveHistoryToFile(updatedHistory)
    }

    fun clearSavedDevice(context: Context) {
        val prefs = context.getSharedPreferences("ble_prefs", Context.MODE_PRIVATE)
        prefs.edit().remove("saved_device_address").apply()

        if (::historyFile.isInitialized && historyFile.exists()) {
            historyFile.delete()
        }

        // Reset all live data
        _connectionStatus.postValue("Device forgotten")
        _currentHeartRate.postValue(null)
        _history.postValue(emptyList())
    }

    private fun loadHistoryFromFile() {
        if (!::historyFile.isInitialized || !historyFile.exists()) {
            _history.postValue(emptyList())
            return
        }
        try {
            val json = historyFile.readText()
            if (json.isNotBlank()) {
                val type = object : TypeToken<List<HeartRateRecord>>() {}.type
                val records: List<HeartRateRecord> = gson.fromJson(json, type)
                _history.postValue(records.sortedByDescending { it.timestamp })
                Log.d(TAG, "Loaded ${records.size} records from history.")
            }
        } catch (e: IOException) {
            Log.e(TAG, "Error loading history from file", e)
        }
    }

    private fun saveHistoryToFile(records: List<HeartRateRecord>) {
        if (!::historyFile.isInitialized) return
        try {
            val json = gson.toJson(records)
            historyFile.writeText(json)
        } catch (e: IOException) {
            Log.e(TAG, "Error saving history to file", e)
        }
    }
}