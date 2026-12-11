package io.github.landwarderer.futon.settings.sources.manager.mihon

import io.github.landwarderer.futon.list.ui.model.ListModel
import io.github.landwarderer.futon.settings.sources.manager.LANGUAGE_MULTI
import io.github.landwarderer.futon.settings.sources.manager.normalizeSourceLanguage
import org.koitharu.kotatsu.parsers.model.MangaSource
import java.util.Locale

/** What the extension list shows of one package: installed, available in a repository, or both. */
enum class MihonPackageState {
	/** Installed, nothing newer in the repositories. */
	INSTALLED,

	/** Installed, a newer compatible version is in a repository. */
	UPDATE_AVAILABLE,

	/** In a repository, not installed. */
	AVAILABLE,

	/** In a repository, but built for an extension API this app cannot load. */
	INCOMPATIBLE,

	/** Installed, but the app could not load it. */
	FAILED,
}

/** A source of an installed extension, with whether it is enabled in the source list. */
data class MihonSourceInfo(
	val name: String,
	val title: String,
	val language: String,
	val isEnabled: Boolean,
)

/** A package as the repositories and the installed extensions describe it, before filtering. */
data class MihonPackageInfo(
	val pkgName: String,
	val title: String,
	val iconUrl: String?,
	val iconSource: MangaSource?,
	val language: String,
	val isNsfw: Boolean,
	val installedVersionName: String?,
	val installedVersionCode: Long?,
	val availableVersionName: String?,
	val availableVersionCode: Long?,
	/** The repositories that offer the package (base URLs), empty for a package installed from elsewhere. */
	val repoUrls: Set<String>,
	val repoName: String?,
	val state: MihonPackageState,
	/** The sources of the installed package; for a package that is only available, the names the repository lists. */
	val sources: List<MihonSourceInfo>,
	val sourceNames: List<String>,
	val errorMessage: String?,
)

enum class MihonStatusFilter { ALL, UPDATES, INSTALLED, AVAILABLE }

enum class NsfwFilter { ALL, SAFE, NSFW }

data class MihonFilter(
	val query: String = "",
	val languages: Set<String> = emptySet(),
	val status: MihonStatusFilter = MihonStatusFilter.ALL,
	val repoUrl: String? = null,
	val nsfw: NsfwFilter = NsfwFilter.ALL,
) {

	val isActive: Boolean
		get() = query.isNotEmpty() || languages.isNotEmpty() || status != MihonStatusFilter.ALL ||
			repoUrl != null || nsfw != NsfwFilter.ALL
}

/** The progress of "Update all", as the list shows it. */
data class MihonBatchProgress(
	val currentPackage: String?,
	val queued: List<String>,
	val done: Int,
	val total: Int,
)

sealed interface MihonRow : ListModel {

	data class Repositories(
		val count: Int,
		val failedCount: Int,
	) : MihonRow {

		override fun areItemsTheSame(other: ListModel): Boolean = other is Repositories
	}

	enum class SectionKind { UPDATES, INSTALLED, FAILED, AVAILABLE }

	data class Section(
		val kind: SectionKind,
		val count: Int,
		/** Set for a header that only names a language inside the available packages. */
		val language: String? = null,
		val batch: MihonBatchProgress? = null,
	) : MihonRow {

		override fun areItemsTheSame(other: ListModel): Boolean =
			other is Section && other.kind == kind && other.language == language
	}

	data class Package(
		val info: MihonPackageInfo,
		val downloadProgress: Int?,
		val isDownloading: Boolean,
		val isQueued: Boolean,
		val isExpanded: Boolean,
		/** The sources the open row lists, already narrowed to the language filter. */
		val visibleSources: List<MihonSourceInfo>,
	) : MihonRow {

		override fun areItemsTheSame(other: ListModel): Boolean =
			other is Package && other.info.pkgName == info.pkgName

		override fun getChangePayload(previousState: ListModel): Any? =
			if (previousState is Package && previousState.copy(isExpanded = isExpanded) == this) {
				PAYLOAD_EXPANSION
			} else {
				null
			}
	}

	data class Source(
		val pkgName: String,
		val source: MihonSourceInfo,
		val isLast: Boolean,
	) : MihonRow {

		override fun areItemsTheSame(other: ListModel): Boolean =
			other is Source && other.source.name == source.name
	}

	/** The names a repository lists for a package that is not installed; they cannot be switched yet. */
	data class SourceNames(
		val pkgName: String,
		val names: List<String>,
	) : MihonRow {

		override fun areItemsTheSame(other: ListModel): Boolean = other is SourceNames && other.pkgName == pkgName
	}

	data class Empty(
		val hasRepositories: Boolean,
		val isFiltered: Boolean,
	) : MihonRow {

		override fun areItemsTheSame(other: ListModel): Boolean = other is Empty
	}

	companion object {

		const val PAYLOAD_EXPANSION = "expansion"
	}
}

