package io.github.landwarderer.futon.core.prefs

import android.content.Context
import io.github.landwarderer.futon.core.ui.widgets.DockAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.mockito.Mockito.mock

class ContinueScreensTest {

	private val prefs = InMemoryPreferences()
	private val settings = AppSettings(mock(Context::class.java), prefs)

	@Test
	fun aNewInstallShowsContinueOnHistoryOnly() {
		settings.migrateContinueScreens()
		assertEquals(ContinueScreens.HISTORY, settings.continueScreens)
	}

	/** Until 11.1 the cover of the Floating style also showed Continue on every main screen. */
	@Test
	fun theCoverOnTheFloatingStyleKeepsContinueOnEveryScreen() {
		prefs.edit()
			.putString(AppSettings.KEY_DOCK_STYLE, DockStyle.FLOATING.name)
			.putBoolean(AppSettings.KEY_MAIN_FAB_ROUND, true)
			.commit()
		settings.migrateContinueScreens()
		assertEquals(ContinueScreens.ALL, settings.continueScreens)
		assertEquals(ContinueScreens.ALL.name, prefs.getString(AppSettings.KEY_CONTINUE_SCREENS, null))
	}

	/** The other styles never showed the cover, so Continue stayed on History there. */
	@Test
	fun theCoverSetForAnotherStyleKeepsContinueOnHistory() {
		for (style in DockStyle.SELECTABLE - DockStyle.FLOATING) {
			val prefs = InMemoryPreferences()
			val settings = AppSettings(mock(Context::class.java), prefs)
			prefs.edit()
				.putString(AppSettings.KEY_DOCK_STYLE, style.name)
				.putBoolean(AppSettings.KEY_MAIN_FAB_ROUND, true)
				.commit()
			settings.migrateContinueScreens()
			assertEquals("$style", ContinueScreens.HISTORY, settings.continueScreens)
		}
	}

	@Test
	fun aChosenValueIsKept() {
		prefs.edit()
			.putString(AppSettings.KEY_DOCK_STYLE, DockStyle.FLOATING.name)
			.putBoolean(AppSettings.KEY_MAIN_FAB_ROUND, true)
			.putString(AppSettings.KEY_CONTINUE_SCREENS, ContinueScreens.HISTORY.name)
			.commit()
		settings.migrateContinueScreens()
		assertEquals(ContinueScreens.HISTORY, settings.continueScreens)
		// Turning the cover off later does not move Continue.
		prefs.edit().putString(AppSettings.KEY_CONTINUE_SCREENS, ContinueScreens.ALL.name).commit()
		prefs.edit().putBoolean(AppSettings.KEY_MAIN_FAB_ROUND, false).commit()
		settings.migrateContinueScreens()
		assertEquals(ContinueScreens.ALL, settings.continueScreens)
	}

	/** Futon 10.0's Beside look: no labels, no cover, none of Clio's options, whatever is set for the others. */
	@Test
	fun theCompactStyleKeepsFutonsBesideLook() {
		prefs.edit()
			.putString(AppSettings.KEY_NAV_LABEL_MODE, NavLabelMode.ALL.name)
			.putBoolean(AppSettings.KEY_MAIN_FAB_ROUND, true)
			.putBoolean(AppSettings.KEY_NAV_ACCENT, true)
			.putBoolean(AppSettings.KEY_DOCK_FULL_WIDTH, false)
			.putBoolean(AppSettings.KEY_MINIMAL_THEME, true)
			.commit()
		settings.setDockLookInt(AppSettings.KEY_NAV_HEIGHT, 72, DockStyle.COMPACT)
		val look = DockAppearance.from(settings, DockStyle.COMPACT)
		assertEquals(NavLabelMode.NONE, look.labelMode)
		assertFalse(look.isContinueCover)
		assertFalse(look.isAccentColored)
		assertFalse(look.isCompact)
		assertFalse(look.isBesideOnRight)
		assertEquals(null, look.heightDp)
	}

	/** Compact is stored under its own name: the move of Futon's Beside style to Floating leaves it alone. */
	@Test
	fun theCompactStyleIsNotMovedToFloating() {
		prefs.edit().putString(AppSettings.KEY_DOCK_STYLE, DockStyle.COMPACT.name).commit()
		settings.migrateBesideToFloating()
		assertEquals(DockStyle.COMPACT, settings.dockStyle)
	}
}
