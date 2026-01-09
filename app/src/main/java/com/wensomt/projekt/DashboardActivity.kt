package com.wensomt.projekt

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DashboardActivity : AppCompatActivity() {

    private lateinit var connectionStatusTextView: TextView
    private lateinit var currentHeartRateTextView: TextView
    private lateinit var historyRecyclerView: RecyclerView
    private lateinit var historyAdapter: HistoryAdapter

    private val scanDeviceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val address = result.data?.getStringExtra(MainActivity.EXTRA_DEVICE_ADDRESS)
            if (address != null) {
                getSharedPreferences("ble_prefs", Context.MODE_PRIVATE).edit()
                    .putString("saved_device_address", address)
                    .apply()
                initializeDashboard()
            } else {
                Toast.makeText(this, "Could not get device address.", Toast.LENGTH_SHORT).show()
                finish()
            }
        } else {
            Toast.makeText(this, "Device scanning was cancelled.", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
    
    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isGranted) {
            // Permission is granted, we can now check for a saved device.
            checkSavedDeviceAndProceed()
        } else {
            Toast.makeText(this, "Notification permission is required for the background service.", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HeartRateRepository.initialize(applicationContext)
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            checkSavedDeviceAndProceed()
        }
    }
    
    private fun checkSavedDeviceAndProceed() {
        val prefs = getSharedPreferences("ble_prefs", Context.MODE_PRIVATE)
        val savedDeviceAddress = prefs.getString("saved_device_address", null)

        if (savedDeviceAddress == null) {
            val scanIntent = Intent(this, MainActivity::class.java)
            scanDeviceLauncher.launch(scanIntent)
        } else {
            initializeDashboard()
        }
    }

    private fun initializeDashboard() {
        setContentView(R.layout.activity_dashboard)
        connectionStatusTextView = findViewById(R.id.connection_status_text_view)
        currentHeartRateTextView = findViewById(R.id.current_heart_rate_text_view)
        historyRecyclerView = findViewById(R.id.history_recycler_view)

        setupRecyclerView()
        observeRepositoryData()

        val serviceIntent = Intent(this, BluetoothService::class.java)
        startService(serviceIntent)
    }

    private fun setupRecyclerView() {
        historyAdapter = HistoryAdapter(emptyList())
        historyRecyclerView.layoutManager = LinearLayoutManager(this).apply {
            reverseLayout = true
            stackFromEnd = true
        }
        historyRecyclerView.adapter = historyAdapter
    }

    private fun observeRepositoryData() {
        HeartRateRepository.connectionStatus.observe(this) { status ->
            connectionStatusTextView.text = status
        }

        HeartRateRepository.currentHeartRate.observe(this) { heartRate ->
            currentHeartRateTextView.text = heartRate?.toString() ?: "--"
        }

        HeartRateRepository.history.observe(this) { history ->
            historyAdapter.updateData(history)
            if (history.isNotEmpty()) {
                historyRecyclerView.scrollToPosition(history.size - 1)
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_forget_device -> {
                val serviceIntent = Intent(this, BluetoothService::class.java)
                stopService(serviceIntent)
                HeartRateRepository.clearSavedDevice(applicationContext)

                // Relaunch the scanner by restarting the activity
                val intent = Intent(this, DashboardActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                finish()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }
}

class HistoryAdapter(private var records: List<HeartRateRecord>) : RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    fun updateData(newRecords: List<HeartRateRecord>) {
        this.records = newRecords
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(android.R.layout.simple_list_item_2, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val record = records[position]
        holder.text1.text = "${record.heartRate} bpm"
        holder.text2.text = dateFormat.format(Date(record.timestamp))
    }

    override fun getItemCount() = records.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val text1: TextView = view.findViewById(android.R.id.text1)
        val text2: TextView = view.findViewById(android.R.id.text2)
    }
}