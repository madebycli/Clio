package io.github.landwarderer.futon.settings.sources.manager.kotatsu

import androidx.core.view.isVisible
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.model.getTitle
import io.github.landwarderer.futon.core.model.isNsfw
import io.github.landwarderer.futon.core.ui.BaseListAdapter
import io.github.landwarderer.futon.databinding.ItemSourceManagerBinding
import io.github.landwarderer.futon.databinding.ItemSourceManagerEmptyBinding
import io.github.landwarderer.futon.databinding.ItemSourceManagerSectionBinding
import io.github.landwarderer.futon.settings.sources.manager.resetRow
import io.github.landwarderer.futon.settings.sources.manager.setIconAction
import io.github.landwarderer.futon.settings.sources.manager.sourceRowSummary

interface KotatsuSourcesListener {

	fun onSourceClick(row: KotatsuRow.Source)

	fun onSourceAction(row: KotatsuRow.Source)

	fun onResetFiltersClick()

	fun languageName(key: String): String
}

class KotatsuSourcesAdapter(listener: KotatsuSourcesListener) : BaseListAdapter<KotatsuRow>() {

	init {
		delegatesManager
			.addDelegate(headerDelegate(listener))
			.addDelegate(sourceDelegate(listener))
			.addDelegate(emptyDelegate(listener))
	}
}

private fun headerDelegate(
	listener: KotatsuSourcesListener,
) = adapterDelegateViewBinding<KotatsuRow.LanguageHeader, KotatsuRow, ItemSourceManagerSectionBinding>(
	{ inflater, parent -> ItemSourceManagerSectionBinding.inflate(inflater, parent, false) },
) {

	bind {
		binding.textViewTitle.text = context.getString(
			R.string.section_title_count,
			listener.languageName(item.language),
			item.count,
		)
		binding.textViewSubtitle.isVisible = false
		binding.buttonAction.isVisible = false
	}
}

private fun sourceDelegate(
	listener: KotatsuSourcesListener,
) = adapterDelegateViewBinding<KotatsuRow.Source, KotatsuRow, ItemSourceManagerBinding>(
	{ inflater, parent -> ItemSourceManagerBinding.inflate(inflater, parent, false) },
) {

	binding.root.setOnClickListener { listener.onSourceClick(item) }
	binding.buttonIcon.setOnClickListener { listener.onSourceAction(item) }
	binding.switchEnabled.setOnClickListener { listener.onSourceAction(item) }

	bind {
		val entry = item.entry
		binding.resetRow()
		binding.imageViewIcon.setImageAsync(entry.source)
		binding.textViewTitle.text = entry.source.getTitle(context)
		binding.textViewBadge.isVisible = entry.source.isNsfw()
		binding.textViewBadge.setText(R.string.nsfw_badge)
		binding.textViewSubtitle.text = sourceRowSummary(
			context = context,
			origin = null,
			contentType = entry.contentType,
			languageName = listener.languageName(entry.language),
		)
		if (entry.isBroken) {
			binding.textViewError.isVisible = true
			binding.textViewError.setText(R.string.source_broken_hint)
		}
		val isInPreset = item.isInPreset
		if (isInPreset != null) {
			// Editing a preset: the switch says whether the source belongs to it.
			binding.switchEnabled.isVisible = true
			binding.switchEnabled.isChecked = isInPreset
		} else {
			binding.setIconAction(R.drawable.ic_add, R.string.add)
		}
	}
}

private fun emptyDelegate(
	listener: KotatsuSourcesListener,
) = adapterDelegateViewBinding<KotatsuRow.Empty, KotatsuRow, ItemSourceManagerEmptyBinding>(
	{ inflater, parent -> ItemSourceManagerEmptyBinding.inflate(inflater, parent, false) },
) {

	bind {
		if (item.isFiltered) {
			binding.imageViewIcon.setImageResource(R.drawable.ic_empty_common)
			binding.textViewTitle.setText(R.string.nothing_found)
			binding.textViewText.setText(R.string.sources_nothing_found_hint)
			binding.buttonAction.isVisible = true
			binding.buttonAction.setText(R.string.reset_filter)
			binding.buttonAction.setOnClickListener { listener.onResetFiltersClick() }
		} else {
			binding.imageViewIcon.setImageResource(R.drawable.ic_empty_feed)
			binding.textViewTitle.setText(R.string.all_sources_enabled)
			binding.textViewText.setText(
				if (item.isAllEnabled) R.string.all_sources_enabled_setting_hint else R.string.all_sources_enabled_hint,
			)
			binding.buttonAction.isVisible = false
		}
	}
}
