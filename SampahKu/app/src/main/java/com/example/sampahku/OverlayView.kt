package com.example.sampahku

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.min

class OverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var results: List<YoloDetector.DetectionResult> = emptyList()
    private var sourceWidth: Int = 1
    private var sourceHeight: Int = 1
    private var isFillCenter: Boolean = true

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }

    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 40f
        typeface = Typeface.DEFAULT_BOLD
    }

    private val textBounds = Rect()
    private val mappedBox = RectF()
    private val labelBgRect = RectF()

    fun setResults(
        detections: List<YoloDetector.DetectionResult>,
        imageWidth: Int,
        imageHeight: Int,
        fillCenter: Boolean = true
    ) {
        results = detections
        sourceWidth = max(1, imageWidth)
        sourceHeight = max(1, imageHeight)
        isFillCenter = fillCenter
        invalidate()
    }

    fun clear() {
        results = emptyList()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (results.isEmpty() || width == 0 || height == 0) return

        val viewW = width.toFloat()
        val viewH = height.toFloat()
        val srcW = sourceWidth.toFloat()
        val srcH = sourceHeight.toFloat()

        val scale = if (isFillCenter) {
            max(viewW / srcW, viewH / srcH)
        } else {
            min(viewW / srcW, viewH / srcH)
        }
        val offsetX = (viewW - srcW * scale) / 2f
        val offsetY = (viewH - srcH * scale) / 2f

        for (det in results) {
            val category = WasteCategory.fromClassIndex(det.classIndex)
            val color = category.colorInt

            mappedBox.set(
                offsetX + det.box.left * srcW * scale,
                offsetY + det.box.top * srcH * scale,
                offsetX + det.box.right * srcW * scale,
                offsetY + det.box.bottom * srcH * scale
            )

            boxPaint.color = color
            canvas.drawRoundRect(mappedBox, 12f, 12f, boxPaint)

            val labelText = "${det.label} (${(det.confidence * 100).toInt()}%)"
            textPaint.getTextBounds(labelText, 0, labelText.length, textBounds)

            val padH = 14f
            val padV = 10f
            val bgWidth = textBounds.width() + padH * 2
            val bgHeight = textBounds.height() + padV * 2

            val bgTop = if (mappedBox.top - bgHeight >= 0f) mappedBox.top - bgHeight else mappedBox.top
            val bgLeft = mappedBox.left.coerceIn(0f, max(0f, viewW - bgWidth))

            labelBgRect.set(bgLeft, bgTop, bgLeft + bgWidth, bgTop + bgHeight)
            labelBgPaint.color = color
            canvas.drawRoundRect(labelBgRect, 8f, 8f, labelBgPaint)

            textPaint.color = if (category == WasteCategory.PLASTIC) Color.BLACK else Color.WHITE
            canvas.drawText(
                labelText,
                bgLeft + padH,
                bgTop + padV + textBounds.height(),
                textPaint
            )
        }
    }
}
