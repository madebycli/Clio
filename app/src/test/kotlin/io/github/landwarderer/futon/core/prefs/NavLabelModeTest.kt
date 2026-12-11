package io.github.landwarderer.futon.core.prefs

import android.content.Context
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock

class NavLabelModeTest {

	@Test
	fun withoutAStoredChoiceTheLegacySwitchDecides() {
		assertEquals(NavLabelMode.ALL, NavLabelMode.read(stored = null, legacyLabels = true))
		assertEquals(NavLabelMode.NONE, NavLabelMode.read(stored = null, legacyLabels = false))
	}

	@Test
	fun aStoredChoiceWinsOverTheLegacySwitch() {
		assertEquals(NavLabelMode.SELECTED, NavLabelMode.read(stored = "SELECTED", legacyLabels = false))
		assertEquals(NavLabelMode.NONE, NavLabelMode.read(stored = "NONE", legacyLabels = true))
		assertEquals(NavLabelMode.SELECTED_BESIDE, NavLabelMode.read(stored = "SELECTED_BESIDE", legacyLabels = true))
	}

	@Test
	fun anUnknownStoredValueFallsBackToTheLegacySwitch() {
		assertEquals(NavLabelMode.ALL, NavLabelMode.read(stored = "SOMETHING_NEW", legacyLabels = true))
	}

	@Test
	fun migrationWritesTheLegacyValueOnceAndKeepsTheSwitch() {
		val prefs = InMemoryPreferences()
		prefs.edit().putBoolean(AppSettings.KEY_NAV_LABELS, true).commit()
		val settings = AppSettings(mock(Context::class.java), prefs)

		settings.migrateNavLabelMode()

		assertEquals("ALL", prefs.getString(AppSettings.KEY_NAV_LABEL_MODE, null))
		assertTrue(prefs.getBoolean(AppSettings.KEY_NAV_LABELS, false))
		assertEquals(NavLabelMode.ALL, settings.navLabelMode)
	}

	@Test
	fun migrationOfAFreshInstallKeepsTheBarWithoutLabels() {
		val prefs = InMemoryPreferences()
		val settings = AppSettings(mock(Context::class.java), prefs)

		settings.migrateNavLabelMode()

		assertEquals("NONE", prefs.getString(AppSettings.KEY_NAV_LABEL_MODE, null))
		assertEquals(NavLabelMode.NONE, settings.navLabelMode)
	}

	@Test
	fun migrationKeepsAnExistingChoice() {
		val prefs = InMemoryPreferences()
		prefs.edit()
			.putBoolean(AppSettings.KEY_NAV_LABELS, true)
			.putString(AppSettings.KEY_NAV_LABEL_MODE, "SELECTED")
			.commit()
		val settings = AppSettings(mock(Context::class.java), prefs)

		settings.migrateNavLabelMode()

		assertEquals(NavLabelMode.SELECTED, settings.navLabelMode)
	}

	@Test
	fun theLegacySwitchFollowsTheChoiceForADowngrade() {
		val prefs = InMemoryPreferences()
		val settings = AppSettings(mock(Context::class.java), prefs)
		prefs.edit().putString(AppSettings.KEY_NAV_LABEL_MODE, "SELECTED").commit()

		settings.syncLegacyNavLabels()
		assertTrue(prefs.getBoolean(AppSettings.KEY_NAV_LABELS, false))

		prefs.edit().putString(AppSettings.KEY_NAV_LABEL_MODE, "NONE").commit()
		settings.syncLegacyNavLabels()
		assertFalse(prefs.getBoolean(AppSettings.KEY_NAV_LABELS, true))
	}

	@Test
	fun formerFloatingBarBecomesFloatingStyle() {
		val prefs = InMemoryPreferences()
		val settings = AppSettings(mock(Context::class.java), prefs)
		// Clio's own style is the default.
		assertEquals(DockStyle.FLOATING, settings.dockStyle)
		prefs.edit().putBoolean("nav_floating", true).putInt("nav_floating_height", 60).commit()
		assertEquals(DockStyle.FLOATING, settings.dockStyle)
		assertEquals(64, settings.navHeight())
		// A style picked later wins, and the former height then no longer applies.
		prefs.edit().putString(AppSettings.KEY_DOCK_STYLE, DockStyle.MERGED.name).commit()
		assertEquals(DockStyle.MERGED, settings.dockStyle)
		assertEquals(null, settings.navHeight())
	}

	@Test
	fun dockValuesStayInTheirRange() {
		val prefs = InMemoryPreferences()
		val settings = AppSettings(mock(Context::class.java), prefs)
		assertEquals(null, settings.navHeight())
		assertEquals(null, settings.navCornerRadius())
		assertEquals(null, settings.navSpacing())
		settings.setDockLookInt(AppSettings.KEY_NAV_HEIGHT, 500)
		settings.setDockLookInt(AppSettings.KEY_NAV_CORNER_RADIUS, -3)
		settings.setDockLookInt(AppSettings.KEY_NAV_SPACING, 99)
		assertEquals(96, settings.navHeight())
		assertEquals(0, settings.navCornerRadius())
		assertEquals(32, settings.navSpacing())
	}

