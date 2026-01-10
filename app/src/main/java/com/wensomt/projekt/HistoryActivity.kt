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
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import com.google.android.material.tabs.TabLayout
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class HistoryActivity : AppCompatActivity() {

    private lateinit var hrChart: HeartRateChartView
    private lateinit var rsaChart: HeartRateChartView
    private lateinit var rrChart: HeartRateChartView

    private lateinit var chartTabs: TabLayout
    private lateinit var cardHr: MaterialCardView
    private lateinit var cardRsa: MaterialCardView
    private lateinit var cardRr: MaterialCardView

    private lateinit var selectedHrText: TextView
    private lateinit var selectedRsaText: TextView
    private lateinit var selectedRrText: TextView
    private lateinit var selectedTimeText: TextView

    private lateinit var dateRecyclerView: RecyclerView
    private lateinit var btnDeleteAll: View

    private var allHistory: List<HeartRateRecord> = emptyList()
    private var filteredHistory: List<HeartRateRecord> = emptyList()

    private var selectedDate: Calendar = Calendar.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        findViewById<MaterialToolbar>(R.id.history_toolbar).setNavigationOnClickListener { finish() }

        HeartRateRepository.initialize(this)

        initViews()
        setupChartTabs()
        setupDateList()
        setupChartInteractions()

        btnDeleteAll.setOnClickListener { showDeleteConfirmation() }

        HeartRateRepository.history.observe(this) { list ->
            allHistory = list ?: emptyList()
            filterByDate(selectedDate)
        }

        filterByDate(selectedDate)
    }

    private fun initViews() {
        hrChart = findViewById(R.id.history_hr_chart)
        rsaChart = findViewById(R.id.history_rsa_chart)
        rrChart = findViewById(R.id.history_rr_chart)

        chartTabs = findViewById(R.id.chart_tabs_history)
        cardHr = findViewById(R.id.history_card_hr)
        cardRsa = findViewById(R.id.history_card_rsa)
        cardRr = findViewById(R.id.history_card_rr)

        selectedHrText = findViewById(R.id.selected_hr_value)
        selectedRsaText = findViewById(R.id.selected_rsa_value)
        selectedRrText = findViewById(R.id.selected_rr_value)
        selectedTimeText = findViewById(R.id.selected_time_text)

        dateRecyclerView = findViewById(R.id.date_recycler_view)
        btnDeleteAll = findViewById(R.id.btn_delete_all)

        hrChart.setColors(Color.parseColor("#4F46E5"), Color.parseColor("#154F46E5"))
        hrChart.setThresholds(listOf(50f, 100f, 140f, 180f))

        rsaChart.setColors(Color.parseColor("#6366F1"), Color.parseColor("#156366F1"))
        rsaChart.setThresholds(listOf(20f, 40f, 80f, 120f))

        rrChart.setColors(Color.parseColor("#10B981"), Color.parseColor("#1510B981"))
        rrChart.setThresholds(listOf(1000f, 800f, 600f, 428f))
    }

    private fun setupChartTabs() {
        chartTabs.removeAllTabs()
        chartTabs.addTab(chartTabs.newTab().setText("Tętno"))
        chartTabs.addTab(chartTabs.newTab().setText("RSA"))
        chartTabs.addTab(chartTabs.newTab().setText("RR"))

        fun show(tabIndex: Int) {
            cardHr.visibility = if (tabIndex == 0) View.VISIBLE else View.GONE
            cardRsa.visibility = if (tabIndex == 1) View.VISIBLE else View.GONE
            cardRr.visibility = if (tabIndex == 2) View.VISIBLE else View.GONE
        }

        show(0)
        chartTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) = show(tab.position)
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
    }

    private fun setupChartInteractions() {
        fun syncSelection(index: Int) {
            if (index !in filteredHistory.indices) return

            // Wyłączamy auto-follow, żeby przy przeładowaniu danych (np. zmiana dnia) 
            // nie skakało nam na koniec, jeśli ręcznie wybraliśmy punkt
            hrChart.isAutoFollow = false
            rsaChart.isAutoFollow = false
            rrChart.isAutoFollow = false

            val r = filteredHistory[index]

            selectedHrText.text = "${r.heartRate}"
            selectedRsaText.text = "" + (r.rsa?.let { "$it" } ?: "—")
            selectedRrText.text = "" + (r.rrInterval?.let { "$it" } ?: "—")
            selectedTimeText.text =
                SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(r.timestamp))

            hrChart.setSelection(index)
            rsaChart.setSelection(index)
            rrChart.setSelection(index)
        }

        hrChart.onPointSelected = { i, _, _ -> syncSelection(i) }
        rsaChart.onPointSelected = { i, _, _ -> syncSelection(i) }
        rrChart.onPointSelected = { i, _, _ -> syncSelection(i) }
    }

    private fun setupDateList() {
        val dates = mutableListOf<Calendar>()
        for (i in 0..14) {
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, -i)
            dates.add(cal)
        }

        dateRecyclerView.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        dateRecyclerView.adapter = DateAdapter(dates) { picked ->
            selectedDate = picked
            // Przy zmianie daty resetujemy auto-follow, by pokazać najnowsze dane z wybranego dnia
            hrChart.isAutoFollow = true
            rsaChart.isAutoFollow = true
            rrChart.isAutoFollow = true
            filterByDate(picked)
        }
    }

    private fun filterByDate(cal: Calendar) {
        val sdf = SimpleDateFormat("yyyyMMdd", Locale.getDefault())
        val target = sdf.format(cal.time)

        filteredHistory = allHistory.filter { sdf.format(Date(it.timestamp)) == target }
        updateCharts()
    }

    private fun updateCharts() {
        if (filteredHistory.isEmpty()) {
            selectedHrText.text = "—"
            selectedRsaText.text = "—"
            selectedRrText.text = "—"
            selectedTimeText.text = "Brak danych z tego dnia"

            hrChart.setData(emptyList<Float>())
            rsaChart.setData(emptyList<Float>())
            rrChart.setData(emptyList<Float>())
            return
        }

        val times = filteredHistory.map { it.timestamp }
        hrChart.setData(filteredHistory.map { it.heartRate.toDouble() }, times)
        rsaChart.setData(filteredHistory.map { (it.rsa ?: 0).toDouble() }, times)
        rrChart.setData(filteredHistory.map { (it.rrInterval ?: 0).toDouble() }, times)

        // Jeśli jesteśmy w trybie auto-follow, ustawiamy na ostatni
        if (hrChart.isAutoFollow) {
            val lastIndex = filteredHistory.lastIndex
            syncSelectionInternal(lastIndex)
        } else {
            // Jeśli nie, próbujemy utrzymać obecny selectedIndex jeśli jest poprawny
            val currentIdx = hrChart.selectedIndex
            if (currentIdx in filteredHistory.indices) {
                syncSelectionInternal(currentIdx)
            } else {
                syncSelectionInternal(filteredHistory.lastIndex)
            }
        }
    }

    private fun syncSelectionInternal(index: Int) {
        if (index !in filteredHistory.indices) return
        val r = filteredHistory[index]
        selectedHrText.text = "${r.heartRate}"
        selectedRsaText.text = "" + (r.rsa?.let { "$it" } ?: "—")
        selectedRrText.text = "" + (r.rrInterval?.let { "$it" } ?: "—")
        selectedTimeText.text = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(r.timestamp))
        hrChart.setSelection(index)
        rsaChart.setSelection(index)
        rrChart.setSelection(index)
    }

    private fun showDeleteConfirmation() {
        AlertDialog.Builder(this)
            .setTitle("Usuń całą historię")
            .setMessage("Czy na pewno chcesz bezpowrotnie usunąć wszystkie zapisane dane?")
            .setPositiveButton("USUŃ") { _, _ ->
                HeartRateRepository.clearAllHistory(this)
                Toast.makeText(this, "Historia usunięta", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("ANULUJ", null)
            .show()
    }

    inner class DateAdapter(
        private val dates: List<Calendar>,
        private val onClick: (Calendar) -> Unit
    ) : RecyclerView.Adapter<DateAdapter.ViewHolder>() {

        private var selectedPos = 0
        private val dayNameFmt = SimpleDateFormat("EEE", Locale.getDefault())
        private val dayNumFmt = SimpleDateFormat("d", Locale.getDefault())

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_date_pill, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val cal = dates[position]
            holder.dayName.text = dayNameFmt.format(cal.time)
            holder.dayNum.text = dayNumFmt.format(cal.time)

            val isSelected = selectedPos == position
            holder.root.strokeColor = if (isSelected) Color.parseColor("#4F46E5") else Color.parseColor("#E2E8F0")
            holder.dayNum.setTextColor(if (isSelected) Color.parseColor("#4F46E5") else Color.BLACK)

            holder.itemView.setOnClickListener {
                val old = selectedPos
                selectedPos = holder.bindingAdapterPosition
                notifyItemChanged(old)
                notifyItemChanged(selectedPos)
                onClick(cal)
            }
        }

        override fun getItemCount() = dates.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val dayName: TextView = v.findViewById(R.id.tv_day_name)
            val dayNum: TextView = v.findViewById(R.id.tv_day_number)
            val root: MaterialCardView = v.findViewById(R.id.date_pill_root)
        }
    }
}