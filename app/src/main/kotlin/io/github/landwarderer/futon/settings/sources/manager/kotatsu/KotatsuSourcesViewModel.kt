package io.github.landwarderer.futon.settings.sources.manager.kotatsu

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.invalidationTrackerFlow
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.LocalizedAppContext
import io.github.landwarderer.futon.core.db.MangaDatabase
import io.github.landwarderer.futon.core.db.TABLE_SOURCES
import io.github.landwarderer.futon.core.model.SourceOrigin
import io.github.landwarderer.futon.core.model.isNsfw
import io.github.landwarderer.futon.core.model.sourceOrigin
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.prefs.observeAsFlow
import io.github.landwarderer.futon.core.ui.BaseViewModel
import io.github.landwarderer.futon.core.ui.util.ReversibleAction
import io.github.landwarderer.futon.core.util.ext.MutableEventFlow
import io.github.landwarderer.futon.core.util.ext.call
import io.github.landwarderer.futon.explore.data.MangaSourcesRepository
import io.github.landwarderer.futon.explore.data.SourcePreset
import io.github.landwarderer.futon.explore.data.SourcePresetsRepository
import io.github.landwarderer.futon.explore.data.SourcesSortOrder
import io.github.landwarderer.futon.list.ui.model.ListModel
import io.github.landwarderer.futon.novel.data.source.NovelParserSource
import io.github.landwarderer.futon.settings.sources.manager.deviceLanguageTags
import io.github.landwarderer.futon.settings.sources.manager.normalizeSourceLanguage
import io.github.landwarderer.futon.settings.sources.manager.sortSourceLanguages
import io.github.landwarderer.futon.settings.sources.manager.sourceLanguageDisplayName
import io.github.landwarderer.futon.settings.sources.manager.toKotatsuContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.plus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.MangaParserSource
import org.koitharu.kotatsu.parsers.model.MangaSource
import javax.inject.Inject

data class KotatsuFilter(
	val query: String = "",
	val languages: Set<String> = emptySet(),
	val contentTypes: Set<ContentType> = emptySet(),
	val isNewOnly: Boolean = false,
) {

	val isActive: Boolean
		get() = query.isNotEmpty() || languages.isNotEmpty() || contentTypes.isNotEmpty() || isNewOnly
}

/** A built-in source in the list of the "Kotatsu" tab. */
data class KotatsuSourceEntry(
	val source: MangaSource,
	val language: String,
	val contentType: ContentType?,
	val isBroken: Boolean,
)

sealed interface KotatsuRow : ListModel {

	data class LanguageHeader(val language: String, val count: Int) : KotatsuRow {
		override fun areItemsTheSame(other: ListModel): Boolean = other is LanguageHeader && other.language == language
	}

	data class Source(
		val entry: KotatsuSourceEntry,
		/** Set while a preset is edited: whether the source belongs to it. */
		val isInPreset: Boolean?,
	) : KotatsuRow {
		override fun areItemsTheSame(other: ListModel): Boolean = other is Source && other.entry.source == entry.source
	}

	data class Empty(val isFiltered: Boolean, val isAllEnabled: Boolean) : KotatsuRow {
		override fun areItemsTheSame(other: ListModel): Boolean = other is Empty
	}
}

/**
 * The "Kotatsu" tab: the sources built into the app (the parsers of the Kotatsu parser library and the app's novel
 * sources) that are not enabled yet. While a source preset is edited, it lists every built-in source and a tap adds it
 * to or removes it from the preset, as the former catalog did.
 */
