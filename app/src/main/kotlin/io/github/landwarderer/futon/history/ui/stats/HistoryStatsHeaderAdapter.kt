package io.github.landwarderer.futon.history.ui.stats

import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

/** One row holding the statistics card, placed before a History view's own rows; empty while the card is off. */
class HistoryStatsHeaderAdapter(
	private val onClick: () -> Unit,
) : RecyclerView.Adapter<HistoryStatsHeaderAdapter.Holder>() {

	var model: HistoryStatsCardModel? = null
		set(value) {
			val had = field != null
			field = value
			when {
				had && value == null -> notifyItemRemoved(0)
				!had && value != null -> notifyItemInserted(0)
				value != null -> notifyItemChanged(0)
			}
		}

	init {
		setHasStableIds(true)
	}

	override fun getItemId(position: Int): Long = HEADER_ID

	override fun getItemCount(): Int = if (model == null) 0 else 1

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
		val card = HistoryStatsCardView(parent.context)
		card.layoutParams = RecyclerView.LayoutParams(
			ViewGroup.LayoutParams.MATCH_PARENT,
			ViewGroup.LayoutParams.WRAP_CONTENT,
		).apply {
			bottomMargin = (10 * parent.resources.displayMetrics.density).toInt()
		}
		card.setOnClickListener { onClick() }
		return Holder(card)
	}

	override fun onBindViewHolder(holder: Holder, position: Int) {
		model?.let(holder.card::bind)
	}

	class Holder(val card: HistoryStatsCardView) : RecyclerView.ViewHolder(card)

	private companion object {

		const val HEADER_ID = Long.MIN_VALUE
	}
}
