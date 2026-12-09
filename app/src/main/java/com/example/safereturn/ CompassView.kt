package com.example.safereturn

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.cos
import kotlin.math.sin

/** Rysowana tarcza kompasu. Tarcza obraca się przeciwnie do kierunku telefonu. */
class CompassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.forest_primary)
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_muted)
        strokeWidth = 1.4f * density
    }
    private val cardinalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.text_main)
        textAlign = Paint.Align.CENTER
        textSize = 14f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val northPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.forest_primary)
        strokeWidth = 4f * density
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    private val targetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE07A25.toInt()
        strokeWidth = 5f * density
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.forest_dark)
        style = Paint.Style.FILL
    }

    private var headingDegrees = 0f
    private var targetBearingDegrees: Float? = null

    fun updateCompass(heading: Float, targetBearing: Float?) {
        headingDegrees = heading
        targetBearingDegrees = targetBearing
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = (minOf(width, height) / 2f) - 12f * density
        if (radius <= 0f) return

        canvas.drawCircle(cx, cy, radius, outerPaint)
        canvas.save()
        canvas.rotate(-headingDegrees, cx, cy)


        for (bearing in 0 until 360 step 5) {
            val isMajor = bearing % 30 == 0
            val startRadius = if (isMajor) radius * 0.82f else radius * 0.88f
            val endRadius = radius * 0.95f
            val start = pointOnCircle(cx, cy, startRadius, bearing)
            val end = pointOnCircle(cx, cy, endRadius, bearing)
            tickPaint.strokeWidth = if (isMajor) 2f * density else 1f * density
            canvas.drawLine(start.first, start.second, end.first, end.second, tickPaint)
        }

        drawCardinal(canvas, cx, cy, radius * 0.69f, 0, "N")
        drawCardinal(canvas, cx, cy, radius * 0.69f, 90, "E")
        drawCardinal(canvas, cx, cy, radius * 0.69f, 180, "S")
        drawCardinal(canvas, cx, cy, radius * 0.69f, 270, "W")

        // Ziel jest wyróżnione pomarańczową strzałką; bez celu widoczny jest kierunek północy.
        val target = targetBearingDegrees
        if (target != null) {
            drawPointer(canvas, cx, cy, radius * 0.56f, target, targetPaint)
        } else {
            drawPointer(canvas, cx, cy, radius * 0.48f, 0f, northPaint)
        }

        canvas.restore()
        canvas.drawCircle(cx, cy, 5f * density, centerPaint)
    }

    private fun drawCardinal(canvas: Canvas, cx: Float, cy: Float, distance: Float, bearing: Int, label: String) {
        val point = pointOnCircle(cx, cy, distance, bearing)
        canvas.drawText(label, point.first, point.second + cardinalPaint.textSize * 0.35f, cardinalPaint)
    }

    private fun drawPointer(canvas: Canvas, cx: Float, cy: Float, length: Float, bearing: Float, paint: Paint) {
        val point = pointOnCircle(cx, cy, length, bearing)
        canvas.drawLine(cx, cy, point.first, point.second, paint)

        val angle = Math.toRadians((bearing - 90f).toDouble())
        val headLength = 14f * density
        val headHalfWidth = 8f * density
        val tipX = point.first
        val tipY = point.second
        val baseX = tipX - cos(angle).toFloat() * headLength
        val baseY = tipY - sin(angle).toFloat() * headLength
        val perpendicularX = -sin(angle).toFloat() * headHalfWidth
        val perpendicularY = cos(angle).toFloat() * headHalfWidth

        val path = Path().apply {
            moveTo(tipX, tipY)
            lineTo(baseX + perpendicularX, baseY + perpendicularY)
            lineTo(baseX - perpendicularX, baseY - perpendicularY)
            close()
        }
        val oldStyle = paint.style
        paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)
        paint.style = oldStyle
    }

    private fun pointOnCircle(cx: Float, cy: Float, radius: Float, bearing: Int): Pair<Float, Float> =
        pointOnCircle(cx, cy, radius, bearing.toFloat())

    private fun pointOnCircle(cx: Float, cy: Float, radius: Float, bearing: Float): Pair<Float, Float> {
        val angle = Math.toRadians((bearing - 90f).toDouble())
        return Pair(
            cx + cos(angle).toFloat() * radius,
            cy + sin(angle).toFloat() * radius
        )
    }
}