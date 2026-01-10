package com.wensomt.projekt

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.*
import android.util.Log
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import java.util.UUID

@SuppressLint("MissingPermission")
class BluetoothService : Service() {

    private val TAG = "BLE_SERVICE"
    private val CHANNEL_ID = "BluetoothServiceChannel"
    private var bluetoothGatt: BluetoothGatt? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    
    private var connectionState = BluetoothProfile.STATE_DISCONNECTED
    private var serviceStartTime = 0L
    private var lastDataTime = 0L
    private var savedAddress: String? = null

    private val HR_SERVICE = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    private val HR_MEASUREMENT = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    private val BATTERY_SERVICE = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    private val BATTERY_LEVEL = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
    private val CONFIG_DESCRIPTOR = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    // Pojedyncza pętla zarządzająca wszystkim (raz na sekundę)
    private val maintenanceTask = object : Runnable {
        override fun run() {
            if (serviceStartTime == 0L) return
            
            val now = System.currentTimeMillis()
            val elapsedSec = (now - serviceStartTime) / 1000
            
            // 1. Sprawdzanie czy dane płyną (Watchdog)
            if (connectionState == BluetoothProfile.STATE_CONNECTED && lastDataTime > 0) {
                if (now - lastDataTime > 10000) { // 10s bez tętna = restart
                    Log.w(TAG, "Brak danych od 10s. Restartowanie...")
                    reconnect()
                }
            }

            // 2. Keep-Alive (co 60 sekund odczyt baterii)
            if (connectionState == BluetoothProfile.STATE_CONNECTED && elapsedSec % 60 == 0L) {
                val char = bluetoothGatt?.getService(BATTERY_SERVICE)?.getCharacteristic(BATTERY_LEVEL)
                if (char != null) bluetoothGatt?.readCharacteristic(char)
                bluetoothGatt?.readRemoteRssi()
            }

            // 3. Aktualizacja UI
            val status = when(connectionState) {
                BluetoothProfile.STATE_CONNECTED -> "✅ POŁĄCZONO"
                BluetoothProfile.STATE_CONNECTING -> "⏳ ŁĄCZENIE"
                else -> "⚠️ ROZŁĄCZONO"
            }
            updateNotification(HeartRateRepository.latestHR, HeartRateRepository.latestRSA, HeartRateRepository.latestRR, "$status (${elapsedSec}s)")
            
            mainHandler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        HeartRateRepository.initialize(applicationContext)
        serviceStartTime = System.currentTimeMillis()
        
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HR:Monitor")
        wakeLock?.acquire()

        registerReceiver(bluetoothReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
        mainHandler.post(maintenanceTask)
    }

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i?.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_OFF) {
                connectionState = BluetoothProfile.STATE_DISCONNECTED
                HeartRateRepository.updateConnectionStatus("Bluetooth wyłączony")
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        startForeground(1, createCustomNotification(0, null, null, "STARTOWANIE..."), 
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0)
        
        savedAddress = getSharedPreferences("ble_prefs", Context.MODE_PRIVATE).getString("saved_device_address", null)
        if (connectionState == BluetoothProfile.STATE_DISCONNECTED) reconnect()
        
        return START_STICKY
    }

    private fun reconnect() {
        val address = savedAddress ?: return
        val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (adapter?.isEnabled != true) return

        bluetoothGatt?.disconnect()
        bluetoothGatt?.close()
        
        connectionState = BluetoothProfile.STATE_CONNECTING
        HeartRateRepository.updateConnectionStatus("Łączenie...")
        
        val device = adapter.getRemoteDevice(address)
        // autoConnect = false dla pierwszego połączenia, by uniknąć "wiszenia"
        bluetoothGatt = device.connectGatt(this, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            connectionState = newState
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                lastDataTime = System.currentTimeMillis()
                HeartRateRepository.updateConnectionStatus("Połączono")
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                HeartRateRepository.updateConnectionStatus("Rozłączono")
                mainHandler.postDelayed({ if (connectionState == BluetoothProfile.STATE_DISCONNECTED) reconnect() }, 3000)
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
                
                val hrChar = gatt.getService(HR_SERVICE)?.getCharacteristic(HR_MEASUREMENT)
                hrChar?.let {
                    gatt.setCharacteristicNotification(it, true)
                    it.getDescriptor(CONFIG_DESCRIPTOR)?.let { desc ->
                        desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        gatt.writeDescriptor(desc)
                    }
                }
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (characteristic.uuid == HR_MEASUREMENT) {
                lastDataTime = System.currentTimeMillis()
                val data = characteristic.value ?: return
                val hr = if ((data[0].toInt() and 0x01) == 0) data[1].toInt() and 0xFF else (data[1].toInt() and 0xFF) or ((data[2].toInt() and 0xFF) shl 8)
                
                val rrList = mutableListOf<Int>()
                if ((data[0].toInt() and 0x10) != 0) {
                    var offset = if ((data[0].toInt() and 0x01) == 0) 2 else 3
                    while (offset + 1 < data.size) {
                        val rr = (data[offset++].toInt() and 0xFF) or ((data[offset++].toInt() and 0xFF) shl 8)
                        rrList.add((rr.toDouble() / 1024.0 * 1000.0).toInt())
                    }
                }
                HeartRateRepository.updateHeartRate(hr)
                if (rrList.isNotEmpty()) HeartRateRepository.updateRRIntervals(rrList)
            }
        }
    }

    private fun createCustomNotification(hr: Int, rsa: Int?, rr: Int?, status: String): Notification {
        val intent = PendingIntent.getActivity(this, 0, Intent(this, DashboardActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val remoteViews = RemoteViews(packageName, R.layout.notification_custom)
        remoteViews.setTextViewText(R.id.noti_status_text, status)
        remoteViews.setTextViewText(R.id.noti_hr_value, if (hr > 0) "$hr BPM" else "-- BPM")
        remoteViews.setTextViewText(R.id.noti_rsa_value, if (rsa != null && hr > 0) "$rsa ms" else "-- ms")
        remoteViews.setTextViewText(R.id.noti_rr_value, if (rr != null && hr > 0) "$rr ms" else "-- ms")

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_heart_pulse)
            .setCustomContentView(remoteViews)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(intent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "BLE Monitor", NotificationManager.IMPORTANCE_HIGH)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun updateNotification(hr: Int, rsa: Int?, rr: Int?, status: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(1, createCustomNotification(hr, rsa, rr, status))
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        wakeLock?.let { if (it.isHeld) it.release() }
        bluetoothGatt?.close()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null
}