	/** Bug of the 11.0 preview: what was set for one style moved and reshaped the others. */
	@Test
	fun eachStyleKeepsItsOwnSizeShapeGapAndOpacity() {
		val prefs = InMemoryPreferences()
		val settings = AppSettings(mock(Context::class.java), prefs)
		prefs.edit().putString(AppSettings.KEY_DOCK_STYLE, DockStyle.FLOATING.name).commit()
		settings.setDockLookInt(AppSettings.KEY_NAV_HEIGHT, 72)
		settings.setDockLookInt(AppSettings.KEY_NAV_SPACING, 24)
		settings.setDockLookInt(AppSettings.KEY_NAV_CORNER_RADIUS, 12)
		settings.setDockLookInt(AppSettings.KEY_NAV_OPACITY, 60)
		for (other in DockStyle.entries - DockStyle.FLOATING) {
			assertEquals("$other", null, settings.navHeight(other))
			assertEquals("$other", null, settings.navSpacing(other))
			assertEquals("$other", null, settings.navCornerRadius(other))
			assertEquals("$other", 100, settings.navOpacity(other))
		}
		assertEquals(72, settings.navHeight(DockStyle.FLOATING))
		assertEquals(24, settings.navSpacing(DockStyle.FLOATING))
		assertEquals(12, settings.navCornerRadius(DockStyle.FLOATING))
		assertEquals(60, settings.navOpacity(DockStyle.FLOATING))
	}

	/** Clio 11.1 offers four styles: Futon's Beside became the Floating style over the full width, its look kept. */
	@Test
	fun theBesideStyleBecomesTheFloatingStyleOverTheFullWidth() {
		val prefs = InMemoryPreferences()
		val settings = AppSettings(mock(Context::class.java), prefs)
		prefs.edit().putString(AppSettings.KEY_DOCK_STYLE, DockStyle.BESIDE.name).commit()
		settings.setDockLookInt(AppSettings.KEY_NAV_SPACING, 20, DockStyle.BESIDE)
		assertEquals(DockStyle.FLOATING, settings.dockStyle)
		settings.migrateBesideToFloating()
		assertEquals(DockStyle.FLOATING.name, prefs.getString(AppSettings.KEY_DOCK_STYLE, null))
		assertTrue(settings.isDockFullWidth)
		// Beside had Continue on the left.
		assertFalse(settings.isDockBesideRight)
		assertEquals(20, settings.navSpacing(DockStyle.FLOATING))
	}

	@Test
	fun clioOptionsOnlyReachTheFloatingStyle() {
		val prefs = InMemoryPreferences()
		val settings = AppSettings(mock(Context::class.java), prefs)
		prefs.edit()
			.putString(AppSettings.KEY_NAV_LABEL_MODE, NavLabelMode.SELECTED_BESIDE.name)
			.putBoolean(AppSettings.KEY_MAIN_FAB_ROUND, true)
			.putBoolean(AppSettings.KEY_NAV_ACCENT, true)
			.commit()
		for (style in DockStyle.SELECTABLE) {
			settings.setDockLookInt(AppSettings.KEY_NAV_HEIGHT, 72, style)
			val look = io.github.landwarderer.futon.core.ui.widgets.DockAppearance.from(settings, style)
			if (style == DockStyle.FLOATING) {
				assertEquals(NavLabelMode.SELECTED_BESIDE, look.labelMode)
				assertTrue(look.isContinueCover)
				assertEquals(72, look.heightDp)
			} else {
				// The Compact style shows icons only.
				val labels = if (style == DockStyle.COMPACT) NavLabelMode.NONE else NavLabelMode.SELECTED
				assertEquals("$style", labels, look.labelMode)
				assertFalse("$style", look.isContinueCover)
				assertFalse("$style", look.isAccentColored)
				assertEquals("$style", null, look.heightDp)
			}
		}
	}

