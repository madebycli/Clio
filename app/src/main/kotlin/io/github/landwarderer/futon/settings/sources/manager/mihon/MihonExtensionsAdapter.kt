package io.github.landwarderer.futon.settings.sources.manager.mihon

import android.view.View
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import com.google.android.material.color.MaterialColors
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.ui.BaseListAdapter
import io.github.landwarderer.futon.databinding.ItemSourceManagerBinding
import io.github.landwarderer.futon.databinding.ItemSourceManagerEmptyBinding
import io.github.landwarderer.futon.databinding.ItemSourceManagerNamesBinding
import io.github.landwarderer.futon.databinding.ItemSourceManagerSectionBinding
import io.github.landwarderer.futon.settings.sources.manager.SUMMARY_SEPARATOR
import io.github.landwarderer.futon.settings.sources.manager.resetRow
import io.github.landwarderer.futon.settings.sources.manager.setExpanded
import io.github.landwarderer.futon.settings.sources.manager.setIndented

interface MihonExtensionsListener {

	fun onRepositoriesClick()

	fun onAddRepositoryClick()

	fun onResetFiltersClick()

	fun onUpdateAllClick()

	fun onCancelBatchClick()

	fun onPackageClick(row: MihonRow.Package)

	fun onPackageAction(row: MihonRow.Package)

	fun onPackageMenuAction(row: MihonRow.Package, actionId: Int)

	fun onPackageEnabledChanged(row: MihonRow.Package, isEnabled: Boolean)

	fun onSourceEnabledChanged(row: MihonRow.Source, isEnabled: Boolean)

	fun languageName(key: String): String
}

class MihonExtensionsAdapter(listener: MihonExtensionsListener) : BaseListAdapter<MihonRow>() {

	init {
		delegatesManager
			.addDelegate(repositoriesDelegate(listener))
			.addDelegate(sectionDelegate(listener))
			.addDelegate(packageDelegate(listener))
			.addDelegate(sourceDelegate(listener))
			.addDelegate(sourceNamesDelegate())
			.addDelegate(emptyDelegate(listener))
	}
}

private fun repositoriesDelegate(
	listener: MihonExtensionsListener,
) = adapterDelegateViewBinding<MihonRow.Repositories, MihonRow, ItemSourceManagerBinding>(
	{ inflater, parent -> ItemSourceManagerBinding.inflate(inflater, parent, false) },
) {

	binding.root.setOnClickListener { listener.onRepositoriesClick() }

	bind {
		binding.resetRow()
		binding.imageViewIcon.setImageAsync(R.drawable.ic_extension_puzzle)
		binding.textViewTitle.text = context.getString(R.string.extension_repositories_count, item.count)
		binding.textViewSubtitle.text = if (item.count == 0) {
			context.getString(R.string.extension_repositories_none)
		} else {
			context.resources.getQuantityString(R.plurals.extension_repositories_summary, item.count, item.count)
		}
		if (item.failedCount > 0) {
			binding.textViewError.isVisible = true
			binding.textViewError.text = context.resources.getQuantityString(
				R.plurals.extension_repositories_failed,
				item.failedCount,
				item.failedCount,
			)
		}
		binding.buttonExpand.isVisible = true
		binding.buttonExpand.rotation = -90f
		binding.buttonExpand.contentDescription = context.getString(R.string.extension_repositories)
		binding.buttonExpand.setOnClickListener { listener.onRepositoriesClick() }
	}
}

private fun sectionDelegate(
	listener: MihonExtensionsListener,
) = adapterDelegateViewBinding<MihonRow.Section, MihonRow, ItemSourceManagerSectionBinding>(
	{ inflater, parent -> ItemSourceManagerSectionBinding.inflate(inflater, parent, false) },
) {

	val colorPrimary = MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary)
	val colorSecondary = MaterialColors.getColor(binding.root, android.R.attr.textColorSecondary)

	bind {
		val language = item.language
		if (language != null) {
			binding.textViewTitle.text = context.getString(
				R.string.section_title_count,
				listener.languageName(language),
				item.count,
			)
			binding.textViewTitle.setTextColor(colorSecondary)
			binding.textViewSubtitle.isVisible = false
			binding.buttonAction.isVisible = false
			return@bind
		}
		binding.textViewTitle.setTextColor(colorPrimary)
		val titleRes = when (item.kind) {
			MihonRow.SectionKind.UPDATES -> R.string.extension_section_updates
			MihonRow.SectionKind.INSTALLED -> R.string.extension_section_installed
			MihonRow.SectionKind.FAILED -> R.string.extension_section_failed
			MihonRow.SectionKind.AVAILABLE -> R.string.extension_section_available
		}
		binding.textViewTitle.text = context.getString(R.string.section_title_count, context.getString(titleRes), item.count)
		val batch = item.batch
		binding.textViewSubtitle.isVisible = batch != null
		if (batch != null) {
			binding.textViewSubtitle.text = context.getString(
				R.string.extensions_updating_progress,
				(batch.done + 1).coerceAtMost(batch.total),
				batch.total,
			)
		}
		val isUpdates = item.kind == MihonRow.SectionKind.UPDATES
		binding.buttonAction.isVisible = isUpdates && (batch != null || item.count > 1)
		binding.buttonAction.setText(if (batch != null) android.R.string.cancel else R.string.update_all)
		binding.buttonAction.setOnClickListener {
			if (batch != null) listener.onCancelBatchClick() else listener.onUpdateAllClick()
		}
	}
}

