package io.github.landwarderer.futon.settings.nav

import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import androidx.lifecycle.lifecycleScope
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceDataStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.prefs.DockStyle
import io.github.landwarderer.futon.core.prefs.NavLabelMode
import io.github.landwarderer.futon.core.ui.BasePreferenceFragment
import io.github.landwarderer.futon.core.ui.widgets.DockAppearance
import io.github.landwarderer.futon.core.util.ext.printStackTraceDebug
import io.github.landwarderer.futon.history.data.HistoryRepository
import io.github.landwarderer.futon.settings.utils.NewBadgePreference
import io.github.landwarderer.futon.settings.utils.SliderPreference
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import javax.inject.Inject

/**
 * Everything about the bottom navigation bar: its style, a live preview, its tabs and how it behaves. Futon's styles
 * keep Futon's options; Clio's own options belong to the Floating style and only show there. The Compact style has
 * none but those of Continue, which it keeps apart from the Floating style's: side, cover and icon.
 */
@AndroidEntryPoint
class NavBarSettingsFragment :
	BasePreferenceFragment(R.string.navigation_bar),
	SharedPreferences.OnSharedPreferenceChangeListener {

	@Inject
	lateinit var historyRepository: HistoryRepository

	override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
		NewBadgePreference.markSeen(requireContext(), "nav_bar")
		addPreferencesFromResource(R.xml.pref_nav_bar)
		// Size, shape, gaps and opacity are stored per style: the sliders read and write those of the chosen style.
		for (key in AppSettings.DOCK_LOOK_KEYS) {
			findPreference<SliderPreference>(key)?.let {
				it.preferenceDataStore = styleStore
				it.reload()
			}
		}
		bindStyleOptions()
		bindNavSummary()
		findPreference<ListPreference>(AppSettings.KEY_CONTINUE_SCREENS)?.summaryProvider =
			Preference.SummaryProvider<ListPreference> { getString(R.string.continue_screens_summary, it.entry) }
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		settings.subscribe(this)
		// The preview shows the cover of what Continue opens, as the main screen does.
		viewLifecycleOwner.lifecycleScope.launch {
			val manga = runCatchingCancellable { historyRepository.getLastOrNull() }
				.onFailure { it.printStackTraceDebug() }
				.getOrNull()
			findPreference<NavBarPreviewPreference>(KEY_PREVIEW)?.continueManga = manga
		}
	}

	override fun onDestroyView() {
		settings.unsubscribe(this)
		super.onDestroyView()
	}

	override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
		when (key) {
			AppSettings.KEY_DOCK_STYLE -> {
				for (look in AppSettings.DOCK_LOOK_KEYS) {
					findPreference<SliderPreference>(look)?.reload()
				}
				bindStyleOptions()
			}

			AppSettings.KEY_NAV_MAIN -> {
				bindPreviews()
				bindNavSummary()
			}

			AppSettings.KEY_NAV_LABEL_MODE -> {
				// Older versions only know the on/off switch for the labels.
				settings.syncLegacyNavLabels()
				bindPreviews()
			}

			AppSettings.KEY_MINIMAL_THEME,
			AppSettings.KEY_MAIN_FAB,
			AppSettings.KEY_MAIN_FAB_ROUND,
			AppSettings.KEY_CONTINUE_SCREENS,
			AppSettings.KEY_TRACKER_ENABLED,
			AppSettings.KEY_SUGGESTIONS,
			AppSettings.KEY_DOCK_BESIDE_RIGHT,
			AppSettings.KEY_DOCK_FULL_WIDTH,
			AppSettings.KEY_NAV_CAPSULE,
			AppSettings.KEY_NAV_ACCENT,
			AppSettings.KEY_NAV_PRESS_EFFECT,
			AppSettings.KEY_COMPACT_CONTINUE_RIGHT,
			AppSettings.KEY_COMPACT_CONTINUE_COVER,
			AppSettings.KEY_COMPACT_READ_ICON,
				-> bindPreviews()

			in AppSettings.DOCK_LOOK_STYLE_KEYS -> bindPreviews()
		}
	}

	private fun bindPreviews() {
		val look = NavBarLook.from(settings)
		findPreference<NavBarPreviewPreference>(KEY_PREVIEW)?.let {
			it.style = settings.dockStyle
			it.look = look
		}
		findPreference<DockStylePreference>(AppSettings.KEY_DOCK_STYLE)?.let {
			it.look = look
			it.showEffectiveValue(settings.dockStyle)
		}
		// Settings never changed show what the dock really uses, not the XML default: the Floating style keeps the gap
		// and the height of Clio's former floating bar until others are chosen.
		val appearance = look.appearance(settings.dockStyle)
		findPreference<SliderPreference>(AppSettings.KEY_NAV_SPACING)?.showUnsetValue(appearance.bottomGapDp)
		findPreference<SliderPreference>(AppSettings.KEY_NAV_HEIGHT)?.showUnsetValue(appearance.effectiveHeightDp(resources))
		findPreference<SliderPreference>(AppSettings.KEY_NAV_SIDE_SPACING)?.showUnsetValue(
			if (appearance.isFullWidth) FULL_WIDTH_SIDE_GAP_DP else AppSettings.NAV_SIDE_SPACING_DEFAULT,
		)
	}

	private fun bindNavSummary() {
		findPreference<Preference>(AppSettings.KEY_NAV_MAIN)?.summary = settings.mainNavItems.joinToString {
			getString(it.title)
		}
	}

	/** Shows the options of the chosen style only: Futon's on Futon's styles, Clio's on the Floating style. */
	private fun bindStyleOptions() {
		val style = settings.dockStyle
		val isClio = style in DockAppearance.CLIO_STYLES
		for (key in CLIO_KEYS) {
			findPreference<Preference>(key)?.isVisible = isClio
		}
		for (key in COMPACT_KEYS) {
			findPreference<Preference>(key)?.isVisible = style == DockStyle.COMPACT
		}
		findPreference<Preference>(AppSettings.KEY_MINIMAL_THEME)?.isVisible = style in DockAppearance.COMPACT_STYLES
		// The Compact style shows icons only.
		findPreference<Preference>(AppSettings.KEY_NAV_LABEL_MODE)?.isVisible = style != DockStyle.COMPACT
		bindLabelModes(isClio)
		bindPreviews()
	}

	/** The label beside the icon is Clio's: on Futon's styles it shows as the selected label below the icon. */
	private fun bindLabelModes(isClio: Boolean) {
		val pref = findPreference<ListPreference>(AppSettings.KEY_NAV_LABEL_MODE) ?: return
		val names = resources.getStringArray(R.array.nav_label_modes)
		val modes = NavLabelMode.entries.filter { isClio || it != NavLabelMode.SELECTED_BESIDE }
		pref.entries = modes.map { names[it.ordinal] }.toTypedArray()
		pref.entryValues = modes.map { it.name }.toTypedArray()
		pref.summaryProvider = Preference.SummaryProvider<ListPreference> {
			names[DockAppearance.from(settings).labelMode.ordinal]
		}
	}

	/** Keeps the dock settings of the chosen style, see [AppSettings.dockLookKey]. */
	private val styleStore = object : PreferenceDataStore(), SliderPreference.ValueAwareDataStore {

		override fun getInt(key: String, defValue: Int): Int = settings.getDockLookInt(key, defValue)

		override fun putInt(key: String, value: Int) = settings.setDockLookInt(key, value)

		override fun contains(key: String): Boolean = settings.isDockLookSet(key)
	}

	private companion object {

		const val KEY_PREVIEW = "nav_bar_preview"

		/** Futon's Beside style kept 16 dp from the sides. */
		const val FULL_WIDTH_SIDE_GAP_DP = 16

		/** Clio's own options, shown with the Floating style only. */
		val CLIO_KEYS = arrayOf(
			AppSettings.KEY_DOCK_FULL_WIDTH,
			AppSettings.KEY_DOCK_BESIDE_RIGHT,
			AppSettings.KEY_MAIN_FAB_ROUND,
			"nav_bar_look",
		)

		/** The Compact style's own settings of its Continue button. */
		val COMPACT_KEYS = arrayOf(
			AppSettings.KEY_COMPACT_CONTINUE_RIGHT,
			AppSettings.KEY_COMPACT_CONTINUE_COVER,
			AppSettings.KEY_COMPACT_READ_ICON,
		)
	}
}
