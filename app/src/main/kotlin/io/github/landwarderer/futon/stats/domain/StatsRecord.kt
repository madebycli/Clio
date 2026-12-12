// Adapted from Kototoro app/src/main/kotlin/org/skepsun/kototoro/stats/domain/StatsRecord.kt
// at 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified: Clio's manga model, genre shares, no video kind.
// Upstream project: Kototoro-app/Kototoro, Apache-2.0 (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.stats.domain

import io.github.landwarderer.futon.core.model.isNovel
import org.koitharu.kotatsu.parsers.model.Manga
import java.time.LocalDate

/** One title of the statistics, with its reading time in the selected period. */
data class StatsRecord(
	val manga: Manga,
	val duration: Long,
	val sessions: Int,
	val units: Int,
	val lastActivityAt: Long,
	val kind: StatsContentKind,
)

data class StatsDailyActivity(
	val date: LocalDate,
	val duration: Long,
)

data class StatsKindSummary(
	val kind: StatsContentKind,
	val duration: Long,
	val works: Int,
)

/**
 * The reading time of the titles that carry one genre. A title with several genres counts toward each of them, so the
 * shares are of the whole reading time and do not add up to 100 %.
 */
data class StatsGenreShare(
	val title: String,
	val duration: Long,
	val works: Int,
)

data class StatsDashboard(
	val records: List<StatsRecord> = emptyList(),
	val dailyActivity: List<StatsDailyActivity> = emptyList(),
	val kindSummaries: List<StatsKindSummary> = emptyList(),
	val genres: List<StatsGenreShare> = emptyList(),
	val totalDuration: Long = 0L,
	val activeDays: Int = 0,
	val currentStreak: Int = 0,
	val sessionCount: Int = 0,
	val workCount: Int = 0,
	val hourlyActivity: List<Long> = List(24) { 0L },
) {

	val hasActivity: Boolean
		get() = totalDuration > 0L
}

/** One stored reading session of a title, newest first in [StatsContentSnapshot.recentSessions]. */
data class StatsSession(
	val startedAt: Long,
	val duration: Long,
	val pages: Int,
)

/** A title over its whole history, for the reading record sheet. */
data class StatsContentSnapshot(
	val kind: StatsContentKind = StatsContentKind.MANGA,
	val totalDuration: Long = 0L,
	val sessionCount: Int = 0,
	val units: Int = 0,
	val activeDays: Int = 0,
	val firstActivityAt: Long? = null,
	val lastActivityAt: Long? = null,
	val dailyActivity: List<StatsDailyActivity> = emptyList(),
	val recentSessions: List<StatsSession> = emptyList(),
)

val Manga.statsContentKind: StatsContentKind
	get() = if (isNovel) StatsContentKind.NOVEL else StatsContentKind.MANGA
