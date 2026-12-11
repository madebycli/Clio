package io.github.landwarderer.futon.settings.sources.manager.mihon

import android.content.Context
import android.content.Intent
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.LocalizedAppContext
import io.github.landwarderer.futon.core.model.isNsfw
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.prefs.observeAsFlow
import io.github.landwarderer.futon.core.ui.BaseViewModel
import io.github.landwarderer.futon.core.util.ext.MutableEventFlow
import io.github.landwarderer.futon.core.util.ext.call
import io.github.landwarderer.futon.core.util.ext.getDisplayMessage
import io.github.landwarderer.futon.core.util.ext.printStackTraceDebug
import io.github.landwarderer.futon.explore.data.MangaSourcesRepository
import io.github.landwarderer.futon.mihon.MihonExtensionManager
import io.github.landwarderer.futon.mihon.extensions.install.ExtensionInstallService
import io.github.landwarderer.futon.mihon.extensions.repo.ExternalExtensionRepo
import io.github.landwarderer.futon.mihon.extensions.repo.ExternalExtensionRepoRepository
import io.github.landwarderer.futon.mihon.extensions.repo.ExternalExtensionType
import io.github.landwarderer.futon.mihon.extensions.repo.RepoAvailableExtension
import io.github.landwarderer.futon.mihon.extensions.update.canCompleteUpdateCheck
import io.github.landwarderer.futon.mihon.extensions.update.updateSignature
import io.github.landwarderer.futon.mihon.model.MihonMangaSource
import io.github.landwarderer.futon.settings.sources.manager.deviceLanguageTags
import io.github.landwarderer.futon.settings.sources.manager.normalizeSourceLanguage
import io.github.landwarderer.futon.settings.sources.manager.sortSourceLanguages
import io.github.landwarderer.futon.settings.sources.manager.sourceLanguageDisplayName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.plus
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.parsers.util.mapToSet
import javax.inject.Inject

