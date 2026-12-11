package io.github.landwarderer.futon.settings.sources.manager

import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.landwarderer.futon.core.ui.BaseViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/**
 * What the three tabs of the sources screen share: the search text, the bottom inset their lists keep clear, the
 * number of extension updates for the tab badge and a repository link that opened the screen.
 */
@HiltViewModel
class SourcesManagerViewModel @Inject constructor() : BaseViewModel() {

	private val queryMutable = MutableStateFlow("")
	val query: StateFlow<String> = queryMutable.asStateFlow()

	private val bottomInsetMutable = MutableStateFlow(0)
	val bottomInset: StateFlow<Int> = bottomInsetMutable.asStateFlow()

	private val mihonUpdatesMutable = MutableStateFlow(0)
	val mihonUpdates: StateFlow<Int> = mihonUpdatesMutable.asStateFlow()

	/** A repository link that opened the screen; the extensions tab asks before adding it. */
	private val pendingRepoUrlMutable = MutableStateFlow<String?>(null)
	val pendingRepoUrl: StateFlow<String?> = pendingRepoUrlMutable.asStateFlow()

	fun setQuery(value: String?) {
		queryMutable.value = value?.trim().orEmpty()
	}

	fun setBottomInset(value: Int) {
		bottomInsetMutable.value = value
	}

	fun setMihonUpdates(value: Int) {
		mihonUpdatesMutable.value = value
	}

	fun offerRepoUrl(url: String) {
		pendingRepoUrlMutable.value = url
	}

	fun consumeRepoUrl(): String? {
		val url = pendingRepoUrlMutable.value
		pendingRepoUrlMutable.value = null
		return url
	}
}
