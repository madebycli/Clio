// Card contents adapted from Kototoro app/src/main/kotlin/org/skepsun/kototoro/stats/ui/StatsScreen.kt and
// core-ui/src/commonMain/kotlin/org/skepsun/kototoro/core/ui/stats/ReadingStatsCards.kt at
// 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified: Android Views and adapter delegates, genre card added.
// Upstream project: Kototoro-app/Kototoro, Apache-2.0 (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.stats.ui

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.view.setPadding
import androidx.core.widget.TextViewCompat
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.ui.BaseListAdapter
import io.github.landwarderer.futon.core.util.FutonColors
import io.github.landwarderer.futon.core.util.ext.getThemeColor
import io.github.landwarderer.futon.core.util.ext.getThemeResId
import io.github.landwarderer.futon.databinding.ItemStatsCardBinding
import io.github.landwarderer.futon.databinding.ItemStatsHeaderBinding
import io.github.landwarderer.futon.databinding.ItemStatsShareBinding
import io.github.landwarderer.futon.databinding.ItemStatsSummaryBinding
import io.github.landwarderer.futon.databinding.ItemStatsWorkBinding
import io.github.landwarderer.futon.stats.ui.views.StatsBarsView
import io.github.landwarderer.futon.stats.ui.views.StatsHeatmapView
import org.koitharu.kotatsu.parsers.model.Manga
import com.google.android.material.R as materialR

class StatsAdapter(onWorkClick: (Manga) -> Unit) : BaseListAdapter<StatsListItem>() {

	init {
		delegatesManager
			.addDelegate(summaryDelegate())
			.addDelegate(activityDelegate())
			.addDelegate(hoursDelegate())
			.addDelegate(kindsDelegate())
			.addDelegate(genresDelegate())
			.addDelegate(headerDelegate())
			.addDelegate(workDelegate(onWorkClick))
	}
}

private fun summaryDelegate() = adapterDelegateViewBinding<StatsSummaryItem, StatsListItem, ItemStatsSummaryBinding>(
	{ inflater, parent -> ItemStatsSummaryBinding.inflate(inflater, parent, false) },
) {
	binding.metricDays.textViewLabel.setText(R.string.stats_active_days)
	binding.metricSessions.textViewLabel.setText(R.string.stats_sessions)
	binding.metricWorks.textViewLabel.setText(R.string.stats_works)

	bind {
		binding.textViewEyebrow.text = context.getString(
			R.string.stats_eyebrow,
			context.getString(item.period.titleResId),
			context.getString(item.kind.titleResId),
		)
		binding.textViewTotal.text = context.resources.formatStatsDuration(item.totalDuration)
		binding.metricDays.textViewValue.text = item.activeDays.toString()
		binding.metricSessions.textViewValue.text = item.sessions.toString()
		binding.metricWorks.textViewValue.text = item.works.toString()
	}
}

private fun activityDelegate() = adapterDelegateViewBinding<StatsActivityItem, StatsListItem, ItemStatsCardBinding>(
	{ inflater, parent -> ItemStatsCardBinding.inflate(inflater, parent, false) },
) {
	val heatmap = StatsHeatmapView(context)
	binding.layoutContent.addView(heatmap)
	binding.layoutContent.setPadding(0, context.dp(16), 0, 0)
	binding.textViewTitle.setText(R.string.stats_activity)

	bind {
		binding.setSubtitle(
			if (item.days.size == 1) {
				context.getString(R.string.today)
			} else {
				context.resources.getQuantityString(R.plurals.stats_activity_days, item.days.size, item.days.size)
			},
		)
		binding.setBadge(
			text = if (item.streak > 0) {
				context.resources.getQuantityString(R.plurals.stats_streak, item.streak, item.streak)
			} else {
				null
			},
			containerAttr = materialR.attr.colorTertiaryContainer,
			contentAttr = materialR.attr.colorOnTertiaryContainer,
		)
		heatmap.setData(item.days)
	}
}

private fun hoursDelegate() = adapterDelegateViewBinding<StatsHoursItem, StatsListItem, ItemStatsCardBinding>(
	{ inflater, parent -> ItemStatsCardBinding.inflate(inflater, parent, false) },
) {
	val bars = StatsBarsView(context).apply { style = StatsBarsView.Style.CHART }
	val column = LinearLayout(context).apply {
		orientation = LinearLayout.VERTICAL
		addView(bars, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(126)))
		val axis = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
		listOf(R.string.stats_time_midnight, R.string.stats_time_noon, R.string.stats_time_late_night)
			.forEachIndexed { index, label ->
				axis.addView(
					axisLabel(context, label, index),
					LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
				)
			}
		addView(axis, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
	}
	binding.layoutContent.addView(column)
	binding.layoutContent.setPadding(0, context.dp(18), 0, 0)
	binding.textViewTitle.setText(R.string.stats_time_distribution)

	bind {
		val buckets = item.hourlyActivity.chunked(3).map { it.sum() }
		val peak = buckets.indices.maxByOrNull { buckets[it] } ?: 0
		binding.setSubtitle(
			context.getString(R.string.stats_time_distribution_subtitle, context.getString(item.period.titleResId)),
		)
		binding.setBadge(
			text = context.getString(
				R.string.stats_peak_period,
				context.getString(R.string.stats_hour_range, peak * 3, (peak * 3 + 3) % 24),
			),
			containerAttr = materialR.attr.colorSecondaryContainer,
			contentAttr = materialR.attr.colorOnSecondaryContainer,
		)
		bars.setData(
			values = buckets,
			labels = buckets.indices.map { if (it % 2 == 0) (it * 3).toString().padStart(2, '0') else null },
		)
		bars.contentDescription = binding.textViewBadge.text
	}
}

