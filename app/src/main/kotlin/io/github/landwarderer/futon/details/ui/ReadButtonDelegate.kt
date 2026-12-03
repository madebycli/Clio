package io.github.landwarderer.futon.details.ui

import android.content.Context
import android.graphics.Color
import android.text.style.DynamicDrawableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.RelativeSizeSpan
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.widget.PopupMenu
import androidx.core.text.buildSpannedString
import androidx.core.text.inSpans
import androidx.core.view.MenuCompat
import androidx.core.view.get
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialSplitButton
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.combine
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.model.isLocal
import io.github.landwarderer.futon.core.nav.AppRouter
import io.github.landwarderer.futon.core.nav.ReaderIntent
import io.github.landwarderer.futon.core.util.ext.getThemeColor
import io.github.landwarderer.futon.core.util.ext.observe
import io.github.landwarderer.futon.details.ui.model.HistoryInfo
import io.github.landwarderer.futon.details.ui.pager.DetailsPillDock

/**
 * The read button of the details: Read or Continue, and the menu beside it (incognito, forget, download, branches).
 * It drives either Material's split button or the floating pill dock of [DetailsPillDock], through a [Host].
 */
class ReadButtonDelegate(
	private val host: Host,
	private val viewModel: DetailsViewModel,
	private val router: AppRouter,
) : PopupMenu.OnMenuItemClickListener, PopupMenu.OnDismissListener {

	constructor(splitButton: MaterialSplitButton, viewModel: DetailsViewModel, router: AppRouter) :
		this(SplitButtonHost(splitButton), viewModel, router)

	constructor(dock: DetailsPillDock, viewModel: DetailsViewModel, router: AppRouter) :
		this(PillDockHost(dock), viewModel, router)

	/** What shows the button: its label and state, and where the menu opens. */
	interface Host {

		/** The view snackbars and the reader start from. */
		val view: View

		fun setOnClickListeners(onRead: () -> Unit, onMenu: (anchor: View) -> Unit)

		fun setLabel(@StringRes label: Int)

		fun setEnabled(isEnabled: Boolean)

		fun setMenuShown(isShown: Boolean)
	}

	private val context: Context
		get() = host.view.context

	override fun onMenuItemClick(item: MenuItem): Boolean {
		when (item.itemId) {
			R.id.action_incognito -> openReader(isIncognitoMode = true)
			R.id.action_forget -> viewModel.removeFromHistory()
			R.id.action_download -> {
				router.showDownloadDialog(
					manga = setOf(viewModel.getMangaOrNull() ?: return false),
					snackbarHost = host.view,
				)
			}

			Menu.NONE -> {
				val branch = viewModel.branches.value.getOrNull(item.order) ?: return false
				viewModel.setSelectedBranch(branch.name)
			}

			else -> return false
		}
		return true
	}

	override fun onDismiss(menu: PopupMenu?) {
		host.setMenuShown(false)
	}

	fun attach(lifecycleOwner: LifecycleOwner) {
		host.setOnClickListeners(
			onRead = { openReader(isIncognitoMode = false) },
			onMenu = ::showMenu,
		)
		combine(viewModel.isLoading, viewModel.historyInfo, ::Pair)
			.observe(lifecycleOwner) { (isLoading, historyInfo) ->
				onHistoryChanged(isLoading, historyInfo)
			}
	}

	private fun showMenu(anchor: View) {
		val menu = PopupMenu(context, anchor)
		menu.inflate(R.menu.popup_read)
		prepareMenu(menu.menu)
		menu.setOnMenuItemClickListener(this)
		menu.setForceShowIcon(true)
		menu.setOnDismissListener(this)
		if (menu.menu.hasVisibleItems()) {
			host.setMenuShown(true)
			menu.show()
		} else {
			host.setMenuShown(false)
		}
	}

	private fun prepareMenu(menu: Menu) {
		MenuCompat.setGroupDividerEnabled(menu, true)
		menu.populateBranchList()
		val history = viewModel.historyInfo.value
		menu.findItem(R.id.action_incognito)?.isVisible = !history.isIncognitoMode
		menu.findItem(R.id.action_forget)?.isVisible = history.history != null
		menu.findItem(R.id.action_download)?.isVisible = viewModel.getMangaOrNull()?.isLocal == false
	}

	private fun openReader(isIncognitoMode: Boolean) {
		val manga = viewModel.getMangaOrNull() ?: return
		if (viewModel.historyInfo.value.isChapterMissing) {
			Snackbar.make(host.view, R.string.chapter_is_missing, Snackbar.LENGTH_SHORT)
				.show() // TODO
		} else {
			val intentBuilder = ReaderIntent.Builder(context)
				.manga(manga)
				.branch(viewModel.selectedBranchValue)
			if (isIncognitoMode) {
				intentBuilder.incognito()
			}
			router.openReader(intentBuilder.build())
			if (isIncognitoMode) {
				Toast.makeText(context, R.string.incognito_mode, Toast.LENGTH_SHORT).show()
			}
		}
	}

	private fun onHistoryChanged(isLoading: Boolean, info: HistoryInfo) {
		val isChaptersLoading = isLoading && (info.totalChapters <= 0 || info.isChapterMissing)
		host.setLabel(
			when {
				isChaptersLoading -> R.string.loading_
				info.isIncognitoMode -> R.string.incognito
				info.canContinue -> R.string._continue
				else -> R.string.read
			},
		)
		host.setEnabled(!isChaptersLoading && info.isValid)
	}

	private fun Menu.populateBranchList() {
		val branches = viewModel.branches.value
		if (branches.size <= 1) {
			return
		}
		for ((i, branch) in branches.withIndex()) {
			val title = buildSpannedString {
				if (branch.isCurrent) {
					inSpans(
						ImageSpan(
							context,
							R.drawable.ic_current_chapter,
							DynamicDrawableSpan.ALIGN_BASELINE,
						),
					) {
						append(' ')
					}
					append(' ')
				}
				append(branch.name ?: context.getString(R.string.system_default))
				append(' ')
				append(' ')
				inSpans(
					ForegroundColorSpan(
						context.getThemeColor(
							android.R.attr.textColorSecondary,
							Color.LTGRAY,
						),
					),
					RelativeSizeSpan(0.74f),
				) {
					append(branch.count.toString())
				}
			}
			val item = add(R.id.group_branches, Menu.NONE, i, title)
			item.isCheckable = true
			item.isChecked = branch.isSelected
		}
		setGroupCheckable(R.id.group_branches, true, true)
	}
}

