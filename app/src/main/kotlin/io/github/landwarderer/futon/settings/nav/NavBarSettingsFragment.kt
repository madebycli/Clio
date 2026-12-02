package io.github.landwarderer.futon.settings.nav

import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import androidx.preference.Preference
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.prefs.DockStyle
import io.github.landwarderer.futon.core.ui.BasePreferenceFragment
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
			AppSettings.KEY_NAV_HEIGHT,
			AppSettings.KEY_NAV_CORNER_RADIUS,
			AppSettings.KEY_NAV_SPACING,
			AppSettings.KEY_NAV_OPACITY,
			AppSettings.KEY_NAV_CAPSULE,
			AppSettings.KEY_NAV_ACCENT,
				-> bindPreviews()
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
		findPreference<SliderPreference>(AppSettings.KEY_NAV_SPACING)?.showUnsetValue(look.appearance.bottomGapDp)
		findPreference<SliderPreference>(AppSettings.KEY_NAV_HEIGHT)
			?.showUnsetValue(look.appearance.effectiveHeightDp(resources))
	}

	private fun bindNavSummary() {
		findPreference<Preference>(AppSettings.KEY_NAV_MAIN)?.summary = settings.mainNavItems.joinToString {
			getString(it.title)
		}
	}

	/** The Classic bar has no smaller form. */
	private fun bindMinimalTheme() {
		val pref = findPreference<Preference>(AppSettings.KEY_MINIMAL_THEME) ?: return
		val isAvailable = settings.dockStyle.isDocked
		pref.isEnabled = isAvailable
		pref.setSummary(if (isAvailable) R.string.minimal_theme_summary else R.string.minimal_theme_unavailable)
	}

	private fun bindBesideSide() {
		val pref = findPreference<Preference>(AppSettings.KEY_DOCK_BESIDE_RIGHT) ?: return
		val isBeside = settings.dockStyle == DockStyle.BESIDE
		pref.isVisible = isBeside
	}

	/** The cover only fits the round Continue buttons of the Beside, Cushion and Floating styles. */
	private fun bindCover() {
		val pref = findPreference<Preference>(AppSettings.KEY_MAIN_FAB_ROUND) ?: return
		pref.isVisible = settings.dockStyle in ROUND_CONTINUE_STYLES
	}

	/** The Classic bar runs edge to edge, so it has no corners and no gap below it. */
	private fun bindShape() {
		val isDocked = settings.dockStyle.isDocked
		findPreference<Preference>(AppSettings.KEY_NAV_CORNER_RADIUS)?.isVisible =
			isDocked && settings.dockStyle != DockStyle.TUFTED
		findPreference<Preference>(AppSettings.KEY_NAV_SPACING)?.isVisible = isDocked
	}

	private companion object {

		val ROUND_CONTINUE_STYLES = setOf(DockStyle.BESIDE, DockStyle.TUFTED, DockStyle.FLOATING)

		const val KEY_PREVIEW = "nav_bar_preview"
	}
}
