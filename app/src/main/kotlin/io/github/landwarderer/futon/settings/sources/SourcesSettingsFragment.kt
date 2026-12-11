package io.github.landwarderer.futon.settings.sources

import android.os.Bundle
import android.view.View
import androidx.fragment.app.viewModels
import android.widget.Toast
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.TwoStatePreference
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.nav.router
import io.github.landwarderer.futon.core.network.UserAgentProvider
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.prefs.TriStateOption
import io.github.landwarderer.futon.core.prefs.UserAgentPreset
import io.github.landwarderer.futon.core.ui.BasePreferenceFragment
import io.github.landwarderer.futon.core.ui.util.ReversibleActionObserver
import io.github.landwarderer.futon.core.ui.dialog.buildAlertDialog
import io.github.landwarderer.futon.core.util.ext.getQuantityStringSafe
import io.github.landwarderer.futon.core.util.ext.observe
import io.github.landwarderer.futon.core.util.ext.observeEvent
import io.github.landwarderer.futon.core.util.ext.setDefaultValueCompat
import io.github.landwarderer.futon.explore.data.SourcesSortOrder
import org.koitharu.kotatsu.parsers.util.names

@AndroidEntryPoint
class SourcesSettingsFragment : BasePreferenceFragment(R.string.remote_sources) {

	private val viewModel by viewModels<SourcesSettingsViewModel>()

	override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
		addPreferencesFromResource(R.xml.pref_sources)
		findPreference<ListPreference>(AppSettings.KEY_SOURCES_ORDER)?.run {
			entryValues = SourcesSortOrder.entries.names()
			entries = SourcesSortOrder.entries.map { context.getString(it.titleResId) }.toTypedArray()
			setDefaultValueCompat(SourcesSortOrder.MANUAL.name)
		}
        findPreference<ListPreference>(AppSettings.KEY_INCOGNITO_NSFW)?.run {
            entryValues = TriStateOption.entries.names()
            setDefaultValueCompat(TriStateOption.ASK.name)
        }
		findPreference<ListPreference>(AppSettings.KEY_USER_AGENT_PRESET)?.run {
			entryValues = UserAgentPreset.entries.names()
			entries = UserAgentPreset.entries.map { context.getString(it.titleResId) }.toTypedArray()
			setDefaultValueCompat(UserAgentPreset.WEBVIEW.name)
			summaryProvider = Preference.SummaryProvider<ListPreference> {
				it.context.getString(R.string.user_agent_summary, it.entry ?: it.context.getString(R.string.user_agent_webview))
			}
			setOnPreferenceChangeListener { pref, newValue ->
				val isCustom = newValue == UserAgentPreset.CUSTOM.name
				if (isCustom) {
					// Start from the agent in use, so the full "Mozilla/5.0 ..." text can be edited, not typed.
					findPreference<EditTextPreference>(AppSettings.KEY_USER_AGENT_CUSTOM)?.let { custom ->
						if (custom.text.isNullOrBlank()) {
							custom.text = settings.userAgentOverride ?: UserAgentProvider.get(pref.context)
						}
					}
				}
				updateCustomUserAgentVisibility(isCustom)
				true
			}
			updateCustomUserAgentVisibility(value == UserAgentPreset.CUSTOM.name)
		}
		findPreference<EditTextPreference>(AppSettings.KEY_USER_AGENT_CUSTOM)?.run {
			summaryProvider = Preference.SummaryProvider<EditTextPreference> {
				it.text?.trim().takeUnless { text -> text.isNullOrEmpty() }
					?: it.context.getString(R.string.user_agent_custom_empty)
			}
			setOnBindEditTextListener { editText ->
				editText.setSingleLine()
				editText.setHint(R.string.user_agent_webview)
				if (editText.text.isNullOrBlank()) {
					editText.setText(UserAgentProvider.get(editText.context))
				}
			}
			setOnPreferenceChangeListener { pref, newValue ->
				val isValid = (newValue as? String).orEmpty().trim().all { it == '\t' || it in '\u0020'..'\u007e' }
				if (!isValid) {
					Toast.makeText(pref.context, R.string.user_agent_invalid, Toast.LENGTH_SHORT).show()
				}
				isValid
			}
		}
	}

	private fun updateCustomUserAgentVisibility(isCustom: Boolean) {
		findPreference<Preference>(AppSettings.KEY_USER_AGENT_CUSTOM)?.isVisible = isCustom
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		findPreference<Preference>(AppSettings.KEY_REMOTE_SOURCES)?.let { pref ->
			viewModel.enabledSourcesCount.observe(viewLifecycleOwner) {
				pref.summary = if (it >= 0) {
					resources.getQuantityStringSafe(R.plurals.items, it, it)
				} else {
					null
				}
			}
		}
		findPreference<TwoStatePreference>(AppSettings.KEY_HANDLE_LINKS)?.let { pref ->
			viewModel.isLinksEnabled.observe(viewLifecycleOwner) {
				pref.isChecked = it
			}
		}
		viewModel.onActionDone.observeEvent(viewLifecycleOwner, ReversibleActionObserver(listView))
	}

	override fun onPreferenceTreeClick(preference: Preference): Boolean = when (preference.key) {
		AppSettings.KEY_REMOTE_SOURCES -> {
			router.openSourcesManager()
			true
		}

		AppSettings.KEY_HANDLE_LINKS -> {
			viewModel.setLinksEnabled((preference as TwoStatePreference).isChecked)
			true
		}

		AppSettings.KEY_TAGS_BLACKLIST -> {
			router.openTagsBlacklist()
			true
		}

		AppSettings.KEY_COOKIES_CLEAR -> {
			buildAlertDialog(preference.context) {
				setTitle(R.string.clear_cookies)
				setMessage(R.string.text_clear_cookies_prompt)
				setNegativeButton(android.R.string.cancel, null)
				setPositiveButton(R.string.clear) { _, _ -> viewModel.clearCookies() }
			}.show()
			true
		}

		else -> super.onPreferenceTreeClick(preference)
	}
}
