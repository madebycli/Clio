package io.github.landwarderer.futon.stats.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.model.FavouriteCategory
import io.github.landwarderer.futon.core.ui.BaseViewModel
import io.github.landwarderer.futon.core.ui.util.ReversibleAction
import io.github.landwarderer.futon.core.util.ext.MutableEventFlow
import io.github.landwarderer.futon.core.util.ext.call
import io.github.landwarderer.futon.favourites.domain.FavouritesRepository
import io.github.landwarderer.futon.stats.data.StatsRepository
import io.github.landwarderer.futon.stats.domain.StatsContentKind
import io.github.landwarderer.futon.stats.domain.StatsDashboard
import io.github.landwarderer.futon.stats.domain.StatsPeriod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatsViewModel @Inject constructor(
	savedStateHandle: SavedStateHandle,
	private val repository: StatsRepository,
	favouritesRepository: FavouritesRepository,
) : BaseViewModel() {

	// Not stored: every visit starts with all time, since a single week says little about reading habits.
	val period = MutableStateFlow(StatsPeriod.ALL)
	val kind = MutableStateFlow(
		savedStateHandle.get<String>(StatsActivity.EXTRA_KIND)
			?.let { name -> StatsContentKind.entries.find { it.name == name } }
			?: StatsContentKind.ALL,
	)
	val selectedCategories = MutableStateFlow<Set<Long>>(emptySet())
	val onActionDone = MutableEventFlow<ReversibleAction>()

	val categories: StateFlow<List<FavouriteCategory>> = favouritesRepository.observeCategories()
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, emptyList())

	val isRefreshing = MutableStateFlow(true)

	/** The rows of the selected filter; null until the first dashboard is computed. */
	val content: StateFlow<List<StatsListItem>?> = combine(period, kind, selectedCategories, ::Triple)
		.flatMapLatest { (p, k, c) ->
			repository.observeDashboard(p, c, k)
				.map { buildItems(it, p, k) }
				.onStart { isRefreshing.value = true }
				.onEach { isRefreshing.value = false }
		}.withErrorHandling()
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.WhileSubscribed(5000), null)

	fun setCategoryChecked(category: FavouriteCategory, checked: Boolean) {
		selectedCategories.value = if (checked) {
			selectedCategories.value + category.id
		} else {
			selectedCategories.value - category.id
		}
	}

	fun clearStats() {
		launchLoadingJob(Dispatchers.Default) {
			repository.clearStats()
			onActionDone.call(ReversibleAction(R.string.stats_cleared, null))
		}
	}

	private fun buildItems(
		dashboard: StatsDashboard,
		period: StatsPeriod,
		kind: StatsContentKind,
	): List<StatsListItem> {
		if (dashboard.records.isEmpty()) {
			return emptyList()
		}
		val items = ArrayList<StatsListItem>(dashboard.records.size + 6)
		items += StatsSummaryItem(
			period = period,
			kind = kind,
			totalDuration = dashboard.totalDuration,
			activeDays = dashboard.activeDays,
			sessions = dashboard.sessionCount,
			works = dashboard.workCount,
		)
		items += StatsActivityItem(dashboard.dailyActivity, dashboard.currentStreak)
		if (dashboard.hourlyActivity.any { it > 0L }) {
			items += StatsHoursItem(dashboard.hourlyActivity, period)
		}
		if (kind == StatsContentKind.ALL && dashboard.kindSummaries.size > 1) {
			items += StatsKindsItem(dashboard.kindSummaries)
		}
		if (dashboard.genres.isNotEmpty()) {
			items += StatsGenresItem(dashboard.genres, dashboard.totalDuration)
		}
		items += StatsTopWorksHeader
		val max = dashboard.records.first().duration
		dashboard.records.mapIndexedTo(items) { index, record -> StatsWorkItem(index + 1, record, max) }
		return items
	}
}
