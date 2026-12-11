package io.github.landwarderer.futon.settings.sources.manager.mihon

import io.github.landwarderer.futon.mihon.extensions.repo.ExternalExtensionType
import io.github.landwarderer.futon.mihon.extensions.repo.RepoAvailableExtension
import io.github.landwarderer.futon.settings.sources.manager.LANGUAGE_MULTI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MihonPackagesTest {

	@Test
	fun aNewerCompatibleVersionIsAnUpdate() {
		val info = merge(offers = listOf(offer("dex", 12)), installed = listOf(installed("dex", 10))).single()
		assertEquals(MihonPackageState.UPDATE_AVAILABLE, info.state)
		assertEquals(10L, info.installedVersionCode)
		assertEquals(12L, info.availableVersionCode)
	}

	@Test
	fun aNewerVersionThisAppCannotLoadIsNoUpdate() {
		val info = merge(
			offers = listOf(offer("dex", 11), offer("dex", 12, compatible = false)),
			installed = listOf(installed("dex", 11)),
		).single()
		assertEquals(MihonPackageState.INSTALLED, info.state)
	}

	@Test
	fun theSameVersionIsInstalledAndAnOlderOneIsNoUpdate() {
		assertEquals(
			MihonPackageState.INSTALLED,
			merge(listOf(offer("dex", 10)), listOf(installed("dex", 10))).single().state,
		)
		assertEquals(
			MihonPackageState.INSTALLED,
			merge(listOf(offer("dex", 9)), listOf(installed("dex", 10))).single().state,
		)
	}

	@Test
	fun aPackageInNoRepositoryStaysInTheList() {
		val info = merge(offers = emptyList(), installed = listOf(installed("side.loaded", 3))).single()
		assertEquals(MihonPackageState.INSTALLED, info.state)
		assertTrue(info.repoUrls.isEmpty())
	}

	@Test
	fun offersAreAvailableOrIncompatible() {
		val list = merge(listOf(offer("a", 1), offer("b", 1, compatible = false)), emptyList()).associateBy { it.pkgName }
		assertEquals(MihonPackageState.AVAILABLE, list.getValue("a").state)
		assertEquals(MihonPackageState.INCOMPATIBLE, list.getValue("b").state)
	}

	@Test
	fun aPackageThatFailedToLoadIsFailed() {
		val info = mergeMihonPackages(
			catalog = listOf(offer("dex", 12)),
			installed = emptyList(),
			failed = listOf(FailedMihonPackage("dex", "ClassNotFound")),
			repoNames = emptyMap(),
			hideNsfwAvailable = false,
		).single()
		assertEquals(MihonPackageState.FAILED, info.state)
		assertEquals("ClassNotFound", info.errorMessage)
	}

	@Test
	fun hiddenNsfwKeepsInstalledPackages() {
		val list = mergeMihonPackages(
			catalog = listOf(offer("nsfw.new", 1, nsfw = true), offer("nsfw.own", 2, nsfw = true)),
			installed = listOf(installed("nsfw.own", 1, nsfw = true)),
			failed = emptyList(),
			repoNames = emptyMap(),
			hideNsfwAvailable = true,
		)
		assertEquals(listOf("nsfw.own"), list.map { it.pkgName })
	}

	@Test
	fun theRepositoryNameComesFromTheStoredRepository() {
		val info = mergeMihonPackages(
			catalog = listOf(offer("dex", 1)),
			installed = emptyList(),
			failed = emptyList(),
			repoNames = mapOf(REPO to "Keiyoushi"),
			hideNsfwAvailable = false,
		).single()
		assertEquals("Keiyoushi", info.repoName)
	}

	@Test
	fun updateAllTakesOnlyUpdates() {
		val list = merge(
			offers = listOf(offer("b", 2), offer("a", 2), offer("c", 1)),
			installed = listOf(installed("a", 1), installed("b", 1), installed("c", 1)),
		)
		assertEquals(listOf("a", "b"), list.updatablePackages())
	}

	@Test
	fun rowsComeInSectionOrderWithAvailablePackagesByLanguage() {
		val list = merge(
			offers = listOf(offer("upd", 2), offer("fr.one", 1, lang = "fr"), offer("de.one", 1, lang = "de")),
			installed = listOf(installed("upd", 1), installed("own", 1)),
		)
		val rows = buildMihonRows(
			packages = list,
			filter = MihonFilter(),
			repoCount = 1,
			failedRepoCount = 0,
			downloads = emptyMap(),
			expanded = emptySet(),
			batch = null,
			languageOrder = { it.sorted() },
		)
		val shape = rows.map {
			when (it) {
				is MihonRow.Repositories -> "repos"
				is MihonRow.Section -> "${it.kind}${it.language?.let { l -> ":$l" }.orEmpty()}"
				is MihonRow.Package -> it.info.pkgName
				else -> it.toString()
			}
		}
		assertEquals(
			listOf("UPDATES", "upd", "INSTALLED", "own", "AVAILABLE", "AVAILABLE:de", "de.one", "AVAILABLE:fr", "fr.one"),
			shape,
		)
	}

	@Test
	fun theRepositoriesRowIsShownOnlyWhileARepositoryFails() {
		val list = merge(offers = listOf(offer("a", 1)), installed = emptyList())
		val ok = buildMihonRows(list, MihonFilter(), 2, 0, emptyMap(), emptySet(), null) { it.toList() }
		val failing = buildMihonRows(list, MihonFilter(), 2, 1, emptyMap(), emptySet(), null) { it.toList() }
		assertEquals(0, ok.count { it is MihonRow.Repositories })
		assertEquals(MihonRow.Repositories(2, 1), failing.first())
	}

	@Test
	fun anAvailablePackageDoesNotOpen() {
		val list = merge(offers = listOf(offer("multi", 1)), installed = emptyList())
			.map { it.copy(sourceNames = listOf("One", "Two")) }
		val rows = buildMihonRows(list, MihonFilter(), 1, 0, emptyMap(), setOf("multi"), null) { it.toList() }
		assertEquals(listOf("multi"), rows.filterIsInstance<MihonRow.Package>().map { it.info.pkgName })
		assertEquals(0, rows.count { it is MihonRow.Source })
		assertEquals(rows.size, rows.count { it is MihonRow.Package || it is MihonRow.Section })
	}

	@Test
	fun theLanguageFilterKeepsInstalledPackagesWithASourceInThatLanguage() {
		val multi = installed("multi", 1, lang = "all").copy(
			sources = listOf(MihonSourceInfo("a", "A", "de", true), MihonSourceInfo("b", "B", "en", true)),
		)
		val list = merge(listOf(offer("en.only", 1, lang = "en"), offer("all.offer", 1, lang = "all")), listOf(multi))
		val visible = list.filter { it.matches(MihonFilter(languages = setOf("de"))) }.map { it.pkgName }
		// The multi-language offer stays: the repository does not say which languages it has.
		assertEquals(setOf("multi", "all.offer"), visible.toSet())
		assertEquals(LANGUAGE_MULTI, list.first { it.pkgName == "all.offer" }.language)
	}

	@Test
	fun anOpenPackageListsOnlyTheSourcesOfTheChosenLanguages() {
		val multi = installed("multi", 1, lang = "all").copy(
			sources = listOf(MihonSourceInfo("a", "A", "de", true), MihonSourceInfo("b", "B", "en", true)),
		)
		val rows = buildMihonRows(
			packages = merge(emptyList(), listOf(multi)),
			filter = MihonFilter(languages = setOf("de")),
			repoCount = 1,
			failedRepoCount = 0,
			downloads = emptyMap(),
			expanded = setOf("multi"),
			batch = null,
			languageOrder = { it.toList() },
		)
		assertEquals(listOf("a"), rows.filterIsInstance<MihonRow.Source>().map { it.source.name })
	}

	@Test
	fun withoutRepositoriesTheListSaysSo() {
		val rows = buildMihonRows(emptyList(), MihonFilter(), 0, 0, emptyMap(), emptySet(), null) { it.toList() }
		assertEquals(MihonRow.Empty(hasRepositories = false, isFiltered = false), rows.last())
	}

	@Test
	fun theAppNamePrefixIsDropped() {
		assertEquals("MangaDex", mihonPackageTitle("Tachiyomi: MangaDex"))
		assertEquals("Comick", mihonPackageTitle("Mihon: Comick"))
		assertEquals("Plain", mihonPackageTitle("Plain"))
	}

	private fun merge(offers: List<RepoAvailableExtension>, installed: List<InstalledMihonPackage>) =
		mergeMihonPackages(offers, installed, emptyList(), emptyMap(), hideNsfwAvailable = false)

	private fun offer(
		pkg: String,
		version: Long,
		compatible: Boolean = true,
		nsfw: Boolean = false,
		lang: String = "en",
	) = RepoAvailableExtension(
		type = ExternalExtensionType.MIHON,
		name = "Tachiyomi: $pkg",
		pkgName = pkg,
		versionName = "1.4.$version",
		versionCode = version,
		libVersion = 1.4,
		lang = lang,
		isNsfw = nsfw,
		sourceNames = listOf(pkg),
		apkName = "$pkg.apk",
		iconUrl = "",
		repoUrl = REPO,
		repoName = "",
		signatureHash = "",
		isCompatible = compatible,
	)

	private fun installed(pkg: String, version: Long, nsfw: Boolean = false, lang: String = "en") = InstalledMihonPackage(
		pkgName = pkg,
		appName = "Tachiyomi: $pkg",
		versionCode = version,
		versionName = "1.4.$version",
		language = lang,
		isNsfw = nsfw,
		sources = emptyList(),
	)

	private companion object {

		const val REPO = "https://example.org/repo"
	}
}
