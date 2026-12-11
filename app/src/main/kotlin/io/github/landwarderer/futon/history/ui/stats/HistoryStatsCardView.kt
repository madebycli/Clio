// Adapted from Kototoro app/src/main/kotlin/org/skepsun/kototoro/history/ui/compose/HistorySummarySection.kt at
// 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified: Android View, a choice of background (blurred cover,
// theme colour, no tile) and a slim bar size. Upstream project: Kototoro-app/Kototoro, Apache-2.0
// (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.history.ui.stats

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import coil3.size.Size
import com.google.android.material.card.MaterialCardView
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.util.ext.getThemeColor
import io.github.landwarderer.futon.databinding.ViewHistoryStatsCardBinding
import io.github.landwarderer.futon.history.domain.HistoryStatsCardBackground
import io.github.landwarderer.futon.history.domain.HistoryStatsCardSize
import io.github.landwarderer.futon.stats.ui.formatStatsDuration
import io.github.landwarderer.futon.stats.ui.titleResId
import io.github.landwarderer.futon.stats.ui.views.StatsBarsView
import com.google.android.material.R as materialR

/**
 * The reading statistics card of the History tab: the week's total, the days with reading, the sessions and the
 * titles, and in the normal size a bar per day. Tapping it opens the statistics screen.
 */
class HistoryStatsCardView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : MaterialCardView(context, attrs) {

	private val binding = ViewHistoryStatsCardBinding.inflate(LayoutInflater.from(context), this)
	private val density = resources.displayMetrics.density

