package com.wensomt.projekt

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlin.math.pow
import kotlin.math.sqrt

object HeartRateRepository {
    private const val PREFS_NAME = "heart_rate_prefs"
    private const val HISTORY_KEY = "heart_rate_history"

    private val _currentHeartRate = MutableLiveData<Int?>(null)
    val currentHeartRate: LiveData<Int?> = _currentHeartRate

    private val _connectionStatus = MutableLiveData<String>("Rozłączono")
    val connectionStatus: LiveData<String> = _connectionStatus

    private val _history = MutableLiveData<List<HeartRateRecord>>(emptyList())
    val history: LiveData<List<HeartRateRecord>> = _history

    private val _batteryLevel = MutableLiveData<Int?>(null)
    val batteryLevel: LiveData<Int?> = _batteryLevel

    private val _rrIntervals = MutableLiveData<List<Int>>(emptyList())
    val rrIntervals: LiveData<List<Int>> = _rrIntervals

    private val _hrvRmssd = MutableLiveData<Double?>(null)
    val hrvRmssd: LiveData<Double?> = _hrvRmssd

    private val _hrvHistory = MutableLiveData<List<Double>>(emptyList())
    val hrvHistory: LiveData<List<Double>> = _hrvHistory

    private val _sensorContact = MutableLiveData<Boolean>(false)
    val sensorContact: LiveData<Boolean> = _sensorContact

    private var lastSaveTimestamp = 0L
    private val recentRRList = mutableListOf<Int>()
    private var lastContext: Context? = null

    fun initialize(context: Context) {
        lastContext = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(HISTORY_KEY, null)
        if (json != null) {
            try {
                val type = object : TypeToken<List<HeartRateRecord>>() {}.type
                _history.value = Gson().fromJson(json, type)
            } catch (e: Exception) {
                _history.value = emptyList()
            }
        }
    }

    fun updateHeartRate(rate: Int) {
        _currentHeartRate.postValue(rate)
        val now = System.currentTimeMillis()
        if (now - lastSaveTimestamp >= 2000) {
            val currentList = _history.value?.toMutableList() ?: mutableListOf()
            val lastRR = _rrIntervals.value?.lastOrNull()
            currentList.add(HeartRateRecord(now, rate, _hrvRmssd.value, lastRR))
            _history.postValue(currentList)
            saveHistory(currentList)
            lastSaveTimestamp = now
        }
    }

    private fun saveHistory(list: List<HeartRateRecord>) {
        lastContext?.let { context ->
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val json = Gson().toJson(list.takeLast(10000))
            prefs.edit().putString(HISTORY_KEY, json).apply()
        }
    }

    fun clearAllHistory(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(HISTORY_KEY).apply()
        _history.postValue(emptyList())
        _hrvHistory.postValue(emptyList())
    }

    fun updateRRIntervals(intervals: List<Int>) {
        _rrIntervals.postValue(intervals)
        recentRRList.addAll(intervals)
        while (recentRRList.size > 100) { recentRRList.removeAt(0) }
        
        if (recentRRList.size > 10) {
            var sumOfSquares = 0.0
            for (i in 0 until recentRRList.size - 1) {
                val diff = (recentRRList[i+1] - recentRRList[i]).toDouble()
                sumOfSquares += diff.pow(2.0)
            }
            val rmssd = sqrt(sumOfSquares / (recentRRList.size - 1))
            _hrvRmssd.postValue(rmssd)
            
            val currentHrvHistory = _hrvHistory.value?.toMutableList() ?: mutableListOf()
            currentHrvHistory.add(rmssd)
            if (currentHrvHistory.size > 60) currentHrvHistory.removeAt(0)
            _hrvHistory.postValue(currentHrvHistory)
        }
    }

    fun updateBattery(level: Int) = _batteryLevel.postValue(level)
    fun updateSensorContact(contact: Boolean) = _sensorContact.postValue(contact)
    fun updateConnectionStatus(status: String) = _connectionStatus.postValue(status)

    fun clearSavedDevice(context: Context) {
        context.getSharedPreferences("ble_prefs", Context.MODE_PRIVATE).edit().clear().apply()
        resetSessionData()
    }

    fun resetSessionData() {
        _currentHeartRate.postValue(null)
        _connectionStatus.postValue("Rozłączono")
        _batteryLevel.postValue(null)
        _hrvRmssd.postValue(null)
        _sensorContact.postValue(false)
        recentRRList.clear()
        _hrvHistory.postValue(emptyList())
    }
}