/** Material's split button of the details: the leading button reads, the trailing one opens the menu. */
private class SplitButtonHost(private val splitButton: MaterialSplitButton) : ReadButtonDelegate.Host {

	private val buttonRead = splitButton[0] as MaterialButton
	private val buttonMenu = splitButton[1] as MaterialButton

	override val view: View
		get() = splitButton

	override fun setOnClickListeners(onRead: () -> Unit, onMenu: (anchor: View) -> Unit) {
		buttonRead.setOnClickListener { onRead() }
		buttonMenu.setOnClickListener { onMenu(buttonMenu) }
	}

	override fun setLabel(label: Int) = buttonRead.setText(label)

	override fun setEnabled(isEnabled: Boolean) {
		splitButton.isEnabled = isEnabled
	}

	override fun setMenuShown(isShown: Boolean) {
		buttonMenu.isChecked = isShown
	}
}

/** Kototoro's read pill: tapping it reads, its chevron opens the menu and splits the pill while the menu shows. */
private class PillDockHost(private val dock: DetailsPillDock) : ReadButtonDelegate.Host {

	override val view: View
		get() = dock

	override fun setOnClickListeners(onRead: () -> Unit, onMenu: (anchor: View) -> Unit) {
		dock.onReadClick = onRead
		dock.onMenuClick = onMenu
	}

	override fun setLabel(label: Int) = dock.setReadLabel(label)

	override fun setEnabled(isEnabled: Boolean) = dock.setReadEnabled(isEnabled)

	override fun setMenuShown(isShown: Boolean) = dock.setMenuExpanded(isShown)
}
