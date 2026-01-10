package com.wensomt.projekt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.switchmaterial.SwitchMaterial

class MainActivity : AppCompatActivity() {

    private var bluetoothAdapter: BluetoothAdapter? = null
    private val scanResultsMap = mutableMapOf<String, ScanResult>()
    private lateinit var deviceListAdapter: DeviceListAdapter
    private var isScanning = false

    private lateinit var progressIndicator: LinearProgressIndicator
    private lateinit var emptyView: FrameLayout
    private lateinit var emptyTextView: TextView
    private lateinit var recyclerView: RecyclerView
    private lateinit var bluetoothSwitch: SwitchMaterial

    private val bleStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)
                syncSwitchAndUi()
                if (state == BluetoothAdapter.STATE_ON) startScan()
                else if (state == BluetoothAdapter.STATE_OFF) {
                    stopScan()
                    clearResults()
                }
            }
        }
    }

    private val requestBluetoothHandler = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        syncSwitchAndUi()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        
        progressIndicator = findViewById(R.id.scan_progress_indicator)
        emptyView = findViewById(R.id.empty_view)
        emptyTextView = findViewById(R.id.empty_text_view)
        recyclerView = findViewById(R.id.devices_recycler_view)
        bluetoothSwitch = findViewById(R.id.switch_bluetooth)

        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = bluetoothManager.adapter

        bluetoothSwitch.setOnClickListener {
            if (bluetoothSwitch.isChecked) {
                if (bluetoothAdapter?.isEnabled == false) {
                    requestBluetoothHandler.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    bluetoothSwitch.isChecked = false
                }
            } else {
                startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                bluetoothSwitch.isChecked = true 
            }
        }

        setupRecyclerView()
        registerReceiver(bleStateReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
    }

    private fun syncSwitchAndUi() {
        val isEnabled = bluetoothAdapter?.isEnabled == true
        bluetoothSwitch.isChecked = isEnabled
        emptyTextView.text = if (!isEnabled) "Włącz Bluetooth, aby rozpocząć" else "Szukanie urządzeń..."
        if (!isEnabled) clearResults()
    }

    private fun clearResults() {
        scanResultsMap.clear()
        deviceListAdapter.updateData(emptyList())
        recyclerView.visibility = View.GONE
        emptyView.visibility = View.VISIBLE
    }

    override fun onResume() {
        super.onResume()
        syncSwitchAndUi()
        checkPermissions()
    }

    private fun checkPermissions() {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.BLUETOOTH_SCAN)
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        
        // UPRAWNIENIE DO POWIADOMIEŃ (Wymagane dla Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val missing = permissions.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            checkSavedDeviceAndProceed()
        } else {
            requestPermissionLauncher.launch(missing.toTypedArray())
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        if (results.values.all { it }) checkSavedDeviceAndProceed()
    }

    private fun checkSavedDeviceAndProceed() {
        val savedAddress = getSharedPreferences("ble_prefs", Context.MODE_PRIVATE).getString("saved_device_address", null)
        if (!savedAddress.isNullOrEmpty()) {
            startActivity(Intent(this, DashboardActivity::class.java))
            finish()
        } else {
            if (bluetoothAdapter?.isEnabled == true) startScan()
        }
    }

    @SuppressLint("MissingPermission")
    private fun startScan() {
        if (isScanning || bluetoothAdapter?.isEnabled == false) return
        isScanning = true
        progressIndicator.visibility = View.VISIBLE
        bluetoothAdapter?.bluetoothLeScanner?.startScan(null, android.bluetooth.le.ScanSettings.Builder().build(), leScanCallback)
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        if (!isScanning) return
        isScanning = false
        progressIndicator.visibility = View.INVISIBLE
        try { bluetoothAdapter?.bluetoothLeScanner?.stopScan(leScanCallback) } catch (e: Exception) {}
    }

    private val leScanCallback = object : android.bluetooth.le.ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: result.device.name ?: ""
            val uuids = result.scanRecord?.serviceUuids?.map { it.uuid.toString().uppercase() } ?: emptyList()
            
            if (uuids.any { it.contains("180D") } || name.contains("Geoid", true) || name.contains("HS500", true)) {
                scanResultsMap[result.device.address] = result
                runOnUiThread {
                    val list = scanResultsMap.values.toList().sortedByDescending { it.rssi }
                    deviceListAdapter.updateData(list)
                    recyclerView.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
                    emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                }
            }
        }
    }

    private fun setupRecyclerView() {
        recyclerView.layoutManager = LinearLayoutManager(this)
        deviceListAdapter = DeviceListAdapter(emptyList()) { device ->
            stopScan()
            getSharedPreferences("ble_prefs", Context.MODE_PRIVATE).edit().putString("saved_device_address", device.address).apply()
            startActivity(Intent(this, DashboardActivity::class.java))
            finish()
        }
        recyclerView.adapter = deviceListAdapter
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(bleStateReceiver) } catch (e: Exception) {}
    }
}

class DeviceListAdapter(private var results: List<ScanResult>, private val onDeviceClick: (BluetoothDevice) -> Unit) : RecyclerView.Adapter<DeviceListAdapter.ViewHolder>() {
    fun updateData(newResults: List<ScanResult>) { this.results = newResults; notifyDataSetChanged() }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_device, parent, false)
        return ViewHolder(view)
    }
    @SuppressLint("MissingPermission")
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val result = results[position]
        holder.tvName.text = result.scanRecord?.deviceName ?: result.device.name ?: "Czujnik Monitora"
        holder.tvAddress.text = result.device.address
        holder.itemView.setOnClickListener { onDeviceClick(result.device) }
        holder.btnConnect.setOnClickListener { onDeviceClick(result.device) }
    }
    override fun getItemCount() = results.size
    class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
        val tvName: TextView = v.findViewById(R.id.tv_device_name)
        val tvAddress: TextView = v.findViewById(R.id.tv_device_address)
        val btnConnect: View = v.findViewById(R.id.btn_connect_ui)
    }
}