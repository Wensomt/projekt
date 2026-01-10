package com.wensomt.projekt

import android.app.Application

/**
 * Globalna inicjalizacja rzeczy typu CrashHandler.
 * Dzięki temu działa niezależnie od tego, która aktywność akurat padnie.
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashHandler.initialize(this)
    }
}