	init {
		radius = 24f * density
		cardElevation = 0f
		strokeWidth = 0
		// The blurred cover and the glows are drawn to the card's rounded shape.
		clipToOutline = true
		binding.bars.style = StatsBarsView.Style.COMPACT
		binding.bars.barGap = 5f * density
	}

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		// Only the text decides the height: the cover image and the glows fill whatever the content needs, they must
		// not stretch the card to the cover's or the glow's own size.
		val content = if (binding.layoutBar.isVisible) binding.layoutBar else binding.layoutNormal
		val widthMode = MeasureSpec.getMode(widthMeasureSpec)
		val contentWidth = (MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight).coerceAtLeast(0)
		content.measure(
			MeasureSpec.makeMeasureSpec(
				contentWidth,
				if (widthMode == MeasureSpec.UNSPECIFIED) MeasureSpec.UNSPECIFIED else MeasureSpec.EXACTLY,
			),
			MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
		)
		val height = content.measuredHeight + paddingTop + paddingBottom
		super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
	}

	fun bind(model: HistoryStatsCardModel) {
		val coverUrl = model.coverManga?.coverUrl
		val background = if (model.background == HistoryStatsCardBackground.BLURRED_COVER && coverUrl.isNullOrEmpty()) {
			// Nothing read this week has a cover: the theme colour, as Kototoro falls back.
			HistoryStatsCardBackground.THEME
		} else {
			model.background
		}
		val isImage = background == HistoryStatsCardBackground.BLURRED_COVER
		val textColor: Int
		val mutedColor: Int
		val trackColor: Int
		when (background) {
			HistoryStatsCardBackground.BLURRED_COVER -> {
				setCardBackgroundColor(COVER_CARD_COLOR)
				textColor = Color.WHITE
				mutedColor = ColorUtils.setAlphaComponent(Color.WHITE, (0.7f * 255).toInt())
				trackColor = ColorUtils.setAlphaComponent(Color.WHITE, (0.24f * 255).toInt())
			}

			HistoryStatsCardBackground.THEME -> {
				setCardBackgroundColor(context.getThemeColor(materialR.attr.colorPrimaryContainer))
				textColor = context.getThemeColor(materialR.attr.colorOnPrimaryContainer)
				mutedColor = ColorUtils.setAlphaComponent(textColor, (0.6f * 255).toInt())
				trackColor = ColorUtils.setAlphaComponent(textColor, (0.14f * 255).toInt())
			}

			HistoryStatsCardBackground.NONE -> {
				setCardBackgroundColor(Color.TRANSPARENT)
				textColor = context.getThemeColor(materialR.attr.colorOnSurface)
				mutedColor = context.getThemeColor(materialR.attr.colorOnSurfaceVariant)
				trackColor = context.getThemeColor(materialR.attr.colorSurfaceContainerHighest)
			}
		}
		bindBackground(background, model)
		val isBar = model.size == HistoryStatsCardSize.BAR
		binding.layoutNormal.isVisible = !isBar
		binding.layoutBar.isVisible = isBar
		val total = resources.formatStatsDuration(model.totalDuration)
		val metrics = context.getString(
			R.string.history_stats_metrics,
			resources.getQuantityString(R.plurals.history_stats_days, model.activeDays, model.activeDays),
			resources.getQuantityString(R.plurals.stats_sessions, model.sessions, model.sessions),
			resources.getQuantityString(R.plurals.history_stats_titles, model.works, model.works),
		)
		val streak = if (model.streak > 0) {
			resources.getQuantityString(R.plurals.stats_streak, model.streak, model.streak)
		} else {
			null
		}
		val arrowBackground = ColorStateList.valueOf(
			if (isImage) ColorUtils.setAlphaComponent(Color.WHITE, (0.16f * 255).toInt()) else
				ColorUtils.setAlphaComponent(textColor, (0.08f * 255).toInt()),
		)
		val tint = ColorStateList.valueOf(mutedColor)
		if (isBar) {
			binding.textViewBarTotal.text = context.getString(R.string.history_stats_week_total, total)
			binding.textViewBarTotal.setTextColor(textColor)
			binding.textViewBarMetrics.text = metrics
			binding.textViewBarMetrics.setTextColor(mutedColor)
			binding.imageViewBarIcon.imageTintList = tint
			binding.imageViewBarArrow.imageTintList = tint
			binding.imageViewBarArrow.backgroundTintList = arrowBackground
			binding.textViewBarStreak.text = streak
			binding.textViewBarStreak.isVisible = streak != null
			binding.textViewBarStreak.backgroundTintList = streakBackground()
		} else {
			binding.textViewLabel.text = context.getString(
				R.string.history_stats_label,
				context.getString(R.string.statistics),
				context.getString(model.kind.titleResId),
			)
			binding.textViewLabel.setTextColor(mutedColor)
			binding.imageViewIcon.imageTintList = tint
			binding.textViewTotal.text = total
			binding.textViewTotal.setTextColor(textColor)
			binding.textViewTotalLabel.text = context.getString(R.string.history_stats_week_label)
			binding.textViewTotalLabel.setTextColor(mutedColor)
			binding.bars.barColor = textColor
			binding.bars.trackColor = trackColor
			binding.bars.setData(model.dailyActivity.map { it.duration })
			binding.textViewMetrics.text = metrics
			binding.textViewMetrics.setTextColor(mutedColor)
			binding.imageViewArrow.imageTintList = tint
			binding.imageViewArrow.backgroundTintList = arrowBackground
			binding.textViewStreak.text = streak
			binding.textViewStreak.isVisible = streak != null
			binding.textViewStreak.backgroundTintList = streakBackground()
		}
		contentDescription = context.getString(R.string.history_stats_description, total, metrics)
	}

	private fun bindBackground(background: HistoryStatsCardBackground, model: HistoryStatsCardModel) {
		val isImage = background == HistoryStatsCardBackground.BLURRED_COVER
		val isTheme = background == HistoryStatsCardBackground.THEME
		binding.imageViewBackground.isVisible = isImage
		binding.viewScrim.isVisible = isImage
		binding.viewGlowLarge.isVisible = isTheme
		binding.viewGlowSmall.isVisible = isTheme
		if (isTheme) {
			binding.viewGlowLarge.backgroundTintList = ColorStateList.valueOf(
				ColorUtils.setAlphaComponent(context.getThemeColor(androidx.appcompat.R.attr.colorPrimary), 36),
			)
			binding.viewGlowSmall.backgroundTintList = ColorStateList.valueOf(
				ColorUtils.setAlphaComponent(context.getThemeColor(materialR.attr.colorSecondary), 26),
			)
		}
		val image = binding.imageViewBackground
		if (!isImage) {
			image.disposeImage()
			return
		}
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			val radius = BLUR_RADIUS_DP * density
			image.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
		} else {
			// No blur before Android 12: a tiny decode scaled up gives the same soft, shapeless backdrop.
			image.exactImageSize = Size(FALLBACK_DECODE_SIZE, FALLBACK_DECODE_SIZE)
		}
		val manga = model.coverManga
		image.setImageAsync(manga?.coverUrl, manga)
	}

	private fun streakBackground() = ColorStateList.valueOf(context.getThemeColor(materialR.attr.colorTertiaryContainer))

	private companion object {

		const val COVER_CARD_COLOR = 0xFF14161A.toInt()
		const val BLUR_RADIUS_DP = 22f
		const val FALLBACK_DECODE_SIZE = 24
	}
}
