package io.github.landwarderer.futon.settings.history

import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import androidx.fragment.app.viewModels
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.ui.BasePreferenceFragment
import io.github.landwarderer.futon.core.util.ext.observe
import io.github.landwarderer.futon.settings.utils.NewBadgePreference

/** How the History tab shows recent reading: which view, that view's own settings and the statistics card. */
@AndroidEntryPoint
class HistorySettingsFragment : BasePreferenceFragment(R.string.history),
	SharedPreferences.OnSharedPreferenceChangeListener {

	private val viewModel by viewModels<HistorySettingsViewModel>()

	override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
		NewBadgePreference.markSeen(requireContext(), "history_views")
		addPreferencesFromResource(R.xml.pref_history)
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		viewModel.statsCardPreview.observe(viewLifecycleOwner) {
			findPreference<HistoryStatsCardPreference>(KEY_PREVIEW)?.model = it
		}
		bindStatsCardState()
		settings.subscribe(this)
	}

	override fun onDestroyView() {
		settings.unsubscribe(this)
		super.onDestroyView()
	}

	override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
		when (key) {
			AppSettings.KEY_STATS_ENABLED,
			AppSettings.KEY_HISTORY_STATS_CARD,
				-> bindStatsCardState()
		}
	}

	/** Without reading statistics there is nothing to show: the switch says why and the rest is off. */
	private fun bindStatsCardState() {
		val isStatsEnabled = settings.isStatsEnabled
		findPreference<SwitchPreferenceCompat>(AppSettings.KEY_HISTORY_STATS_CARD)?.let {
			it.isEnabled = isStatsEnabled
			it.setSummary(if (isStatsEnabled) R.string.history_stats_card_summary else R.string.history_stats_card_stats_off)
		}
		findPreference<Preference>(KEY_PREVIEW)?.isEnabled = isStatsEnabled && settings.isHistoryStatsCardEnabled
	}

	private companion object {

		const val KEY_PREVIEW = "history_stats_card_preview"
	}
}
