package com.wensomt.projekt

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.animation.Animation
import android.view.animation.ScaleAnimation
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DashboardActivity : AppCompatActivity() {

    private var currentHeartRateTextView: TextView? = null
    private var hrChart: HeartRateChartView? = null
    private var hrvChart: HeartRateChartView? = null
    private var rrChartLive: HeartRateChartView? = null
    private var tvMinHr: TextView? = null
    private var tvMaxHr: TextView? = null
    private var tvSessionTime: TextView? = null
    private var tvHrSelection: TextView? = null
    private var tvHrvSelection: TextView? = null
    private var tvRrSelection: TextView? = null
    private var batteryTextView: TextView? = null
    private var statusDot: View? = null
    private var ivHeartPulse: ImageView? = null
    private var connectionStatusTextView: TextView? = null

    private var sessionStartTime = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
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
            setupInteractions()
            findViewById<MaterialButton>(R.id.btn_forget)?.setOnClickListener { forgetAndReset() }
            findViewById<MaterialButton>(R.id.btn_history)?.setOnClickListener {
                startActivity(Intent(this, HistoryActivity::class.java))
            }
            observeRepositoryData()
            startService(Intent(this, BluetoothService::class.java))
            handler.post(sessionTimerRunnable)
        } catch (e: Exception) {
            showErrorScreen(e)
        }
    }

    private fun initViews() {
        currentHeartRateTextView = findViewById(R.id.current_heart_rate_text_view)
        hrChart = findViewById(R.id.hr_chart)
        hrvChart = findViewById(R.id.hrv_chart)
        rrChartLive = findViewById(R.id.rr_chart_live)
        tvMinHr = findViewById(R.id.tv_min_hr)
        tvMaxHr = findViewById(R.id.tv_max_hr)
        tvSessionTime = findViewById(R.id.tv_session_time)
        tvHrSelection = findViewById(R.id.tv_hr_selection)
        tvHrvSelection = findViewById(R.id.tv_hrv_selection)
        tvRrSelection = findViewById(R.id.tv_rr_selection)
        batteryTextView = findViewById(R.id.battery_text_view)
        statusDot = findViewById(R.id.status_dot)
        ivHeartPulse = findViewById(R.id.iv_heart_pulse)
        connectionStatusTextView = findViewById(R.id.connection_status_text_view)
    }

    private fun setupCharts() {
        hrChart?.setColors(Color.parseColor("#E91E63"), Color.parseColor("#15E91E63"))
        hrvChart?.setColors(Color.parseColor("#6366F1"), Color.parseColor("#156366F1"))
        rrChartLive?.setColors(Color.parseColor("#10B981"), Color.parseColor("#1510B981"))
    }

    private fun setupInteractions() {
        val syncSelection = { index: Int, value: Float, time: Long ->
            val timeStr = sdf.format(Date(time))
            // Update labels with value and time
            tvHrSelection?.text = "Tętno: ${value.toInt()} BPM o $timeStr"
            tvHrvSelection?.text = "HRV (RMSSD): ${String.format("%.1f", value)} ms o $timeStr"
            tvRrSelection?.text = "Odstęp RR: ${value.toInt()} ms o $timeStr"
            
            // Sync cursors on all charts
            hrChart?.setSelection(index)
            hrvChart?.setSelection(index)
            rrChartLive?.setSelection(index)
            Unit
        }
        
        hrChart?.onPointSelected = syncSelection
        hrvChart?.onPointSelected = syncSelection
        rrChartLive?.onPointSelected = syncSelection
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
            }
        }
        HeartRateRepository.batteryLevel.observe(this) { battery ->
            batteryTextView?.text = if (battery != null) "$battery%" else "--%"
        }
        HeartRateRepository.currentHeartRate.observe(this) { heartRate ->
            currentHeartRateTextView?.text = heartRate?.toString() ?: "--"
            heartRate?.let { 
                val now = System.currentTimeMillis()
                hrChart?.addDataPoint(it.toFloat(), now)
                startHeartAnimation(it)
            }
        }
        HeartRateRepository.hrvRmssd.observe(this) { rmssd ->
            rmssd?.let { hrvChart?.addDataPoint(it.toFloat(), System.currentTimeMillis()) }
        }
        HeartRateRepository.rrIntervals.observe(this) { intervals ->
            if (intervals.isNotEmpty()) {
                rrChartLive?.addDataPoint(intervals.last().toFloat(), System.currentTimeMillis())
            }
        }
        HeartRateRepository.history.observe(this) { records ->
            if (records.isNotEmpty()) {
                val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
                val todayRecords = records.filter { it.timestamp >= today }
                if (todayRecords.isNotEmpty()) {
                    val rates = todayRecords.map { it.heartRate }
                    tvMinHr?.text = "MIN ${rates.minOrNull()}"
                    tvMaxHr?.text = "MAX ${rates.maxOrNull()}"
                }
            }
        }
    }

    private fun showErrorScreen(e: Exception) {
        val stackTrace = Log.getStackTraceString(e)
        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121212"))
            setPadding(32, 32, 32, 32)
        }
        val copyButton = Button(this).apply {
            text = "SKOPIUJ BŁĄD"
            setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Crash", stackTrace))
                Toast.makeText(context, "Skopiowano!", Toast.LENGTH_SHORT).show()
            }
        }
        val scrollView = ScrollView(this)
        val errorText = TextView(this).apply { text = stackTrace; setTextColor(Color.WHITE) }
        scrollView.addView(errorText)
        rootLayout.addView(copyButton)
        rootLayout.addView(scrollView)
        setContentView(rootLayout)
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