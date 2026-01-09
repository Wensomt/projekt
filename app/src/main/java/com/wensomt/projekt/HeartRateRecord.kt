package com.wensomt.projekt

/**
 * A simple data class representing a single heart rate measurement with a timestamp.
 */
data class HeartRateRecord(
    val timestamp: Long,
    val heartRate: Int
)