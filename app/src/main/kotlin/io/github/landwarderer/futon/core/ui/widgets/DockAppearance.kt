package io.github.landwarderer.futon.core.ui.widgets

import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.prefs.DockStyle
import io.github.landwarderer.futon.core.prefs.NavLabelMode

/**
 * Everything the settings decide about the navigation dock. The main screen and the previews in the settings both
 * apply it to a [SlidingBottomNavigationView], so there is one dock and one place that styles it.
 *
 * The dock and its styles come from Futon (AppFuton/Futon#142); the label modes, the size, shape, colour and
 * opacity options and the Continue button with the cover come from Clio's former floating bar.
 */
data class DockAppearance(
	val style: DockStyle = DockStyle.BESIDE,
	/** Futon's minimal dock: narrower, icons only. Not available with the Classic bar. */
	val isCompact: Boolean = false,
	val isBesideOnRight: Boolean = false,
	val labelMode: NavLabelMode = NavLabelMode.NONE,
	/** Minimum height of the bar in dp, or null for the height that follows the labels. */
	val heightDp: Int? = null,
	/** Corner radius of the floating dock in dp, or null for fully round ends. */
	val cornerRadiusDp: Int? = null,
	/** Gap between the floating dock and the bottom edge, in dp. */
	val bottomGapDp: Int = DEFAULT_BOTTOM_GAP_DP,
	/** Opacity of the bar's background, from [MIN_OPACITY] to 1. */
	val opacity: Float = 1f,
	/** The selected item sits on Material's active indicator; off only colours it. */
	val isIndicatorEnabled: Boolean = true,
	/** The selected item in the accent colour instead of the neutral selected colour. */
	val isAccentColored: Boolean = false,
	/** The Continue button shows the cover of the manga it continues, under a scrim. Round styles only. */
	val isContinueCover: Boolean = false,
) {

	companion object {

		const val DEFAULT_BOTTOM_GAP_DP = 8
		const val FLOATING_BOTTOM_GAP_DP = 16
		const val MIN_OPACITY = 0.4f

		fun from(settings: AppSettings) = DockAppearance(
			style = settings.dockStyle,
			isCompact = settings.isMinimalThemeEnabled,
			isBesideOnRight = settings.isDockBesideRight,
			labelMode = settings.navLabelMode,
			heightDp = settings.navHeight,
			cornerRadiusDp = settings.navCornerRadius,
			// The Floating style keeps the larger gap of Clio's former floating bar until another one is chosen.
			bottomGapDp = if (!settings.isNavSpacingSet && settings.dockStyle == DockStyle.FLOATING) {
				FLOATING_BOTTOM_GAP_DP
			} else {
				settings.navSpacing
			},
			opacity = settings.navOpacity / 100f,
			isIndicatorEnabled = settings.isNavCapsuleEnabled,
			isAccentColored = settings.isNavAccentColored,
			isContinueCover = settings.isMainFabRound,
		)
	}
}
