// Grouping adapted from Kototoro settings/sources/unified/UnifiedSourcesLists.kt (buildGroupedUnifiedSourceRows)
// at 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified for Clio's source list.
// Upstream project: Kototoro-app/Kototoro, Apache-2.0 (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.settings.sources.manager.active

import io.github.landwarderer.futon.core.model.SourceOrigin
import io.github.landwarderer.futon.list.ui.model.ListModel
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.MangaSource

/** One enabled source with what the list needs to group, filter and draw it. */
data class ActiveSourceEntry(
	val source: MangaSource,
	val title: String,
	val summary: String?,
	/** The Mihon package that provides the source, null for built-in sources. */
	val packageName: String?,
	/** The name the package's sources share ("MangaDex"), used as the title of their group. */
	val packageTitle: String?,
	val language: String,
	val origin: SourceOrigin?,
	val contentType: ContentType?,
	val isPinned: Boolean,
	val isNsfw: Boolean,
	/** A novel source, shown in novel mode; the others are shown in manga mode. */
	val isNovel: Boolean = false,
)

sealed interface ActiveSourceRow : ListModel {

	/** The header of the manga or the novel sources, while both are enabled. */
	data class Section(
		val isNovel: Boolean,
		val count: Int,
	) : ActiveSourceRow {

		override fun areItemsTheSame(other: ListModel): Boolean = other is Section && other.isNovel == isNovel
	}

	/** Several enabled sources of one Mihon package (one per language), shown as one row that opens. */
	data class Group(
		val key: String,
		val title: String,
		val members: List<ActiveSourceEntry>,
		val isExpanded: Boolean,
		val isDraggable: Boolean,
	) : ActiveSourceRow {

		val isPinned: Boolean
			get() = members.first().isPinned

		val languages: List<String>
			get() = members.map { it.language }.distinct()

		override fun areItemsTheSame(other: ListModel): Boolean = other is Group && other.key == key

		override fun getChangePayload(previousState: ListModel): Any? =
			if (previousState is Group && previousState.isExpanded != isExpanded) PAYLOAD_EXPANSION else null
	}

	data class Source(
		val entry: ActiveSourceEntry,
		/** The group this row belongs to when its group is open, null for a source on its own. */
		val groupKey: String?,
		val isDraggable: Boolean,
		val isDisableAvailable: Boolean,
		val isLastInGroup: Boolean,
	) : ActiveSourceRow {

		override fun areItemsTheSame(other: ListModel): Boolean =
			other is Source && other.entry.source == entry.source
	}

	data class Tip(
		val key: String,
	) : ActiveSourceRow {

		override fun areItemsTheSame(other: ListModel): Boolean = other is Tip && other.key == key
	}

	/** No source is enabled at all. */
	data object NoSources : ActiveSourceRow {

		override fun areItemsTheSame(other: ListModel): Boolean = other is NoSources
	}

	/** Nothing matches the search or the filters. */
	data object NothingFound : ActiveSourceRow {

		override fun areItemsTheSame(other: ListModel): Boolean = other is NothingFound
	}

	companion object {

		const val PAYLOAD_EXPANSION = "expansion"
	}
}

/** Groups are keyed by package and pin state, so pinned and unpinned sources of a package never mix in one row. */
internal fun groupKeyOf(entry: ActiveSourceEntry): String? =
	entry.packageName?.let { if (entry.isPinned) "$it#pinned" else it }

/**
 * Builds the rows of the sources tab from the enabled sources in their stored order. While manga and novel sources are
 * both enabled, they stand in two sections, manga first, each under its [ActiveSourceRow.Section] header and sorted on
 * its own, as each app mode shows only its own sources.
 */
internal fun buildActiveSourceRows(
	entries: List<ActiveSourceEntry>,
	expandedKeys: Set<String>,
	isReorderable: Boolean,
	isDisableAvailable: Boolean,
): List<ActiveSourceRow> {
	val (novels, manga) = entries.partition { it.isNovel }
	if (novels.isEmpty() || manga.isEmpty()) {
		return buildSectionRows(entries, expandedKeys, isReorderable, isDisableAvailable)
	}
	return listOf(ActiveSourceRow.Section(isNovel = false, count = manga.size)) +
		buildSectionRows(manga, expandedKeys, isReorderable, isDisableAvailable) +
		ActiveSourceRow.Section(isNovel = true, count = novels.size) +
		buildSectionRows(novels, expandedKeys, isReorderable, isDisableAvailable)
}

