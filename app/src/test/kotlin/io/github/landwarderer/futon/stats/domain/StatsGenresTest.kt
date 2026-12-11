package io.github.landwarderer.futon.stats.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class StatsGenresTest {

	@Test
	fun `a title counts toward each of its genres once`() {
		val genres = deriveGenreShares(
			listOf(
				100L to listOf("Action", "Drama"),
				50L to listOf("action", " Action ", "Comedy"),
				30L to listOf("Drama"),
			),
			limit = 10,
		)
		assertEquals(listOf("Action", "Drama", "Comedy"), genres.map { it.title })
		assertEquals(listOf(150L, 130L, 50L), genres.map { it.duration })
		assertEquals(listOf(2, 2, 1), genres.map { it.works })
	}

	@Test
	fun `limit keeps the genres with the most time and ties sort by name`() {
		val genres = deriveGenreShares(
			listOf(10L to listOf("B", "A", "C"), 20L to listOf("D")),
			limit = 3,
		)
		assertEquals(listOf("D", "A", "B"), genres.map { it.title })
	}

	@Test
	fun `titles without time or with blank genres are ignored`() {
		val genres = deriveGenreShares(listOf(0L to listOf("A"), 10L to listOf(" ", "")), limit = 5)
		assertEquals(emptyList<StatsGenreShare>(), genres)
	}
}
