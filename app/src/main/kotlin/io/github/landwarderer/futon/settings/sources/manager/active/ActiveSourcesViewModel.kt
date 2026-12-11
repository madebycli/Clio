package io.github.landwarderer.futon.settings.sources.manager.active

import android.content.Context
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.LocalizedAppContext
import io.github.landwarderer.futon.core.model.MangaSourceInfo
import io.github.landwarderer.futon.core.model.SourceOrigin
import io.github.landwarderer.futon.core.model.getSummary
import io.github.landwarderer.futon.core.model.getTitle
import io.github.landwarderer.futon.core.model.isNovelSource
import io.github.landwarderer.futon.core.model.isNsfw
import io.github.landwarderer.futon.core.model.sourceOrigin
import io.github.landwarderer.futon.core.model.unwrap
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.prefs.observeAsFlow
import io.github.landwarderer.futon.core.ui.BaseViewModel
import io.github.landwarderer.futon.core.ui.util.ReversibleAction
import io.github.landwarderer.futon.core.util.ext.MutableEventFlow
import io.github.landwarderer.futon.core.util.ext.call
import io.github.landwarderer.futon.explore.data.MangaSourcesRepository
import io.github.landwarderer.futon.explore.data.SourcesSortOrder
import io.github.landwarderer.futon.mihon.MihonExtensionManager
import io.github.landwarderer.futon.mihon.model.MihonMangaSource
import io.github.landwarderer.futon.novel.data.source.NovelParserSource
import io.github.landwarderer.futon.settings.sources.manager.deviceLanguageTags
import io.github.landwarderer.futon.settings.sources.manager.normalizeSourceLanguage
import io.github.landwarderer.futon.settings.sources.manager.sortSourceLanguages
import io.github.landwarderer.futon.settings.sources.manager.sourceLanguageDisplayName
import io.github.landwarderer.futon.settings.sources.manager.toKotatsuContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.plus
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.MangaParserSource
import org.koitharu.kotatsu.parsers.model.MangaSource
import javax.inject.Inject

data class ActiveSourcesFilter(
	val query: String = "",
	val languages: Set<String> = emptySet(),
	val origins: Set<SourceOrigin> = emptySet(),
	val contentTypes: Set<ContentType> = emptySet(),
) {

	val isActive: Boolean
		get() = query.isNotEmpty() || languages.isNotEmpty() || origins.isNotEmpty() || contentTypes.isNotEmpty()

	fun matches(entry: ActiveSourceEntry): Boolean {
		if (query.isNotEmpty() && !entry.title.contains(query, ignoreCase = true) &&
			entry.packageTitle?.contains(query, ignoreCase = true) != true
		) {
			return false
		}
		if (languages.isNotEmpty() && entry.language !in languages) return false
		if (origins.isNotEmpty() && entry.origin !in origins) return false
		if (contentTypes.isNotEmpty() && entry.contentType !in contentTypes) return false
		return true
	}
}

