package com.wensomt.projekt

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.util.UUID

@SuppressLint("MissingPermission")
class BluetoothService : Service() {

    private val CHANNEL_ID = "BluetoothServiceChannel"
    private var bluetoothAdapter: BluetoothAdapter? = null
    private var bluetoothGatt: BluetoothGatt? = null

    // UUIDs
    private val HR_SERVICE = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    private val HR_MEASUREMENT = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    private val BATTERY_SERVICE = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    private val BATTERY_LEVEL = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
    private val DEVICE_INFO_SERVICE = UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")
    private val FIRMWARE_REVISION = UUID.fromString("00002a26-0000-1000-8000-00805f9b34fb")
    private val CONFIG_DESCRIPTOR = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                if (state == BluetoothAdapter.STATE_OFF) {
                    HeartRateRepository.updateConnectionStatus("Bluetooth wyłączony")
                    stopSelf()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        HeartRateRepository.initialize(applicationContext)
        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = bluetoothManager.adapter
        registerReceiver(bluetoothReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        startForeground(1, createNotification("Inicjalizacja..."))
        val address = getSharedPreferences("ble_prefs", Context.MODE_PRIVATE).getString("saved_device_address", null)
        if (address.isNullOrEmpty() || bluetoothAdapter?.isEnabled == false) {
            stopSelf()
            return START_NOT_STICKY
        }
        connectToDevice(address)
        return START_STICKY
    }

    private fun connectToDevice(address: String) {
        val device = bluetoothAdapter?.getRemoteDevice(address) ?: return
        HeartRateRepository.updateConnectionStatus("Łączenie...")
        bluetoothGatt = device.connectGatt(this, false, gattCallback)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    HeartRateRepository.updateConnectionStatus("Połączono")
                    gatt.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    HeartRateRepository.updateConnectionStatus("Rozłączono")
                    Thread { Thread.sleep(3000); if (bluetoothGatt != null) connectToDevice(gatt.device.address) }.start()
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                // 1. Heart Rate
                gatt.getService(HR_SERVICE)?.getCharacteristic(HR_MEASUREMENT)?.let { char ->
                    gatt.setCharacteristicNotification(char, true)
                    char.getDescriptor(CONFIG_DESCRIPTOR)?.let { desc ->
                        desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        gatt.writeDescriptor(desc)
                    }
                }
                // 2. Battery
                gatt.getService(BATTERY_SERVICE)?.getCharacteristic(BATTERY_LEVEL)?.let { char ->
                    gatt.setCharacteristicNotification(char, true)
                    gatt.readCharacteristic(char)
                }
                // 3. Firmware - Ignored as per request, but we can still read it to discover services
                gatt.getService(DEVICE_INFO_SERVICE)?.getCharacteristic(FIRMWARE_REVISION)?.let { char ->
                    gatt.readCharacteristic(char)
                }
            }
        }

        override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                processCharacteristic(characteristic)
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            processCharacteristic(characteristic)
        }
    }

    private fun processCharacteristic(characteristic: BluetoothGattCharacteristic) {
        when (characteristic.uuid) {
            HR_MEASUREMENT -> parseHr(characteristic.value)
            BATTERY_LEVEL -> {
                val battery = characteristic.value[0].toInt()
                HeartRateRepository.updateBattery(battery)
            }
            FIRMWARE_REVISION -> {
                // Firmware ignored as per request
            }
        }
    }

    private fun parseHr(data: ByteArray) {
        if (data.isEmpty()) return
        val flags = data[0].toInt()
        val format = if ((flags and 0x01) != 0) BluetoothGattCharacteristic.FORMAT_UINT16 else BluetoothGattCharacteristic.FORMAT_UINT8
        var offset = 1
        val hr = if (format == BluetoothGattCharacteristic.FORMAT_UINT8) data[offset++].toInt() and 0xFF else (data[offset++].toInt() and 0xFF) or ((data[offset++].toInt() and 0xFF) shl 8)
        
        // Sensor contact
        val contactStatus = if ((flags and 0x04) != 0) (flags and 0x02) != 0 else true
        
        // RR Intervals
        val rrPresent = (flags and 0x10) != 0
        val rrIntervals = mutableListOf<Int>()
        if (rrPresent) {
            while (offset < data.size) {
                val rr = (data[offset++].toInt() and 0xFF) or ((data[offset++].toInt() and 0xFF) shl 8)
                rrIntervals.add((rr.toDouble() / 1024.0 * 1000.0).toInt())
            }
        }

        HeartRateRepository.updateHeartRate(hr)
        HeartRateRepository.updateSensorContact(contactStatus)
        if (rrIntervals.isNotEmpty()) {
            HeartRateRepository.updateRRIntervals(rrIntervals)
        }
        updateNotification("Tętno: $hr BPM")
    }

    private fun createNotification(text: String): android.app.Notification {
        val intent = Intent(this, DashboardActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Monitor Geoid")
            .setContentText(text)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "BLE_Channel", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(1, createNotification(text))
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(bluetoothReceiver)
        bluetoothGatt?.close()
        bluetoothGatt = null
    }

    override fun onBind(intent: Intent?): IBinder? = null
}