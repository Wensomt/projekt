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
import android.widget.ImageView
import android.widget.LinearLayout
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
    private lateinit var emptyView: LinearLayout
    private lateinit var emptyTextView: TextView
    private lateinit var recyclerView: RecyclerView
    private lateinit var bluetoothSwitch: SwitchMaterial

    private val bleStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)
                syncSwitchAndUi()
                
                when (state) {
                    BluetoothAdapter.STATE_ON -> {
                        startScan()
                    }
                    BluetoothAdapter.STATE_OFF -> {
                        stopScan()
                        clearResults()
                    }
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
            val isCurrentlyOn = bluetoothAdapter?.isEnabled == true
            if (bluetoothSwitch.isChecked) {
                // Chcemy włączyć
                if (!isCurrentlyOn) {
                    val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                    requestBluetoothHandler.launch(intent)
                    bluetoothSwitch.isChecked = false // Czekamy na wynik systemowy
                }
            } else {
                // Chcemy wyłączyć -> Przekierowujemy do ustawień (Android nie pozwala apkOM na disable())
                val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                startActivity(intent)
                // Przywracamy stan wizualny, dopóki system nie wyśle sygnału o wyłączeniu
                bluetoothSwitch.isChecked = true 
            }
        }

        setupRecyclerView()
        registerReceiver(bleStateReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
    }

    private fun syncSwitchAndUi() {
        val isEnabled = bluetoothAdapter?.isEnabled == true
        bluetoothSwitch.isChecked = isEnabled
        if (!isEnabled) {
            clearResults()
            emptyTextView.text = "Włącz Bluetooth, aby rozpocząć"
        } else {
            emptyTextView.text = "Szukanie urządzeń..."
        }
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
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.ACCESS_FINE_LOCATION)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        if (permissions.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }) {
            checkSavedDeviceAndProceed()
        } else {
            requestPermissionLauncher.launch(permissions)
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        if (permissions.values.all { it }) {
            checkSavedDeviceAndProceed()
        }
    }

    private fun checkSavedDeviceAndProceed() {
        val prefs = getSharedPreferences("ble_prefs", Context.MODE_PRIVATE)
        val savedAddress = prefs.getString("saved_device_address", null)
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
        scanResultsMap.clear()
        deviceListAdapter.updateData(emptyList())
        
        progressIndicator.visibility = View.VISIBLE
        emptyView.visibility = if (scanResultsMap.isEmpty()) View.VISIBLE else View.GONE
        
        bluetoothAdapter?.bluetoothLeScanner?.startScan(null, android.bluetooth.le.ScanSettings.Builder().build(), leScanCallback)
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        if (!isScanning) return
        isScanning = false
        progressIndicator.visibility = View.INVISIBLE
        try {
            bluetoothAdapter?.bluetoothLeScanner?.stopScan(leScanCallback)
        } catch (e: Exception) {}
    }

    private val leScanCallback = object : android.bluetooth.le.ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val record = result.scanRecord
            val uuids = record?.serviceUuids?.map { it.uuid.toString().uppercase() } ?: emptyList()
            val name = record?.deviceName ?: result.device.name ?: ""
            
            if (uuids.any { it.contains("180D") } || name.contains("Geoid", true) || name.contains("HS500", true)) {
                scanResultsMap[result.device.address] = result
                runOnUiThread {
                    val list = scanResultsMap.values.toList().sortedByDescending { it.rssi }
                    deviceListAdapter.updateData(list)
                    recyclerView.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
                    emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                    if (list.isNotEmpty()) emptyTextView.text = "Znaleziono urządzenia"
                }
            }
        }
    }

    private fun setupRecyclerView() {
        recyclerView.layoutManager = LinearLayoutManager(this)
        deviceListAdapter = DeviceListAdapter(emptyList()) { device ->
            stopScan()
            getSharedPreferences("ble_prefs", Context.MODE_PRIVATE).edit()
                .putString("saved_device_address", device.address)
                .apply()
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

class DeviceListAdapter(
    private var results: List<ScanResult>, 
    private val onDeviceClick: (BluetoothDevice) -> Unit
) : RecyclerView.Adapter<DeviceListAdapter.ViewHolder>() {

    fun updateData(newResults: List<ScanResult>) {
        this.results = newResults
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_device, parent, false)
        return ViewHolder(view)
    }

    @SuppressLint("MissingPermission")
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val result = results[position]
        val name = result.scanRecord?.deviceName ?: result.device.name ?: "Czujnik Monitora"
        
        holder.tvName.text = name
        holder.itemView.setOnClickListener { onDeviceClick(result.device) }
        holder.btnConnect.setOnClickListener { onDeviceClick(result.device) }
    }

    override fun getItemCount() = results.size
    class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
        val tvName: TextView = v.findViewById(R.id.tv_device_name)
        val btnConnect: View = v.findViewById(R.id.btn_connect_ui)
    }
}