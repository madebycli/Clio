// Bar geometry from Kototoro core-ui/src/commonMain/kotlin/org/skepsun/kototoro/core/ui/stats/ReadingStatsCards.kt
// (hour split) and app/src/main/kotlin/org/skepsun/kototoro/history/ui/compose/HistorySummarySection.kt (compact
// activity bars) at 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified: one Android View for both.
// Upstream project: Kototoro-app/Kototoro, Apache-2.0 (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.stats.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import io.github.landwarderer.futon.core.util.ext.getThemeColor
import com.google.android.material.R as materialR

/**
 * A row of bars over a list of durations, the tallest deciding the heights.
 *
 * [Style.CHART] is the hour split of the statistics screen: bars up to 22dp wide with rounded tops, a stub for empty
 * buckets, and an optional label under each bar. [Style.COMPACT] is the slim week strip of the history card: bars that
 * fill the width, rounded on all corners, with a thin track for empty days.
 */
class StatsBarsView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : View(context, attrs) {

	enum class Style { CHART, COMPACT }

	private val density = resources.displayMetrics.density
	private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		textAlign = Paint.Align.CENTER
		textSize = 11f * resources.displayMetrics.scaledDensity
	}
	private val rect = RectF()
	private val path = Path()
	private var values: List<Long> = emptyList()
	private var labels: List<String?> = emptyList()

	var style: Style = Style.CHART
		set(value) {
			field = value
			requestLayout()
			invalidate()
		}

	/** Space between two bars, in pixels. */
	var barGap: Float = 5f * density
		set(value) {
			field = value
			invalidate()
		}

	@ColorInt
	var barColor: Int = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
		set(value) {
			field = value
			invalidate()
		}

	@ColorInt
	var trackColor: Int = context.getThemeColor(materialR.attr.colorSurfaceContainerHighest)
		set(value) {
			field = value
			invalidate()
		}

	@ColorInt
	var labelColor: Int = context.getThemeColor(materialR.attr.colorOnSurfaceVariant)
		set(value) {
			field = value
			labelPaint.color = value
			invalidate()
		}

	init {
		labelPaint.color = labelColor
	}

	fun setData(values: List<Long>, labels: List<String?> = emptyList()) {
		this.values = values
		this.labels = labels
		invalidate()
	}

	override fun onDraw(canvas: Canvas) {
		super.onDraw(canvas)
		if (values.isEmpty()) {
			return
		}
		val max = values.max().coerceAtLeast(1L).toFloat()
		val hasLabels = style == Style.CHART && labels.any { !it.isNullOrEmpty() }
		val labelSpace = if (hasLabels) labelPaint.textSize + 7f * density else 0f
		val left = paddingLeft.toFloat()
		val top = paddingTop.toFloat()
		val width = (width - paddingLeft - paddingRight).toFloat()
		val plotBottom = height - paddingBottom - labelSpace
		val plotHeight = plotBottom - top
		val gap = barGap
		val slot = (width - gap * (values.size - 1)) / values.size
		values.forEachIndexed { index, value ->
			val ratio = value / max
			val slotLeft = left + index * (slot + gap)
			when (style) {
				Style.CHART -> {
					val barWidth = minOf(slot, 22f * density)
					val barLeft = slotLeft + (slot - barWidth) / 2f
					val fraction = if (value == 0L) 0.04f else ratio.coerceAtLeast(0.12f)
					barPaint.color = if (value == 0L) {
						trackColor
					} else {
						ColorUtils.setAlphaComponent(barColor, ((0.35f + 0.65f * ratio) * 255).toInt())
					}
					rect.set(barLeft, plotBottom - plotHeight * fraction, barLeft + barWidth, plotBottom)
					drawTopRounded(canvas, rect, 7f * density)
					val label = labels.getOrNull(index)
					if (hasLabels && !label.isNullOrEmpty()) {
						canvas.drawText(label, slotLeft + slot / 2f, height - paddingBottom - labelPaint.descent(), labelPaint)
					}
				}

				Style.COMPACT -> {
					val barHeight = if (value == 0L) {
						3f * density
					} else {
						(4f * density + 18f * density * ratio).coerceAtMost(plotHeight)
					}
					barPaint.color = when {
						value == 0L -> ColorUtils.setAlphaComponent(trackColor, (Color.alpha(trackColor) * 0.55f).toInt())
						ratio < 0.3f -> ColorUtils.setAlphaComponent(barColor, (0.4f * 255).toInt())
						ratio < 0.6f -> ColorUtils.setAlphaComponent(barColor, (0.7f * 255).toInt())
						else -> barColor
					}
					rect.set(slotLeft, plotBottom - barHeight, slotLeft + slot, plotBottom)
					val radius = 3f * density
					canvas.drawRoundRect(rect, radius, radius, barPaint)
				}
			}
		}
	}

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		val defaultHeight = when (style) {
			Style.CHART -> 126f * density
			Style.COMPACT -> 22f * density
		}.toInt() + paddingTop + paddingBottom
		setMeasuredDimension(
			getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
			resolveSize(defaultHeight, heightMeasureSpec),
		)
	}

	private fun drawTopRounded(canvas: Canvas, rect: RectF, radius: Float) {
		val r = minOf(radius, rect.width() / 2f, rect.height())
		path.reset()
		path.addRoundRect(rect, floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f), Path.Direction.CW)
		canvas.drawPath(path, barPaint)
	}
}
