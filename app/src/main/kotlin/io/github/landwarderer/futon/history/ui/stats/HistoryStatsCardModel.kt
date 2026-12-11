package io.github.landwarderer.futon.history.ui.stats

import io.github.landwarderer.futon.history.domain.HistoryStatsCardBackground
import io.github.landwarderer.futon.history.domain.HistoryStatsCardSize
import io.github.landwarderer.futon.list.ui.model.ListModel
import io.github.landwarderer.futon.stats.domain.StatsContentKind
import io.github.landwarderer.futon.stats.domain.StatsDailyActivity
import org.koitharu.kotatsu.parsers.model.Manga

/** The week's reading at the top of the History tab, with how the card is drawn. */
data class HistoryStatsCardModel(
	val kind: StatsContentKind,
	val totalDuration: Long,
	val activeDays: Int,
	val sessions: Int,
	val works: Int,
	val streak: Int,
	val dailyActivity: List<StatsDailyActivity>,
	/** The most read title of the week that has a cover, drawn blurred behind the figures. */
	val coverManga: Manga?,
	val background: HistoryStatsCardBackground,
	val size: HistoryStatsCardSize,
) : ListModel {

	override fun areItemsTheSame(other: ListModel): Boolean = other is HistoryStatsCardModel
}
