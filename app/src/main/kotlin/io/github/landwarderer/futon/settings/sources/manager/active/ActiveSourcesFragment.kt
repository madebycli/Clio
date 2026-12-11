package io.github.landwarderer.futon.settings.sources.manager.active

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.core.view.MenuProvider
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.model.SourceOrigin
import io.github.landwarderer.futon.core.model.titleResId
import io.github.landwarderer.futon.core.nav.router
import io.github.landwarderer.futon.core.os.AppShortcutManager
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.ui.BaseFragment
import io.github.landwarderer.futon.core.ui.util.RecyclerViewOwner
import io.github.landwarderer.futon.core.ui.util.ReversibleActionObserver
import io.github.landwarderer.futon.core.ui.widgets.ChipsView
import io.github.landwarderer.futon.core.ui.widgets.ChipsView.ChipModel
import io.github.landwarderer.futon.core.util.ext.addMenuProvider
import io.github.landwarderer.futon.core.util.ext.getItem
import io.github.landwarderer.futon.core.util.ext.observe
import io.github.landwarderer.futon.core.util.ext.observeEvent
import io.github.landwarderer.futon.core.util.ext.viewLifecycleScope
import io.github.landwarderer.futon.databinding.FragmentSourcesManagerTabBinding
import io.github.landwarderer.futon.settings.sources.manager.FilterChip
import io.github.landwarderer.futon.settings.sources.manager.SourcesManagerActivity
import io.github.landwarderer.futon.settings.sources.manager.SourcesManagerTab
import io.github.landwarderer.futon.settings.sources.manager.SourcesManagerViewModel
import io.github.landwarderer.futon.settings.sources.manager.labelResId
import io.github.landwarderer.futon.settings.sources.manager.multiChoiceChip
import io.github.landwarderer.futon.settings.sources.manager.showMultiChoiceFilterDialog
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The "Sources" tab: the enabled sources in their order, to sort, pin, disable and configure. */
@AndroidEntryPoint
class ActiveSourcesFragment :
	BaseFragment<FragmentSourcesManagerTabBinding>(),
	ActiveSourcesListener,
	RecyclerViewOwner,
	ChipsView.OnChipClickListener {

	@Inject
	lateinit var settings: AppSettings

	@Inject
	lateinit var shortcutManager: AppShortcutManager

	private val viewModel by viewModels<ActiveSourcesViewModel>()
	private val sharedViewModel by activityViewModels<SourcesManagerViewModel>()
	private var listAdapter: ActiveSourcesAdapter? = null

	override val recyclerView: RecyclerView?
		get() = viewBinding?.recyclerView

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?) =
		FragmentSourcesManagerTabBinding.inflate(inflater, container, false)

	override fun onViewBindingCreated(binding: FragmentSourcesManagerTabBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		val adapter = ActiveSourcesAdapter(this)
		listAdapter = adapter
		with(binding.recyclerView) {
			setHasFixedSize(true)
			this.adapter = adapter
			ItemTouchHelper(ReorderCallback()).attachToRecyclerView(this)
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
		combine(viewModel.filter, viewModel.entries) { filter, _ -> filter }
			.observe(viewLifecycleOwner, ::updateChips)
		viewModel.onActionDone.observeEvent(viewLifecycleOwner, ReversibleActionObserver(binding.recyclerView))
		addMenuProvider(MenuProviderImpl())
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat = insets

	override fun onDestroyView() {
		listAdapter = null
		super.onDestroyView()
	}

	override fun onSourceClick(row: ActiveSourceRow.Source) {
		router.openList(row.entry.source, null, null, row.entry.title)
	}

	override fun onSourceMenuAction(row: ActiveSourceRow.Source, actionId: Int) {
		val source = row.entry.source
		when (actionId) {
			R.id.action_lift -> viewModel.bringToTop(listOf(source))
			R.id.action_pin -> viewModel.setPinned(listOf(source), !row.entry.isPinned)
			R.id.action_shortcut -> viewLifecycleScope.launch { shortcutManager.requestPinShortcut(source) }
			R.id.action_settings -> router.openSourceSettings(source)
			R.id.action_disable -> viewModel.setEnabled(listOf(source), isEnabled = false)
		}
	}

	override fun onGroupClick(row: ActiveSourceRow.Group) = viewModel.toggleExpanded(row.key)

	override fun onGroupMenuAction(row: ActiveSourceRow.Group, actionId: Int) {
		val sources = row.members.map { it.source }
		when (actionId) {
			R.id.action_lift -> viewModel.bringToTop(sources)
			R.id.action_pin -> viewModel.setPinned(sources, !row.isPinned)
			R.id.action_disable -> viewModel.setEnabled(sources, isEnabled = false)
		}
	}

	override fun onTipClose(row: ActiveSourceRow.Tip) = viewModel.onTipClosed()

	override fun onAddSourcesClick() {
		(activity as? SourcesManagerActivity)?.selectTab(SourcesManagerTab.KOTATSU)
	}

	override fun onResetFiltersClick() {
		viewModel.resetFilters()
		if (sharedViewModel.query.value.isNotEmpty()) {
			activity?.invalidateMenu()
			sharedViewModel.setQuery(null)
		}
	}

	override fun languageName(key: String): String = viewModel.languageName(key)

	override fun isAllSourcesEnabled(): Boolean = viewModel.isAllSourcesEnabled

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

			FilterChip.ORIGIN_MIHON -> viewModel.setOrigins(filter.origins.toggle(SourceOrigin.MIHON_EXTENSION))
			FilterChip.ORIGIN_KOTATSU -> viewModel.setOrigins(filter.origins.toggle(SourceOrigin.BUILT_IN))
			FilterChip.RESET -> viewModel.resetFilters()
		}
	}

	private fun updateChips(filter: ActiveSourcesFilter) {
		val binding = viewBinding ?: return
		val context = binding.root.context
		val chips = ArrayList<ChipModel>(5)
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
		chips += ChipModel(
			title = getString(SourceOrigin.MIHON_EXTENSION.labelResId),
			isChecked = SourceOrigin.MIHON_EXTENSION in filter.origins,
			data = FilterChip.ORIGIN_MIHON,
		)
		chips += ChipModel(
			title = getString(SourceOrigin.BUILT_IN.labelResId),
			isChecked = SourceOrigin.BUILT_IN in filter.origins,
			data = FilterChip.ORIGIN_KOTATSU,
		)
		if (filter.languages.isNotEmpty() || filter.origins.isNotEmpty() || filter.contentTypes.isNotEmpty()) {
			chips += ChipModel(titleResId = R.string.reset, icon = R.drawable.ic_clear_all, data = FilterChip.RESET)
		}
		binding.chipsFilter.setChips(chips)
	}

	private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

	private inner class MenuProviderImpl : MenuProvider {

		override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
			menuInflater.inflate(R.menu.opt_sources_active, menu)
		}

		override fun onPrepareMenu(menu: Menu) {
			val hasGroups = viewModel.hasGroups
			menu.findItem(R.id.action_expand_all)?.isVisible = hasGroups
			menu.findItem(R.id.action_collapse_all)?.isVisible = hasGroups
			menu.findItem(R.id.action_no_nsfw)?.isChecked = settings.isNsfwContentDisabled
			menu.findItem(R.id.action_disable_all)?.isVisible = !settings.isAllSourcesEnabled
		}

		override fun onMenuItemSelected(menuItem: MenuItem): Boolean = when (menuItem.itemId) {
			R.id.action_expand_all -> {
				viewModel.setAllExpanded(true)
				true
			}

			R.id.action_collapse_all -> {
				viewModel.setAllExpanded(false)
				true
			}

			R.id.action_no_nsfw -> {
				settings.isNsfwContentDisabled = !menuItem.isChecked
				menuItem.isChecked = settings.isNsfwContentDisabled
				true
			}

			R.id.action_disable_all -> {
				confirmDisableAll()
				true
			}

			else -> false
		}
	}

	private fun confirmDisableAll() {
		MaterialAlertDialogBuilder(requireContext())
			.setTitle(R.string.disable_all)
			.setMessage(R.string.disable_all_sources_confirm)
			.setNegativeButton(android.R.string.cancel, null)
			.setPositiveButton(R.string.disable_all) { _, _ -> viewModel.disableAll() }
			.show()
	}

	/**
	 * Drag to sort: single sources and closed groups move among each other, the sources of an open group only inside it,
	 * and nothing crosses between pinned and unpinned. The order is saved once, when the row is dropped.
	 */
	private inner class ReorderCallback : ItemTouchHelper.SimpleCallback(
		ItemTouchHelper.DOWN or ItemTouchHelper.UP,
		ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
	) {

		private var isMoved = false

		override fun getDragDirs(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
			val isDraggable = when (val row = viewHolder.getItem(ActiveSourceRow::class.java)) {
				is ActiveSourceRow.Source -> row.isDraggable
				is ActiveSourceRow.Group -> row.isDraggable
				else -> false
			}
			return if (isDraggable) super.getDragDirs(recyclerView, viewHolder) else 0
		}

		override fun getSwipeDirs(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
			val isTip = viewHolder.getItem(ActiveSourceRow::class.java) is ActiveSourceRow.Tip
			return if (isTip) super.getSwipeDirs(recyclerView, viewHolder) else 0
		}

		override fun canDropOver(
			recyclerView: RecyclerView,
			current: RecyclerView.ViewHolder,
			target: RecyclerView.ViewHolder,
		): Boolean = canSwapActiveSourceRows(
			rows = listAdapter?.items.orEmpty(),
			from = current.bindingAdapterPosition,
			to = target.bindingAdapterPosition,
		)

		override fun onMove(
			recyclerView: RecyclerView,
			viewHolder: RecyclerView.ViewHolder,
			target: RecyclerView.ViewHolder,
		): Boolean {
			val from = viewHolder.bindingAdapterPosition
			val to = target.bindingAdapterPosition
			val adapter = listAdapter ?: return false
			if (!canSwapActiveSourceRows(adapter.items.orEmpty(), from, to)) return false
			adapter.reorderItems(from, to)
			isMoved = true
			return true
		}

		override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
			if (viewHolder.getItem(ActiveSourceRow::class.java) is ActiveSourceRow.Tip) {
				viewModel.onTipClosed()
			}
		}

		override fun isLongPressDragEnabled() = true

		override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
			super.clearView(recyclerView, viewHolder)
			if (isMoved) {
				isMoved = false
				viewModel.saveOrder(listAdapter?.items ?: return)
			}
		}
	}
}
