package io.github.landwarderer.futon.stats.ui

import io.github.landwarderer.futon.list.ui.model.ListModel
import io.github.landwarderer.futon.stats.domain.StatsContentKind
import io.github.landwarderer.futon.stats.domain.StatsDailyActivity
import io.github.landwarderer.futon.stats.domain.StatsGenreShare
import io.github.landwarderer.futon.stats.domain.StatsKindSummary
import io.github.landwarderer.futon.stats.domain.StatsPeriod
import io.github.landwarderer.futon.stats.domain.StatsRecord

/** The rows of the statistics screen, in Kototoro's order: summary, activity, hours, kinds, genres, top works. */
sealed interface StatsListItem : ListModel {

	override fun areItemsTheSame(other: ListModel): Boolean = other.javaClass == javaClass
}

data class StatsSummaryItem(
	val period: StatsPeriod,
	val kind: StatsContentKind,
	val totalDuration: Long,
	val activeDays: Int,
	val sessions: Int,
	val works: Int,
) : StatsListItem

data class StatsActivityItem(
	val days: List<StatsDailyActivity>,
	val streak: Int,
) : StatsListItem

data class StatsHoursItem(
	val hourlyActivity: List<Long>,
	val period: StatsPeriod,
) : StatsListItem

data class StatsKindsItem(
	val kinds: List<StatsKindSummary>,
) : StatsListItem

data class StatsGenresItem(
	val genres: List<StatsGenreShare>,
	val totalDuration: Long,
) : StatsListItem

data object StatsTopWorksHeader : StatsListItem

data class StatsWorkItem(
	val rank: Int,
	val record: StatsRecord,
	val maxDuration: Long,
) : StatsListItem {

	override fun areItemsTheSame(other: ListModel): Boolean {
		return other is StatsWorkItem && other.record.manga.id == record.manga.id
	}
}
