package com.wensomt.projekt

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import java.util.UUID

@SuppressLint("MissingPermission")
class BluetoothService : Service() {

    private val CHANNEL_ID = "BluetoothServiceChannel"
    private val TAG = "BluetoothService"

    private lateinit var bluetoothAdapter: BluetoothAdapter
    private var bluetoothGatt: BluetoothGatt? = null

    private val HEART_RATE_SERVICE_UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    private val HEART_RATE_MEASUREMENT_CHAR_UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    private val CLIENT_CHARACTERISTIC_CONFIG_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    override fun onCreate() {
        super.onCreate()
        HeartRateRepository.initialize(applicationContext)
        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = bluetoothManager.adapter
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        startForeground(1, createNotification("Initializing..."))

        val deviceAddress = getSharedPreferences("ble_prefs", Context.MODE_PRIVATE).getString("saved_device_address", null)

        if (deviceAddress == null) {
            Log.w(TAG, "No saved device address. Stopping service.")
            stopSelf()
            return START_NOT_STICKY
        }

        connectToDevice(deviceAddress)
        return START_STICKY
    }

    private fun connectToDevice(address: String) {
        val device = bluetoothAdapter.getRemoteDevice(address)
        if (device != null) {
            HeartRateRepository.updateConnectionStatus("Connecting to ${device.name ?: address}...")
            updateNotification("Connecting...")
            bluetoothGatt?.close() // Close any existing connection
            bluetoothGatt = device.connectGatt(this, false, gattCallback)
        } else {
            val errorMsg = "Device with address $address not found."
            HeartRateRepository.updateConnectionStatus(errorMsg)
            updateNotification(errorMsg)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            val deviceName = gatt.device.name ?: gatt.device.address
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    Log.i(TAG, "Connected to GATT server.")
                    val statusText = "Connected to $deviceName. Discovering services..."
                    HeartRateRepository.updateConnectionStatus(statusText)
                    updateNotification(statusText)
                    gatt.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    Log.i(TAG, "Disconnected from GATT server.")
                    val statusText = "Disconnected from $deviceName"
                    HeartRateRepository.updateConnectionStatus(statusText)
                    updateNotification(statusText)
                    // Aggressive reconnection removed to prevent connection loops.
                    // A robust app would have a backoff strategy or a manual reconnect option.
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                Log.i(TAG, "Services discovered.")
                enableHeartRateNotifications(gatt)
            } else {
                Log.w(TAG, "onServicesDiscovered received error: $status")
                val errorMsg = "Service discovery failed: $status"
                HeartRateRepository.updateConnectionStatus(errorMsg)
                updateNotification(errorMsg)
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (HEART_RATE_MEASUREMENT_CHAR_UUID == characteristic.uuid) {
                val heartRate = parseHeartRate(value)
                if (heartRate > 0) {
                    HeartRateRepository.updateHeartRate(heartRate)
                    updateNotification("Heart Rate: $heartRate")
                }
            }
        }
    }

    private fun enableHeartRateNotifications(gatt: BluetoothGatt) {
        val service = gatt.getService(HEART_RATE_SERVICE_UUID)
        val characteristic = service?.getCharacteristic(HEART_RATE_MEASUREMENT_CHAR_UUID)
        if (characteristic != null) {
            gatt.setCharacteristicNotification(characteristic, true)
            val descriptor = characteristic.getDescriptor(CLIENT_CHARACTERISTIC_CONFIG_UUID)
            if (descriptor != null) {
                descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                gatt.writeDescriptor(descriptor)
                val statusText = "Monitoring Heart Rate..."
                HeartRateRepository.updateConnectionStatus(statusText)
                updateNotification(statusText)
            } else {
                 val errorMsg = "Could not find descriptor for Heart Rate notification."
                 HeartRateRepository.updateConnectionStatus(errorMsg)
                 updateNotification(errorMsg)
            }
        } else {
            val errorMsg = "Heart Rate Characteristic not found."
            HeartRateRepository.updateConnectionStatus(errorMsg)
            updateNotification(errorMsg)
        }
    }

    private fun parseHeartRate(value: ByteArray): Int {
        val flag = value[0].toInt()
        val format = if ((flag and 0x01) != 0) BluetoothGattCharacteristic.FORMAT_UINT16 else BluetoothGattCharacteristic.FORMAT_UINT8
        return if (format == BluetoothGattCharacteristic.FORMAT_UINT16) {
            if (value.size >= 3) (value[1].toInt() and 0xFF) or ((value[2].toInt() and 0xFF) shl 8) else 0
        } else {
            if (value.size >= 2) value[1].toInt() and 0xFF else 0
        }
    }

    private fun createNotification(text: String): android.app.Notification {
        val notificationIntent = Intent(this, DashboardActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Heart Rate Monitor")
            .setContentText(text)
            .setSmallIcon(R.mipmap.ic_launcher) // Replace with a proper icon later
            .setContentIntent(pendingIntent)
            .setOnlyAlertOnce(true) // Prevents the notification from making a sound for every update
            .build()
    }

    private fun updateNotification(text: String) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(1, createNotification(text))
    }

    override fun onDestroy() {
        super.onDestroy()
        bluetoothGatt?.close()
        bluetoothGatt = null
        HeartRateRepository.updateConnectionStatus("Service stopped")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(CHANNEL_ID, "Bluetooth Service Channel", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(serviceChannel)
        }
    }
}