package io.github.landwarderer.futon.settings.sources.manager.active

import android.view.View
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.prefs.AppMode
import io.github.landwarderer.futon.core.ui.ReorderableListAdapter
import io.github.landwarderer.futon.databinding.ItemSourceManagerBinding
import io.github.landwarderer.futon.databinding.ItemSourceManagerEmptyBinding
import io.github.landwarderer.futon.databinding.ItemSourceManagerSectionBinding
import io.github.landwarderer.futon.databinding.ItemTipBinding
import io.github.landwarderer.futon.settings.sources.manager.SUMMARY_SEPARATOR
import io.github.landwarderer.futon.settings.sources.manager.resetRow
import io.github.landwarderer.futon.settings.sources.manager.setExpanded
import io.github.landwarderer.futon.settings.sources.manager.setIndented
import io.github.landwarderer.futon.settings.sources.manager.sourceRowSummary

interface ActiveSourcesListener {

	fun onSourceClick(row: ActiveSourceRow.Source)

	fun onSourceMenuAction(row: ActiveSourceRow.Source, actionId: Int)

	fun onGroupClick(row: ActiveSourceRow.Group)

	fun onGroupMenuAction(row: ActiveSourceRow.Group, actionId: Int)

	fun onTipClose(row: ActiveSourceRow.Tip)

	fun onAddSourcesClick()

	fun onResetFiltersClick()

	fun languageName(key: String): String

	fun isAllSourcesEnabled(): Boolean
}

class ActiveSourcesAdapter(listener: ActiveSourcesListener) : ReorderableListAdapter<ActiveSourceRow>() {

	init {
		delegatesManager
			.addDelegate(VIEW_TYPE_SOURCE, sourceDelegate(listener))
			.addDelegate(VIEW_TYPE_GROUP, groupDelegate(listener))
			.addDelegate(VIEW_TYPE_TIP, tipDelegate(listener))
			.addDelegate(VIEW_TYPE_EMPTY, emptyDelegate(listener))
			.addDelegate(VIEW_TYPE_SECTION, sectionDelegate())
	}

	companion object {

		const val VIEW_TYPE_SOURCE = 0
		const val VIEW_TYPE_GROUP = 1
		const val VIEW_TYPE_TIP = 2
		const val VIEW_TYPE_EMPTY = 3
		const val VIEW_TYPE_SECTION = 4
	}
}

private fun sourceDelegate(
	listener: ActiveSourcesListener,
) = adapterDelegateViewBinding<ActiveSourceRow.Source, ActiveSourceRow, ItemSourceManagerBinding>(
	{ inflater, parent -> ItemSourceManagerBinding.inflate(inflater, parent, false) },
) {

	binding.root.setOnClickListener { listener.onSourceClick(item) }
	binding.buttonMenu.setOnClickListener { v ->
		val row = item
		val popup = PopupMenu(v.context, v)
		popup.inflate(R.menu.popup_source_manager)
		with(popup.menu) {
			findItem(R.id.action_pin).isChecked = row.entry.isPinned
			findItem(R.id.action_pin).setTitle(if (row.entry.isPinned) R.string.unpin else R.string.pin)
			findItem(R.id.action_lift).isVisible = row.isDraggable
			findItem(R.id.action_disable).isVisible = row.isDisableAvailable
		}
		popup.setOnMenuItemClickListener { menuItem ->
			listener.onSourceMenuAction(row, menuItem.itemId)
			true
		}
		popup.show()
	}

	bind {
		val entry = item.entry
		binding.resetRow()
		binding.setIndented(item.groupKey != null)
		binding.imageViewIcon.setImageAsync(entry.source)
		binding.textViewTitle.text = entry.title
		if (entry.isPinned && item.groupKey == null) {
			binding.textViewTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_pin_small, 0, 0, 0)
		}
		binding.textViewBadge.isVisible = entry.isNsfw
		binding.textViewBadge.setText(R.string.nsfw_badge)
		binding.textViewSubtitle.text = if (item.groupKey != null) {
			// Inside a group the origin and the package are already in the group row.
			listener.languageName(entry.language)
		} else {
			sourceRowSummary(context, entry.origin, entry.contentType, listener.languageName(entry.language))
		}
		binding.buttonMenu.isVisible = true
		binding.root.contentDescription = null
	}
}

