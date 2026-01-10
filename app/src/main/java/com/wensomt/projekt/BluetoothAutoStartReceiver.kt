package com.wensomt.projekt

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class BluetoothAutoStartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val prefs = context.getSharedPreferences("ble_prefs", Context.MODE_PRIVATE)
        val savedAddress = prefs.getString("saved_device_address", null)

        if (savedAddress != null) {
            when (action) {
                Intent.ACTION_BOOT_COMPLETED -> {
                    startBleService(context)
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    if (state == BluetoothAdapter.STATE_ON) {
                        startBleService(context)
                    }
                }
            }
        }
    }

    private fun startBleService(context: Context) {
        val serviceIntent = Intent(context, BluetoothService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }
    }
}