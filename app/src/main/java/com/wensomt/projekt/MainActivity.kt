package com.wensomt.projekt

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

@SuppressLint("MissingPermission")
class MainActivity : AppCompatActivity() {

    companion object {
        // Key for the result intent
        const val EXTRA_DEVICE_ADDRESS = "DEVICE_ADDRESS"
    }

    private lateinit var bluetoothAdapter: BluetoothAdapter
    private val discoveredDevices = mutableMapOf<String, BluetoothDevice>()
    private lateinit var deviceListAdapter: DeviceListAdapter
    private var isScanning = false

    private lateinit var progressBar: ProgressBar
    private lateinit var emptyTextView: TextView
    private lateinit var recyclerView: RecyclerView

    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        if (permissions.values.any { !it }) {
            setResult(Activity.RESULT_CANCELED)
            finish()
        } else {
            checkPrerequisites()
        }
    }

    private val requestEnableBluetoothLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            checkPrerequisites()
        } else {
            setResult(Activity.RESULT_CANCELED)
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        title = "Scan for a device"

        progressBar = findViewById(R.id.scan_progress_bar)
        emptyTextView = findViewById(R.id.empty_text_view)
        recyclerView = findViewById(R.id.devices_recycler_view)

        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = bluetoothManager.adapter

        setupRecyclerView()
    }

    override fun onResume() {
        super.onResume()
        checkPermissionsAndPrerequisites()
    }

    private fun setupRecyclerView() {
        recyclerView.layoutManager = LinearLayoutManager(this)
        deviceListAdapter = DeviceListAdapter(ArrayList()) { device ->
            stopScan()
            // Just return the address as a result and finish.
            val resultIntent = Intent().apply {
                putExtra(EXTRA_DEVICE_ADDRESS, device.address)
            }
            setResult(Activity.RESULT_OK, resultIntent)
            finish()
        }
        recyclerView.adapter = deviceListAdapter
    }

    private fun isLocationEnabled(): Boolean {
        val locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) || locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }

    private fun checkPermissionsAndPrerequisites() {
        val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        val missingPermissions = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missingPermissions.isNotEmpty()) {
            requestPermissionLauncher.launch(missingPermissions.toTypedArray())
        } else {
            checkPrerequisites()
        }
    }

    private fun checkPrerequisites() {
        if (!bluetoothAdapter.isEnabled) {
            val enableBtIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            requestEnableBluetoothLauncher.launch(enableBtIntent)
        } else if (!isLocationEnabled()) {
            showLocationRequiredDialog()
        } else {
            startScan()
        }
    }

    private fun showLocationRequiredDialog() {
        AlertDialog.Builder(this)
            .setTitle("Location Services Required")
            .setMessage("This app requires Location Services to be enabled to find Bluetooth devices.")
            .setPositiveButton("Open Settings") { _, _ ->
                val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                startActivity(intent)
            }
            .setNegativeButton("Cancel") { _, _ ->
                 setResult(Activity.RESULT_CANCELED)
                 finish()
            }
            .show()
    }

    private fun startScan() {
        if (isScanning) return
        isScanning = true

        progressBar.visibility = View.VISIBLE
        emptyTextView.text = "Scanning for devices..."
        emptyTextView.visibility = View.VISIBLE
        recyclerView.visibility = View.GONE

        discoveredDevices.clear()
        deviceListAdapter.updateData(ArrayList())

        val scanSettings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        bluetoothAdapter.bluetoothLeScanner.startScan(null, scanSettings, leScanCallback)
    }

    private fun stopScan() {
        if (!isScanning) return
        isScanning = false
        bluetoothAdapter.bluetoothLeScanner.stopScan(leScanCallback)
        progressBar.visibility = View.GONE
    }

    private val leScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (result.device.name != null) {
                 if (!discoveredDevices.containsKey(result.device.address)) {
                    discoveredDevices[result.device.address] = result.device
                    deviceListAdapter.updateData(ArrayList(discoveredDevices.values).sortedBy { it.name })
                    emptyTextView.visibility = View.GONE
                    recyclerView.visibility = View.VISIBLE
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        stopScan()
    }
}

class DeviceListAdapter(private var devices: List<BluetoothDevice>, private val onDeviceClick: (BluetoothDevice) -> Unit) : RecyclerView.Adapter<DeviceListAdapter.ViewHolder>() {

    fun updateData(newDevices: List<BluetoothDevice>) {
        this.devices = newDevices
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(android.R.layout.simple_list_item_2, parent, false)
        return ViewHolder(view)
    }

    @SuppressLint("MissingPermission")
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val device = devices[position]
        holder.text1.text = device.name ?: "Unknown Device"
        holder.text2.text = device.address
        holder.itemView.setOnClickListener { onDeviceClick(device) }
    }

    override fun getItemCount() = devices.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val text1: TextView = view.findViewById(android.R.id.text1)
        val text2: TextView = view.findViewById(android.R.id.text2)
    }
}