private fun packageDelegate(
	listener: MihonExtensionsListener,
) = adapterDelegateViewBinding<MihonRow.Package, MihonRow, ItemSourceManagerBinding>(
	{ inflater, parent -> ItemSourceManagerBinding.inflate(inflater, parent, false) },
) {

	binding.root.setOnClickListener { listener.onPackageClick(item) }
	binding.buttonExpand.setOnClickListener { listener.onPackageClick(item) }
	binding.buttonAction.setOnClickListener { listener.onPackageAction(item) }
	binding.buttonMenu.setOnClickListener { v ->
		val row = item
		val isInstalled = row.info.installedVersionCode != null || row.info.state == MihonPackageState.FAILED
		val popup = PopupMenu(v.context, v)
		popup.inflate(R.menu.popup_extension_manager)
		with(popup.menu) {
			val hasSources = row.info.sources.size > 1
			findItem(R.id.action_enable_all).isVisible = hasSources && row.info.sources.any { !it.isEnabled }
			findItem(R.id.action_disable_all).isVisible = hasSources && row.info.sources.any { it.isEnabled }
			findItem(R.id.action_app_info).isVisible = isInstalled
			findItem(R.id.action_uninstall).isVisible = isInstalled
		}
		popup.setOnMenuItemClickListener { menuItem ->
			listener.onPackageMenuAction(row, menuItem.itemId)
			true
		}
		popup.show()
	}

	bind { payloads ->
		val info = item.info
		if (payloads.isNotEmpty() && payloads.all { it == MihonRow.PAYLOAD_EXPANSION }) {
			binding.setExpanded(item.isExpanded, animate = true)
			return@bind
		}
		binding.resetRow()
		if (info.iconUrl != null) {
			binding.imageViewIcon.setImageAsync(info.iconUrl)
		} else if (info.iconSource != null) {
			binding.imageViewIcon.setImageAsync(info.iconSource)
		} else {
			binding.imageViewIcon.setImageAsync(R.drawable.ic_extension_puzzle)
		}
		binding.textViewTitle.text = info.title
		binding.textViewBadge.isVisible = info.isNsfw
		binding.textViewBadge.setText(R.string.nsfw_badge)
		binding.textViewSubtitle.text = binding.root.packageSummary(info, listener::languageName)
		when (info.state) {
			MihonPackageState.FAILED -> {
				binding.textViewError.isVisible = true
				binding.textViewError.text = info.errorMessage ?: context.getString(R.string.extension_load_failed)
			}

			MihonPackageState.INCOMPATIBLE -> {
				binding.textViewError.isVisible = true
				binding.textViewError.setText(R.string.extension_incompatible)
			}

			else -> Unit
		}
		val isBusy = item.isDownloading || item.isQueued
		if (item.isDownloading) {
			binding.progress.isVisible = true
			val percent = item.downloadProgress
			if (percent == null) {
				if (!binding.progress.isIndeterminate) {
					binding.progress.isVisible = false
					binding.progress.isIndeterminate = true
					binding.progress.isVisible = true
				}
			} else {
				binding.progress.isIndeterminate = false
				binding.progress.setProgressCompat(percent, true)
			}
		}
		val actionRes = when {
			isBusy -> android.R.string.cancel
			info.state == MihonPackageState.UPDATE_AVAILABLE -> R.string.update
			info.state == MihonPackageState.AVAILABLE -> R.string.install
			else -> 0
		}
		binding.buttonAction.isVisible = actionRes != 0
		if (actionRes != 0) binding.buttonAction.setText(actionRes)
		if (item.isQueued && !item.isDownloading) {
			binding.textViewSubtitle.text = context.getString(R.string.extension_queued)
		}
		val isInstalled = info.installedVersionCode != null
		val single = info.sources.singleOrNull()
		if (isInstalled && single != null && !isBusy) {
			// One source: its switch sits in the package row instead of a list that opens.
			binding.switchEnabled.isVisible = true
			binding.switchEnabled.isChecked = single.isEnabled
			binding.switchEnabled.setOnCheckedChangeListener { _, isChecked ->
				listener.onPackageEnabledChanged(item, isChecked)
			}
		}
		val isExpandable = info.sources.size > 1 || (info.sources.isEmpty() && info.sourceNames.size > 1)
		binding.buttonExpand.isVisible = isExpandable
		if (isExpandable) binding.setExpanded(item.isExpanded, animate = false)
		binding.buttonMenu.isVisible = isInstalled || info.state == MihonPackageState.FAILED
		binding.root.isClickable = isExpandable
	}
}

