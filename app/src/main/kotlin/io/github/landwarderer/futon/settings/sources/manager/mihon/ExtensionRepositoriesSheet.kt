package io.github.landwarderer.futon.settings.sources.manager.mihon

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.viewModels
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.ui.BaseListAdapter
import io.github.landwarderer.futon.core.ui.sheet.BaseAdaptiveSheet
import io.github.landwarderer.futon.core.util.ext.consume
import io.github.landwarderer.futon.core.util.ext.copyToClipboard
import io.github.landwarderer.futon.core.util.ext.observe
import io.github.landwarderer.futon.databinding.ItemSourceManagerBinding
import io.github.landwarderer.futon.databinding.SheetExtensionRepositoriesBinding
import io.github.landwarderer.futon.list.ui.model.ListModel
import io.github.landwarderer.futon.mihon.extensions.repo.ExternalExtensionRepo
import io.github.landwarderer.futon.settings.sources.manager.resetRow

/** The extension repositories: what they are, whether their last refresh failed, add and remove them. */
class ExtensionRepositoriesSheet : BaseAdaptiveSheet<SheetExtensionRepositoriesBinding>() {

	private val viewModel by viewModels<MihonExtensionsViewModel>(ownerProducer = { requireParentFragment() })

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?) =
		SheetExtensionRepositoriesBinding.inflate(inflater, container, false)

	override fun onViewBindingCreated(binding: SheetExtensionRepositoriesBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		val adapter = object : BaseListAdapter<RepoRow>() {
			init {
				delegatesManager.addDelegate(repoDelegate(::showRepoMenu))
			}
		}
		binding.recyclerView.adapter = adapter
		binding.buttonAdd.setOnClickListener {
			(parentFragment as? MihonExtensionsFragment)?.showAddRepositoryDialog()
		}
		viewModel.repos.observe(viewLifecycleOwner) { repos ->
			binding.textViewEmpty.isVisible = repos.isEmpty()
			adapter.emit(repos.map(::RepoRow))
		}
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val typeMask = WindowInsetsCompat.Type.systemBars()
		viewBinding?.scrollView?.updatePadding(bottom = insets.getInsets(typeMask).bottom)
		return insets.consume(v, typeMask, bottom = true)
	}

	private fun showRepoMenu(repo: ExternalExtensionRepo, anchor: View) {
		val popup = PopupMenu(anchor.context, anchor)
		popup.inflate(R.menu.popup_extension_repo)
		popup.menu.findItem(R.id.action_website).isVisible = repo.website.isNotBlank()
		popup.setOnMenuItemClickListener { item ->
			when (item.itemId) {
				R.id.action_refresh -> viewModel.refreshRepo(repo)
				R.id.action_website -> openWebsite(repo.website)
				R.id.action_copy -> {
					anchor.context.copyToClipboard(repo.displayName, repo.baseUrl)
					Toast.makeText(anchor.context, R.string.link_copied, Toast.LENGTH_SHORT).show()
				}

				R.id.action_delete -> confirmDelete(repo)
			}
			true
		}
		popup.show()
	}

	private fun openWebsite(url: String) {
		try {
			startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
		} catch (_: ActivityNotFoundException) {
			Toast.makeText(requireContext(), R.string.operation_not_supported, Toast.LENGTH_SHORT).show()
		}
	}

	private fun confirmDelete(repo: ExternalExtensionRepo) {
		MaterialAlertDialogBuilder(requireContext())
			.setMessage(getString(R.string.extension_repo_remove_confirm, repo.displayName))
			.setNegativeButton(android.R.string.cancel, null)
			.setPositiveButton(R.string.delete) { _, _ -> viewModel.deleteRepo(repo) }
			.show()
	}

	private data class RepoRow(val repo: ExternalExtensionRepo) : ListModel {

		override fun areItemsTheSame(other: ListModel): Boolean = other is RepoRow && other.repo.baseUrl == repo.baseUrl
	}

	private fun repoDelegate(
		onMenu: (ExternalExtensionRepo, View) -> Unit,
	) = adapterDelegateViewBinding<RepoRow, RepoRow, ItemSourceManagerBinding>(
		{ inflater, parent -> ItemSourceManagerBinding.inflate(inflater, parent, false) },
	) {

		binding.buttonMenu.setOnClickListener { v -> onMenu(item.repo, v) }
		binding.root.setOnClickListener { binding.buttonMenu.performClick() }

		bind {
			val repo = item.repo
			binding.resetRow()
			binding.imageViewIcon.setImageAsync(R.drawable.ic_extension_puzzle)
			binding.textViewTitle.text = repo.displayName
			binding.textViewSubtitle.text = repo.baseUrl
			binding.textViewError.isVisible = !repo.lastError.isNullOrBlank()
			binding.textViewError.text = repo.lastError
			binding.buttonMenu.isVisible = true
		}
	}

	companion object {

		private const val TAG = "ExtensionRepositoriesSheet"

		fun show(fm: FragmentManager) {
			if (fm.findFragmentByTag(TAG) == null) {
				ExtensionRepositoriesSheet().show(fm, TAG)
			}
		}
	}
}
