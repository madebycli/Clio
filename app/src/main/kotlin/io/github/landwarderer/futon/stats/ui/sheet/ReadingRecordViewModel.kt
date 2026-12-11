package io.github.landwarderer.futon.stats.ui.sheet

import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.landwarderer.futon.core.model.parcelable.ParcelableManga
import io.github.landwarderer.futon.core.nav.AppRouter
import io.github.landwarderer.futon.core.prefs.ProgressIndicatorMode
import io.github.landwarderer.futon.core.ui.BaseViewModel
import io.github.landwarderer.futon.core.util.ext.require
import io.github.landwarderer.futon.history.data.HistoryRepository
import io.github.landwarderer.futon.stats.data.StatsRepository
import io.github.landwarderer.futon.stats.domain.StatsContentSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@HiltViewModel
class ReadingRecordViewModel @Inject constructor(
	savedStateHandle: SavedStateHandle,
	private val statsRepository: StatsRepository,
	private val historyRepository: HistoryRepository,
) : BaseViewModel() {

	val manga = savedStateHandle.require<ParcelableManga>(AppRouter.KEY_MANGA).manga

	/** Null until loaded. */
	val snapshot = MutableStateFlow<StatsContentSnapshot?>(null)

	/** Series progress from history, 0..1, or null when the title has none. */
	val progress = MutableStateFlow<Float?>(null)

	init {
		launchLoadingJob(Dispatchers.Default) {
			progress.value = historyRepository.getProgress(manga.id, ProgressIndicatorMode.PERCENT_READ)?.percent
			snapshot.value = statsRepository.getContentSnapshot(manga)
		}
	}
}
