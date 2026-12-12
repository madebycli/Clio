package io.github.landwarderer.futon.settings.sources.manager.mihon

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.MenuProvider
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.ui.BaseFragment
import io.github.landwarderer.futon.core.ui.util.RecyclerViewOwner
import io.github.landwarderer.futon.core.ui.widgets.ChipsView
import io.github.landwarderer.futon.core.ui.widgets.ChipsView.ChipModel
import io.github.landwarderer.futon.core.util.ext.addMenuProvider
import io.github.landwarderer.futon.core.util.ext.getDisplayMessage
import io.github.landwarderer.futon.core.util.ext.observe
import io.github.landwarderer.futon.core.util.ext.observeEvent
import io.github.landwarderer.futon.databinding.DialogAddRepositoryBinding
import io.github.landwarderer.futon.databinding.FragmentSourcesManagerTabBinding
import io.github.landwarderer.futon.mihon.extensions.repo.ExternalExtensionRepo
import io.github.landwarderer.futon.settings.sources.manager.FilterChip
import io.github.landwarderer.futon.settings.sources.manager.SourcesManagerViewModel
import io.github.landwarderer.futon.settings.sources.manager.multiChoiceChip
import io.github.landwarderer.futon.settings.sources.manager.showMultiChoiceFilterDialog
import io.github.landwarderer.futon.settings.sources.manager.showSingleChoiceFilterDialog
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/** The "Mihon" tab: extensions to install, update and remove, their sources and the repositories they come from. */
@AndroidEntryPoint
class MihonExtensionsFragment :
	BaseFragment<FragmentSourcesManagerTabBinding>(),
	MihonExtensionsListener,
	RecyclerViewOwner,
	ChipsView.OnChipClickListener {

	@Inject
	lateinit var settings: AppSettings

	private val viewModel by viewModels<MihonExtensionsViewModel>()
	private val sharedViewModel by activityViewModels<SourcesManagerViewModel>()

	private val installerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
		val request = viewModel.runningInstaller ?: return@registerForActivityResult
		viewModel.runningInstaller = null
		viewModel.onInstallerClosed(request)
	}

	private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

	override val recyclerView: RecyclerView?
		get() = viewBinding?.recyclerView

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?) =
		FragmentSourcesManagerTabBinding.inflate(inflater, container, false)

	override fun onViewBindingCreated(binding: FragmentSourcesManagerTabBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		val adapter = MihonExtensionsAdapter(this)
		with(binding.recyclerView) {
			setHasFixedSize(true)
			this.adapter = adapter
		}
		val basePadding = binding.recyclerView.paddingBottom
		sharedViewModel.bottomInset.observe(viewLifecycleOwner) { inset ->
			binding.recyclerView.updatePadding(bottom = basePadding + inset)
		}
		sharedViewModel.query.observe(viewLifecycleOwner) { viewModel.setQuery(it) }
		sharedViewModel.pendingRepoUrl.observe(viewLifecycleOwner) { url ->
			if (url != null) {
				sharedViewModel.consumeRepoUrl()
				viewModel.requestAddRepo(url)
			}
		}
		binding.swipeRefresh.isEnabled = true
		binding.swipeRefresh.setOnRefreshListener { viewModel.refresh() }
		viewModel.isRefreshing.observe(viewLifecycleOwner) { binding.swipeRefresh.isRefreshing = it }
		binding.chipsFilter.onChipClickListener = this
		viewModel.content.observe(viewLifecycleOwner) { rows ->
			binding.progress.visibility = if (rows == null) View.VISIBLE else View.GONE
			adapter.emit(rows)
		}
		viewModel.packages.observe(viewLifecycleOwner) { list ->
			sharedViewModel.setMihonUpdates(list.orEmpty().count { it.state == MihonPackageState.UPDATE_AVAILABLE })
		}
		combine(viewModel.filter, viewModel.repos, viewModel.packages) { filter, repos, _ -> filter to repos }
			.observe(viewLifecycleOwner) { (filter, repos) -> updateChips(filter, repos) }
		viewModel.onStartInstaller.observeEvent(viewLifecycleOwner, ::startInstaller)
		viewModel.onMessage.observeEvent(viewLifecycleOwner) { message ->
			Snackbar.make(binding.recyclerView, message, Snackbar.LENGTH_LONG).show()
		}
		viewModel.onConfirmRepo.observeEvent(viewLifecycleOwner, ::confirmAddRepo)
		viewModel.onRepoAdded.observeEvent(viewLifecycleOwner) { repo ->
			Snackbar.make(
				binding.recyclerView,
				getString(R.string.extension_repo_added, repo.displayName),
				Snackbar.LENGTH_SHORT,
			).show()
		}
		viewModel.onError.observeEvent(viewLifecycleOwner) { e ->
			Snackbar.make(binding.recyclerView, e.getDisplayMessage(resources), Snackbar.LENGTH_LONG).show()
		}
		addMenuProvider(MenuProviderImpl())
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat = insets

	override fun onRepositoriesClick() = ExtensionRepositoriesSheet.show(childFragmentManager)

	override fun onAddRepositoryClick() = showAddRepositoryDialog()

	override fun onResetFiltersClick() {
		viewModel.resetFilters()
		if (sharedViewModel.query.value.isNotEmpty()) {
			sharedViewModel.setQuery(null)
			activity?.invalidateMenu()
		}
	}

	override fun onUpdateAllClick() = viewModel.updateAll()

	override fun onCancelBatchClick() = viewModel.cancelBatch()

	override fun onPackageClick(row: MihonRow.Package) = viewModel.toggleExpanded(row.info.pkgName)

	override fun onPackageAction(row: MihonRow.Package) {
		val pkgName = row.info.pkgName
		if (row.isDownloading || row.isQueued) {
			viewModel.cancelDownload(pkgName)
		} else {
			viewModel.install(pkgName)
		}
	}

	override fun onPackageMenuAction(row: MihonRow.Package, actionId: Int) {
		val pkgName = row.info.pkgName
		when (actionId) {
			R.id.action_enable_all -> viewModel.setAllSourcesEnabled(pkgName, true)
			R.id.action_disable_all -> viewModel.setAllSourcesEnabled(pkgName, false)
			R.id.action_app_info -> startActivitySafe(
				Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkgName, null)),
			)

			R.id.action_uninstall -> viewModel.uninstall(pkgName)
		}
	}

	override fun onPackageEnabledChanged(row: MihonRow.Package, isEnabled: Boolean) {
		val source = row.info.sources.singleOrNull() ?: return
		viewModel.setSourceEnabled(source.name, isEnabled)
	}

	override fun onSourceEnabledChanged(row: MihonRow.Source, isEnabled: Boolean) {
		viewModel.setSourceEnabled(row.source.name, isEnabled)
	}

	override fun languageName(key: String): String = viewModel.languageName(key)

	override fun onChipClick(chip: Chip, data: Any?) {
		val filter = viewModel.filter.value
		when (data) {
			FilterChip.STATUS -> showSingleChoiceFilterDialog(
				context = chip.context,
				titleResId = R.string.extension_filter_status,
				keys = MihonStatusFilter.entries,
				label = { getString(it.titleResId) },
				selected = filter.status,
				onResult = viewModel::setStatus,
			)

			FilterChip.LANGUAGE -> showMultiChoiceFilterDialog(
				context = chip.context,
				titleResId = R.string.language,
				keys = viewModel.availableLanguages(),
				label = viewModel::languageName,
				selected = filter.languages,
				onResult = viewModel::setLanguages,
			)

			FilterChip.REPOSITORY -> {
				val repos = viewModel.repos.value
				val keys = listOf<String?>(null) + repos.map { it.baseUrl }
				showSingleChoiceFilterDialog(
					context = chip.context,
					titleResId = R.string.extension_filter_repository,
					keys = keys,
					label = { url ->
						if (url == null) {
							getString(R.string.all)
						} else {
							repos.firstOrNull { it.baseUrl == url }?.displayName ?: url
						}
					},
					selected = filter.repoUrl,
					onResult = viewModel::setRepo,
				)
			}

			FilterChip.NSFW -> showSingleChoiceFilterDialog(
				context = chip.context,
				titleResId = R.string.nsfw_badge,
				keys = NsfwFilter.entries,
				label = { getString(it.titleResId) },
				selected = filter.nsfw,
				onResult = viewModel::setNsfw,
			)

			FilterChip.RESET -> viewModel.resetFilters()
		}
	}

	private fun updateChips(filter: MihonFilter, repos: List<ExternalExtensionRepo>) {
		val binding = viewBinding ?: return
		val context = binding.root.context
		val chips = ArrayList<ChipModel>(5)
		chips += ChipModel(
			title = if (filter.status == MihonStatusFilter.ALL) {
				getString(R.string.extension_filter_status)
			} else {
				getString(filter.status.titleResId)
			},
			isChecked = filter.status != MihonStatusFilter.ALL,
			isDropdown = true,
			data = FilterChip.STATUS,
		)
		chips += multiChoiceChip(
			context = context,
			titleResId = R.string.language,
			selected = filter.languages,
			label = viewModel::languageName,
			icon = R.drawable.ic_language,
			data = FilterChip.LANGUAGE,
		)
		if (repos.size > 1 || filter.repoUrl != null) {
			chips += ChipModel(
				title = repos.firstOrNull { it.baseUrl == filter.repoUrl }?.displayName
					?: getString(R.string.extension_filter_repository),
				isChecked = filter.repoUrl != null,
				isDropdown = true,
				data = FilterChip.REPOSITORY,
			)
		}
		if (!settings.isNsfwContentDisabled || filter.nsfw != NsfwFilter.ALL) {
			chips += ChipModel(
				title = if (filter.nsfw == NsfwFilter.ALL) getString(R.string.nsfw_badge) else getString(filter.nsfw.titleResId),
				isChecked = filter.nsfw != NsfwFilter.ALL,
				isDropdown = true,
				data = FilterChip.NSFW,
			)
		}
		if (filter.languages.isNotEmpty() || filter.status != MihonStatusFilter.ALL ||
			filter.repoUrl != null || filter.nsfw != NsfwFilter.ALL
		) {
			chips += ChipModel(titleResId = R.string.reset, icon = R.drawable.ic_clear_all, data = FilterChip.RESET)
		}
		binding.chipsFilter.setChips(chips)
	}

	fun showAddRepositoryDialog() {
		val dialogBinding = DialogAddRepositoryBinding.inflate(layoutInflater)
		val dialog = MaterialAlertDialogBuilder(requireContext())
			.setTitle(R.string.add_repository)
			.setView(dialogBinding.root)
			.setNegativeButton(android.R.string.cancel, null)
			.setPositiveButton(R.string.add, null)
			.create()
		val submit = {
			val url = dialogBinding.editText.text?.toString()?.trim().orEmpty()
			if (url.isEmpty()) {
				dialogBinding.inputLayout.error = getString(R.string.invalid_repo_url)
			} else {
				dialog.dismiss()
				viewModel.requestAddRepo(url)
			}
		}
		dialogBinding.editText.setOnEditorActionListener { _, actionId, _ ->
			if (actionId == EditorInfo.IME_ACTION_DONE) {
				submit()
				true
			} else {
				false
			}
		}
		dialog.setOnShowListener {
			dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { submit() }
			dialogBinding.editText.requestFocus()
		}
		dialog.show()
	}

	/** Shows what the repository is and the key that signs its extensions before it is added. */
	private fun confirmAddRepo(repo: ExternalExtensionRepo) {
		val message = getString(
			R.string.extension_repo_confirm_message,
			repo.displayName,
			repo.baseUrl,
			repo.signingKeyFingerprint.chunked(2).joinToString(":").uppercase(),
		)
		MaterialAlertDialogBuilder(requireContext())
			.setTitle(R.string.extension_repo_confirm_title)
			.setIcon(R.drawable.ic_extension_puzzle)
			.setMessage(message)
			.setNegativeButton(android.R.string.cancel, null)
			.setPositiveButton(R.string.add) { _, _ -> viewModel.confirmAddRepo(repo) }
			.show()
	}

	private fun startInstaller(request: MihonExtensionsViewModel.InstallerRequest) {
		// The installer is started for a result so the screen learns when it closes; a new task would answer at once.
		val intent = Intent(request.intent).apply {
			flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
		}
		try {
			viewModel.runningInstaller = request
			installerLauncher.launch(intent)
		} catch (_: ActivityNotFoundException) {
			viewModel.runningInstaller = null
			Snackbar.make(requireViewBinding().recyclerView, R.string.operation_not_supported, Snackbar.LENGTH_SHORT)
				.show()
			viewModel.onInstallerClosed(request)
		}
	}

	private fun startActivitySafe(intent: Intent) {
		try {
			startActivity(intent)
		} catch (_: ActivityNotFoundException) {
			Snackbar.make(requireViewBinding().recyclerView, R.string.operation_not_supported, Snackbar.LENGTH_SHORT)
				.show()
		}
	}

	private inner class MenuProviderImpl : MenuProvider {

		override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
			menuInflater.inflate(R.menu.opt_sources_mihon, menu)
		}

		override fun onPrepareMenu(menu: Menu) {
			menu.findItem(R.id.action_extension_notifications)?.isChecked =
				settings.isExtensionUpdateNotificationsEnabled
		}

		override fun onMenuItemSelected(menuItem: MenuItem): Boolean = when (menuItem.itemId) {
			R.id.action_repositories -> {
				onRepositoriesClick()
				true
			}

			R.id.action_refresh -> {
				viewModel.refresh()
				true
			}

			R.id.action_extension_notifications -> {
				val isEnabled = !menuItem.isChecked
				settings.isExtensionUpdateNotificationsEnabled = isEnabled
				menuItem.isChecked = isEnabled
				if (isEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
					notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
				}
				true
			}

			else -> false
		}
	}
}

private val MihonStatusFilter.titleResId: Int
	get() = when (this) {
		MihonStatusFilter.ALL -> R.string.all
		MihonStatusFilter.UPDATES -> R.string.extension_section_updates
		MihonStatusFilter.INSTALLED -> R.string.extension_section_installed
		MihonStatusFilter.AVAILABLE -> R.string.extension_section_available
	}

private val NsfwFilter.titleResId: Int
	get() = when (this) {
		NsfwFilter.ALL -> R.string.all
		NsfwFilter.SAFE -> R.string.nsfw_filter_safe
		NsfwFilter.NSFW -> R.string.nsfw_filter_only
	}
