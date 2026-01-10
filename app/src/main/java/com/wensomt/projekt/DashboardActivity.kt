package com.wensomt.projekt

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.animation.Animation
import android.view.animation.ScaleAnimation
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.tabs.TabLayout
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class DashboardActivity : AppCompatActivity() {

    private var currentHeartRateTextView: TextView? = null
    private var hrChart: HeartRateChartView? = null
    private var rsaChart: HeartRateChartView? = null
    private var rrChartLive: HeartRateChartView? = null
    private var tvMinHr: TextView? = null
    private var tvMaxHr: TextView? = null
    private var tvSessionTime: TextView? = null
    private var tvHrSelection: TextView? = null
    private var tvRsaSelection: TextView? = null
    private var tvRrSelection: TextView? = null
    private var toolbar: androidx.appcompat.widget.Toolbar? = null
    private var statusDot: View? = null
    private var ivHeartPulse: ImageView? = null
    private var connectionStatusTextView: TextView? = null

    private lateinit var chartTabs: TabLayout

    private var sessionStartTime = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        HeartRateRepository.initialize(applicationContext)
        val prefs = getSharedPreferences("ble_prefs", Context.MODE_PRIVATE)
        val savedAddress = prefs.getString("saved_device_address", null)
        
        if (savedAddress.isNullOrEmpty()) {
            goToScanner()
            return
        }
        
        setContentView(R.layout.activity_dashboard)
        initViews()
        setupCharts()
        setupChartTabs()
        setupInteractions()
        
        findViewById<MaterialButton>(R.id.btn_forget)?.setOnClickListener { forgetAndReset() }
        findViewById<MaterialButton>(R.id.btn_history)?.setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        
        observeRepositoryData()
        startMonitoringService()
        checkBatteryOptimizations()
        
        handler.post(sessionTimerRunnable)
    }

    private fun startMonitoringService() {
        val serviceIntent = Intent(this, BluetoothService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }

    @SuppressLint("BatteryLife")
    private fun checkBatteryOptimizations() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                AlertDialog.Builder(this)
                    .setTitle("Działanie w tle")
                    .setMessage("Aby monitorowanie tętna nie było przerywane po zamknięciu ekranu, wyłącz optymalizację baterii dla tej aplikacji.")
                    .setPositiveButton("Ustawienia") { _, _ ->
                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:$packageName")
                        }
                        startActivity(intent)
                    }
                    .setNegativeButton("Później", null)
                    .show()
            }
        }
    }

    private val sessionTimerRunnable = object : Runnable {
        override fun run() {
            if (sessionStartTime > 0) {
                val seconds = (System.currentTimeMillis() - sessionStartTime) / 1000
                val h = seconds / 3600
                val m = (seconds % 3600) / 60
                val s = seconds % 60
                tvSessionTime?.text = String.format("SESJA: %02d:%02d:%02d", h, m, s)
            }
            handler.postDelayed(this, 1000)
        }
    }

    private fun initViews() {
        currentHeartRateTextView = findViewById(R.id.current_heart_rate_text_view)
        hrChart = findViewById(R.id.hr_chart)
        rsaChart = findViewById(R.id.rsa_chart)
        rrChartLive = findViewById(R.id.rr_chart_live)
        
        hrChart?.maxPoints = 20
        rsaChart?.maxPoints = 20
        rrChartLive?.maxPoints = 20
        
        chartTabs = findViewById(R.id.chart_tabs)
        tvMinHr = findViewById(R.id.tv_min_hr)
        tvMaxHr = findViewById(R.id.tv_max_hr)
        tvSessionTime = findViewById(R.id.tv_session_time)
        tvHrSelection = findViewById(R.id.tv_hr_selection)
        tvRsaSelection = findViewById(R.id.tv_rsa_selection)
        tvRrSelection = findViewById(R.id.tv_rr_selection)
        toolbar = findViewById(R.id.toolbar)
        statusDot = findViewById(R.id.status_dot)
        ivHeartPulse = findViewById(R.id.iv_heart_pulse)
        connectionStatusTextView = findViewById(R.id.connection_status_text_view)
    }

    private fun setupCharts() {
        hrChart?.setColors(Color.parseColor("#E91E63"), Color.parseColor("#15E91E63"))
        rsaChart?.setColors(Color.parseColor("#6366F1"), Color.parseColor("#156366F1"))
        rrChartLive?.setColors(Color.parseColor("#10B981"), Color.parseColor("#1510B981"))

        hrChart?.setThresholds(listOf(50f, 100f, 140f), " bpm")
        rrChartLive?.setThresholds(listOf(1000f, 600f, 428f), " ms")
        rsaChart?.setThresholds(listOf(20f, 50f, 100f), " ms")
    }

    private fun setupChartTabs() {
        chartTabs.removeAllTabs()
        chartTabs.addTab(chartTabs.newTab().setText("Tętno"))
        chartTabs.addTab(chartTabs.newTab().setText("RSA"))
        chartTabs.addTab(chartTabs.newTab().setText("RR"))

        fun show(tabIndex: Int) {
            hrChart?.visibility = if (tabIndex == 0) View.VISIBLE else View.GONE
            rsaChart?.visibility = if (tabIndex == 1) View.VISIBLE else View.GONE
            rrChartLive?.visibility = if (tabIndex == 2) View.VISIBLE else View.GONE
        }

        show(0)
        chartTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) { show(tab.position) }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
    }

    private fun updateSelectionTexts(hr: Float?, rsa: Float?, rr: Float?, time: Long) {
        val timeStr = sdf.format(Date(time))
        tvHrSelection?.text = "Pomiar z godziny $timeStr:\nBPM:${hr?.toInt() ?: "--"}, RSA:${rsa?.toInt() ?: "--"}, RR:${rr?.toInt() ?: "--"}"
    }

    private fun setupInteractions() {
        val syncAll = { time: Long ->
            val history = HeartRateRepository.history.value ?: emptyList()
            val record = history.minByOrNull { abs(it.timestamp - time) }
            record?.let { r ->
                updateSelectionTexts(r.heartRate.toFloat(), r.rsa?.toFloat(), r.rrInterval?.toFloat(), r.timestamp)
                hrChart?.let { findAndSetIndex(it, r.timestamp) }
                rsaChart?.let { findAndSetIndex(it, r.timestamp) }
                rrChartLive?.let { findAndSetIndex(it, r.timestamp) }
            }
        }

        hrChart?.onPointSelected = { _, _, t ->
            hrChart?.isAutoFollow = false
            rsaChart?.isAutoFollow = false
            rrChartLive?.isAutoFollow = false
            syncAll(t)
        }
        rsaChart?.onPointSelected = { _, _, t ->
            hrChart?.isAutoFollow = false
            rsaChart?.isAutoFollow = false
            rrChartLive?.isAutoFollow = false
            syncAll(t)
        }
        rrChartLive?.onPointSelected = { _, _, t ->
            hrChart?.isAutoFollow = false
            rsaChart?.isAutoFollow = false
            rrChartLive?.isAutoFollow = false
            syncAll(t)
        }
    }

    private fun findAndSetIndex(chart: HeartRateChartView, time: Long) {
        var bestIdx = -1
        var minDiff = Long.MAX_VALUE
        for (i in 0 until chart.getDataSize()) {
            val t = chart.getTimeAt(i) ?: continue
            val diff = abs(t - time)
            if (diff < minDiff) {
                minDiff = diff
                bestIdx = i
            }
        }
        if (bestIdx != -1) chart.setSelection(bestIdx)
    }

    private fun startHeartAnimation(bpm: Int) {
        ivHeartPulse?.clearAnimation()
        if (bpm <= 0) return
        val duration = (60000 / bpm).toLong()
        val pulse = ScaleAnimation(1.0f, 1.2f, 1.0f, 1.2f, Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.5f).apply {
            setDuration(duration / 2)
            repeatCount = Animation.INFINITE
            repeatMode = Animation.REVERSE
        }
        ivHeartPulse?.startAnimation(pulse)
    }

    private fun observeRepositoryData() {
        HeartRateRepository.connectionStatus.observe(this) { status ->
            connectionStatusTextView?.text = status
            statusDot?.setBackgroundResource(if (status == "Połączono") R.drawable.shape_dot_green else R.drawable.shape_dot_red)
            if (status == "Połączono" && sessionStartTime == 0L) {
                sessionStartTime = System.currentTimeMillis()
            } else if (status != "Połączono") {
                sessionStartTime = 0L
                ivHeartPulse?.clearAnimation()
                currentHeartRateTextView?.text = "--"
                tvHrSelection?.text = "Brak połączenia z czujnikiem"
            }
        }

        HeartRateRepository.currentHeartRate.observe(this) { hr ->
            if (hr == null || hr <= 0) {
                currentHeartRateTextView?.text = "--"
                ivHeartPulse?.clearAnimation()
            } else {
                currentHeartRateTextView?.text = hr.toString()
                startHeartAnimation(hr)
            }
        }
        
        HeartRateRepository.batteryLevel.observe(this) { battery ->
            val v = battery ?: -1
            toolbar?.subtitle = if (v in 0..100) "Bateria: $v%" else "Bateria: --%"
        }
        
        HeartRateRepository.history.observe(this) { records ->
            if (records.isNullOrEmpty()) return@observe
            val lastChartTime = hrChart?.getTimeAt(hrChart!!.getDataSize() - 1) ?: 0L
            val newPoints = records.filter { it.timestamp > lastChartTime }
            
            if (newPoints.isNotEmpty()) {
                for (point in newPoints) {
                    hrChart?.addDataPoint(point.heartRate.toFloat(), point.timestamp)
                    point.rsa?.let { rsaChart?.addDataPoint(it.toFloat(), point.timestamp) }
                    point.rrInterval?.let { rrChartLive?.addDataPoint(it.toFloat(), point.timestamp) }
                }
                
                val last = newPoints.last()
                if (hrChart?.isAutoFollow == true) {
                    updateSelectionTexts(last.heartRate.toFloat(), last.rsa?.toFloat(), last.rrInterval?.toFloat(), last.timestamp)
                }
            }

            val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
            val todayRecords = records.filter { it.timestamp >= today }
            if (todayRecords.isNotEmpty()) {
                val rates = todayRecords.map { it.heartRate }
                tvMinHr?.text = "MIN: ${rates.minOrNull()}"
                tvMaxHr?.text = "MAX: ${rates.maxOrNull()}"
            }
        }
    }

    private fun forgetAndReset() {
        stopService(Intent(this, BluetoothService::class.java))
        HeartRateRepository.clearSavedDevice(applicationContext)
        goToScanner()
    }

    private fun goToScanner() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(sessionTimerRunnable)
    }
}