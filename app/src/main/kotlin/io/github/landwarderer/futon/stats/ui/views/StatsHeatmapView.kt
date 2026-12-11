// Adapted from Kototoro app/src/main/kotlin/org/skepsun/kototoro/stats/ui/StatsScreen.kt (ActivityHeatmap,
// activityColor) at 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified: Android View, the grid shrinks to the
// card's width instead of scrolling. Upstream project: Kototoro-app/Kototoro, Apache-2.0
// (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.stats.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import io.github.landwarderer.futon.core.util.ext.getThemeColor
import io.github.landwarderer.futon.stats.domain.StatsDailyActivity
import io.github.landwarderer.futon.stats.ui.shortDateFormatter
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil
import com.google.android.material.R as materialR

/**
 * The reading activity of every day of the period. Up to a week is one row of large squares with the weekday under
 * each; longer periods are columns of seven days, oldest first, with the first and last date under the grid.
 */
class StatsHeatmapView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : View(context, attrs) {

	private val density = resources.displayMetrics.density
	private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		textSize = 11f * resources.displayMetrics.scaledDensity
		color = context.getThemeColor(materialR.attr.colorOnSurfaceVariant)
	}
	private val primary = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
	private val empty = context.getThemeColor(materialR.attr.colorSurfaceContainerHighest)
	private val dateFormatter: DateTimeFormatter = context.shortDateFormatter()
	private val locale: Locale = resources.configuration.locales[0] ?: Locale.getDefault()
	private val rect = RectF()
	private var days: List<StatsDailyActivity> = emptyList()

	fun setData(days: List<StatsDailyActivity>) {
		val relayout = days.size != this.days.size
		this.days = days
		if (relayout) {
			requestLayout()
		}
		invalidate()
	}

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		val width = getDefaultSize(suggestedMinimumWidth, widthMeasureSpec)
		val labelHeight = labelPaint.textSize + 8f * density
		val height = if (days.size <= WEEK) {
			LARGE_CELL * density + labelHeight
		} else {
			val cell = gridCell(width - paddingLeft - paddingRight)
			WEEK * cell + (WEEK - 1) * GAP * density + labelHeight
		}
		setMeasuredDimension(width, resolveSize(height.toInt() + paddingTop + paddingBottom, heightMeasureSpec))
	}

	override fun onDraw(canvas: Canvas) {
		super.onDraw(canvas)
		if (days.isEmpty()) {
			return
		}
		val max = days.maxOf { it.duration }.coerceAtLeast(1L)
		val left = paddingLeft.toFloat()
		val top = paddingTop.toFloat()
		val available = (width - paddingLeft - paddingRight).toFloat()
		if (days.size <= WEEK) {
			drawWeek(canvas, left, top, available, max)
		} else {
			drawGrid(canvas, left, top, available, max)
		}
	}

	private fun drawWeek(canvas: Canvas, left: Float, top: Float, available: Float, max: Long) {
		val cell = LARGE_CELL * density
		val slot = LARGE_CELL * density
		val step = if (days.size > 1) (available - slot) / (days.size - 1) else 0f
		labelPaint.textAlign = Paint.Align.CENTER
		days.forEachIndexed { index, day ->
			val centerX = if (days.size == 1) left + available / 2f else left + slot / 2f + step * index
			rect.set(centerX - cell / 2f, top, centerX + cell / 2f, top + cell)
			cellPaint.color = colorFor(day.duration, max)
			canvas.drawRoundRect(rect, 8f * density, 8f * density, cellPaint)
			val label = day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
			canvas.drawText(label, centerX, rect.bottom + 6f * density - labelPaint.ascent(), labelPaint)
		}
	}

	private fun drawGrid(canvas: Canvas, left: Float, top: Float, available: Float, max: Long) {
		val cell = gridCell(available.toInt())
		val gap = GAP * density
		val radius = cell * 5f / 18f
		days.forEachIndexed { index, day ->
			val column = index / WEEK
			val row = index % WEEK
			val x = left + column * (cell + gap)
			val y = top + row * (cell + gap)
			rect.set(x, y, x + cell, y + cell)
			cellPaint.color = colorFor(day.duration, max)
			canvas.drawRoundRect(rect, radius, radius, cellPaint)
		}
		val baseline = top + WEEK * cell + (WEEK - 1) * gap + 8f * density - labelPaint.ascent()
		labelPaint.textAlign = Paint.Align.LEFT
		canvas.drawText(days.first().date.format(dateFormatter), left, baseline, labelPaint)
		labelPaint.textAlign = Paint.Align.RIGHT
		canvas.drawText(days.last().date.format(dateFormatter), left + available, baseline, labelPaint)
	}

	private fun gridCell(available: Int): Float {
		val columns = ceil(days.size / WEEK.toFloat()).coerceAtLeast(1f)
		val fit = (available - (columns - 1) * GAP * density) / columns
		return minOf(GRID_CELL * density, fit)
	}

	private fun colorFor(duration: Long, max: Long): Int {
		val intensity = duration.toFloat() / max.toFloat()
		return when {
			duration == 0L -> empty
			intensity < 0.25f -> ColorUtils.setAlphaComponent(primary, (0.28f * 255).toInt())
			intensity < 0.55f -> ColorUtils.setAlphaComponent(primary, (0.52f * 255).toInt())
			intensity < 0.8f -> ColorUtils.setAlphaComponent(primary, (0.76f * 255).toInt())
			else -> primary
		}
	}

	private companion object {

		const val WEEK = 7
		const val LARGE_CELL = 38f
		const val GRID_CELL = 18f
		const val GAP = 5f
	}
}
