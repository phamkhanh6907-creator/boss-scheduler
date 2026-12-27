package com.example.bossscheduler.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * Displays a screenshot and lets the user drag a rectangle to crop a UI button template.
 */
class CropOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var sourceBitmap: Bitmap? = null
    private val imageRect = RectF()
    private val selectionRect = RectF()
    private var startX = 0f
    private var startY = 0f
    private var hasSelection = false

    private val borderPaint = Paint().apply {
        color = Color.parseColor("#10B981")
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    private val fillPaint = Paint().apply {
        color = Color.parseColor("#3310B981")
        style = Paint.Style.FILL
    }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun setBitmap(bitmap: Bitmap) {
        sourceBitmap = bitmap
        hasSelection = false
        invalidate()
    }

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

        if (hasSelection && selectionRect.width() > 4f && selectionRect.height() > 4f) {
            canvas.drawRect(selectionRect, fillPaint)
            canvas.drawRect(selectionRect, borderPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (sourceBitmap == null || imageRect.isEmpty) return false
        val cx = event.x.coerceIn(imageRect.left, imageRect.right)
        val cy = event.y.coerceIn(imageRect.top, imageRect.bottom)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = cx
                startY = cy
                selectionRect.set(cx, cy, cx, cy)
                hasSelection = true
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                selectionRect.set(
                    min(startX, cx),
                    min(startY, cy),
                    max(startX, cx),
                    max(startY, cy)
                )
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /**
     * Returns the cropped region in original bitmap coordinates, or null if too small.
     */
    fun getCroppedBitmap(): Bitmap? {
        val bmp = sourceBitmap ?: return null
        if (!hasSelection || imageRect.isEmpty) return null

        val scaleX = bmp.width / imageRect.width()
        val scaleY = bmp.height / imageRect.height()

        val rect = Rect(
            ((selectionRect.left - imageRect.left) * scaleX).toInt().coerceIn(0, bmp.width - 1),
            ((selectionRect.top - imageRect.top) * scaleY).toInt().coerceIn(0, bmp.height - 1),
            ((selectionRect.right - imageRect.left) * scaleX).toInt().coerceIn(1, bmp.width),
            ((selectionRect.bottom - imageRect.top) * scaleY).toInt().coerceIn(1, bmp.height)
        )

        val w = rect.width()
        val h = rect.height()
        if (w < 12 || h < 12) return null

        return Bitmap.createBitmap(bmp, rect.left, rect.top, w, h)
    }
}