@HiltViewModel
class ActiveSourcesViewModel @Inject constructor(
	@LocalizedAppContext private val context: Context,
	private val repository: MangaSourcesRepository,
	private val extensionManager: MihonExtensionManager,
	private val settings: AppSettings,
) : BaseViewModel() {

	val filter = MutableStateFlow(ActiveSourcesFilter())
	private val expanded = MutableStateFlow<Set<String>>(emptySet())
	val onActionDone = MutableEventFlow<ReversibleAction>()
	private var commitJob: Job? = null

	private val isTipVisible = settings.observeAsFlow(AppSettings.KEY_TIPS_CLOSED) { isTipEnabled(TIP_REORDER) }

	/** The enabled sources in their stored order, ready to be grouped and filtered. */
	val entries: StateFlow<List<ActiveSourceEntry>?> = repository.observeEnabledSources()
		.map { list -> list.map { it.toEntry() } }
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, null)

	val content: StateFlow<List<ActiveSourceRow>?> = combine(
		entries,
		filter,
		expanded,
		isTipVisible,
		extensionManager.isLoading,
	) { list, currentFilter, open, withTip, isScanning ->
		// While the extensions are still being loaded, an empty list is not yet "no sources".
		if (list == null || (list.isEmpty() && isScanning)) return@combine null
		val isManual = settings.sourcesSortOrder == SourcesSortOrder.MANUAL
		val visible = list.filter(currentFilter::matches)
		if (visible.isEmpty()) {
			return@combine listOf(if (list.isEmpty()) ActiveSourceRow.NoSources else ActiveSourceRow.NothingFound)
		}
		val rows = buildActiveSourceRows(
			entries = visible,
			expandedKeys = open,
			// The order is stored for the whole list; it is changed only while every source is shown.
			isReorderable = isManual && !currentFilter.isActive,
			isDisableAvailable = !settings.isAllSourcesEnabled,
		)
		if (withTip && isManual && !currentFilter.isActive) {
			listOf(ActiveSourceRow.Tip(TIP_REORDER)) + rows
		} else {
			rows
		}
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, null)

	val isAllSourcesEnabled: Boolean
		get() = settings.isAllSourcesEnabled

	fun setQuery(value: String) = filter.update { it.copy(query = value) }

	fun setLanguages(value: Set<String>) = filter.update { it.copy(languages = value) }

	fun setOrigins(value: Set<SourceOrigin>) = filter.update { it.copy(origins = value) }

	fun setContentTypes(value: Set<ContentType>) = filter.update { it.copy(contentTypes = value) }

	fun resetFilters() = filter.update { ActiveSourcesFilter(query = it.query) }

	fun toggleExpanded(key: String) = expanded.update { if (key in it) it - key else it + key }

	fun setAllExpanded(isExpanded: Boolean) {
		expanded.value = if (isExpanded) {
			content.value.orEmpty().filterIsInstance<ActiveSourceRow.Group>().mapTo(HashSet()) { it.key } + expanded.value
		} else {
			emptySet()
		}
	}

	val hasGroups: Boolean
		get() = entries.value.orEmpty().groupingBy { groupKeyOf(it) }.eachCount().any { (key, count) ->
			key != null && count > 1
		}

	fun availableLanguages(): List<String> = orderLanguages(entries.value.orEmpty().mapTo(HashSet()) { it.language })

	fun availableContentTypes(): List<ContentType> =
		entries.value.orEmpty().mapNotNullTo(LinkedHashSet()) { it.contentType }.sortedBy { it.ordinal }

	fun languageName(key: String): String = sourceLanguageDisplayName(context, key)

	fun saveOrder(rows: List<ActiveSourceRow>) {
		val order = flattenActiveSourceRows(rows)
		if (order.isEmpty()) return
		val full = entries.value ?: return
		// Rows only stand for the sources they show; a source that is not shown keeps its place at the end.
		val shown = order.mapTo(HashSet()) { it.name }
		val complete = order + full.map { it.source }.filterNot { it.name in shown }
		val prevJob = commitJob
		commitJob = launchJob(Dispatchers.IO) {
			prevJob?.cancelAndJoin()
			repository.setPositions(complete)
		}
	}

	fun setEnabled(sources: Collection<MangaSource>, isEnabled: Boolean) {
		if (sources.isEmpty()) return
		launchJob(Dispatchers.IO) {
			val rollback = repository.setSourcesEnabled(sources, isEnabled)
			if (!isEnabled) {
				val message = if (sources.size == 1) R.string.source_disabled else R.string.sources_disabled
				onActionDone.call(ReversibleAction(message, rollback))
			}
		}
	}

	fun setPinned(sources: Collection<MangaSource>, isPinned: Boolean) {
		if (sources.isEmpty()) return
		launchJob(Dispatchers.IO) {
			val rollback = repository.setIsPinned(sources, isPinned)
			val message = if (isPinned) R.string.source_pinned else R.string.source_unpinned
			onActionDone.call(ReversibleAction(message, rollback))
		}
	}

	/** Moves a source or a whole group to the top of its part of the list (manga or novels, pinned or not). */
	fun bringToTop(sources: List<MangaSource>) {
		val full = entries.value ?: return
		if (sources.isEmpty()) return
		val names = sources.mapTo(HashSet()) { it.name }
		val first = full.firstOrNull { it.source.name in names } ?: return
		val previous = full.map { it.source }
		val moved = full.filter { it.source.name in names }
		val others = full.filterNot { it.source.name in names }
		val insertAt = others.indexOfFirst { it.isPinned == first.isPinned && it.isNovel == first.isNovel }
			.let { if (it < 0) others.size else it }
		val reordered = others.subList(0, insertAt) + moved + others.subList(insertAt, others.size)
		launchJob(Dispatchers.IO) {
			commitJob?.cancelAndJoin()
			repository.setPositions(reordered.map { it.source })
			onActionDone.call(
				ReversibleAction(R.string.moved_to_top) {
					repository.setPositions(previous)
				},
			)
		}
	}

	fun disableAll() {
		launchJob(Dispatchers.IO) {
			repository.disableAllSources()
		}
	}

	fun onTipClosed() {
		launchJob(Dispatchers.IO) {
			settings.closeTip(TIP_REORDER)
		}
	}

	private fun orderLanguages(keys: Collection<String>): List<String> =
		sortSourceLanguages(keys, deviceLanguageTags()) { sourceLanguageDisplayName(context, it) }

	private fun MangaSourceInfo.toEntry(): ActiveSourceEntry {
		val source = mangaSource.unwrap()
		val mihon = source as? MihonMangaSource ?: extensionManager.getMihonMangaSourceByName(name)
		return ActiveSourceEntry(
			source = mihon ?: source,
			title = (mihon ?: source).getTitle(context),
			summary = (mihon ?: source).getSummary(context),
			packageName = mihon?.pkgName,
			packageTitle = mihon?.catalogueSource?.name,
			language = normalizeSourceLanguage(
				when {
					mihon != null -> mihon.language
					source is MangaParserSource -> source.locale
					source is NovelParserSource -> source.locale
					else -> null
				},
			),
			origin = (mihon ?: source).sourceOrigin,
			contentType = (mihon ?: source).toKotatsuContentType(),
			isPinned = isPinned,
			isNsfw = (mihon ?: source).isNsfw(),
			isNovel = (mihon ?: source).isNovelSource,
		)
	}

	companion object {

		const val TIP_REORDER = "src_reorder"
	}
}
