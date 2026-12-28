package com.example.bossscheduler.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * Displays a screenshot and lets the user tap multiple points in order (1, 2, 3...).
 */
class TapPickerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var sourceBitmap: Bitmap? = null
    private val imageRect = RectF()
    private val points = mutableListOf<PointF>() // stored as normalized 0..1 ratios

    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#10B981")
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 36f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    var onPointsChanged: ((Int) -> Unit)? = null

    fun setBitmap(bitmap: Bitmap) {
        sourceBitmap = bitmap
        points.clear()
        invalidate()
    }

    fun undoLast() {
        if (points.isNotEmpty()) {
            points.removeAt(points.lastIndex)
            onPointsChanged?.invoke(points.size)
            invalidate()
        }
    }

    fun getNormalizedPoints(): List<PointF> = points.toList()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = sourceBitmap ?: return

        val viewW = width.toFloat()
        val viewH = height.toFloat()
        val scale = min(viewW / bmp.width, viewH / bmp.height)
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val left = (viewW - drawW) / 2f
        val top = (viewH - drawH) / 2f
        imageRect.set(left, top, left + drawW, top + drawH)

        canvas.drawBitmap(bmp, null, imageRect, bitmapPaint)

        points.forEachIndexed { index, pt ->
            val px = imageRect.left + pt.x * imageRect.width()
            val py = imageRect.top + pt.y * imageRect.height()
            canvas.drawCircle(px, py, 32f, circlePaint)
            canvas.drawCircle(px, py, 32f, borderPaint)
            canvas.drawText("${index + 1}", px, py + 12f, textPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (sourceBitmap == null || imageRect.isEmpty) return false
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val rx = ((event.x - imageRect.left) / imageRect.width()).coerceIn(0f, 1f)
            val ry = ((event.y - imageRect.top) / imageRect.height()).coerceIn(0f, 1f)
            points.add(PointF(rx, ry))
            onPointsChanged?.invoke(points.size)
            invalidate()
            return true
        }
        return event.actionMasked == MotionEvent.ACTION_DOWN
    }
}
