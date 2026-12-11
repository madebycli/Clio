package io.github.landwarderer.futon.settings.sources.manager.kotatsu

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.model.getTitle
import io.github.landwarderer.futon.core.model.titleResId
import io.github.landwarderer.futon.core.nav.router
import io.github.landwarderer.futon.core.ui.BaseFragment
import io.github.landwarderer.futon.core.ui.util.RecyclerViewOwner
import io.github.landwarderer.futon.core.ui.util.ReversibleActionObserver
import io.github.landwarderer.futon.core.ui.widgets.ChipsView
import io.github.landwarderer.futon.core.ui.widgets.ChipsView.ChipModel
import io.github.landwarderer.futon.core.util.ext.observe
import io.github.landwarderer.futon.core.util.ext.observeEvent
import io.github.landwarderer.futon.databinding.FragmentSourcesManagerTabBinding
import io.github.landwarderer.futon.settings.sources.manager.FilterChip
import io.github.landwarderer.futon.settings.sources.manager.SourcesManagerViewModel
import io.github.landwarderer.futon.settings.sources.manager.multiChoiceChip
import io.github.landwarderer.futon.settings.sources.manager.showMultiChoiceFilterDialog
import kotlinx.coroutines.flow.combine

/**
 * The "Kotatsu" tab: the sources built into the app that are not enabled yet, to look into and add. While a source
 * preset is edited, its switches add sources to the preset instead.
 */
@AndroidEntryPoint
class KotatsuSourcesFragment :
	BaseFragment<FragmentSourcesManagerTabBinding>(),
	KotatsuSourcesListener,
	RecyclerViewOwner,
	ChipsView.OnChipClickListener {

	private val viewModel by viewModels<KotatsuSourcesViewModel>()
	private val sharedViewModel by activityViewModels<SourcesManagerViewModel>()

	override val recyclerView: RecyclerView?
		get() = viewBinding?.recyclerView

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?) =
		FragmentSourcesManagerTabBinding.inflate(inflater, container, false)

	override fun onViewBindingCreated(binding: FragmentSourcesManagerTabBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		val adapter = KotatsuSourcesAdapter(this)
		with(binding.recyclerView) {
			setHasFixedSize(true)
			this.adapter = adapter
		}
		val basePadding = binding.recyclerView.paddingBottom
		sharedViewModel.bottomInset.observe(viewLifecycleOwner) { inset ->
			binding.recyclerView.updatePadding(bottom = basePadding + inset)
		}
		sharedViewModel.query.observe(viewLifecycleOwner) { viewModel.setQuery(it) }
		binding.chipsFilter.onChipClickListener = this
		viewModel.content.observe(viewLifecycleOwner) { rows ->
			binding.progress.visibility = if (rows == null) View.VISIBLE else View.GONE
			adapter.emit(rows)
		}
		combine(viewModel.filter, viewModel.hasNewSources, viewModel.entries) { filter, hasNew, _ -> filter to hasNew }
			.observe(viewLifecycleOwner) { (filter, hasNew) -> updateChips(filter, hasNew) }
		viewModel.activePreset.observe(viewLifecycleOwner) { updateSubtitle() }
		viewModel.onActionDone.observeEvent(viewLifecycleOwner, ReversibleActionObserver(binding.recyclerView))
	}

	override fun onResume() {
		super.onResume()
		updateSubtitle()
	}

	override fun onPause() {
		(activity as? AppCompatActivity)?.supportActionBar?.subtitle = null
		super.onPause()
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat = insets

	override fun onSourceClick(row: KotatsuRow.Source) {
		if (row.isInPreset != null) {
			viewModel.togglePresetSource(row.entry.source)
		} else {
			router.openList(row.entry.source, null, null, row.entry.source.getTitle(requireContext()))
		}
	}

	override fun onSourceAction(row: KotatsuRow.Source) {
		if (row.isInPreset != null) {
			viewModel.togglePresetSource(row.entry.source)
		} else {
			viewModel.enable(row.entry.source)
		}
	}

	override fun onResetFiltersClick() {
		viewModel.resetFilters()
		if (sharedViewModel.query.value.isNotEmpty()) {
			sharedViewModel.setQuery(null)
			activity?.invalidateMenu()
		}
	}

	override fun languageName(key: String): String = viewModel.languageName(key)

	override fun onChipClick(chip: Chip, data: Any?) {
		val filter = viewModel.filter.value
		when (data) {
			FilterChip.LANGUAGE -> showMultiChoiceFilterDialog(
				context = chip.context,
				titleResId = R.string.language,
				keys = viewModel.availableLanguages(),
				label = viewModel::languageName,
				selected = filter.languages,
				onResult = viewModel::setLanguages,
			)

			FilterChip.CONTENT_TYPE -> showMultiChoiceFilterDialog(
				context = chip.context,
				titleResId = R.string.type,
				keys = viewModel.availableContentTypes(),
				label = { getString(it.titleResId) },
				selected = filter.contentTypes,
				onResult = viewModel::setContentTypes,
			)

			FilterChip.NEW_ONLY -> viewModel.setNewOnly(!filter.isNewOnly)
			FilterChip.RESET -> viewModel.resetFilters()
		}
	}

	private fun updateSubtitle() {
		if (!isResumed) return
		val preset = viewModel.activePreset.value
		(activity as? AppCompatActivity)?.supportActionBar?.subtitle = preset?.let {
			getString(R.string.editing_preset, it.title)
		}
	}

	private fun updateChips(filter: KotatsuFilter, hasNewSources: Boolean) {
		val binding = viewBinding ?: return
		val context = binding.root.context
		val chips = ArrayList<ChipModel>(4)
		chips += multiChoiceChip(
			context = context,
			titleResId = R.string.language,
			selected = filter.languages,
			label = viewModel::languageName,
			icon = R.drawable.ic_language,
			data = FilterChip.LANGUAGE,
		)
		chips += multiChoiceChip(
			context = context,
			titleResId = R.string.type,
			selected = filter.contentTypes,
			label = { getString(it.titleResId) },
			icon = 0,
			data = FilterChip.CONTENT_TYPE,
		)
		if (hasNewSources || filter.isNewOnly) {
			chips += ChipModel(
				title = getString(R.string._new),
				icon = R.drawable.ic_updated,
				isChecked = filter.isNewOnly,
				data = FilterChip.NEW_ONLY,
			)
		}
		if (filter.languages.isNotEmpty() || filter.contentTypes.isNotEmpty() || filter.isNewOnly) {
			chips += ChipModel(titleResId = R.string.reset, icon = R.drawable.ic_clear_all, data = FilterChip.RESET)
		}
		binding.chipsFilter.setChips(chips)
	}
}
