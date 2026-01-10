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
    private val timestamps = mutableListOf<Long>()
    private var maxPoints = 60
    private var lineColor = Color.parseColor("#E91E63")
    private var fillColor = Color.parseColor("#15E91E63")
    
    private var selectedIndex = -1
    
    var onPointSelected: ((Int, Float, Long) -> Unit)? = null

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GRAY
        style = Paint.Style.STROKE
        strokeWidth = 2f
        pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
    }
    
    private val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    fun setColors(line: Int, fill: Int) {
        lineColor = line
        fillColor = fill
        pointPaint.color = line
        postInvalidate()
    }

    fun addDataPoint(point: Float, timestamp: Long = System.currentTimeMillis()) {
        dataPoints.add(point)
        timestamps.add(timestamp)
        if (dataPoints.size > maxPoints) {
            dataPoints.removeAt(0)
            timestamps.removeAt(0)
        }
        postInvalidate()
    }

    fun setData(points: List<Double>, times: List<Long>? = null) {
        dataPoints.clear()
        timestamps.clear()
        dataPoints.addAll(points.map { it.toFloat() })
        if (times != null && times.size == points.size) {
            timestamps.addAll(times)
        } else {
            // Fill with dummy if needed, but History provides them
            repeat(points.size) { timestamps.add(0L) }
        }
        maxPoints = if (dataPoints.size > 2) dataPoints.size else 60
        selectedIndex = -1
        postInvalidate()
    }

    fun setSelection(index: Int) {
        if (index in dataPoints.indices) {
            selectedIndex = index
            postInvalidate()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (dataPoints.isEmpty()) return false
        
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val stepX = width.toFloat() / (dataPoints.size - 1).coerceAtLeast(1)
                selectedIndex = (event.x / stepX + 0.5f).toInt().coerceIn(dataPoints.indices)
                onPointSelected?.invoke(selectedIndex, dataPoints[selectedIndex], timestamps[selectedIndex])
                postInvalidate()
                parent.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // Keep selection or hide? Let's hide after 2 seconds or keep
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (dataPoints.size < 2) return

        linePaint.color = lineColor
        fillPaint.color = fillColor

        val width = width.toFloat()
        val height = height.toFloat()
        val stepX = width / (dataPoints.size - 1).coerceAtLeast(1)
        
        val minVal = (dataPoints.minOrNull() ?: 0f) * 0.9f
        val maxVal = (dataPoints.maxOrNull() ?: 100f) * 1.1f
        val range = if (maxVal - minVal == 0f) 1f else maxVal - minVal

        val path = Path()
        val fillPath = Path()

        dataPoints.forEachIndexed { index, value ->
            val x = index * stepX
            val y = height - ((value - minVal) / range * height)

            if (index == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, height)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            
            if (index == dataPoints.size - 1) {
                fillPath.lineTo(x, height)
                fillPath.close()
            }
        }

        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(path, linePaint)
        
        if (selectedIndex in dataPoints.indices) {
            val x = selectedIndex * stepX
            val value = dataPoints[selectedIndex]
            val y = height - ((value - minVal) / range * height)
            
            canvas.drawLine(x, 0f, x, height, cursorPaint)
            canvas.drawCircle(x, y, 10f, pointPaint)
        }
    }
}