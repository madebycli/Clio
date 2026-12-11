package io.github.landwarderer.futon.settings.sources.manager.active

import io.github.landwarderer.futon.core.model.SourceOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.parsers.model.MangaSource

class ActiveSourceRowsTest {

	@Test
	fun sourcesOfOnePackageBecomeOneGroupAtTheFirstPosition() {
		val rows = build(builtIn("A"), mihon("dex", "MangaDex en"), builtIn("B"), mihon("dex", "MangaDex de"))
		assertEquals(listOf("A", "group:dex", "B"), rows.keys())
		val group = rows[1] as ActiveSourceRow.Group
		assertEquals(listOf("MangaDex en", "MangaDex de"), group.members.map { it.source.name })
		assertTrue(group.isDraggable)
	}

	@Test
	fun aPackageWithOneEnabledSourceIsNoGroup() {
		val rows = build(mihon("dex", "MangaDex en"), builtIn("A"))
		assertEquals(listOf("MangaDex en", "A"), rows.keys())
	}

	@Test
	fun anOpenGroupListsItsSourcesAndCannotBeDraggedItself() {
		val rows = build(builtIn("A"), mihon("dex", "en"), mihon("dex", "de"), expanded = setOf("dex"))
		assertEquals(listOf("A", "group:dex", "en", "de"), rows.keys())
		assertFalse((rows[1] as ActiveSourceRow.Group).isDraggable)
		assertEquals("dex", (rows[2] as ActiveSourceRow.Source).groupKey)
		assertTrue((rows[3] as ActiveSourceRow.Source).isLastInGroup)
	}

	@Test
	fun pinnedAndUnpinnedSourcesOfAPackageAreSeparateGroups() {
		val rows = build(
			mihon("dex", "en", pinned = true),
			mihon("dex", "de", pinned = true),
			mihon("dex", "fr"),
			mihon("dex", "es"),
		)
		assertEquals(listOf("group:dex#pinned", "group:dex"), rows.keys())
	}

	@Test
	fun singleSourcesAndClosedGroupsSwapButNotAcrossPinning() {
		val rows = build(builtIn("P", pinned = true), builtIn("A"), mihon("dex", "en"), mihon("dex", "de"))
		assertTrue(canSwapActiveSourceRows(rows, 1, 2))
		assertFalse(canSwapActiveSourceRows(rows, 0, 1))
	}

	@Test
	fun sourcesOfAnOpenGroupOnlySwapInsideIt() {
		val rows = build(builtIn("A"), mihon("dex", "en"), mihon("dex", "de"), builtIn("B"), expanded = setOf("dex"))
		assertTrue(canSwapActiveSourceRows(rows, 2, 3))
		assertFalse(canSwapActiveSourceRows(rows, 3, 4))
		assertFalse(canSwapActiveSourceRows(rows, 0, 2))
		// The open group's own row does not move.
		assertFalse(canSwapActiveSourceRows(rows, 0, 1))
	}

	@Test
	fun nothingMovesWhileTheListIsFilteredOrSortedOtherwise() {
		val rows = build(builtIn("A"), builtIn("B"), isReorderable = false)
		assertFalse(canSwapActiveSourceRows(rows, 0, 1))
	}

	@Test
	fun flatteningKeepsTheStoredOrderOfEveryGroupMember() {
		val rows = build(builtIn("A"), mihon("dex", "en"), builtIn("B"), mihon("dex", "de")).toMutableList()
		// Drag the closed group below B.
		val group = rows.removeAt(1)
		rows.add(2, group)
		assertEquals(listOf("A", "B", "en", "de"), flattenActiveSourceRows(rows).map { it.name })
	}

	@Test
	fun flatteningAnOpenGroupUsesTheOrderOfItsRows() {
		val rows = build(mihon("dex", "en"), mihon("dex", "de"), builtIn("A"), expanded = setOf("dex")).toMutableList()
		val moved = rows.removeAt(2)
		rows.add(1, moved)
		assertEquals(listOf("de", "en", "A"), flattenActiveSourceRows(rows).map { it.name })
	}

	@Test
	fun mangaAndNovelSourcesStandInTwoSectionsInTheirOwnOrder() {
		val rows = build(novel("N1"), builtIn("A"), novel("N2"), builtIn("B"))
		assertEquals(listOf("section:manga 2", "A", "B", "section:novel 2", "N1", "N2"), rows.keys())
		assertEquals(listOf("A", "B", "N1", "N2"), flattenActiveSourceRows(rows).map { it.name })
	}

	@Test
	fun onlyOneKindNeedsNoSections() {
		assertEquals(listOf("N1", "N2"), build(novel("N1"), novel("N2")).keys())
	}

	@Test
	fun nothingMovesAcrossTheSectionsOrOntoTheirHeaders() {
		val rows = build(builtIn("A"), builtIn("B"), novel("N1"), novel("N2"))
		assertTrue(canSwapActiveSourceRows(rows, 1, 2))
		assertTrue(canSwapActiveSourceRows(rows, 4, 5))
		assertFalse(canSwapActiveSourceRows(rows, 2, 4))
		assertFalse(canSwapActiveSourceRows(rows, 2, 3))
		assertFalse(canSwapActiveSourceRows(rows, 0, 1))
	}

	private fun build(
		vararg entries: ActiveSourceEntry,
		expanded: Set<String> = emptySet(),
		isReorderable: Boolean = true,
	) = buildActiveSourceRows(entries.toList(), expanded, isReorderable, isDisableAvailable = true)

	private fun List<ActiveSourceRow>.keys() = map {
		when (it) {
			is ActiveSourceRow.Group -> "group:${it.key}"
			is ActiveSourceRow.Source -> it.entry.source.name
			is ActiveSourceRow.Section -> "section:${if (it.isNovel) "novel" else "manga"} ${it.count}"
			else -> it.toString()
		}
	}

	private fun builtIn(name: String, pinned: Boolean = false) = entry(name, null, pinned, SourceOrigin.BUILT_IN)

	private fun mihon(pkg: String, name: String, pinned: Boolean = false) =
		entry(name, pkg, pinned, SourceOrigin.MIHON_EXTENSION)

	private fun novel(name: String) = entry(name, null, false, SourceOrigin.BUILT_IN, isNovel = true)

	private fun entry(
		name: String,
		pkg: String?,
		pinned: Boolean,
		origin: SourceOrigin,
		isNovel: Boolean = false,
	) = ActiveSourceEntry(
		source = TestSource(name),
		title = name,
		summary = null,
		packageName = pkg,
		packageTitle = pkg,
		language = "en",
		origin = origin,
		contentType = null,
		isPinned = pinned,
		isNsfw = false,
		isNovel = isNovel,
	)

	private data class TestSource(override val name: String) : MangaSource
}
