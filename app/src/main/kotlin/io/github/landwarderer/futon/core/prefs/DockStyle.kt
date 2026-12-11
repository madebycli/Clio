package io.github.landwarderer.futon.core.prefs

import androidx.annotation.Keep
import androidx.annotation.StringRes
import io.github.landwarderer.futon.R

/** How the bottom navigation bar looks, and where its Continue button lives. */
@Keep
enum class DockStyle(
	@StringRes val titleResId: Int,
	@StringRes val summaryResId: Int,
) {
	/** The dock is a stitched cushion, and Continue is a round button rising out of its middle. */
	TUFTED(R.string.dock_style_tufted, R.string.dock_style_tufted_summary),

	/**
	 * Futon's Beside style: Continue is a round button beside the dock. Clio offers it as the Floating style over the
	 * full width ([DockAppearance.isFullWidth][io.github.landwarderer.futon.core.ui.widgets.DockAppearance]); this
	 * value is only read from older settings and moved there, never offered.
	 */
	BESIDE(R.string.dock_style_beside, R.string.dock_style_beside_summary),

	/** Continue joins the History item as the right half of a split pill. */
	MERGED(R.string.dock_style_merged, R.string.dock_style_merged_summary),

	/** The full-width Material bar, with Continue as a separate floating button above it. */
	CLASSIC(R.string.dock_style_classic, R.string.dock_style_classic_summary),

	/**
	 * Clio's floating bar: a bar as wide as its tabs (or the full width, as Futon's Beside style), with a hairline and a
	 * shadow, a highlight across the selected tab, and Continue as a round button as tall as the bar beside it. Clio's
	 * own options (label beside the icon, cover, size, shape, gaps, opacity, colours) belong to this style.
	 */
	FLOATING(R.string.dock_style_floating, R.string.dock_style_floating_summary),

	/**
	 * Futon's Beside look as Futon 10.0 shipped it: a slim bar over the full width with icons only, Material's pill
	 * behind the selected icon, and Continue as a round button as tall as the bar beside it. It has no options of its
	 * own besides those of Continue. Stored under its own name, so the move of [BESIDE] to the Floating style does not
	 * touch it.
	 */
	COMPACT(R.string.dock_style_compact, R.string.dock_style_compact_summary),
	;

	/** Whether Continue is part of the floating dock, rather than a floating button of its own. */
	val isDocked: Boolean
		get() = this != CLASSIC

	companion object {

		/**
		 * The styles offered in the settings. Futon's Beside lives on as the Floating style over the full width and,
		 * with Futon's look, as the Compact style.
		 */
		val SELECTABLE: List<DockStyle> = listOf(FLOATING, COMPACT, TUFTED, MERGED, CLASSIC)
	}
}
