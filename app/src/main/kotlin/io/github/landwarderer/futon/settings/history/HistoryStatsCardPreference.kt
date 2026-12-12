package io.github.landwarderer.futon.settings.history

import android.content.Context
import android.util.AttributeSet
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.history.ui.stats.HistoryStatsCardModel
import io.github.landwarderer.futon.history.ui.stats.HistoryStatsCardView

/** The History tab's statistics card as it looks with the chosen settings, over the reading of the last 7 days. */
class HistoryStatsCardPreference @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : Preference(context, attrs) {

	var model: HistoryStatsCardModel? = null
		set(value) {
			if (field != value) {
				field = value
				notifyChanged()
			}
		}

	init {
		layoutResource = R.layout.preference_history_stats_card
		isSelectable = false
		isPersistent = false
	}

	override fun onBindViewHolder(holder: PreferenceViewHolder) {
		super.onBindViewHolder(holder)
		holder.isDividerAllowedAbove = false
		holder.isDividerAllowedBelow = false
		val card = holder.itemView.findViewById<HistoryStatsCardView>(R.id.card_stats)
		val model = model
		card.visibility = if (model == null) android.view.View.INVISIBLE else android.view.View.VISIBLE
		card.alpha = if (isEnabled) 1f else DISABLED_ALPHA
		card.isClickable = false
		model?.let(card::bind)
	}

	private companion object {

		const val DISABLED_ALPHA = 0.38f
	}
}
