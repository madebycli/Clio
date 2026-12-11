package io.github.landwarderer.futon.stats.domain

/**
 * Sums the reading time per genre over [works] (title duration and genre names). Genres are matched by name without
 * case, since every source keeps its own copy of a genre. The first spelling seen is shown.
 */
fun deriveGenreShares(
	works: List<Pair<Long, Collection<String>>>,
	limit: Int,
): List<StatsGenreShare> {
	val titles = HashMap<String, String>()
	val durations = HashMap<String, Long>()
	val counts = HashMap<String, Int>()
	for ((duration, genres) in works) {
		if (duration <= 0L) {
			continue
		}
		val keys = genres.mapNotNull { genre ->
			val title = genre.trim()
			if (title.isEmpty()) null else title.lowercase() to title
		}.distinctBy { it.first }
		for ((key, title) in keys) {
			titles.putIfAbsent(key, title)
			durations[key] = (durations[key] ?: 0L) + duration
			counts[key] = (counts[key] ?: 0) + 1
		}
	}
	return durations.entries
		.sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
		.take(limit)
		.map { (key, duration) -> StatsGenreShare(titles.getValue(key), duration, counts.getValue(key)) }
}
