package com.wensomt.projekt

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlin.math.abs

object HeartRateRepository {
    private const val PREFS_NAME = "heart_rate_prefs"
    private const val HISTORY_KEY = "heart_rate_history"

    private val _currentHeartRate = MutableLiveData<Int?>(null)
    val currentHeartRate: LiveData<Int?> = _currentHeartRate

    private val _connectionStatus = MutableLiveData("Rozłączono")
    val connectionStatus: LiveData<String> = _connectionStatus

    private val _history = MutableLiveData<List<HeartRateRecord>>(emptyList())
    val history: LiveData<List<HeartRateRecord>> = _history

    private val _batteryLevel = MutableLiveData<Int?>(null)
    val batteryLevel: LiveData<Int?> = _batteryLevel

    private val _rrIntervals = MutableLiveData<List<Int>>(emptyList())
    val rrIntervals: LiveData<List<Int>> = _rrIntervals

    private val _rsaMs = MutableLiveData<Int?>(null)
    val rsaMs: LiveData<Int?> = _rsaMs

    private val _irregularityPct = MutableLiveData<Double?>(null)
    val irregularityPct: LiveData<Double?> = _irregularityPct

    private var lastSaveTimestamp = 0L
    private val recentRRList = mutableListOf<Int>()
    private var lastContext: Context? = null

    var latestHR: Int = 0
    var latestRSA: Int? = null
    var latestRR: Int? = null

    fun initialize(context: Context) {
        lastContext = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(HISTORY_KEY, null)
        if (json != null) {
            try {
                val type = object : TypeToken<List<HeartRateRecord>>() {}.type
                _history.value = Gson().fromJson(json, type)
            } catch (_: Exception) { _history.value = emptyList() }
        }
    }

    fun updateHeartRate(rate: Int) {
        latestHR = rate
        _currentHeartRate.postValue(rate)

        val now = System.currentTimeMillis()
        if (now - lastSaveTimestamp >= 2000) {
            val currentList = _history.value?.toMutableList() ?: mutableListOf()
            currentList.add(HeartRateRecord(now, rate, null, _rrIntervals.value?.lastOrNull(), _rsaMs.value, _irregularityPct.value))
            _history.postValue(currentList)
            saveHistory(currentList)
            lastSaveTimestamp = now
        }
    }

    private fun saveHistory(list: List<HeartRateRecord>) {
        lastContext?.let { context ->
            val json = Gson().toJson(list.takeLast(10000))
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(HISTORY_KEY, json).apply()
        }
    }

    fun clearAllHistory(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(HISTORY_KEY).apply()
        _history.postValue(emptyList())
    }

    fun updateRRIntervals(intervals: List<Int>) {
        _rrIntervals.postValue(intervals)
        latestRR = intervals.lastOrNull()
        recentRRList.addAll(intervals)
        while (recentRRList.size > 200) recentRRList.removeAt(0)
        computeRsaAndIrregularity()
    }

    private fun computeRsaAndIrregularity() {
        val rsaWindow = recentRRList.takeLast(20)
        if (rsaWindow.size >= 4) {
            val rsa = (rsaWindow.maxOrNull() ?: 0) - (rsaWindow.minOrNull() ?: 0)
            latestRSA = rsa
            _rsaMs.postValue(rsa)
        } else {
            latestRSA = null
            _rsaMs.postValue(null)
        }
    }

    fun updateConnectionStatus(status: String) {
        _connectionStatus.postValue(status)
        if (status == "Rozłączono" || status.contains("Błąd")) resetLiveValues()
    }

    fun resetLiveValues() {
        latestHR = 0
        latestRSA = null
        latestRR = null
        _currentHeartRate.postValue(null)
        _rsaMs.postValue(null)
        _rrIntervals.postValue(emptyList())
    }

    fun updateBattery(level: Int) = _batteryLevel.postValue(level)
    fun clearSavedDevice(context: Context) {
        context.getSharedPreferences("ble_prefs", Context.MODE_PRIVATE).edit().clear().apply()
        resetLiveValues()
    }
}