package com.wensomt.projekt

/**
 * Pojedynczy rekord do historii.
 *
 * Ważne:
 * - "hrv" zostawione dla kompatybilności ze starszymi zapisami (beta).
 * - W trybie real‑time pokazujemy RSA + regularność rytmu (bardziej wiarygodne "na żywo").
 */
data class HeartRateRecord(
    val timestamp: Long,
    val heartRate: Int,

    // Kompatybilność (stare zapisy)
    val hrv: Double? = null,

    // Ostatni RR (ms) w momencie zapisu
    val rrInterval: Int? = null,

    // RSA = max(RR) - min(RR) w krótkim oknie (ms)
    val rsa: Int? = null,

    // Procent "podejrzanych" RR w oknie (screening nieregularności), 0..100
    val irregularityPct: Double? = null
)
