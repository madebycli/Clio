package io.github.landwarderer.futon.settings.sources.manager.mihon

import io.github.landwarderer.futon.mihon.extensions.repo.RepoAvailableExtension
import org.koitharu.kotatsu.parsers.model.MangaSource

/** An installed extension as the loader reports it, reduced to what the list needs. */
data class InstalledMihonPackage(
	val pkgName: String,
	val appName: String,
	val versionCode: Long,
	val versionName: String,
	val language: String,
	val isNsfw: Boolean,
	val sources: List<MihonSourceInfo>,
	/** A source of the package whose icon stands for it when no repository has an icon. */
	val iconSource: MangaSource? = null,
)

/** An installed extension the loader could not load. */
data class FailedMihonPackage(
	val pkgName: String,
	val message: String,
)

/**
 * Joins what the repositories offer with what is installed into one entry per package.
 *
 * - An installed package is [MihonPackageState.UPDATE_AVAILABLE] only when a repository has a newer version that this
 *   app can load; a newer version it cannot load does not count as an update.
 * - A package that is installed but not in any repository stays in the list (with no repository), so it can still be
 *   seen and uninstalled.
 * - A package that failed to load is [MihonPackageState.FAILED], also when a repository has it.
 */
internal fun mergeMihonPackages(
	catalog: List<RepoAvailableExtension>,
	installed: List<InstalledMihonPackage>,
	failed: List<FailedMihonPackage>,
	repoNames: Map<String, String>,
	hideNsfwAvailable: Boolean,
): List<MihonPackageInfo> {
	val offers = catalog.groupBy { it.pkgName }
	val installedByPkg = installed.associateBy { it.pkgName }
	val failedByPkg = failed.associateBy { it.pkgName }
	val result = ArrayList<MihonPackageInfo>(offers.size + installed.size)
	val seen = HashSet<String>()
	for (pkg in offers.keys + installedByPkg.keys + failedByPkg.keys) {
		if (!seen.add(pkg)) continue
		val versions = offers[pkg].orEmpty()
		val newest = versions.maxByOrNull { it.versionCode }
		val newestCompatible = versions.filter { it.isCompatible }.maxByOrNull { it.versionCode }
		val own = installedByPkg[pkg]
		val error = failedByPkg[pkg]
		val repoUrls = versions.mapTo(LinkedHashSet()) { it.repoUrl }
		val repoName = (newestCompatible ?: newest)?.let { offer ->
			repoNames[offer.repoUrl] ?: offer.repoName.takeIf(String::isNotBlank)
		}
		val state = when {
			error != null && own == null -> MihonPackageState.FAILED
			own != null && newestCompatible != null && newestCompatible.versionCode > own.versionCode ->
				MihonPackageState.UPDATE_AVAILABLE

			own != null -> MihonPackageState.INSTALLED
			newestCompatible != null -> MihonPackageState.AVAILABLE
			else -> MihonPackageState.INCOMPATIBLE
		}
		val isNsfw = own?.isNsfw ?: newest?.isNsfw ?: false
		if (own == null && error == null && isNsfw && hideNsfwAvailable) continue
		val offer = newestCompatible ?: newest
		result += MihonPackageInfo(
			pkgName = pkg,
			title = own?.appName?.let(::mihonPackageTitle) ?: offer?.name?.let(::mihonPackageTitle) ?: pkg,
			iconUrl = offer?.iconUrl?.takeIf(String::isNotBlank),
			iconSource = own?.iconSource,
			language = normalizedLanguage(own?.language ?: offer?.lang),
			isNsfw = isNsfw,
			installedVersionName = own?.versionName,
			installedVersionCode = own?.versionCode,
			availableVersionName = offer?.versionName,
			availableVersionCode = offer?.versionCode,
			repoUrls = repoUrls,
			repoName = repoName,
			state = state,
			sources = own?.sources.orEmpty(),
			sourceNames = offer?.sourceNames.orEmpty(),
			errorMessage = error?.message,
		)
	}
	return result
}

/** The packages "Update all" installs: every package with a loadable newer version, in list order. */
internal fun List<MihonPackageInfo>.updatablePackages(): List<String> =
	filter { it.state == MihonPackageState.UPDATE_AVAILABLE }
		.sortedBy { it.title.lowercase() }
		.map { it.pkgName }
