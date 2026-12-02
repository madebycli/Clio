package io.github.landwarderer.futon.settings.nav

import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import androidx.preference.Preference
import androidx.preference.PreferenceDataStore
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.prefs.DockStyle
import io.github.landwarderer.futon.core.ui.BasePreferenceFragment
import io.github.landwarderer.futon.core.ui.widgets.DockAppearance
import io.github.landwarderer.futon.settings.utils.NewBadgePreference
import io.github.landwarderer.futon.settings.utils.SliderPreference

/** Everything about the bottom navigation bar: its style, a live preview, its tabs and how it behaves. */
@AndroidEntryPoint
class NavBarSettingsFragment :
	BasePreferenceFragment(R.string.navigation_bar),
	SharedPreferences.OnSharedPreferenceChangeListener {

	override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
		NewBadgePreference.markSeen(requireContext(), "nav_bar")
		addPreferencesFromResource(R.xml.pref_nav_bar)
		// Size, shape, gap and opacity are stored per style: the sliders read and write those of the chosen style.
		for (key in AppSettings.DOCK_LOOK_KEYS) {
			findPreference<SliderPreference>(key)?.let {
				it.preferenceDataStore = styleStore
				it.reload()
			}
		}
		bindPreviews()
		bindNavSummary()
		bindMinimalTheme()
		bindBesideSide()
		bindCover()
		bindShape()
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		settings.subscribe(this)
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
				bindPreviews()
				bindMinimalTheme()
				bindBesideSide()
				bindCover()
				bindShape()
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

			AppSettings.KEY_MAIN_FAB_ROUND -> {
				bindPreviews()
				bindCover()
			}

			AppSettings.KEY_MINIMAL_THEME,
			AppSettings.KEY_MAIN_FAB,
			AppSettings.KEY_TRACKER_ENABLED,
			AppSettings.KEY_SUGGESTIONS,
			AppSettings.KEY_DOCK_BESIDE_RIGHT,
			AppSettings.KEY_NAV_CAPSULE,
			AppSettings.KEY_NAV_ACCENT,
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
		// Settings never changed show what the dock really uses, not the XML default: each style has its own height,
		// and the Floating style keeps the larger gap and the height of Clio's former floating bar until another one
		// is chosen. A dock without labels and without a chosen height follows its icons; the default shows then.
		val appearance = look.appearance(settings.dockStyle)
		findPreference<SliderPreference>(AppSettings.KEY_NAV_SPACING)?.showUnsetValue(appearance.bottomGapDp)
		findPreference<SliderPreference>(AppSettings.KEY_NAV_HEIGHT)?.showUnsetValue(appearance.effectiveHeightDp(resources))
	}

	private fun bindNavSummary() {
		findPreference<Preference>(AppSettings.KEY_NAV_MAIN)?.summary = settings.mainNavItems.joinToString {
			getString(it.title)
		}
	}

	/** Only Futon's dock styles have the smaller, icons-only form. */
	private fun bindMinimalTheme() {
		findPreference<Preference>(AppSettings.KEY_MINIMAL_THEME)?.isVisible =
			settings.dockStyle in DockAppearance.COMPACT_STYLES
	}

	/** The side of the Continue button belongs to the Beside style only. */
	private fun bindBesideSide() {
		findPreference<Preference>(AppSettings.KEY_DOCK_BESIDE_RIGHT)?.isVisible = settings.dockStyle == DockStyle.BESIDE
	}

	/** The cover only fits the round Continue buttons of the Beside, Cushion and Floating styles. */
	private fun bindCover() {
		findPreference<Preference>(AppSettings.KEY_MAIN_FAB_ROUND)?.isVisible =
			settings.dockStyle in DockAppearance.COVER_STYLES
	}

	/** The cushion keeps its round ends; the Classic bar runs edge to edge, without corners and without a gap below. */
	private fun bindShape() {
		findPreference<Preference>(AppSettings.KEY_NAV_CORNER_RADIUS)?.isVisible =
			settings.dockStyle in DockAppearance.CORNER_STYLES
		findPreference<Preference>(AppSettings.KEY_NAV_SPACING)?.isVisible = settings.dockStyle.isDocked
	}

	/** Keeps the dock settings of the chosen style, see [AppSettings.dockLookKey]. */
	private val styleStore = object : PreferenceDataStore(), SliderPreference.ValueAwareDataStore {

		override fun getInt(key: String, defValue: Int): Int = settings.getDockLookInt(key, defValue)

		override fun putInt(key: String, value: Int) = settings.setDockLookInt(key, value)

		override fun contains(key: String): Boolean = settings.isDockLookSet(key)
	}

	private companion object {

		const val KEY_PREVIEW = "nav_bar_preview"
	}
}
