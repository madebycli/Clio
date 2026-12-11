package io.github.landwarderer.futon.stats.data

import androidx.room.withTransaction
import io.github.landwarderer.futon.core.db.MangaDatabase
import io.github.landwarderer.futon.core.db.TABLE_FAVOURITES
import io.github.landwarderer.futon.core.db.TABLE_HISTORY
import io.github.landwarderer.futon.core.db.TABLE_STATS
import io.github.landwarderer.futon.core.db.entity.toManga
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.prefs.observeAsFlow
import io.github.landwarderer.futon.stats.domain.ReadingStatsWindow
import io.github.landwarderer.futon.stats.domain.StatsContentKind
import io.github.landwarderer.futon.stats.domain.StatsContentSnapshot
import io.github.landwarderer.futon.stats.domain.StatsDailyActivity
import io.github.landwarderer.futon.stats.domain.StatsDashboard
import io.github.landwarderer.futon.stats.domain.StatsKindSummary
import io.github.landwarderer.futon.stats.domain.StatsPeriod
import io.github.landwarderer.futon.stats.domain.StatsRecord
import io.github.landwarderer.futon.stats.domain.StatsSession
import io.github.landwarderer.futon.stats.domain.deriveGenreShares
import io.github.landwarderer.futon.stats.domain.deriveReadingStatistics
import io.github.landwarderer.futon.stats.domain.statsContentKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import org.koitharu.kotatsu.parsers.model.Manga
import java.time.ZoneId
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
class StatsRepository @Inject constructor(
	private val settings: AppSettings,
	private val db: MangaDatabase,
) {

	/** The dashboard of [period], recomputed whenever reading rows, history or the category filter change. */
	fun observeDashboard(
		period: StatsPeriod,
		categories: Set<Long> = emptySet(),
		kind: StatsContentKind = StatsContentKind.ALL,
	): Flow<StatsDashboard> = db.invalidationTracker.createFlow(
		TABLE_STATS,
		TABLE_HISTORY,
		TABLE_FAVOURITES,
		emitInitialState = true,
	).mapLatest {
		getDashboard(period, categories, kind)
	}.distinctUntilChanged()

	suspend fun getDashboard(
		period: StatsPeriod,
		categories: Set<Long>,
		kind: StatsContentKind,
	): StatsDashboard = db.withTransaction {
		val window = ReadingStatsWindow(period, System.currentTimeMillis(), ZoneId.systemDefault())
		val rows = db.getStatsDao().findOverlapping(window.from, window.now)
		val categoryIds = if (categories.isEmpty()) {
			null
		} else {
			db.getStatsDao().findMangaIdsInCategories(categories).toHashSet()
		}
		val ids = rows.mapTo(LinkedHashSet()) { it.mangaId }.filter { categoryIds == null || it in categoryIds }
		val mangas = ids.chunked(QUERY_CHUNK).flatMap { db.getMangaDao().findByIds(it) }
			.map { it.toManga() }
			.filter { kind == StatsContentKind.ALL || it.statsContentKind == kind }
			.associateBy { it.id }
		val statistics = deriveReadingStatistics(rows, mangas.mapValues { it.value.statsContentKind }, window)
		val records = statistics.works.mapNotNull { work ->
			StatsRecord(
				manga = mangas[work.mangaId] ?: return@mapNotNull null,
				duration = work.duration,
				sessions = work.sessions,
				units = work.units,
				lastActivityAt = work.lastActivityAt,
				kind = work.kind,
			)
		}
		StatsDashboard(
			records = records,
			dailyActivity = statistics.dailyActivity.map { StatsDailyActivity(it.date, it.duration) },
			kindSummaries = records.groupBy { it.kind }.map { (type, values) ->
				StatsKindSummary(type, values.sumOf { it.duration }, values.size)
			}.sortedByDescending { it.duration },
			genres = deriveGenreShares(records.map { it.duration to it.manga.tags.map { tag -> tag.title } }, MAX_GENRES),
			totalDuration = statistics.totalDuration,
			activeDays = statistics.activeDays,
			currentStreak = statistics.currentStreak,
			sessionCount = statistics.sessionCount,
			workCount = records.size,
			hourlyActivity = statistics.hourlyActivity,
		)
	}

	/** One title over its whole history: the summary, the last 90 days and its most recent sessions. */
	suspend fun getContentSnapshot(manga: Manga): StatsContentSnapshot {
		val kind = manga.statsContentKind
		val rows = db.getStatsDao().findAll(manga.id)
		val window = ReadingStatsWindow(StatsPeriod.ALL, System.currentTimeMillis(), ZoneId.systemDefault())
		val statistics = deriveReadingStatistics(rows, mapOf(manga.id to kind), window)
		val work = statistics.works.singleOrNull()
		return StatsContentSnapshot(
			kind = kind,
			totalDuration = statistics.totalDuration,
			sessionCount = statistics.sessionCount,
			units = work?.units ?: 0,
			activeDays = work?.activeDays ?: 0,
			firstActivityAt = work?.firstActivityAt,
			lastActivityAt = work?.lastActivityAt,
			dailyActivity = statistics.dailyActivity.map { StatsDailyActivity(it.date, it.duration) },
			recentSessions = rows.asSequence()
				.filter { it.duration > 0L }
				.sortedByDescending { it.startedAt }
				.take(MAX_RECENT_SESSIONS)
				.map { StatsSession(it.startedAt, it.duration, it.pages.coerceAtLeast(0)) }
				.toList(),
		)
	}

	suspend fun getTimePerPage(mangaId: Long): Long = db.withTransaction {
		val dao = db.getStatsDao()
		val pages = dao.getReadPagesCount(mangaId)
		val time = if (pages >= 10) {
			dao.getAverageTimePerPage(mangaId)
		} else {
			dao.getAverageTimePerPage()
		}
		time
	}

	suspend fun clearStats() {
		db.getStatsDao().clear()
	}

	fun observeDailyTotals(): Flow<List<StatsEntity>> = db.getStatsDao().observeDailyTotals()

	fun observeHasStats(mangaId: Long): Flow<Boolean> = settings.observeAsFlow(AppSettings.KEY_STATS_ENABLED) {
		isStatsEnabled
	}.flatMapLatest { isEnabled ->
		if (isEnabled) {
			db.getStatsDao().observeRowCount(mangaId).map { it > 0 }
		} else {
			flowOf(false)
		}
	}.distinctUntilChanged()

	private companion object {

		const val QUERY_CHUNK = 500
		const val MAX_GENRES = 8
		const val MAX_RECENT_SESSIONS = 30
	}
}
