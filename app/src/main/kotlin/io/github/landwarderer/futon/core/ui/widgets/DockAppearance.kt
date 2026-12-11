package io.github.landwarderer.futon.core.ui.widgets

import android.content.res.Resources
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.prefs.DockStyle
import io.github.landwarderer.futon.core.prefs.NavLabelMode
import kotlin.math.roundToInt
import com.google.android.material.R as materialR

/**
 * Everything the settings decide about the navigation dock. The main screen and the previews in the settings both
 * apply it to a [SlidingBottomNavigationView], so there is one dock and one place that styles it.
 *
 * The dock and its styles come from Futon (AppFuton/Futon#142); the label modes, the size, shape, colour and
 * opacity options and the Continue button with the cover come from Clio's former floating bar.
 */
data class DockAppearance(
	val style: DockStyle = DockStyle.FLOATING,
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
	/** Gap between the Floating dock and the screen's sides in dp, or null for its own. */
	val sideGapDp: Int? = null,
	/** The Floating dock over the full width, as Futon's Beside style, instead of as wide as its tabs. */
	val isFullWidth: Boolean = false,
	/** Opacity of the bar's background, from [MIN_OPACITY] to 1. */
	val opacity: Float = 1f,
	/** The selected item sits on Material's active indicator; off only colours it. */
	val isIndicatorEnabled: Boolean = true,
	/** The selected item in the accent colour instead of the neutral selected colour. */
	val isAccentColored: Boolean = false,
	/** The Continue button shows the cover of the manga it continues, under a scrim. Round styles only. */
	val isContinueCover: Boolean = false,
	/** The Continue button shows the read icon instead of the play icon. The Floating style always does. */
	val isReadIcon: Boolean = false,
	/** A touch on the dock or its Continue button lights up (the ripple). */
	val isPressEffectEnabled: Boolean = true,
) {

	/**
	 * The dock's minimum height in dp as SlidingBottomNavigationView sets it: the chosen one, else the fixed height of
	 * the compact and Floating docks, else Material's height for a bar with labels. Null for a dock without labels and
	 * without a chosen height, which is as tall as its icons need.
	 */
	fun effectiveHeightDp(resources: Resources): Int? = when {
		heightDp != null -> heightDp
		isCompact && style.isDocked -> COMPACT_HEIGHT_DP.roundToInt()
		style == DockStyle.FLOATING -> FLOATING_HEIGHT_DP.roundToInt()
		style == DockStyle.COMPACT -> SLIM_HEIGHT_DP.roundToInt()
		labelMode == NavLabelMode.ALL || labelMode == NavLabelMode.SELECTED ->
			(resources.getDimension(materialR.dimen.m3_bottom_nav_min_height) / resources.displayMetrics.density)
				.roundToInt()

		else -> null
	}

	companion object {

		const val DEFAULT_BOTTOM_GAP_DP = 8
		const val FLOATING_BOTTOM_GAP_DP = 16
		const val MIN_OPACITY = 0.4f

		/** The styles with a smaller, icons-only form (Futon's minimal dock). */
		val COMPACT_STYLES = setOf(DockStyle.TUFTED, DockStyle.BESIDE, DockStyle.MERGED)

		/**
		 * The styles with Clio's own options: the label beside the icon, the cover in the Continue button beside the
		 * bar, its side, the full width, size, shape, gaps, opacity, highlight, accent colour and press effect. Futon's styles keep
		 * Futon's look.
		 */
		val CLIO_STYLES = setOf(DockStyle.FLOATING)

		/** The gap below the dock of [style] until another one is chosen for it. */
		fun defaultBottomGapDp(style: DockStyle) = if (style == DockStyle.FLOATING) {
			FLOATING_BOTTOM_GAP_DP
		} else {
			DEFAULT_BOTTOM_GAP_DP
		}

		/**
		 * The dock as the settings describe it. Clio's own options only reach the Floating style (see [CLIO_STYLES]);
		 * Futon's styles keep Futon's look, and a label beside the icon shows as the label below it there.
		 */
		fun from(settings: AppSettings, style: DockStyle = settings.dockStyle): DockAppearance {
			val isClio = style in CLIO_STYLES
			val labelMode = settings.navLabelMode.let {
				if (it == NavLabelMode.SELECTED_BESIDE && !isClio) NavLabelMode.SELECTED else it
			}
			if (style == DockStyle.COMPACT) {
				// Futon's Beside look: no labels and none of Clio's bar options. Continue has its own side, cover and
				// icon settings, so the Floating style's do not change it.
				return DockAppearance(
					style = style,
					isBesideOnRight = settings.isCompactContinueRight,
					labelMode = NavLabelMode.NONE,
					isContinueCover = settings.isCompactContinueCover,
					isReadIcon = settings.isCompactReadIcon,
				)
			}
			if (!isClio) {
				return DockAppearance(
					style = style,
					isCompact = settings.isMinimalThemeEnabled && style in COMPACT_STYLES,
					labelMode = labelMode,
					bottomGapDp = if (style.isDocked) DEFAULT_BOTTOM_GAP_DP else 0,
				)
			}
			return DockAppearance(
				style = style,
				isBesideOnRight = settings.isDockBesideRight,
				labelMode = labelMode,
				heightDp = settings.navHeight(style),
				cornerRadiusDp = settings.navCornerRadius(style),
				bottomGapDp = settings.navSpacing(style) ?: defaultBottomGapDp(style),
				sideGapDp = settings.navSideSpacing(style),
				isFullWidth = settings.isDockFullWidth,
				opacity = settings.navOpacity(style) / 100f,
				isIndicatorEnabled = settings.isNavCapsuleEnabled,
				isAccentColored = settings.isNavAccentColored,
				isContinueCover = settings.isMainFabRound,
				isPressEffectEnabled = settings.isNavPressEffectEnabled,
			)
		}
	}
}
