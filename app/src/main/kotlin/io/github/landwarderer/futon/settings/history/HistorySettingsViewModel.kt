package io.github.landwarderer.futon.settings.history

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.landwarderer.futon.core.ui.BaseViewModel
import io.github.landwarderer.futon.history.ui.stats.HistoryStatsCardModel
import io.github.landwarderer.futon.history.ui.stats.ObserveHistoryStatsCardUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import javax.inject.Inject

@HiltViewModel
class HistorySettingsViewModel @Inject constructor(
	observeHistoryStatsCard: ObserveHistoryStatsCardUseCase,
) : BaseViewModel() {

	/** The card with the user's own last 7 days, also while the card itself is switched off. */
	val statsCardPreview: StateFlow<HistoryStatsCardModel?> = observeHistoryStatsCard(isPreview = true)
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.WhileSubscribed(5000), null)
}
