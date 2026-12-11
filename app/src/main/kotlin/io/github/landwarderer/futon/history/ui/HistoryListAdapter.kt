package io.github.landwarderer.futon.history.ui

import android.content.Context
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegate
import io.github.landwarderer.futon.core.ui.list.fastscroll.FastScroller
import io.github.landwarderer.futon.history.ui.stats.HistoryStatsCardModel
import io.github.landwarderer.futon.history.ui.stats.HistoryStatsCardView
import io.github.landwarderer.futon.list.ui.adapter.ListItemType
import io.github.landwarderer.futon.list.ui.adapter.MangaListAdapter
import io.github.landwarderer.futon.list.ui.adapter.MangaListListener
import io.github.landwarderer.futon.list.ui.model.ListModel
import io.github.landwarderer.futon.list.ui.size.ItemSizeResolver

class HistoryListAdapter(
	listener: MangaListListener,
	sizeResolver: ItemSizeResolver,
	onStatsClick: () -> Unit,
) : MangaListAdapter(listener, sizeResolver), FastScroller.SectionIndexer {

	init {
		addDelegate(ListItemType.HISTORY_STATS, historyStatsCardAD(onStatsClick))
	}

	override fun getSectionText(context: Context, position: Int): CharSequence? {
		return findHeader(position)?.getText(context)
	}
}

private fun historyStatsCardAD(
	onClick: () -> Unit,
) = adapterDelegate<HistoryStatsCardModel, ListModel>(
	layout = 0,
	layoutInflater = { parent, _ ->
		HistoryStatsCardView(parent.context).apply {
			val spacing = (4 * parent.resources.displayMetrics.density).toInt()
			layoutParams = RecyclerView.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT,
			).apply { setMargins(spacing, spacing, spacing, spacing * 2) }
		}
	},
) {
	itemView.setOnClickListener { onClick() }

	bind {
		(itemView as HistoryStatsCardView).bind(item)
	}
}
