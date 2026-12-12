package io.github.landwarderer.futon.core.ui.widgets

import android.view.ContextThemeWrapper
import android.view.Menu
import android.view.View
import android.view.View.MeasureSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.navigation.NavigationBarView
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.prefs.DockStyle
import io.github.landwarderer.futon.core.prefs.NavItem
import io.github.landwarderer.futon.core.prefs.NavLabelMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The dock as the main screen builds it. Clio 10.7 crashed on every start: the constructor of NavigationBarView calls
 * methods the dock overrides before the dock's own fields exist.
 */
@RunWith(AndroidJUnit4::class)
class SlidingBottomNavigationViewTest {

	private val instrumentation = InstrumentationRegistry.getInstrumentation()
	private val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_Futon)

	@Test
	fun buildsInEveryStyleLabelModeAndSize() = onMainThread {
		for (style in DockStyle.entries) {
			for (labelMode in NavLabelMode.entries) {
				for (isCompact in listOf(false, true)) {
					val dock = createDock(DockAppearance(style = style, labelMode = labelMode, isCompact = isCompact))
					layOut(dock)
					val expected = when {
						isCompact && style in DockAppearance.COMPACT_STYLES -> NavigationBarView.LABEL_VISIBILITY_UNLABELED
						labelMode == NavLabelMode.NONE -> NavigationBarView.LABEL_VISIBILITY_UNLABELED
						// The dock draws the label beside the icon itself; Material shows none.
						labelMode == NavLabelMode.SELECTED_BESIDE -> NavigationBarView.LABEL_VISIBILITY_UNLABELED
						labelMode == NavLabelMode.ALL -> NavigationBarView.LABEL_VISIBILITY_LABELED
						else -> NavigationBarView.LABEL_VISIBILITY_SELECTED
					}
					assertEquals("$style, $labelMode, compact=$isCompact", expected, dock.labelVisibilityMode)
					assertTrue("$style, $labelMode, compact=$isCompact", dock.measuredHeight > 0)
				}
			}
		}
	}

	/** The styles with a round Continue button beside the capsule, full width and centred (compact, Floating). */
	@Test
	fun continueButtonNeverOverlapsTheCapsule() {
		for (style in listOf(DockStyle.BESIDE, DockStyle.COMPACT, DockStyle.FLOATING)) {
			for (isCompact in listOf(false, true)) {
				for (direction in listOf(View.LAYOUT_DIRECTION_LTR, View.LAYOUT_DIRECTION_RTL)) {
					for (isOnRight in listOf(false, true)) {
						assertContinueBesideCapsule(
							DockAppearance(style = style, isCompact = isCompact, isBesideOnRight = isOnRight),
							direction,
						)
					}
				}
			}
		}
	}

	/**
	 * 11.0 preview: the Floating style guessed 72 dp per tab, so with Continue the bar ran into the left edge and the
	 * button into the right one. Bar and button stay on screen and are centred together, with every label mode.
	 */
	@Test
	fun floatingBarAndContinueAreCentredOnScreen() {
		for (labelMode in NavLabelMode.entries) for (isOnRight in listOf(true, false)) {
			lateinit var dock: SlidingBottomNavigationView
			onMainThread {
				dock = createDock(DockAppearance(style = DockStyle.FLOATING, labelMode = labelMode, isBesideOnRight = isOnRight))
				dock.setContinueVisible(true)
			}
			waitUntil("Continue button shown") { dock.continueButton.alpha == 1f }
			onMainThread {
				layOut(dock)
				val menu = dock.getChildAt(0)
				val button = dock.continueButton
				val case = "$labelMode, right=$isOnRight: capsule ${menu.left}..${menu.right}, " +
					"button ${button.left}..${button.right}, dock ${dock.width}"
				val start = minOf(menu.left, button.left)
				val end = maxOf(menu.right, button.right)
				assertTrue(case, start > 0 && end < dock.width)
				assertTrue(case, if (isOnRight) button.left >= menu.right else button.right <= menu.left)
				assertTrue(case, kotlin.math.abs(start - (dock.width - end)) <= 2)
			}
		}
	}

	/**
	 * With the selected label beside its icon, the Floating bar keeps its length whichever tab is selected: the items
	 * move inside it, the bar itself does not grow or shrink.
	 */
	@Test
	fun theFloatingBarKeepsItsLengthWhenTheSelectionMoves() = onMainThread {
		val dock = createDock(DockAppearance(style = DockStyle.FLOATING, labelMode = NavLabelMode.SELECTED_BESIDE))
		val widths = HashSet<Int>()
		for (i in 0 until dock.menu.size()) {
			dock.selectedItemId = dock.menu.getItem(i).itemId
			layOut(dock)
			val menu = dock.getChildAt(0)
			widths += menu.width
		}
		assertEquals("bar widths $widths", 1, widths.size)
	}

	/** Compact (Futon 10.0's Beside): Continue is as tall as the bar, and the bar takes its room when it leaves. */
	@Test
	fun theCompactBarTakesTheRoomOfContinue() {
		lateinit var dock: SlidingBottomNavigationView
		val slim = (56 * context.resources.displayMetrics.density).toInt()
		onMainThread {
			dock = createDock(DockAppearance(style = DockStyle.COMPACT, labelMode = NavLabelMode.NONE))
			dock.setContinueVisible(true)
		}
		waitUntil("Continue button shown") { dock.continueButton.alpha == 1f }
		var withButton = 0
		onMainThread {
			layOut(dock)
			val menu = dock.getChildAt(0)
			assertEquals(slim, menu.height)
			assertEquals(slim, dock.continueButton.height)
			assertEquals(slim, dock.continueButton.width)
			withButton = menu.width
			dock.setContinueVisible(false)
		}
		waitUntil("Continue button hidden") { dock.continueButton.visibility != View.VISIBLE }
		onMainThread {
			layOut(dock)
			val menu = dock.getChildAt(0)
			assertTrue("${menu.width} > $withButton", menu.width > withButton)
		}
	}

	/** 11.0 preview: Material's horizontal items cut the label beside the icon and made the bar taller. */
	@Test
	fun theLabelBesideTheIconKeepsTheBarsHeight() = onMainThread {
		for (style in DockStyle.entries) {
			// Only Clio's Floating style offers the label beside the icon; the dock draws it on every style alike.
			val plain = createDock(DockAppearance(style = style, labelMode = NavLabelMode.NONE))
			val beside = createDock(DockAppearance(style = style, labelMode = NavLabelMode.SELECTED_BESIDE))
			layOut(plain)
			layOut(beside)
			assertEquals("$style", plain.measuredHeight, beside.measuredHeight)
			if (style == DockStyle.FLOATING) {
				// Only the Floating style offers it: the selected item makes room for its icon and its label.
				val selected = (beside.getChildAt(0) as android.view.ViewGroup).getChildAt(0)
				assertTrue("$style: ${selected.width}", selected.width > 48 * context.resources.displayMetrics.density)
			}
		}
	}

	private fun assertContinueBesideCapsule(appearance: DockAppearance, direction: Int) {
		lateinit var dock: SlidingBottomNavigationView
		onMainThread {
			dock = createDock(appearance)
			dock.layoutDirection = direction
			dock.setContinueVisible(true)
		}
		waitUntil("Continue button shown") { dock.continueButton.alpha == 1f }
		onMainThread {
			layOut(dock)
			val menu = dock.getChildAt(0)
			val button = dock.continueButton
			val case = "$appearance, direction=$direction: " +
				"button ${button.left}..${button.right}, capsule ${menu.left}..${menu.right}, dock ${dock.width}"
			assertTrue(case, button.width > 0)
			assertTrue(case, button.left >= 0 && button.right <= dock.width)
			assertTrue(case, button.right <= menu.left || button.left >= menu.right)
		}
	}

	private fun createDock(appearance: DockAppearance): SlidingBottomNavigationView {
		val dock = SlidingBottomNavigationView(context)
		for (item in NavItem.entries.take(dock.maxItemCount)) {
			dock.menu.add(Menu.NONE, item.id, Menu.NONE, item.title).setIcon(item.icon)
		}
		dock.appearance = appearance
		return dock
	}

	private fun layOut(dock: View) {
		dock.measure(
			MeasureSpec.makeMeasureSpec(WIDTH_PX, MeasureSpec.EXACTLY),
			MeasureSpec.makeMeasureSpec(HEIGHT_PX, MeasureSpec.AT_MOST),
		)
		dock.layout(0, 0, dock.measuredWidth, dock.measuredHeight)
	}

	private fun waitUntil(what: String, condition: () -> Boolean) {
		val deadline = System.currentTimeMillis() + TIMEOUT_MS
		while (System.currentTimeMillis() < deadline) {
			var isMet = false
			instrumentation.runOnMainSync { isMet = condition() }
			if (isMet) {
				return
			}
			Thread.sleep(POLL_MS)
		}
		throw AssertionError("Timed out waiting for: $what")
	}

	private fun onMainThread(block: () -> Unit) {
		var error: Throwable? = null
		instrumentation.runOnMainSync {
			try {
				block()
			} catch (e: Throwable) {
				error = e
			}
		}
		error?.let { throw it }
	}

	private companion object {

		const val WIDTH_PX = 1080
		const val HEIGHT_PX = 600
		const val TIMEOUT_MS = 3_000L
		const val POLL_MS = 50L
	}
}