/**
 * The rows of one section. The sources of one Mihon package with at least two enabled sources become one
 * [ActiveSourceRow.Group] at the position of its first source; the group lists its sources below itself only while it
 * is open ([expandedKeys]). Everything else keeps its own row.
 */
private fun buildSectionRows(
	entries: List<ActiveSourceEntry>,
	expandedKeys: Set<String>,
	isReorderable: Boolean,
	isDisableAvailable: Boolean,
): List<ActiveSourceRow> {
	val byGroup = LinkedHashMap<String, MutableList<ActiveSourceEntry>>()
	for (entry in entries) {
		val key = groupKeyOf(entry) ?: continue
		byGroup.getOrPut(key) { ArrayList() }.add(entry)
	}
	val groups = byGroup.filterValues { it.size > 1 }
	val placed = HashSet<String>(groups.size)
	val result = ArrayList<ActiveSourceRow>(entries.size)
	for (entry in entries) {
		val key = groupKeyOf(entry)
		val members = key?.let { groups[it] }
		if (key == null || members == null) {
			result += ActiveSourceRow.Source(
				entry = entry,
				groupKey = null,
				isDraggable = isReorderable,
				isDisableAvailable = isDisableAvailable,
				isLastInGroup = false,
			)
			continue
		}
		if (!placed.add(key)) {
			continue
		}
		val isExpanded = key in expandedKeys
		result += ActiveSourceRow.Group(
			key = key,
			title = groupTitle(members),
			members = members,
			isExpanded = isExpanded,
			// An open group is moved after closing it; its sources are sorted among themselves while it is open.
			isDraggable = isReorderable && !isExpanded,
		)
		if (isExpanded) {
			members.forEachIndexed { index, member ->
				result += ActiveSourceRow.Source(
					entry = member,
					groupKey = key,
					isDraggable = isReorderable,
					isDisableAvailable = isDisableAvailable,
					isLastInGroup = index == members.lastIndex,
				)
			}
		}
	}
	return result
}

private fun groupTitle(members: List<ActiveSourceEntry>): String {
	val names = members.mapNotNull { it.packageTitle?.takeIf(String::isNotBlank) }.distinct()
	return names.singleOrNull() ?: names.firstOrNull() ?: members.first().title
}

/**
 * Whether the row at [from] may take the place of the row at [to] while dragging. Sources on their own and closed
 * groups move among each other, sources of an open group move only inside it, and nothing crosses between pinned and
 * unpinned sources or between the manga and the novel sources.
 */
internal fun canSwapActiveSourceRows(rows: List<ActiveSourceRow>, from: Int, to: Int): Boolean {
	val a = rows.getOrNull(from) ?: return false
	val b = rows.getOrNull(to) ?: return false
	if (!a.isMovable() || !b.isMovable()) return false
	if (a.pinState() != b.pinState()) return false
	if (a.isNovel() != b.isNovel()) return false
	val aGroup = (a as? ActiveSourceRow.Source)?.groupKey
	val bGroup = (b as? ActiveSourceRow.Source)?.groupKey
	return aGroup == bGroup
}

private fun ActiveSourceRow.isMovable(): Boolean = when (this) {
	is ActiveSourceRow.Group -> isDraggable
	is ActiveSourceRow.Source -> isDraggable
	else -> false
}

private fun ActiveSourceRow.isNovel(): Boolean? = when (this) {
	is ActiveSourceRow.Group -> members.first().isNovel
	is ActiveSourceRow.Source -> entry.isNovel
	is ActiveSourceRow.Section -> isNovel
	else -> null
}

private fun ActiveSourceRow.pinState(): Boolean? = when (this) {
	is ActiveSourceRow.Group -> isPinned
	is ActiveSourceRow.Source -> entry.isPinned
	else -> null
}

/**
 * The flat source order the rows stand for, as it is stored: a closed group stands for all its sources in their
 * order, an open group for the source rows below it.
 */
internal fun flattenActiveSourceRows(rows: List<ActiveSourceRow>): List<MangaSource> {
	val result = ArrayList<MangaSource>(rows.size)
	for (row in rows) {
		when (row) {
			is ActiveSourceRow.Group -> if (!row.isExpanded) row.members.mapTo(result) { it.source }
			is ActiveSourceRow.Source -> result += row.entry.source
			else -> Unit
		}
	}
	return result
}
