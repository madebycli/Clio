package io.github.landwarderer.futon.settings.nav

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.prefs.ContinueScreens
import io.github.landwarderer.futon.core.prefs.DockStyle
import io.github.landwarderer.futon.core.prefs.NavItem
import io.github.landwarderer.futon.core.ui.widgets.DockAppearance
import io.github.landwarderer.futon.databinding.ItemDockStyleBinding
import org.koitharu.kotatsu.parsers.model.Manga

private const val STYLES_PER_ROW = 2

/** The settings the navigation bar previews are drawn with. Each style card swaps in its own style. */
data class NavBarLook(
	val tabs: List<NavItem>,
	val isContinueEnabled: Boolean,
	val continueScreens: ContinueScreens = ContinueScreens.HISTORY,
	/** Each style as its own settings make it; a card shows its style with that style's values, not the chosen one's. */
	val appearances: Map<DockStyle, DockAppearance>,
) {

	fun appearance(style: DockStyle): DockAppearance = appearances[style] ?: DockAppearance(style = style)

	companion object {

		fun from(settings: AppSettings) = NavBarLook(
			tabs = settings.mainNavItems.filter {
				when (it) {
					NavItem.SUGGESTIONS -> settings.isSuggestionsEnabled
					NavItem.FEED -> settings.isTrackerEnabled
					else -> true
				}
			},
			isContinueEnabled = settings.isMainFabEnabled,
			continueScreens = settings.continueScreens,
			appearances = DockStyle.entries.associateWith { DockAppearance.from(settings, it) },
		)
	}
}

/** The navigation bar as it will look, at full size. */
class NavBarPreviewPreference @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : Preference(context, attrs) {

	var style: DockStyle = DockStyle.FLOATING
		set(value) {
			if (field != value) {
				field = value
				notifyChanged()
			}
		}

	/** The manga Continue opens, whose cover the preview shows when the cover is on. */
	var continueManga: Manga? = null
		set(value) {
			if (field != value) {
				field = value
				notifyChanged()
			}
		}

	var look: NavBarLook? = null
		set(value) {
			if (field != value) {
				field = value
				notifyChanged()
			}
		}

	init {
		layoutResource = R.layout.preference_nav_bar_preview
		isSelectable = false
		isPersistent = false
	}

	override fun onBindViewHolder(holder: PreferenceViewHolder) {
		super.onBindViewHolder(holder)
		holder.isDividerAllowedAbove = false
		holder.isDividerAllowedBelow = false
		val look = look ?: return
		holder.itemView.findViewById<NavBarPreviewView>(R.id.preview).run {
			// A tab of the large preview can be picked, to see where Continue shows.
			isTabSelectable = true
			bind(style, look, continueManga)
		}
		holder.itemView.findViewById<PhonePreviewView>(R.id.phone)?.isBarTouchable = true
	}
}

/** Picks the bar's style from cards that each show it. */
class DockStylePreference @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : Preference(context, attrs) {

	var value: DockStyle = DockStyle.FLOATING
		private set

	var look: NavBarLook? = null
		set(value) {
			if (field != value) {
				field = value
				notifyChanged()
			}
		}

	init {
		layoutResource = R.layout.preference_card_grid
		isSelectable = false
	}

	override fun onSetInitialValue(defaultValue: Any?) {
		val name = getPersistedString(defaultValue as? String ?: DockStyle.FLOATING.name)
		value = DockStyle.SELECTABLE.find { it.name == name } ?: DockStyle.FLOATING
	}

	/**
	 * Shows [style] as the one in use without storing it. Until a style is picked, AppSettings derives it (Clio's
	 * former floating bar becomes the Floating style), which the stored default here cannot know.
	 */
	fun showEffectiveValue(style: DockStyle) {
		if (value != style) {
			value = style
			notifyChanged()
		}
	}

	override fun onBindViewHolder(holder: PreferenceViewHolder) {
		super.onBindViewHolder(holder)
		holder.isDividerAllowedAbove = false
		val grid = holder.itemView as LinearLayout
		grid.removeAllViews()
		val inflater = LayoutInflater.from(grid.context)
		for (row in DockStyle.SELECTABLE.chunked(STYLES_PER_ROW)) {
			val line = LinearLayout(grid.context)
			for (style in row) {
				val item = ItemDockStyleBinding.inflate(inflater, line, false)
				item.textViewTitle.setText(style.titleResId)
				item.textViewSummary.setText(style.summaryResId)
				item.card.isChecked = style == value
				item.card.strokeWidth = if (style == value) {
					grid.resources.getDimensionPixelSize(com.google.android.material.R.dimen.m3_comp_outlined_card_outline_width) * 2
				} else {
					0
				}
				item.card.setOnClickListener { select(style) }
				look?.let { item.preview.bind(style, it) }
				line.addView(item.root)
			}
			grid.addView(line)
		}
	}

	private fun select(style: DockStyle) {
		if (style == value || !callChangeListener(style.name)) {
			return
		}
		value = style
		persistString(style.name)
		notifyChanged()
	}
}