@HiltViewModel
class KotatsuSourcesViewModel @Inject constructor(
	@LocalizedAppContext private val context: Context,
	private val repository: MangaSourcesRepository,
	private val presetsRepository: SourcePresetsRepository,
	private val settings: AppSettings,
	db: MangaDatabase,
) : BaseViewModel() {

	private val activePresetId = settings.activeSourcePresetId
	private val presetMutex = Mutex()

	val activePreset: StateFlow<SourcePreset?> = (
		if (activePresetId == SourcePresetsRepository.NO_PRESET) flowOf(null) else presetsRepository.observe(activePresetId)
		).stateIn(viewModelScope + Dispatchers.IO, SharingStarted.Eagerly, null)

	val isPresetMode: Boolean
		get() = activePreset.value != null

	val onActionDone = MutableEventFlow<ReversibleAction>()

	val filter = MutableStateFlow(KotatsuFilter())

	val hasNewSources: StateFlow<Boolean> = repository.observeHasNewSources()
		.stateIn(viewModelScope + Dispatchers.IO, SharingStarted.Eagerly, false)

	private val isNsfwHidden = settings.observeAsFlow(AppSettings.KEY_DISABLE_NSFW) { isNsfwContentDisabled }

	/** The sources the tab offers before the language, type and search filters. */
	val entries: StateFlow<List<KotatsuSourceEntry>?> = combine(
		db.invalidationTrackerFlow(TABLE_SOURCES),
		activePreset,
		combine(filter, isNsfwHidden, ::Pair),
	) { _, preset, (currentFilter, _) -> preset to currentFilter.isNewOnly }
		.mapLatest { (preset, isNewOnly) ->
			repository.queryParserSources(
				isDisabledOnly = preset == null,
				isNewOnly = isNewOnly,
				excludeBroken = preset != null,
				types = emptySet(),
				query = null,
				locale = null,
				sortOrder = SourcesSortOrder.ALPHABETIC,
			).filter { it.sourceOrigin == SourceOrigin.BUILT_IN }
				.map { it.toEntry() }
		}.stateIn(viewModelScope + Dispatchers.IO, SharingStarted.Eagerly, null)

	val content: StateFlow<List<KotatsuRow>?> = combine(entries, filter, activePreset) { list, currentFilter, preset ->
		if (list == null) return@combine null
		buildRows(list, currentFilter, preset)
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, null)

	init {
		repository.clearNewSourcesBadge()
		launchJob(Dispatchers.IO) {
			// As the former catalog: open on the device language (or the preset's) when sources exist for it.
			val presetLanguage = presetsRepository.getById(activePresetId)?.languages?.firstOrNull()
			val available = repository.queryParserSources(
				isDisabledOnly = false,
				isNewOnly = false,
				excludeBroken = false,
				types = emptySet(),
				query = null,
				locale = null,
				sortOrder = null,
			).filter { it.sourceOrigin == SourceOrigin.BUILT_IN }.mapTo(HashSet()) { it.toEntry().language }
			val initial = listOfNotNull(presetLanguage?.let(::normalizeSourceLanguage)) +
				deviceLanguageTags().take(1).map { normalizeSourceLanguage(it.substringBefore('-')) }
			val language = initial.firstOrNull { it in available }
			if (language != null && filter.value.languages.isEmpty()) {
				filter.update { it.copy(languages = setOf(language)) }
			}
		}
	}

	fun setQuery(value: String) = filter.update { it.copy(query = value) }

	fun setLanguages(value: Set<String>) = filter.update { it.copy(languages = value) }

	fun setContentTypes(value: Set<ContentType>) = filter.update { it.copy(contentTypes = value) }

	fun setNewOnly(value: Boolean) = filter.update { it.copy(isNewOnly = value) }

	fun resetFilters() = filter.update { KotatsuFilter(query = it.query) }

	fun availableLanguages(): List<String> = orderLanguages(entries.value.orEmpty().mapTo(HashSet()) { it.language })

	fun availableContentTypes(): List<ContentType> {
		val hideNsfw = settings.isNsfwContentDisabled
		return entries.value.orEmpty()
			.mapNotNull { it.contentType }
			.groupingBy { it }
			.eachCount()
			.filterKeys { !hideNsfw || it != ContentType.HENTAI }
			.entries
			.sortedByDescending { it.value }
			.map { it.key }
	}

	fun languageName(key: String): String = sourceLanguageDisplayName(context, key)

	fun enable(source: MangaSource) {
		launchJob(Dispatchers.IO) {
			val rollback = repository.setSourcesEnabled(setOf(source), true)
			onActionDone.call(ReversibleAction(R.string.source_enabled, rollback))
		}
	}

	fun togglePresetSource(source: MangaSource) {
		launchJob(Dispatchers.IO) {
			presetMutex.withLock {
				// Read the stored set, not the observed one, so quick successive taps never undo each other.
				val preset = presetsRepository.getById(activePresetId) ?: return@withLock
				val name = source.name
				val updated = if (name in preset.sources) preset.sources - name else preset.sources + name
				presetsRepository.updatePresetSources(preset.id, updated)
			}
		}
	}

	private fun buildRows(
		list: List<KotatsuSourceEntry>,
		currentFilter: KotatsuFilter,
		preset: SourcePreset?,
	): List<KotatsuRow> {
		val hideNsfw = settings.isNsfwContentDisabled
		val visible = list.filter { entry ->
			(!hideNsfw || !entry.source.isNsfw()) &&
				(currentFilter.languages.isEmpty() || entry.language in currentFilter.languages) &&
				(currentFilter.contentTypes.isEmpty() || entry.contentType in currentFilter.contentTypes) &&
				(currentFilter.query.isEmpty() || entry.matches(currentFilter.query))
		}
		if (visible.isEmpty()) {
			return listOf(
				KotatsuRow.Empty(
					isFiltered = currentFilter.isActive && list.isNotEmpty(),
					isAllEnabled = preset == null && settings.isAllSourcesEnabled,
				),
			)
		}
		val byLanguage = visible.groupBy { it.language }
		val result = ArrayList<KotatsuRow>(visible.size + byLanguage.size)
		val withHeaders = byLanguage.size > 1
		for (language in orderLanguages(byLanguage.keys)) {
			val group = byLanguage[language] ?: continue
			if (withHeaders) result += KotatsuRow.LanguageHeader(language, group.size)
			group.mapTo(result) { entry ->
				KotatsuRow.Source(entry, isInPreset = preset?.let { entry.source.name in it.sources })
			}
		}
		return result
	}

	private fun KotatsuSourceEntry.matches(query: String): Boolean =
		source.name.contains(query, ignoreCase = true) || title().contains(query, ignoreCase = true)

	private fun KotatsuSourceEntry.title(): String = when (val s = source) {
		is MangaParserSource -> s.title
		is NovelParserSource -> s.title
		else -> s.name
	}

	private fun MangaSource.toEntry() = KotatsuSourceEntry(
		source = this,
		language = normalizeSourceLanguage(
			when (this) {
				is MangaParserSource -> locale
				is NovelParserSource -> locale
				else -> null
			},
		),
		contentType = toKotatsuContentType(),
		isBroken = (this as? MangaParserSource)?.isBroken == true,
	)

	private fun orderLanguages(keys: Collection<String>): List<String> =
		sortSourceLanguages(keys, deviceLanguageTags()) { sourceLanguageDisplayName(context, it) }
}
