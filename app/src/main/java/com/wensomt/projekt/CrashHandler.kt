package com.wensomt.projekt

import android.content.Context
import android.content.Intent
import android.util.Log
import kotlin.system.exitProcess

class CrashHandler(private val context: Context) : Thread.UncaughtExceptionHandler {
    private val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        val stackTrace = Log.getStackTraceString(throwable)
        
        val intent = Intent(context, ErrorActivity::class.java).apply {
            putExtra("error_log", stackTrace)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        
        context.startActivity(intent)
        
        // Kill the crashed process
        android.os.Process.killProcess(android.os.Process.myPid())
        exitProcess(10)
    }

    companion object {
        fun initialize(context: Context) {
            val handler = CrashHandler(context)
            Thread.setDefaultUncaughtExceptionHandler(handler)
        }
    }
}