private fun kindsDelegate() = adapterDelegateViewBinding<StatsKindsItem, StatsListItem, ItemStatsCardBinding>(
	{ inflater, parent -> ItemStatsCardBinding.inflate(inflater, parent, false) },
) {
	val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
	binding.layoutContent.addView(rows)
	binding.textViewTitle.setText(R.string.stats_content_breakdown)

	bind {
		binding.setSubtitle(null)
		binding.setBadge(null, 0, 0)
		val total = item.kinds.sumOf { it.duration }.coerceAtLeast(1L)
		rows.bindShares(item.kinds.size) { index, row ->
			val kind = item.kinds[index]
			val color = context.getThemeColor(kind.kind.colorAttr)
			row.textViewLabel.setText(kind.kind.titleResId)
			row.textViewValue.text = context.getString(
				R.string.stats_share_value,
				context.resources.formatStatsDuration(kind.duration),
				kind.duration * 100 / total,
			)
			row.viewDot.backgroundTintList = ColorStateList.valueOf(color)
			row.progress.setIndicatorColor(color)
			row.progress.progress = (kind.duration * 1000 / total).toInt()
		}
	}
}

private fun genresDelegate() = adapterDelegateViewBinding<StatsGenresItem, StatsListItem, ItemStatsCardBinding>(
	{ inflater, parent -> ItemStatsCardBinding.inflate(inflater, parent, false) },
) {
	val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
	binding.layoutContent.addView(rows)
	binding.textViewTitle.setText(R.string.genres)

	bind {
		binding.setSubtitle(context.getString(R.string.stats_genres_subtitle))
		binding.setBadge(null, 0, 0)
		val total = item.totalDuration.coerceAtLeast(1L)
		val color = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
		rows.bindShares(item.genres.size) { index, row ->
			val genre = item.genres[index]
			row.textViewLabel.text = genre.title
			row.textViewValue.text = context.getString(
				R.string.stats_share_value,
				context.resources.formatStatsDuration(genre.duration),
				genre.duration * 100 / total,
			)
			row.viewDot.backgroundTintList = ColorStateList.valueOf(color)
			row.progress.setIndicatorColor(color)
			row.progress.progress = (genre.duration * 1000 / total).toInt()
		}
	}
}

private fun headerDelegate() = adapterDelegateViewBinding<StatsTopWorksHeader, StatsListItem, ItemStatsHeaderBinding>(
	{ inflater, parent -> ItemStatsHeaderBinding.inflate(inflater, parent, false) },
) {}

private fun workDelegate(
	onClick: (Manga) -> Unit,
) = adapterDelegateViewBinding<StatsWorkItem, StatsListItem, ItemStatsWorkBinding>(
	{ inflater, parent -> ItemStatsWorkBinding.inflate(inflater, parent, false) },
) {
	binding.root.setOnClickListener { onClick(item.record.manga) }

	bind {
		val record = item.record
		val color = FutonColors.ofManga(context, record.manga)
		binding.imageViewCover.setImageAsync(record.manga.coverUrl, record.manga)
		binding.textViewRank.text = item.rank.toString()
		binding.textViewTitle.text = record.manga.title
		binding.textViewDuration.text = context.resources.formatStatsDuration(record.duration)
		binding.progress.setIndicatorColor(color)
		binding.progress.progress = if (item.maxDuration <= 0L) 0 else (record.duration * 1000 / item.maxDuration).toInt()
		binding.textViewKind.setText(record.kind.titleResId)
		binding.textViewKind.backgroundTintList = ColorStateList.valueOf(
			ColorUtils.setAlphaComponent(context.getThemeColor(record.kind.colorAttr), (0.12f * 255).toInt()),
		)
		val sessions = context.resources.getQuantityString(R.plurals.stats_sessions, record.sessions, record.sessions)
		binding.textViewSupporting.text = if (record.units > 0) {
			context.getString(
				R.string.stats_share_parts,
				context.resources.formatStatsUnits(record.kind, record.units),
				sessions,
			)
		} else {
			sessions
		}
	}
}

private fun ItemStatsCardBinding.setSubtitle(text: CharSequence?) {
	textViewSubtitle.text = text
	textViewSubtitle.isVisible = !text.isNullOrEmpty()
}

private fun ItemStatsCardBinding.setBadge(text: CharSequence?, containerAttr: Int, contentAttr: Int) {
	textViewBadge.isVisible = !text.isNullOrEmpty()
	if (text.isNullOrEmpty()) {
		return
	}
	val context = root.context
	textViewBadge.text = text
	textViewBadge.backgroundTintList = ColorStateList.valueOf(context.getThemeColor(containerAttr))
	textViewBadge.setTextColor(context.getThemeColor(contentAttr))
}

/** Keeps exactly [count] share rows in this layout and binds each. */
private inline fun LinearLayout.bindShares(count: Int, bind: (Int, ItemStatsShareBinding) -> Unit) {
	while (childCount > count) {
		removeViewAt(childCount - 1)
	}
	while (childCount < count) {
		addView(ItemStatsShareBinding.inflate(LayoutInflater.from(context), this, false).root)
	}
	for (i in 0 until count) {
		bind(i, ItemStatsShareBinding.bind(getChildAt(i)))
	}
}

private fun axisLabel(context: android.content.Context, text: Int, index: Int) = TextView(context).apply {
	setText(text)
	TextViewCompat.setTextAppearance(this, context.getThemeResId(materialR.attr.textAppearanceLabelSmall, 0))
	setTextColor(context.getThemeColor(materialR.attr.colorOnSurfaceVariant))
	gravity = when (index) {
		0 -> android.view.Gravity.START
		1 -> android.view.Gravity.CENTER_HORIZONTAL
		else -> android.view.Gravity.END
	}
	setPadding(0)
}

private fun android.content.Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