private fun groupDelegate(
	listener: ActiveSourcesListener,
) = adapterDelegateViewBinding<ActiveSourceRow.Group, ActiveSourceRow, ItemSourceManagerBinding>(
	{ inflater, parent -> ItemSourceManagerBinding.inflate(inflater, parent, false) },
) {

	val clickListener = View.OnClickListener { listener.onGroupClick(item) }
	binding.root.setOnClickListener(clickListener)
	binding.buttonExpand.setOnClickListener(clickListener)
	binding.buttonMenu.setOnClickListener { v ->
		val row = item
		val popup = PopupMenu(v.context, v)
		popup.inflate(R.menu.popup_source_manager)
		with(popup.menu) {
			findItem(R.id.action_pin).isChecked = row.isPinned
			findItem(R.id.action_pin).setTitle(if (row.isPinned) R.string.unpin else R.string.pin)
			findItem(R.id.action_lift).isVisible = row.isDraggable
			// Shortcuts and settings belong to one source; they are in the menus of the group's sources.
			findItem(R.id.action_shortcut).isVisible = false
			findItem(R.id.action_settings).isVisible = false
			findItem(R.id.action_disable).isVisible = listener.isDisableAvailable(row)
			findItem(R.id.action_disable).setTitle(R.string.disable_all_sources)
		}
		popup.setOnMenuItemClickListener { menuItem ->
			listener.onGroupMenuAction(row, menuItem.itemId)
			true
		}
		popup.show()
	}

	bind { payloads ->
		val isExpansionOnly = payloads.isNotEmpty() && payloads.all { it == ActiveSourceRow.PAYLOAD_EXPANSION }
		if (isExpansionOnly) {
			binding.setExpanded(item.isExpanded, animate = true)
			return@bind
		}
		binding.resetRow()
		val first = item.members.first()
		binding.imageViewIcon.setImageAsync(first.source)
		binding.textViewTitle.text = item.title
		if (item.isPinned) {
			binding.textViewTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_pin_small, 0, 0, 0)
		}
		binding.textViewBadge.isVisible = true
		binding.textViewBadge.text = context.resources.getQuantityString(
			R.plurals.sources_count,
			item.members.size,
			item.members.size,
		)
		val languages = item.languages.joinToString(", ") { listener.languageName(it) }
		binding.textViewSubtitle.text = listOf(
			sourceRowSummary(context, first.origin, first.contentType, null),
			languages,
		).filter { it.isNotEmpty() }.joinToString(SUMMARY_SEPARATOR)
		binding.buttonExpand.isVisible = true
		binding.setExpanded(item.isExpanded, animate = false)
		binding.buttonMenu.isVisible = true
	}
}

private fun ActiveSourcesListener.isDisableAvailable(row: ActiveSourceRow.Group): Boolean =
	!isAllSourcesEnabled() && row.members.isNotEmpty()

/** "Manga · 12" and "Novel · 3", as the sections of the Mihon tab. */
private fun sectionDelegate() =
	adapterDelegateViewBinding<ActiveSourceRow.Section, ActiveSourceRow, ItemSourceManagerSectionBinding>(
		{ inflater, parent -> ItemSourceManagerSectionBinding.inflate(inflater, parent, false) },
	) {

		bind {
			val kind = if (item.isNovel) AppMode.NOVEL else AppMode.MANGA
			binding.textViewTitle.text = context.getString(
				R.string.section_title_count,
				context.getString(kind.titleRes),
				item.count,
			)
			binding.textViewSubtitle.isVisible = false
			binding.buttonAction.isVisible = false
		}
	}

private fun tipDelegate(
	listener: ActiveSourcesListener,
) = adapterDelegateViewBinding<ActiveSourceRow.Tip, ActiveSourceRow, ItemTipBinding>(
	{ inflater, parent -> ItemTipBinding.inflate(inflater, parent, false) },
) {

	binding.buttonClose.setOnClickListener { listener.onTipClose(item) }

	bind {
		binding.imageViewIcon.setImageResource(R.drawable.ic_tap_reorder)
		binding.textView.setText(R.string.sources_reorder_tip)
	}
}

private fun emptyDelegate(
	listener: ActiveSourcesListener,
) = adapterDelegateViewBinding<ActiveSourceRow, ActiveSourceRow, ItemSourceManagerEmptyBinding>(
	{ inflater, parent -> ItemSourceManagerEmptyBinding.inflate(inflater, parent, false) },
	on = { item, _, _ -> item is ActiveSourceRow.NoSources || item is ActiveSourceRow.NothingFound },
) {

	bind {
		val isNothingFound = item is ActiveSourceRow.NothingFound
		binding.imageViewIcon.setImageResource(if (isNothingFound) R.drawable.ic_empty_common else R.drawable.ic_empty_feed)
		binding.textViewTitle.setText(if (isNothingFound) R.string.nothing_found else R.string.no_enabled_sources)
		binding.textViewText.setText(
			if (isNothingFound) R.string.sources_nothing_found_hint else R.string.no_enabled_sources_hint,
		)
		binding.buttonAction.setText(if (isNothingFound) R.string.reset_filter else R.string.add_sources)
		binding.buttonAction.setOnClickListener {
			if (isNothingFound) listener.onResetFiltersClick() else listener.onAddSourcesClick()
		}
	}
}
