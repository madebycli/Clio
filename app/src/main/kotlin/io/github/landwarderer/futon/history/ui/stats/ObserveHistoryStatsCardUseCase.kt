package io.github.landwarderer.futon.history.ui.stats

import io.github.landwarderer.futon.core.model.isNovel
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.history.domain.HistoryStatsCardBackground
import io.github.landwarderer.futon.history.domain.HistoryStatsCardSize
import io.github.landwarderer.futon.stats.data.StatsRepository
import io.github.landwarderer.futon.stats.domain.StatsContentKind
import io.github.landwarderer.futon.stats.domain.StatsDashboard
import io.github.landwarderer.futon.stats.domain.StatsPeriod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * The History tab's statistics card: the last seven days of the kind the app shows (manga or novels), or null while
 * statistics or the card are off. Recomputed when reading rows, history or the card's settings change.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ObserveHistoryStatsCardUseCase @Inject constructor(
	private val settings: AppSettings,
	private val statsRepository: StatsRepository,
) {

	/** With [isPreview] the card is built whatever the switches say, for the preview in settings. */
	operator fun invoke(isPreview: Boolean = false): Flow<HistoryStatsCardModel?> = settings.observe(
		AppSettings.KEY_STATS_ENABLED,
		AppSettings.KEY_HISTORY_STATS_CARD,
		AppSettings.KEY_HISTORY_STATS_CARD_BACKGROUND,
		AppSettings.KEY_HISTORY_STATS_CARD_SIZE,
		AppSettings.KEY_APP_MODE,
	).map {
		if (isPreview || (settings.isStatsEnabled && settings.isHistoryStatsCardEnabled)) {
			Config(
				kind = if (settings.appMode.isNovel) StatsContentKind.NOVEL else StatsContentKind.MANGA,
				settings = settings,
			)
		} else {
			null
		}
	}.distinctUntilChanged().flatMapLatest { config ->
		if (config == null) {
			flowOf(null)
		} else {
			statsRepository.observeDashboard(StatsPeriod.WEEK, kind = config.kind).map { it.toCardModel(config) }
		}
	}.distinctUntilChanged()

	private fun StatsDashboard.toCardModel(config: Config) = HistoryStatsCardModel(
		kind = config.kind,
		totalDuration = totalDuration,
		activeDays = activeDays,
		sessions = sessionCount,
		works = workCount,
		streak = currentStreak,
		dailyActivity = dailyActivity,
		coverManga = records.firstOrNull { !it.manga.coverUrl.isNullOrEmpty() }?.manga,
		background = config.background,
		size = config.size,
	)

	private data class Config(
		val kind: StatsContentKind,
		val background: HistoryStatsCardBackground,
		val size: HistoryStatsCardSize,
	) {

		constructor(kind: StatsContentKind, settings: AppSettings) : this(
			kind = kind,
			background = settings.historyStatsCardBackground,
			size = settings.historyStatsCardSize,
		)
	}
}
