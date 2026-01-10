package com.wensomt.projekt

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import java.text.SimpleDateFormat
import java.util.*

class HistoryActivity : AppCompatActivity() {

    private lateinit var hrChart: HeartRateChartView
    private lateinit var hrvChart: HeartRateChartView
    private lateinit var rrChart: HeartRateChartView
    private lateinit var selectedHrText: TextView
    private lateinit var selectedHrvText: TextView
    private lateinit var selectedRrText: TextView
    private lateinit var selectedTimeText: TextView
    private lateinit var dateRecyclerView: RecyclerView
    private lateinit var btnDeleteAll: TextView

    private var allHistory: List<HeartRateRecord> = emptyList()
    private var filteredHistory: List<HeartRateRecord> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        HeartRateRepository.initialize(this)

        initViews()
        loadHistory()
        setupDateList()
        setupChartInteractions()
        
        filterByDate(Calendar.getInstance())
    }

    private fun initViews() {
        hrChart = findViewById(R.id.history_hr_chart)
        hrvChart = findViewById(R.id.history_hrv_chart)
        rrChart = findViewById(R.id.history_rr_chart)
        selectedHrText = findViewById(R.id.selected_hr_value)
        selectedHrvText = findViewById(R.id.selected_hrv_value)
        selectedRrText = findViewById(R.id.selected_rr_value)
        selectedTimeText = findViewById(R.id.selected_time_text)
        dateRecyclerView = findViewById(R.id.date_recycler_view)
        btnDeleteAll = findViewById(R.id.btn_delete_all)

        hrChart.setColors(Color.parseColor("#E91E63"), Color.parseColor("#15E91E63"))
        hrvChart.setColors(Color.parseColor("#6366F1"), Color.parseColor("#156366F1"))
        rrChart.setColors(Color.parseColor("#10B981"), Color.parseColor("#1510B981"))

        btnDeleteAll.setOnClickListener {
            showDeleteConfirmation()
        }
    }

    private fun showDeleteConfirmation() {
        AlertDialog.Builder(this)
            .setTitle("Usuń całą historię")
            .setMessage("Czy na pewno chcesz bezpowrotnie usunąć wszystkie zapisane dane?")
            .setPositiveButton("USUŃ WSZYSTKO") { _, _ ->
                HeartRateRepository.clearAllHistory(this)
                loadHistory()
                filterByDate(Calendar.getInstance())
                Toast.makeText(this, "Dane zostały usunięte", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("ANULUJ", null)
            .show()
    }

    private fun loadHistory() {
        allHistory = HeartRateRepository.history.value ?: emptyList()
    }

    private fun setupChartInteractions() {
        val syncSelection = { index: Int, _: Float, _: Long ->
            if (index in filteredHistory.indices) {
                val record = filteredHistory[index]
                selectedHrText.text = "${record.heartRate}"
                selectedHrvText.text = if (record.hrv != null) String.format(Locale.getDefault(), "%.1f ms", record.hrv) else "-- ms"
                selectedRrText.text = if (record.rrInterval != null) "${record.rrInterval} ms" else "-- ms"
                selectedTimeText.text = "Czas: ${SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(record.timestamp))}"
                
                hrChart.setSelection(index)
                hrvChart.setSelection(index)
                rrChart.setSelection(index)
            }
        }

        hrChart.onPointSelected = syncSelection
        hrvChart.onPointSelected = syncSelection
        rrChart.onPointSelected = syncSelection
    }

    private fun setupDateList() {
        val dates = mutableListOf<Calendar>()
        for (i in 0..14) {
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, -i)
            dates.add(cal)
        }

        dateRecyclerView.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        dateRecyclerView.adapter = DateAdapter(dates) { selectedDate ->
            filterByDate(selectedDate)
        }
    }

    private fun filterByDate(cal: Calendar) {
        val sdf = SimpleDateFormat("yyyyMMdd", Locale.getDefault())
        val dateStr = sdf.format(cal.time)
        
        filteredHistory = allHistory.filter { 
            sdf.format(Date(it.timestamp)) == dateStr 
        }

        updateCharts()
    }

    private fun updateCharts() {
        if (filteredHistory.isEmpty()) {
            selectedHrText.text = "--"
            selectedHrvText.text = "-- ms"
            selectedRrText.text = "-- ms"
            selectedTimeText.text = "Brak danych z tego dnia"
            hrChart.setData(emptyList())
            hrvChart.setData(emptyList())
            rrChart.setData(emptyList())
            return
        }

        val times = filteredHistory.map { it.timestamp }
        hrChart.setData(filteredHistory.map { it.heartRate.toDouble() }, times)
        hrvChart.setData(filteredHistory.map { it.hrv ?: 0.0 }, times)
        rrChart.setData(filteredHistory.map { (it.rrInterval ?: 0).toDouble() }, times)
        
        val lastIndex = filteredHistory.size - 1
        val last = filteredHistory[lastIndex]
        selectedHrText.text = "${last.heartRate}"
        selectedHrvText.text = if (last.hrv != null) String.format(Locale.getDefault(), "%.1f ms", last.hrv) else "-- ms"
        selectedRrText.text = if (last.rrInterval != null) "${last.rrInterval} ms" else "-- ms"
        selectedTimeText.text = "Ostatni pomiar: ${SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(last.timestamp))}"
        
        hrChart.setSelection(lastIndex)
        hrvChart.setSelection(lastIndex)
        rrChart.setSelection(lastIndex)
    }

    inner class DateAdapter(val dates: List<Calendar>, val onClick: (Calendar) -> Unit) : RecyclerView.Adapter<DateAdapter.ViewHolder>() {
        var selectedPos = 0
        val dayNameFmt = SimpleDateFormat("EEE", Locale.getDefault())
        val dayNumFmt = SimpleDateFormat("d", Locale.getDefault())

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_date_pill, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val cal = dates[position]
            holder.dayName.text = dayNameFmt.format(cal.time)
            holder.dayNum.text = dayNumFmt.format(cal.time)
            
            val isSelected = selectedPos == position
            holder.root.setStrokeColor(if (isSelected) Color.parseColor("#E91E63") else Color.parseColor("#F1F5F9"))
            holder.dayNum.setTextColor(if (isSelected) Color.parseColor("#E91E63") else Color.BLACK)

            holder.itemView.setOnClickListener {
                val oldPos = selectedPos
                selectedPos = holder.bindingAdapterPosition
                notifyItemChanged(oldPos)
                notifyItemChanged(selectedPos)
                onClick(cal)
            }
        }

        override fun getItemCount() = dates.size
        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val dayName = v.findViewById<TextView>(R.id.tv_day_name)
            val dayNum = v.findViewById<TextView>(R.id.tv_day_number)
            val root = v.findViewById<MaterialCardView>(R.id.date_pill_root)
        }
    }
}