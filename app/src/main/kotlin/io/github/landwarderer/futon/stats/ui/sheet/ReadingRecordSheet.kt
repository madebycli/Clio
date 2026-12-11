// Adapted from Kototoro app/src/main/kotlin/org/skepsun/kototoro/details/ui/compose/DetailsRecords.kt
// (ReadingRecordSheet) and app/src/main/kotlin/org/skepsun/kototoro/stats/ui/sheet/compose/ContentStatsDialog.kt at
// 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified: Android Views, Clio's stored sessions without chapter
// records or jump points. Upstream project: Kototoro-app/Kototoro, Apache-2.0 (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.stats.ui.sheet

import android.os.Bundle
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.nav.router
import io.github.landwarderer.futon.core.ui.sheet.BaseAdaptiveSheet
import io.github.landwarderer.futon.core.util.FutonColors
import io.github.landwarderer.futon.core.util.ext.calculateTimeAgo
import io.github.landwarderer.futon.core.util.ext.consume
import io.github.landwarderer.futon.core.util.ext.observe
import io.github.landwarderer.futon.databinding.ItemRecordSessionBinding
import io.github.landwarderer.futon.databinding.SheetReadingRecordBinding
import io.github.landwarderer.futon.stats.domain.StatsContentKind
import io.github.landwarderer.futon.stats.domain.StatsContentSnapshot
import io.github.landwarderer.futon.stats.ui.formatStatsDuration
import io.github.landwarderer.futon.stats.ui.formatStatsUnits
import io.github.landwarderer.futon.stats.ui.shortDateFormatter
import io.github.landwarderer.futon.stats.ui.views.StatsBarsView
import java.time.Instant
import java.util.Date
import kotlin.math.roundToInt

/** A title's reading record: summary, the last 90 days and its most recent reading sessions. */
@AndroidEntryPoint
class ReadingRecordSheet : BaseAdaptiveSheet<SheetReadingRecordBinding>() {

	private val viewModel: ReadingRecordViewModel by viewModels()

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): SheetReadingRecordBinding {
		return SheetReadingRecordBinding.inflate(inflater, container, false)
	}

	override fun onViewBindingCreated(binding: SheetReadingRecordBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		binding.textViewTitle.text = viewModel.manga.title
		binding.buttonOpen.setOnClickListener { router.openDetails(viewModel.manga) }
		binding.metricTotal.textViewLabel.setText(R.string.total_reading_time)
		binding.metricDays.textViewLabel.setText(R.string.reading_days)
		binding.metricProgress.textViewLabel.setText(R.string.current_progress)
		binding.metricSessions.textViewLabel.setText(R.string.stats_sessions)
		binding.metricAverage.textViewLabel.setText(R.string.stats_per_session)
		with(binding.chart) {
			style = StatsBarsView.Style.CHART
			barGap = resources.displayMetrics.density
			barColor = FutonColors.ofManga(context, viewModel.manga)
		}
		viewModel.progress.observe(viewLifecycleOwner) { progress ->
			binding.metricProgress.textViewValue.text = progress?.let { "${(it * 100f).roundToInt()}%" } ?: EMPTY_VALUE
			binding.progress.progress = ((progress ?: 0f) * 1000f).roundToInt()
		}
		viewModel.snapshot.observe(viewLifecycleOwner, ::onSnapshotChanged)
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val typeMask = WindowInsetsCompat.Type.systemBars()
		viewBinding?.scrollView?.updatePadding(bottom = insets.getInsets(typeMask).bottom)
		return insets.consume(v, typeMask, bottom = true)
	}

	private fun onSnapshotChanged(snapshot: StatsContentSnapshot?) {
		val binding = viewBinding ?: return
		val context = binding.root.context
		val resources = context.resources
		val value = snapshot ?: StatsContentSnapshot(kind = StatsContentKind.MANGA)
		binding.metricTotal.textViewValue.text = resources.formatStatsDuration(value.totalDuration)
		binding.metricDays.textViewValue.text = value.activeDays.toString()
		binding.textViewLast.text = getString(
			R.string.recent_reading_s,
			value.lastActivityAt?.let(::formatDateTime) ?: EMPTY_VALUE,
		)
		binding.metricSessions.textViewValue.text = value.sessionCount.toString()
		binding.metricUnits.textViewLabel.setText(
			if (value.kind == StatsContentKind.NOVEL) R.string.stats_unit_chapters else R.string.stats_unit_pages,
		)
		binding.metricUnits.textViewValue.text = value.units.toString()
		binding.metricAverage.textViewValue.text = if (value.sessionCount > 0) {
			resources.formatStatsDuration(value.totalDuration / value.sessionCount)
		} else {
			EMPTY_VALUE
		}
		val formatter = context.shortDateFormatter()
		binding.chart.setData(value.dailyActivity.map { it.duration })
		binding.textViewChartStart.text = value.dailyActivity.firstOrNull()?.date?.format(formatter)
		binding.textViewChartEnd.text = value.dailyActivity.lastOrNull()?.date?.format(formatter)
		val started = value.firstActivityAt?.let { calculateTimeAgo(Instant.ofEpochMilli(it), showMonths = true) }
		binding.textViewStarted.text = started?.let { getString(R.string.first_read_s, it.format(context)) }
		binding.textViewStarted.isVisible = started != null
		binding.textViewSessionsCount.text = value.recentSessions.size.toString()
		binding.textViewEmpty.isVisible = snapshot != null && value.recentSessions.isEmpty()
		val container = binding.layoutSessions
		container.removeAllViews()
		val inflater = LayoutInflater.from(context)
		for (session in value.recentSessions) {
			val row = ItemRecordSessionBinding.inflate(inflater, container, false)
			row.textViewTime.text = formatDateTime(session.startedAt)
			row.textViewDuration.text = resources.formatStatsDuration(session.duration)
			row.textViewUnits.text = resources.formatStatsUnits(value.kind, session.pages)
			row.textViewUnits.isVisible = session.pages > 0
			container.addView(row.root)
		}
	}

	private fun formatDateTime(timestamp: Long): String {
		val context = requireContext()
		val date = Date(timestamp)
		return getString(
			R.string.date_time_s,
			DateFormat.getMediumDateFormat(context).format(date),
			DateFormat.getTimeFormat(context).format(date),
		)
	}

	private companion object {

		const val EMPTY_VALUE = "–"
	}
}
