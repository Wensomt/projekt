package com.wensomt.projekt

/**
 * A data class representing a single heart rate measurement with HRV, RR interval and a timestamp.
 */
data class HeartRateRecord(
    val timestamp: Long,
    val heartRate: Int,
    val hrv: Double? = null,
    val rrInterval: Int? = null
)