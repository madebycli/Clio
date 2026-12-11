// Adapted from Kototoro core-domain/src/commonMain/kotlin/org/skepsun/kototoro/stats/domain/ReadingStatistics.kt
// at 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified: java.time instead of kotlinx-datetime, Clio's
// stats rows are the only source (no session table), rows of one work are merged before they are counted, no video
// kind. Upstream project: Kototoro-app/Kototoro, Apache-2.0 (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.stats.domain

import io.github.landwarderer.futon.stats.data.StatsEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class StatsContentKind {
	ALL, MANGA, NOVEL,
}

/** Calendar-day window in the user's time zone. Intervals are half-open, in milliseconds. */
class ReadingStatsWindow(
	val period: StatsPeriod,
	val now: Long,
	val zone: ZoneId,
) {

	val today: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

	val from: Long = if (period == StatsPeriod.ALL) {
		0L
	} else {
		today.minusDays(period.days - 1L).atStartOfDay(zone).toInstant().toEpochMilli()
	}

	/** Days drawn by the activity charts: the period itself, or the last 90 days for "all time". */
	val visibleDays: Int = if (period == StatsPeriod.ALL) ALL_TIME_VISIBLE_DAYS else period.days

	companion object {

		const val ALL_TIME_VISIBLE_DAYS = 90
	}
}

data class ReadingDayStats(
	val date: LocalDate,
	val duration: Long,
)

data class ReadingWorkStats(
	val mangaId: Long,
	val kind: StatsContentKind,
	val duration: Long,
	val sessions: Int,
	val units: Int,
	val activeDays: Int,
	val firstActivityAt: Long,
	val lastActivityAt: Long,
)

data class ReadingStatistics(
	val works: List<ReadingWorkStats>,
	val dailyActivity: List<ReadingDayStats>,
	val hourlyActivity: List<Long>,
	val totalDuration: Long,
	val activeDays: Int,
	val currentStreak: Int,
	val sessionCount: Int,
)

/**
 * Builds the statistics of [window] from the stored reading rows.
 *
 * A row covers `[startedAt, startedAt + duration)`. Rows of one work are clipped to the window and merged, so time
 * that two rows of the same work share is counted once. The merged time is then split at local minute boundaries,
 * which places every millisecond on its local day and hour, also across midnight and daylight saving changes.
 * Only works listed in [kinds] are counted; the caller filters by kind, category or deleted history that way.
 */
fun deriveReadingStatistics(
	rows: List<StatsEntity>,
	kinds: Map<Long, StatsContentKind>,
	window: ReadingStatsWindow,
): ReadingStatistics {
	val rowsByWork = rows.groupBy { it.mangaId }
	val days = HashMap<LocalDate, Long>()
	val hours = LongArray(24)
	val works = kinds.mapNotNull { (id, kind) ->
		val clipped = ArrayList<Pair<Long, Long>>()
		var units = 0
		rowsByWork[id].orEmpty().forEach { row ->
			if (row.duration <= 0L || row.startedAt > Long.MAX_VALUE - row.duration) {
				return@forEach
			}
			val start = maxOf(window.from, row.startedAt)
			val end = minOf(window.now, row.startedAt + row.duration)
			if (end > start) {
				clipped += start to end
				units += row.pages.coerceAtLeast(0)
			}
		}
		if (clipped.isEmpty()) {
			return@mapNotNull null
		}
		val intervals = mergeStatsIntervals(clipped)
		val ownDays = HashSet<LocalDate>()
		for ((start, end) in intervals) {
			splitByLocalMinute(start, end, window.zone) { date, hour, duration ->
				ownDays += date
				days[date] = (days[date] ?: 0L) + duration
				hours[hour] += duration
			}
		}
		ReadingWorkStats(
			mangaId = id,
			kind = kind,
			duration = intervals.sumOf { it.second - it.first },
			sessions = clipped.size,
			units = units,
			activeDays = ownDays.size,
			firstActivityAt = intervals.first().first,
			lastActivityAt = intervals.last().second,
		)
	}.sortedWith(compareByDescending<ReadingWorkStats> { it.duration }.thenBy { it.mangaId })
	val daily = (window.visibleDays - 1 downTo 0).map { offset ->
		val date = window.today.minusDays(offset.toLong())
		ReadingDayStats(date, days[date] ?: 0L)
	}
	var streakDate = window.today
	if (days[streakDate] == null) {
		streakDate = streakDate.minusDays(1)
	}
	var streak = 0
	while (days[streakDate] != null) {
		streak++
		streakDate = streakDate.minusDays(1)
	}
	return ReadingStatistics(
		works = works,
		dailyActivity = daily,
		hourlyActivity = hours.toList(),
		totalDuration = works.sumOf { it.duration },
		activeDays = days.size,
		currentStreak = streak,
		sessionCount = works.sumOf { it.sessions },
	)
}

internal fun mergeStatsIntervals(values: List<Pair<Long, Long>>): List<Pair<Long, Long>> {
	val merged = ArrayList<Pair<Long, Long>>(values.size)
	for (value in values.sortedBy { it.first }) {
		val previous = merged.lastOrNull()
		if (previous != null && value.first <= previous.second) {
			merged[merged.lastIndex] = previous.first to maxOf(previous.second, value.second)
		} else {
			merged += value
		}
	}
	return merged
}

/**
 * Calls [block] for every piece of `[start, end)` that lies within one local minute. The offset is read per piece,
 * so a daylight saving change (on a minute boundary in every current zone) moves the following pieces to the new
 * local hour without losing or adding elapsed time.
 */
private inline fun splitByLocalMinute(
	start: Long,
	end: Long,
	zone: ZoneId,
	block: (date: LocalDate, hour: Int, duration: Long) -> Unit,
) {
	val rules = zone.rules
	var cursor = start
	while (cursor < end) {
		val offsetMs = rules.getOffset(Instant.ofEpochMilli(cursor)).totalSeconds * 1000L
		val local = cursor + offsetMs
		val nextMinute = cursor + (MINUTE_MS - Math.floorMod(local, MINUTE_MS))
		val stop = minOf(end, nextMinute)
		val date = LocalDate.ofEpochDay(Math.floorDiv(local, DAY_MS))
		val hour = (Math.floorMod(local, DAY_MS) / HOUR_MS).toInt()
		block(date, hour, stop - cursor)
		cursor = stop
	}
}

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 3_600_000L
private const val DAY_MS = 86_400_000L