private fun sourceDelegate(
	listener: MihonExtensionsListener,
) = adapterDelegateViewBinding<MihonRow.Source, MihonRow, ItemSourceManagerBinding>(
	{ inflater, parent -> ItemSourceManagerBinding.inflate(inflater, parent, false) },
) {

	binding.root.setOnClickListener { binding.switchEnabled.toggle() }

	bind {
		binding.resetRow()
		binding.setIndented(true)
		binding.imageViewIcon.isVisible = false
		binding.textViewTitle.text = item.source.title
		binding.textViewSubtitle.text = listener.languageName(item.source.language)
		binding.switchEnabled.isVisible = true
		binding.switchEnabled.isChecked = item.source.isEnabled
		binding.switchEnabled.setOnCheckedChangeListener { _, isChecked ->
			listener.onSourceEnabledChanged(item, isChecked)
		}
	}
}

private fun sourceNamesDelegate() =
	adapterDelegateViewBinding<MihonRow.SourceNames, MihonRow, ItemSourceManagerNamesBinding>(
		{ inflater, parent -> ItemSourceManagerNamesBinding.inflate(inflater, parent, false) },
	) {

		bind {
			binding.textView.text = item.names.joinToString(", ")
		}
	}

private fun emptyDelegate(
	listener: MihonExtensionsListener,
) = adapterDelegateViewBinding<MihonRow.Empty, MihonRow, ItemSourceManagerEmptyBinding>(
	{ inflater, parent -> ItemSourceManagerEmptyBinding.inflate(inflater, parent, false) },
) {

	bind {
		when {
			item.isFiltered -> {
				binding.imageViewIcon.setImageResource(R.drawable.ic_empty_common)
				binding.textViewTitle.setText(R.string.nothing_found)
				binding.textViewText.setText(R.string.sources_nothing_found_hint)
				binding.buttonAction.setText(R.string.reset_filter)
				binding.buttonAction.setOnClickListener { listener.onResetFiltersClick() }
			}

			!item.hasRepositories -> {
				binding.imageViewIcon.setImageResource(R.drawable.ic_extension_puzzle)
				binding.textViewTitle.setText(R.string.no_extension_repos)
				binding.textViewText.setText(R.string.no_extension_repos_hint)
				binding.buttonAction.setText(R.string.add_repository)
				binding.buttonAction.setOnClickListener { listener.onAddRepositoryClick() }
			}

			else -> {
				binding.imageViewIcon.setImageResource(R.drawable.ic_empty_common)
				binding.textViewTitle.setText(R.string.no_extensions_available)
				binding.textViewText.setText(R.string.no_extensions_available_hint)
				binding.buttonAction.setText(R.string.extension_repositories)
				binding.buttonAction.setOnClickListener { listener.onRepositoriesClick() }
			}
		}
	}
}

/** "Deutsch · 1.4.12" or "Deutsch · 1.4.12 → 1.4.13"; a package that is only available names its repository. */
private fun View.packageSummary(info: MihonPackageInfo, languageName: (String) -> String): String {
	val version = when (info.state) {
		MihonPackageState.UPDATE_AVAILABLE -> context.getString(
			R.string.version_update_pattern,
			info.installedVersionName.orEmpty(),
			info.availableVersionName.orEmpty(),
		)

		MihonPackageState.INSTALLED, MihonPackageState.FAILED -> info.installedVersionName
		MihonPackageState.AVAILABLE, MihonPackageState.INCOMPATIBLE -> info.availableVersionName
	}
	// Available packages stand under a header with their language; installed ones say it here.
	val language = if (info.installedVersionCode != null || info.state == MihonPackageState.FAILED) {
		languageName(info.language)
	} else {
		null
	}
	val sources = if (info.sources.size > 1) {
		context.resources.getQuantityString(R.plurals.sources_count, info.sources.size, info.sources.size)
	} else {
		null
	}
	val repo = info.repoName.takeIf { info.installedVersionCode == null }
	return listOfNotNull(language, version, sources, repo).joinToString(SUMMARY_SEPARATOR)
}
