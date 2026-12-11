// Adapted from Kototoro core-domain/src/jvmTest/kotlin/org/skepsun/kototoro/stats/domain/ReadingStatisticsTest.kt
// at 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified: JUnit 4, java.time, stats rows instead of
// sessions, cases for merged rows and the period window added. Upstream project: Kototoro-app/Kototoro, Apache-2.0
// (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.stats.domain

import io.github.landwarderer.futon.stats.data.StatsEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class ReadingStatisticsTest {

	private val minute = 60_000L
	private val day = 86_400_000L
	private fun time(value: String) = Instant.parse(value).toEpochMilli()
	private fun row(id: Long, start: Long, duration: Long, pages: Int = 1) = StatsEntity(id, start, duration, pages)

	@Test
	fun `overlapping rows of one work are counted once`() {
		val start = time("2026-10-16T02:00:00Z")
		val stats = deriveReadingStatistics(
			listOf(row(1, start, 20 * minute, 5), row(1, start + 5 * minute, 10 * minute, 2), row(2, start, 10 * minute, 3)),
			mapOf(1L to StatsContentKind.MANGA, 2L to StatsContentKind.MANGA),
			ReadingStatsWindow(StatsPeriod.ALL, start + 60 * minute, ZoneOffset.UTC),
		)
		assertEquals(30 * minute, stats.totalDuration)
		assertEquals(listOf(1L, 2L), stats.works.map { it.mangaId })
		assertEquals(20 * minute, stats.works.first().duration)
		assertEquals(7, stats.works.first().units)
		assertEquals(3, stats.sessionCount)
		assertEquals(stats.totalDuration, stats.hourlyActivity.sum())
		assertEquals(stats.totalDuration, stats.dailyActivity.sumOf { it.duration })
	}

	@Test
	fun `works without a kind are left out`() {
		val start = time("2026-10-16T02:00:00Z")
		val stats = deriveReadingStatistics(
			listOf(row(1, start, 20 * minute), row(2, start, 10 * minute)),
			mapOf(2L to StatsContentKind.NOVEL),
			ReadingStatsWindow(StatsPeriod.ALL, start + 60 * minute, ZoneOffset.UTC),
		)
		assertEquals(10 * minute, stats.totalDuration)
		assertEquals(listOf(2L), stats.works.map { it.mangaId })
	}

	@Test
	fun `period clips midnight crossing rows and uses local calendar days`() {
		val start = time("2026-10-15T15:50:00Z")
		val now = time("2026-10-15T16:20:00Z")
		val rows = listOf(row(1, start, now - start))
		val kinds = mapOf(1L to StatsContentKind.NOVEL)
		val zone = ZoneId.of("Asia/Shanghai")
		val today = deriveReadingStatistics(rows, kinds, ReadingStatsWindow(StatsPeriod.DAY, now, zone))
		assertEquals(20 * minute, today.totalDuration)
		assertEquals(20 * minute, today.dailyActivity.single().duration)
		val week = deriveReadingStatistics(rows, kinds, ReadingStatsWindow(StatsPeriod.WEEK, now, zone))
		assertEquals(7, week.dailyActivity.size)
		assertEquals(listOf(10 * minute, 20 * minute), week.dailyActivity.takeLast(2).map { it.duration })
		assertEquals(LocalDate.of(2026, 10, 16), week.dailyActivity.last().date)
		assertEquals(2, week.activeDays)
		assertEquals(2, week.currentStreak)
		assertEquals(week.totalDuration, week.hourlyActivity.sum())
	}

	@Test
	fun `rows before the window are not counted`() {
		val now = time("2026-10-20T12:00:00Z")
		val rows = listOf(row(1, now - 10 * day, 30 * minute), row(1, now - 2 * day, 15 * minute))
		val stats = deriveReadingStatistics(
			rows,
			mapOf(1L to StatsContentKind.MANGA),
			ReadingStatsWindow(StatsPeriod.WEEK, now, ZoneOffset.UTC),
		)
		assertEquals(15 * minute, stats.totalDuration)
		assertEquals(1, stats.sessionCount)
		val all = deriveReadingStatistics(
			rows,
			mapOf(1L to StatsContentKind.MANGA),
			ReadingStatsWindow(StatsPeriod.ALL, now, ZoneOffset.UTC),
		)
		assertEquals(45 * minute, all.totalDuration)
		assertEquals(ReadingStatsWindow.ALL_TIME_VISIBLE_DAYS, all.dailyActivity.size)
	}

	@Test
	fun `fall DST counts the repeated hour without losing elapsed time`() {
		val start = time("2026-11-01T05:30:00Z")
		val end = time("2026-11-01T07:15:00Z")
		val stats = deriveReadingStatistics(
			listOf(row(1, start, end - start)),
			mapOf(1L to StatsContentKind.MANGA),
			ReadingStatsWindow(StatsPeriod.DAY, end, ZoneId.of("America/New_York")),
		)
		assertEquals(90 * minute, stats.hourlyActivity[1])
		assertEquals(15 * minute, stats.hourlyActivity[2])
		assertEquals(end - start, stats.dailyActivity.single().duration)
	}

	@Test
	fun `streak includes today or yesterday and stops at an inactive day`() {
		val today = time("2026-08-13T00:00:00Z")
		for ((offsets, expected) in listOf(listOf(0, 1, 2, 4) to 3, listOf(1, 2) to 2, listOf(2, 3) to 0)) {
			val rows = offsets.map { row(1, today - it * day, minute) }
			val stats = deriveReadingStatistics(
				rows,
				mapOf(1L to StatsContentKind.MANGA),
				ReadingStatsWindow(StatsPeriod.ALL, today + 12 * 60 * minute, ZoneOffset.UTC),
			)
			assertEquals(expected, stats.currentStreak)
		}
	}

	@Test
	fun `reading duration is split across local hours`() {
		val start = time("2026-08-13T02:30:00Z")
		val end = time("2026-08-13T04:15:00Z")
		val stats = deriveReadingStatistics(
			listOf(row(1, start, end - start)),
			mapOf(1L to StatsContentKind.MANGA),
			ReadingStatsWindow(StatsPeriod.DAY, end, ZoneId.of("Asia/Shanghai")),
		)
		assertEquals(30 * minute, stats.hourlyActivity[10])
		assertEquals(60 * minute, stats.hourlyActivity[11])
		assertEquals(15 * minute, stats.hourlyActivity[12])
		assertEquals(end - start, stats.hourlyActivity.sum())
	}

	@Test
	fun `half hour offsets keep minutes on the right local hour`() {
		val start = time("2026-08-13T00:15:00Z") // 05:45 in Kolkata
		val stats = deriveReadingStatistics(
			listOf(row(1, start, 30 * minute)),
			mapOf(1L to StatsContentKind.MANGA),
			ReadingStatsWindow(StatsPeriod.DAY, start + 30 * minute, ZoneId.of("Asia/Kolkata")),
		)
		assertEquals(15 * minute, stats.hourlyActivity[5])
		assertEquals(15 * minute, stats.hourlyActivity[6])
	}

	@Test
	fun `empty and broken rows are ignored`() {
		val start = time("2026-08-13T00:00:00Z")
		val stats = deriveReadingStatistics(
			listOf(row(1, start, 0), row(1, start, -5), row(1, Long.MAX_VALUE - 1, 10)),
			mapOf(1L to StatsContentKind.MANGA),
			ReadingStatsWindow(StatsPeriod.ALL, start + day, ZoneOffset.UTC),
		)
		assertTrue(stats.works.isEmpty())
		assertEquals(0L, stats.totalDuration)
		assertEquals(0, stats.currentStreak)
	}
}
