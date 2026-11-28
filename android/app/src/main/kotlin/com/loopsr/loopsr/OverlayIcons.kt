package com.loopsr.loopsr

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

enum class ToolbarIconType {
    PLAY,
    PAUSE,
    ADD,
    SWIPE,
    REMOVE,
    SETTINGS,
    CLOSE,
    DRAG
}

/**
 * Lightweight vector-drawn monochrome icon view for the floating toolbar.
 */
class ToolbarIconView(
    context: Context,
    var iconType: ToolbarIconType,
) : View(context) {

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val path = Path()

    fun updateIcon(type: ToolbarIconType) {
        if (iconType != type) {
            iconType = type
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val size = minOf(w, h)
        val cx = w / 2f
        val cy = h / 2f
        val r = size * 0.28f
        strokePaint.strokeWidth = (size * 0.085f).coerceAtLeast(3f)

        when (iconType) {
            ToolbarIconType.PLAY -> {
                path.reset()
                path.moveTo(cx - r * 0.65f, cy - r * 0.9f)
                path.lineTo(cx + r * 0.95f, cy)
                path.lineTo(cx - r * 0.65f, cy + r * 0.9f)
                path.close()
                canvas.drawPath(path, fillPaint)
            }

            ToolbarIconType.PAUSE -> {
                val barW = r * 0.42f
                val gap = r * 0.35f
                canvas.drawRoundRect(
                    RectF(cx - gap - barW, cy - r * 0.85f, cx - gap, cy + r * 0.85f),
                    barW * 0.3f,
                    barW * 0.3f,
                    fillPaint
                )
                canvas.drawRoundRect(
                    RectF(cx + gap, cy - r * 0.85f, cx + gap + barW, cy + r * 0.85f),
                    barW * 0.3f,
                    barW * 0.3f,
                    fillPaint
                )
            }

            ToolbarIconType.ADD -> {
                canvas.drawLine(cx - r, cy, cx + r, cy, strokePaint)
                canvas.drawLine(cx, cy - r, cx, cy + r, strokePaint)
            }

            ToolbarIconType.REMOVE -> {
                canvas.drawLine(cx - r, cy, cx + r, cy, strokePaint)
            }

            ToolbarIconType.CLOSE -> {
                val d = r * 0.82f
                canvas.drawLine(cx - d, cy - d, cx + d, cy + d, strokePaint)
                canvas.drawLine(cx + d, cy - d, cx - d, cy + d, strokePaint)
            }

            ToolbarIconType.SWIPE -> {
                // Curved arrow from bottom-left to top-right
                path.reset()
                val sx = cx - r * 0.85f
                val sy = cy + r * 0.85f
                val ex = cx + r * 0.85f
                val ey = cy - r * 0.65f
                path.moveTo(sx, sy)
                path.quadTo(cx - r * 0.55f, cy - r * 0.55f, ex, ey)
                canvas.drawPath(path, strokePaint)

                // Arrowhead at (ex, ey)
                val head = r * 0.48f
                canvas.drawLine(ex, ey, ex - head * 0.95f, ey - head * 0.12f, strokePaint)
                canvas.drawLine(ex, ey, ex - head * 0.12f, ey + head * 0.95f, strokePaint)
            }

            ToolbarIconType.SETTINGS -> {
                val innerR = r * 0.42f
                val outerR = r * 0.82f
                canvas.drawCircle(cx, cy, innerR, strokePaint)
                for (i in 0 until 8) {
                    val angle = i * Math.PI / 4.0
                    val x1 = cx + (outerR * 0.72f * cos(angle)).toFloat()
                    val y1 = cy + (outerR * 0.72f * sin(angle)).toFloat()
                    val x2 = cx + (outerR * 1.05f * cos(angle)).toFloat()
                    val y2 = cy + (outerR * 1.05f * sin(angle)).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, strokePaint)
                }
            }

            ToolbarIconType.DRAG -> {
                val arm = r * 0.9f
                val tip = r * 0.34f
                canvas.drawLine(cx - arm, cy, cx + arm, cy, strokePaint)
                canvas.drawLine(cx, cy - arm, cx, cy + arm, strokePaint)
                // Top arrow
                canvas.drawLine(cx, cy - arm, cx - tip, cy - arm + tip, strokePaint)
                canvas.drawLine(cx, cy - arm, cx + tip, cy - arm + tip, strokePaint)
                // Bottom arrow
                canvas.drawLine(cx, cy + arm, cx - tip, cy + arm - tip, strokePaint)
                canvas.drawLine(cx, cy + arm, cx + tip, cy + arm - tip, strokePaint)
                // Left arrow
                canvas.drawLine(cx - arm, cy, cx - arm + tip, cy - tip, strokePaint)
                canvas.drawLine(cx - arm, cy, cx - arm + tip, cy + tip, strokePaint)
                // Right arrow
                canvas.drawLine(cx + arm, cy, cx + arm - tip, cy - tip, strokePaint)
                canvas.drawLine(cx + arm, cy, cx + arm - tip, cy + tip, strokePaint)
            }
        }
    }
}