@HiltViewModel
class MihonExtensionsViewModel @Inject constructor(
	@LocalizedAppContext private val context: Context,
	private val repoRepository: ExternalExtensionRepoRepository,
	private val extensionManager: MihonExtensionManager,
	private val installService: ExtensionInstallService,
	private val sourcesRepository: MangaSourcesRepository,
	private val settings: AppSettings,
) : BaseViewModel() {

	private val catalog = MutableStateFlow<List<RepoAvailableExtension>?>(null)
	private val isRefreshingMutable = MutableStateFlow(false)
	private val expanded = MutableStateFlow<Set<String>>(emptySet())
	private val batch = ExtensionBatchUpdateStateMachine()
	private val batchProgress = MutableStateFlow<MihonBatchProgress?>(null)

	val filter = MutableStateFlow(MihonFilter())

	/**
	 * The installer or uninstaller on screen, kept here so a rotation does not lose it: when it closes, an "Update all"
	 * goes on with the next package.
	 */
	var runningInstaller: InstallerRequest? = null
	val isRefreshing: StateFlow<Boolean> = isRefreshingMutable

	/** An installer or uninstaller to start; the screen reports back when it has closed. */
	val onStartInstaller = MutableEventFlow<InstallerRequest>()
	val onMessage = MutableEventFlow<String>()
	val onConfirmRepo = MutableEventFlow<ExternalExtensionRepo>()
	val onRepoAdded = MutableEventFlow<ExternalExtensionRepo>()

	val repos: StateFlow<List<ExternalExtensionRepo>> = repoRepository
		.observeByType(ExternalExtensionType.MIHON)
		.stateIn(viewModelScope + Dispatchers.IO, SharingStarted.Eagerly, emptyList())

	private val enabledNames = sourcesRepository.observeEnabledSources()
		.map { list -> list.mapToSet { it.name } }
		.distinctUntilChanged()

	private val isNsfwHidden = settings.observeAsFlow(AppSettings.KEY_DISABLE_NSFW) { isNsfwContentDisabled }

	/** Every package, before the filters: installed, failed and offered by a repository. */
	val packages: StateFlow<List<MihonPackageInfo>?> = combine(
		catalog,
		extensionManager.installedExtensions,
		extensionManager.failedExtensions,
		combine(repos, enabledNames, isNsfwHidden, ::Triple),
	) { offers, installed, failed, (repoList, enabled, hideNsfw) ->
		if (offers == null) return@combine null
		val sourcesByPackage = extensionManager.getMihonMangaSources().groupBy { it.pkgName }
		val allEnabled = settings.isAllSourcesEnabled
		mergeMihonPackages(
			catalog = offers,
			installed = installed.map { result ->
				InstalledMihonPackage(
					pkgName = result.pkgName,
					appName = result.appName,
					versionCode = result.versionCode,
					versionName = result.versionName,
					language = result.lang,
					isNsfw = result.isNsfw,
					sources = sourcesByPackage[result.pkgName].orEmpty().map { it.toInfo(allEnabled || it.name in enabled) },
					iconSource = sourcesByPackage[result.pkgName]?.firstOrNull(),
				)
			},
			failed = failed.map { FailedMihonPackage(it.pkgName, it.message) },
			repoNames = repoList.associate { it.baseUrl to it.displayName },
			hideNsfwAvailable = hideNsfw,
		)
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, null)

	val content: StateFlow<List<MihonRow>?> = combine(
		packages,
		filter,
		combine(repos, installService.downloadStates, ::Pair),
		expanded,
		batchProgress,
	) { list, currentFilter, (repoList, downloads), open, progress ->
		if (list == null) return@combine null
		buildMihonRows(
			packages = list,
			filter = currentFilter,
			repoCount = repoList.size,
			failedRepoCount = repoList.count { it.lastError != null },
			downloads = downloads.mapValues { it.value.progressPercent },
			expanded = open,
			batch = progress,
			languageOrder = ::orderLanguages,
		)
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, null)

	init {
		launchJob(Dispatchers.IO) {
			catalog.value = repoRepository.getCatalogExtensions(ExternalExtensionType.MIHON)
		}
		refresh()
		// Keep the explore list's update buttons in step with what this screen knows.
		launchJob(Dispatchers.Default) {
			packages.collect { list ->
				// As the update check: only a complete answer from every repository replaces the known updates.
				if (list == null || catalog.value.isNullOrEmpty()) return@collect
				val repoList = repos.value
				if (repoList.isEmpty() || !canCompleteUpdateCheck(repoList.map { it.lastError })) return@collect
				val updates = list.filter { it.state == MihonPackageState.UPDATE_AVAILABLE }
				settings.pendingExtensionUpdates = updateSignature(
					updates.mapNotNull { info -> info.availableVersionCode?.let { info.pkgName to it } },
				)
			}
		}
	}

	fun refresh() {
		if (isRefreshingMutable.value) return
		launchJob(Dispatchers.IO) {
			isRefreshingMutable.value = true
			try {
				repoRepository.refresh(ExternalExtensionType.MIHON)
				catalog.value = repoRepository.getCatalogExtensions(ExternalExtensionType.MIHON)
			} finally {
				isRefreshingMutable.value = false
			}
		}
	}

	fun setQuery(value: String) = filter.update { it.copy(query = value) }

	fun setLanguages(value: Set<String>) = filter.update { it.copy(languages = value) }

	fun setStatus(value: MihonStatusFilter) = filter.update { it.copy(status = value) }

	fun setRepo(value: String?) = filter.update { it.copy(repoUrl = value) }

	fun setNsfw(value: NsfwFilter) = filter.update { it.copy(nsfw = value) }

	fun resetFilters() = filter.update { MihonFilter(query = it.query) }

	fun toggleExpanded(pkgName: String) = expanded.update { if (pkgName in it) it - pkgName else it + pkgName }

	/** The languages the language filter offers, in menu order. */
	fun availableLanguages(): List<String> = orderLanguages(packages.value.orEmpty().languages())

	fun languageName(key: String): String = sourceLanguageDisplayName(context, key)

	fun install(pkgName: String) {
		if (batch.inProgress.value) return
		launchJob(Dispatchers.IO) { runInstall(pkgName, fromBatch = false) }
	}

	fun cancelDownload(pkgName: String) {
		if (batch.shouldCancelCurrent(pkgName)) {
			cancelBatch()
		} else {
			installService.cancelDownload(pkgName)
		}
	}

	fun uninstall(pkgName: String) {
		onStartInstaller.call(InstallerRequest(installService.getUninstallIntent(pkgName), pkgName, isBatch = false))
	}

	fun updateAll() {
		val list = packages.value?.updatablePackages().orEmpty()
		if (!batch.start(list)) return
		publishBatch()
		launchJob(Dispatchers.IO) { continueBatch(batch.nextAction()) }
	}

	fun cancelBatch() {
		batch.cancel { installService.cancelDownload(it) }
		batchProgress.value = null
	}

	/** The installer of a batch step has closed, whether the user installed or cancelled. */
	fun onInstallerClosed(request: InstallerRequest) {
		if (!request.isBatch || !batch.shouldCancelCurrent(request.pkgName)) return
		launchJob(Dispatchers.IO) { continueBatch(batch.finishCurrentInstall()) }
	}

	fun setSourceEnabled(name: String, isEnabled: Boolean) {
		val source = extensionManager.getMihonMangaSources().firstOrNull { it.name == name } ?: return
		launchJob(Dispatchers.IO) {
			sourcesRepository.setSourcesEnabled(setOf<MangaSource>(source), isEnabled)
		}
	}

	fun setAllSourcesEnabled(pkgName: String, isEnabled: Boolean) {
		val sources = extensionManager.getMihonMangaSources().filter { it.pkgName == pkgName }
		if (sources.isEmpty()) return
		launchJob(Dispatchers.IO) {
			sourcesRepository.setSourcesEnabled(sources, isEnabled)
		}
	}

	fun requestAddRepo(url: String) {
		val clean = url.trim()
		if (clean.isEmpty()) return
		launchLoadingJob(Dispatchers.IO) {
			when (val result = repoRepository.prepareAddRepo(ExternalExtensionType.MIHON, clean)) {
				is ExternalExtensionRepoRepository.PrepareAddRepoResult.Ready -> onConfirmRepo.call(result.repo)
				is ExternalExtensionRepoRepository.PrepareAddRepoResult.DuplicateFingerprint ->
					onMessage.call(context.getString(R.string.extension_repo_same_key, result.existingRepo.displayName))

				is ExternalExtensionRepoRepository.PrepareAddRepoResult.FetchFailed -> onMessage.call(
					context.getString(R.string.failed_to_add_repo, result.error.getDisplayMessage(context.resources)),
				)

				ExternalExtensionRepoRepository.PrepareAddRepoResult.InvalidUrl ->
					onMessage.call(context.getString(R.string.invalid_repo_url))

				ExternalExtensionRepoRepository.PrepareAddRepoResult.RepoAlreadyExists ->
					onMessage.call(context.getString(R.string.repo_already_exists))
			}
		}
	}

	fun confirmAddRepo(repo: ExternalExtensionRepo) {
		launchLoadingJob(Dispatchers.IO) {
			when (val result = repoRepository.confirmAddRepo(repo)) {
				is ExternalExtensionRepoRepository.AddRepoResult.Success -> {
					onRepoAdded.call(result.repo)
					refreshCatalogAfterRepoChange()
				}

				is ExternalExtensionRepoRepository.AddRepoResult.DuplicateFingerprint ->
					onMessage.call(context.getString(R.string.extension_repo_same_key, result.existingRepo.displayName))

				is ExternalExtensionRepoRepository.AddRepoResult.FetchFailed -> onMessage.call(
					context.getString(R.string.failed_to_add_repo, result.error.getDisplayMessage(context.resources)),
				)

				ExternalExtensionRepoRepository.AddRepoResult.InvalidUrl ->
					onMessage.call(context.getString(R.string.invalid_repo_url))

				ExternalExtensionRepoRepository.AddRepoResult.RepoAlreadyExists ->
					onMessage.call(context.getString(R.string.repo_already_exists))
			}
		}
	}

	fun deleteRepo(repo: ExternalExtensionRepo) {
		launchJob(Dispatchers.IO) {
			repoRepository.delete(repo)
			if (filter.value.repoUrl == repo.baseUrl) setRepo(null)
			refreshCatalogAfterRepoChange()
		}
	}

	fun refreshRepo(repo: ExternalExtensionRepo) {
		launchJob(Dispatchers.IO) {
			repoRepository.refresh(repo)
			catalog.value = repoRepository.getCatalogExtensions(ExternalExtensionType.MIHON)
		}
	}

	private suspend fun refreshCatalogAfterRepoChange() {
		catalog.value = repoRepository.getCatalogExtensions(ExternalExtensionType.MIHON)
	}

	private suspend fun continueBatch(action: ExtensionBatchUpdateStateMachine.NextAction) {
		when (action) {
			is ExtensionBatchUpdateStateMachine.NextAction.InstallNext -> {
				publishBatch(current = action.packageName)
				runInstall(action.packageName, fromBatch = true)
			}

			ExtensionBatchUpdateStateMachine.NextAction.Completed -> {
				batchProgress.value = null
				// The installer does not say whether it installed; what is left under "Updates" was not installed.
				onMessage.call(context.getString(R.string.extensions_update_all_finished))
			}

			ExtensionBatchUpdateStateMachine.NextAction.None -> publishBatch()
		}
	}

	private suspend fun runInstall(pkgName: String, fromBatch: Boolean) {
		val offer = catalog.value.orEmpty()
			.filter { it.pkgName == pkgName && it.isCompatible }
			.maxByOrNull { it.versionCode }
		if (offer == null) {
			if (fromBatch) continueBatch(batch.finishCurrentInstall())
			return
		}
		if (fromBatch) batch.beginInstall(pkgName)
		try {
			val intent = installService.createInstallIntent(offer)
			if (intent == null) {
				// Installed without a system prompt (a plugin file): the step is complete.
				if (fromBatch) continueBatch(batch.finishCurrentInstall())
				return
			}
			if (fromBatch) {
				if (!batch.shouldCancelCurrent(pkgName)) return
				batch.markInstallerIntentDispatched()
			}
			onStartInstaller.call(InstallerRequest(intent, pkgName, isBatch = fromBatch))
		} catch (e: CancellationException) {
			if (fromBatch && batch.inProgress.value) continueBatch(batch.finishCurrentInstall())
			throw e
		} catch (e: Exception) {
			e.printStackTraceDebug()
			onMessage.call(context.getString(R.string.extension_install_failed, offer.name, e.getDisplayMessage(context.resources)))
			if (fromBatch) continueBatch(batch.finishCurrentInstall())
		}
	}

	private fun publishBatch(current: String? = batch.currentPackage) {
		batchProgress.value = if (batch.inProgress.value) {
			MihonBatchProgress(
				currentPackage = current,
				queued = batch.queued,
				done = batch.done,
				total = batch.total,
			)
		} else {
			null
		}
	}

	private fun orderLanguages(keys: Collection<String>): List<String> =
		sortSourceLanguages(keys, deviceLanguageTags()) { sourceLanguageDisplayName(context, it) }

	private fun MihonMangaSource.toInfo(isEnabled: Boolean) = MihonSourceInfo(
		name = name,
		title = displayName,
		language = normalizeSourceLanguage(language),
		isEnabled = isEnabled && !(settings.isNsfwContentDisabled && isNsfw()),
	)

	data class InstallerRequest(
		val intent: Intent,
		val pkgName: String,
		val isBatch: Boolean,
	)
}