	@Test
	fun theCompactContinueButtonHasItsOwnSettings() {
		val prefs = InMemoryPreferences()
		val settings = AppSettings(mock(Context::class.java), prefs)
		// Unset: on the left with the play icon and no cover, as before, although the Floating style defaults right.
		var look = io.github.landwarderer.futon.core.ui.widgets.DockAppearance.from(settings, DockStyle.COMPACT)
		assertFalse(look.isBesideOnRight)
		assertFalse(look.isContinueCover)
		assertFalse(look.isReadIcon)
		// The Floating style's settings do not reach it.
		prefs.edit()
			.putBoolean(AppSettings.KEY_DOCK_BESIDE_RIGHT, true)
			.putBoolean(AppSettings.KEY_MAIN_FAB_ROUND, true)
			.commit()
		look = io.github.landwarderer.futon.core.ui.widgets.DockAppearance.from(settings, DockStyle.COMPACT)
		assertFalse(look.isBesideOnRight)
		assertFalse(look.isContinueCover)
		// Its own do, and they leave the Floating style alone.
		prefs.edit()
			.putBoolean(AppSettings.KEY_DOCK_BESIDE_RIGHT, false)
			.putBoolean(AppSettings.KEY_MAIN_FAB_ROUND, false)
			.putBoolean(AppSettings.KEY_COMPACT_CONTINUE_RIGHT, true)
			.putBoolean(AppSettings.KEY_COMPACT_CONTINUE_COVER, true)
			.putBoolean(AppSettings.KEY_COMPACT_READ_ICON, true)
			.commit()
		look = io.github.landwarderer.futon.core.ui.widgets.DockAppearance.from(settings, DockStyle.COMPACT)
		assertTrue(look.isBesideOnRight)
		assertTrue(look.isContinueCover)
		assertTrue(look.isReadIcon)
		assertEquals(NavLabelMode.NONE, look.labelMode)
		val floating = io.github.landwarderer.futon.core.ui.widgets.DockAppearance.from(settings, DockStyle.FLOATING)
		assertFalse(floating.isBesideOnRight)
		assertFalse(floating.isContinueCover)
	}

	@Test
	fun theSharedValuesOfClio11MoveToTheStyleInUse() {
		val prefs = InMemoryPreferences()
		val settings = AppSettings(mock(Context::class.java), prefs)
		prefs.edit()
			.putString(AppSettings.KEY_DOCK_STYLE, DockStyle.TUFTED.name)
			.putInt(AppSettings.KEY_NAV_HEIGHT, 64)
			.putInt(AppSettings.KEY_NAV_SPACING, 20)
			.commit()
		settings.migrateDockLookPerStyle()
		assertEquals(64, settings.navHeight(DockStyle.TUFTED))
		assertEquals(20, settings.navSpacing(DockStyle.TUFTED))
		assertEquals(null, settings.navHeight(DockStyle.MERGED))
		assertFalse(prefs.contains(AppSettings.KEY_NAV_HEIGHT))
		assertFalse(prefs.contains(AppSettings.KEY_NAV_SPACING))
	}
}

class NavBarSettingsTest {

	@Test
	fun theDockedHeightIsUnsetUntilItIsChosen() {
		val prefs = InMemoryPreferences()
		val settings = AppSettings(mock(Context::class.java), prefs)
		assertEquals(null, settings.navHeight())
		settings.setDockLookInt(AppSettings.KEY_NAV_HEIGHT, 64)
		assertEquals(64, settings.navHeight())
		settings.setDockLookInt(AppSettings.KEY_NAV_HEIGHT, 10)
		assertEquals(AppSettings.NAV_HEIGHT_MIN, settings.navHeight())
	}

	@Test
	fun opacityAndAccentHaveTheOldLookByDefault() {
		val prefs = InMemoryPreferences()
		val settings = AppSettings(mock(Context::class.java), prefs)
		assertEquals(100, settings.navOpacity())
		assertFalse(settings.isNavAccentColored)
		settings.setDockLookInt(AppSettings.KEY_NAV_OPACITY, 5)
		assertEquals(AppSettings.NAV_OPACITY_MIN, settings.navOpacity())
	}
}

/** A plain map behind the SharedPreferences interface, enough for the settings that are read and written here. */
internal class InMemoryPreferences : SharedPreferences {

	private val values = HashMap<String, Any?>()

	override fun getAll(): Map<String, *> = values.toMap()
	override fun getString(key: String, defValue: String?) = values[key] as? String ?: defValue
	@Suppress("UNCHECKED_CAST")
	override fun getStringSet(key: String, defValues: Set<String>?) = values[key] as? Set<String> ?: defValues
	override fun getInt(key: String, defValue: Int) = values[key] as? Int ?: defValue
	override fun getLong(key: String, defValue: Long) = values[key] as? Long ?: defValue
	override fun getFloat(key: String, defValue: Float) = values[key] as? Float ?: defValue
	override fun getBoolean(key: String, defValue: Boolean) = values[key] as? Boolean ?: defValue
	override fun contains(key: String) = values.containsKey(key)
	override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
	override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

	override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
		private val pending = HashMap<String, Any?>()
		private val removed = HashSet<String>()
		private var clear = false
		override fun putString(key: String, value: String?) = apply { pending[key] = value }
		override fun putStringSet(key: String, values: Set<String>?) = apply { pending[key] = values }
		override fun putInt(key: String, value: Int) = apply { pending[key] = value }
		override fun putLong(key: String, value: Long) = apply { pending[key] = value }
		override fun putFloat(key: String, value: Float) = apply { pending[key] = value }
		override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
		override fun remove(key: String) = apply { removed += key }
		override fun clear() = apply { clear = true }
		override fun commit(): Boolean {
			if (clear) values.clear()
			removed.forEach { values.remove(it) }
			values.putAll(pending)
			return true
		}

		override fun apply() {
			commit()
		}
	}
}
