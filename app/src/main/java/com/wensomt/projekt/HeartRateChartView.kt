package com.wensomt.projekt

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import java.text.SimpleDateFormat
import java.util.*

class HeartRateChartView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val dataPoints = mutableListOf<Float>()
    private val timePoints = mutableListOf<Long>()

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#94A3B8")
        strokeWidth = 3f
    }

    private val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val pointStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0F172A")
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }

    private val thresholdPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CBD5E1")
        strokeWidth = 2f
        pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
    }

    private val thresholdTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#64748B")
        textSize = 28f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private var lineColor: Int = Color.parseColor("#E91E63")
    private var fillColor: Int = Color.parseColor("#15E91E63")

    private var thresholds: List<Float> = emptyList()
    private var thresholdSuffix: String = ""
    private var showThresholdLabels: Boolean = true

    private val leftPad = 90f
    private val topPad = 18f
    private val bottomPad = 24f
    private val rightPad = 18f

    var maxPoints: Int = 10000 // Domyślnie duży limit (dla Historii)

    var selectedIndex: Int = -1
        private set

    var isAutoFollow: Boolean = true
        set(value) {
            field = value
            if (value && dataPoints.isNotEmpty()) {
                selectedIndex = dataPoints.lastIndex
                notifySelection()
                invalidate()
            }
        }

    var onPointSelected: ((Int, Float, Long) -> Unit)? = null

    fun getValueAt(index: Int): Float? = dataPoints.getOrNull(index)
    fun getTimeAt(index: Int): Long? = timePoints.getOrNull(index)
    fun getDataSize(): Int = dataPoints.size

    fun setColors(line: Int, fill: Int) {
        lineColor = line
        fillColor = fill
        invalidate()
    }

    fun setThresholds(values: List<Float>, suffix: String = "", showLabels: Boolean = true) {
        thresholds = values.sorted()
        thresholdSuffix = suffix
        showThresholdLabels = showLabels
        invalidate()
    }

    fun setData(values: List<Double>, times: List<Long>? = null) {
        dataPoints.clear()
        timePoints.clear()

        dataPoints.addAll(values.map { it.toFloat() })
        if (times != null) timePoints.addAll(times)

        limitDataToMaxSize()

        if (isAutoFollow) {
            selectedIndex = if (dataPoints.isNotEmpty()) dataPoints.size - 1 else -1
        } else if (selectedIndex >= dataPoints.size) {
            selectedIndex = dataPoints.lastIndex
        }
        invalidate()
    }

    private fun limitDataToMaxSize() {
        while (dataPoints.size > maxPoints) {
            dataPoints.removeAt(0)
            if (timePoints.isNotEmpty()) timePoints.removeAt(0)
        }
    }

    fun setData(values: List<Float>) {
        dataPoints.clear()
        timePoints.clear()
        dataPoints.addAll(values)
        
        limitDataToMaxSize()

        if (isAutoFollow) {
            selectedIndex = if (dataPoints.isNotEmpty()) dataPoints.size - 1 else -1
        } else if (selectedIndex >= dataPoints.size) {
            selectedIndex = dataPoints.lastIndex
        }
        invalidate()
    }

    fun addDataPoint(value: Float, time: Long) {
        dataPoints.add(value)
        timePoints.add(time)

        var removedFirst = false
        while (dataPoints.size > maxPoints) {
            dataPoints.removeAt(0)
            if (timePoints.isNotEmpty()) timePoints.removeAt(0)
            removedFirst = true
        }

        if (isAutoFollow) {
            selectedIndex = dataPoints.lastIndex
        } else if (removedFirst && selectedIndex >= 0) {
            selectedIndex--
            if (selectedIndex < 0) selectedIndex = 0
        }

        invalidate()
    }

    fun setSelection(index: Int) {
        if (index in dataPoints.indices) {
            selectedIndex = index
            invalidate()
        }
    }

    private fun notifySelection() {
        if (selectedIndex in dataPoints.indices) {
            val t = if (selectedIndex in timePoints.indices) timePoints[selectedIndex] else System.currentTimeMillis()
            onPointSelected?.invoke(selectedIndex, dataPoints[selectedIndex], t)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (dataPoints.isEmpty()) return super.onTouchEvent(event)

        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                isAutoFollow = false
                val usableW = (width - leftPad - rightPad).coerceAtLeast(1f)
                val stepX = if (dataPoints.size > 1) usableW / (dataPoints.size - 1) else 0f
                val x = (event.x - leftPad).coerceIn(0f, usableW)
                
                val index = if (dataPoints.size > 1) {
                    (x / stepX).toInt().coerceIn(0, dataPoints.size - 1)
                } else 0

                selectedIndex = index
                notifySelection()
                invalidate()
                parent.requestDisallowInterceptTouchEvent(true)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (dataPoints.isEmpty()) return

        linePaint.color = lineColor
        fillPaint.color = fillColor

        val w = width.toFloat()
        val h = height.toFloat()

        val usableW = (w - leftPad - rightPad).coerceAtLeast(1f)
        val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)

        val stepX = if (dataPoints.size > 1) usableW / (dataPoints.size - 1) else 0f

        val dataMin = dataPoints.minOrNull() ?: 0f
        val dataMax = dataPoints.maxOrNull() ?: 100f
        val thrMin = thresholds.minOrNull()
        val thrMax = thresholds.maxOrNull()

        var minVal = listOfNotNull(dataMin, thrMin).minOrNull() ?: dataMin
        var maxVal = listOfNotNull(dataMax, thrMax).maxOrNull() ?: dataMax

        if (maxVal - minVal < 1f) {
            maxVal += 1f
            minVal -= 1f
        } else {
            val pad = (maxVal - minVal) * 0.10f
            maxVal += pad
            minVal -= pad
        }

        val range = (maxVal - minVal).coerceAtLeast(1f)

        fun toY(v: Float): Float {
            val t = ((v - minVal) / range).coerceIn(0f, 1f)
            return topPad + (usableH - t * usableH)
        }

        thresholds.forEach { thr ->
            val y = toY(thr)
            canvas.drawLine(leftPad, y, leftPad + usableW, y, thresholdPaint)

            if (showThresholdLabels) {
                val label = if (thresholdSuffix.isNotBlank())
                    "${thr.toInt()}$thresholdSuffix"
                else
                    thr.toInt().toString()

                canvas.drawText(label, 12f, y - 6f, thresholdTextPaint)
            }
        }

        val path = Path()
        val fillPath = Path()

        dataPoints.forEachIndexed { i, v ->
            val x = leftPad + i * stepX
            val y = toY(v)

            if (i == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, topPad + usableH)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }

            if (i == dataPoints.size - 1) {
                fillPath.lineTo(x, topPad + usableH)
                fillPath.close()
            }
        }

        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(path, linePaint)

        if (selectedIndex in dataPoints.indices) {
            val x = leftPad + selectedIndex * stepX
            val y = toY(dataPoints[selectedIndex])

            canvas.drawLine(x, topPad, x, topPad + usableH, cursorPaint)
            canvas.drawCircle(x, y, 12f, pointPaint)
            canvas.drawCircle(x, y, 12f, pointStrokePaint)
        }
    }
}