/** Whether a package belongs in the list under [filter]; the global "hide NSFW" setting is applied before. */
internal fun MihonPackageInfo.matches(filter: MihonFilter): Boolean {
	if (filter.query.isNotEmpty()) {
		val q = filter.query
		val hit = title.contains(q, ignoreCase = true) ||
			pkgName.contains(q, ignoreCase = true) ||
			sources.any { it.title.contains(q, ignoreCase = true) } ||
			sourceNames.any { it.contains(q, ignoreCase = true) }
		if (!hit) return false
	}
	when (filter.status) {
		MihonStatusFilter.ALL -> Unit
		MihonStatusFilter.UPDATES -> if (state != MihonPackageState.UPDATE_AVAILABLE) return false
		MihonStatusFilter.INSTALLED -> if (installedVersionCode == null) return false
		MihonStatusFilter.AVAILABLE -> if (installedVersionCode != null) return false
	}
	if (filter.repoUrl != null && filter.repoUrl !in repoUrls) return false
	when (filter.nsfw) {
		NsfwFilter.ALL -> Unit
		NsfwFilter.SAFE -> if (isNsfw) return false
		NsfwFilter.NSFW -> if (!isNsfw) return false
	}
	if (filter.languages.isNotEmpty() && !matchesLanguages(filter.languages)) return false
	return true
}

/**
 * A package matches a language filter by its own language or, when installed, by the language of one of its sources.
 * A package that is only available and declares several languages is kept: the repository does not say which.
 */
internal fun MihonPackageInfo.matchesLanguages(languages: Set<String>): Boolean {
	if (language in languages) return true
	if (sources.isNotEmpty()) return sources.any { it.language in languages }
	return language == LANGUAGE_MULTI
}

/** All languages the packages and their sources declare, for the language filter. */
internal fun Collection<MihonPackageInfo>.languages(): Set<String> = buildSet {
	for (info in this@languages) {
		add(info.language)
		info.sources.mapTo(this) { it.language }
	}
}

/**
 * Builds the rows of the extensions tab: the repositories entry, then updates, installed, failed and available
 * packages, the available ones under a header per language. A package that is open lists its sources below itself.
 */
internal fun buildMihonRows(
	packages: List<MihonPackageInfo>,
	filter: MihonFilter,
	repoCount: Int,
	failedRepoCount: Int,
	downloads: Map<String, Int?>,
	expanded: Set<String>,
	batch: MihonBatchProgress?,
	languageOrder: (Collection<String>) -> List<String>,
): List<MihonRow> {
	val visible = packages.filter { it.matches(filter) }
	val result = ArrayList<MihonRow>(visible.size + 8)
	result += MihonRow.Repositories(repoCount, failedRepoCount)
	if (visible.isEmpty()) {
		result += MihonRow.Empty(hasRepositories = repoCount > 0, isFiltered = filter.isActive && packages.isNotEmpty())
		return result
	}
	val byTitle = compareBy<MihonPackageInfo> { it.title.lowercase(Locale.ROOT) }.thenBy { it.pkgName }
	val updates = visible.filter { it.state == MihonPackageState.UPDATE_AVAILABLE }.sortedWith(byTitle)
	val installed = visible.filter { it.state == MihonPackageState.INSTALLED }.sortedWith(byTitle)
	val failed = visible.filter { it.state == MihonPackageState.FAILED }.sortedWith(byTitle)
	val available = visible.filter {
		it.state == MihonPackageState.AVAILABLE || it.state == MihonPackageState.INCOMPATIBLE
	}
	val queued = batch?.queued.orEmpty().toSet()

	fun addPackage(info: MihonPackageInfo) {
		val isExpanded = info.pkgName in expanded
		val visibleSources = if (filter.languages.isEmpty() || info.language in filter.languages) {
			info.sources
		} else {
			info.sources.filter { it.language in filter.languages }
		}
		result += MihonRow.Package(
			info = info,
			downloadProgress = downloads[info.pkgName],
			isDownloading = downloads.containsKey(info.pkgName),
			isQueued = info.pkgName in queued,
			isExpanded = isExpanded,
			visibleSources = visibleSources,
		)
		if (!isExpanded) return
		if (visibleSources.isNotEmpty()) {
			visibleSources.forEachIndexed { index, source ->
				result += MihonRow.Source(info.pkgName, source, isLast = index == visibleSources.lastIndex)
			}
		} else if (info.sourceNames.isNotEmpty()) {
			result += MihonRow.SourceNames(info.pkgName, info.sourceNames)
		}
	}

	if (updates.isNotEmpty()) {
		result += MihonRow.Section(MihonRow.SectionKind.UPDATES, updates.size, batch = batch)
		updates.forEach(::addPackage)
	}
	if (installed.isNotEmpty()) {
		result += MihonRow.Section(MihonRow.SectionKind.INSTALLED, installed.size)
		installed.forEach(::addPackage)
	}
	if (failed.isNotEmpty()) {
		result += MihonRow.Section(MihonRow.SectionKind.FAILED, failed.size)
		failed.forEach(::addPackage)
	}
	if (available.isNotEmpty()) {
		result += MihonRow.Section(MihonRow.SectionKind.AVAILABLE, available.size)
		val byLanguage = available.groupBy { it.language }
		for (language in languageOrder(byLanguage.keys)) {
			val group = byLanguage[language] ?: continue
			result += MihonRow.Section(MihonRow.SectionKind.AVAILABLE, group.size, language = language)
			group.sortedWith(byTitle).forEach(::addPackage)
		}
	}
	return result
}

/** The package name with its usual "Tachiyomi: " prefix removed, as the list shows it. */
internal fun mihonPackageTitle(appName: String): String {
	val prefixes = arrayOf("Tachiyomi: ", "Mihon: ", "Aniyomi: ")
	for (prefix in prefixes) {
		if (appName.startsWith(prefix)) return appName.substring(prefix.length).trim()
	}
	return appName.trim()
}

internal fun normalizedLanguage(code: String?): String = normalizeSourceLanguage(code)
