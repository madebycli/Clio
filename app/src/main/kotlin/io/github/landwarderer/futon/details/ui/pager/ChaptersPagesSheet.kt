package io.github.landwarderer.futon.details.ui.pager

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.view.ActionMode
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.FlowCollector
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.RelativeCornerSize
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.exceptions.resolve.SnackbarErrorObserver
import io.github.landwarderer.futon.core.model.isNovel
import io.github.landwarderer.futon.core.nav.AppRouter
import io.github.landwarderer.futon.core.nav.router
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.ui.sheet.AdaptiveSheetBehavior.Companion.STATE_COLLAPSED
import io.github.landwarderer.futon.core.ui.sheet.AdaptiveSheetBehavior.Companion.STATE_DRAGGING
import io.github.landwarderer.futon.core.ui.sheet.AdaptiveSheetBehavior.Companion.STATE_EXPANDED
import io.github.landwarderer.futon.core.ui.sheet.AdaptiveSheetBehavior.Companion.STATE_SETTLING
import io.github.landwarderer.futon.core.ui.sheet.AdaptiveSheetCallback
import io.github.landwarderer.futon.core.ui.sheet.BaseAdaptiveSheet
import io.github.landwarderer.futon.core.ui.util.ActionModeListener
import io.github.landwarderer.futon.core.ui.util.RecyclerViewOwner
import io.github.landwarderer.futon.core.ui.util.ReversibleActionObserver
import io.github.landwarderer.futon.core.util.ext.doOnPageChanged
import io.github.landwarderer.futon.core.util.ext.findCurrentPagerFragment
import io.github.landwarderer.futon.core.util.ext.getThemeColor
import io.github.landwarderer.futon.core.util.ext.menuView
import io.github.landwarderer.futon.core.util.ext.observe
import io.github.landwarderer.futon.core.util.ext.observeEvent
import io.github.landwarderer.futon.core.util.ext.recyclerView
import io.github.landwarderer.futon.core.util.ext.smoothScrollToTop
import io.github.landwarderer.futon.databinding.SheetChaptersPagesBinding
import io.github.landwarderer.futon.details.ui.DetailsViewModel
import io.github.landwarderer.futon.details.ui.ReadButtonDelegate
import io.github.landwarderer.futon.download.ui.worker.DownloadStartedObserver
import javax.inject.Inject
import com.google.android.material.R as materialR

@AndroidEntryPoint
class ChaptersPagesSheet : BaseAdaptiveSheet<SheetChaptersPagesBinding>(),
	TabLayout.OnTabSelectedListener,
	ActionModeListener,
	AdaptiveSheetCallback {

	@Inject
	lateinit var settings: AppSettings

	private val viewModel by ChaptersPagesViewModel.ActivityVMLazy(this)
	private var chapterMenuProvider: ChapterPagesMenuProvider? = null
	private var actionModeSheetLocked = false

	/** Kototoro's floating pills take the place of the tabs and the split button. */
	private var isPillDock = false

	/** The last settled or ongoing state of the sheet, for the compact dock. */
	private var sheetState = STATE_COLLAPSED

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): SheetChaptersPagesBinding {
		return SheetChaptersPagesBinding.inflate(inflater, container, false)
	}

	override fun onViewBindingCreated(binding: SheetChaptersPagesBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		disableFitToContents()

		val args = arguments ?: Bundle.EMPTY
		var defaultTab = args.getInt(AppRouter.KEY_TAB, settings.defaultDetailsTab)
		val isNovel = viewModel.mangaDetails.value?.isNovel == true || viewModel.manga.value?.isNovel == true
		val isPagesTabEnabled = settings.isPagesTabEnabled && !isNovel
		val adapter = ChaptersPagesAdapter(this, isPagesTabEnabled)
		if (!adapter.isPagesTabEnabled) {
			defaultTab = (defaultTab - 1).coerceAtLeast(TAB_CHAPTERS)
		}
		isPillDock = settings.isDetailsPillDockEnabled
		(viewModel as? DetailsViewModel)?.let { dvm ->
			if (isPillDock) {
				ReadButtonDelegate(binding.pillDock, dvm, router)
			} else {
				ReadButtonDelegate(binding.splitButtonRead, dvm, router)
			}.attach(viewLifecycleOwner)
		}
		binding.pager.offscreenPageLimit = adapter.itemCount
		binding.pager.recyclerView?.isNestedScrollingEnabled = false
		binding.pager.adapter = adapter
		binding.pager.doOnPageChanged(::onPageChanged)
		TabLayoutMediator(binding.tabs, binding.pager, adapter).attach()
		binding.tabs.addOnTabSelectedListener(this)
		binding.pager.setCurrentItem(defaultTab, false)
		binding.tabs.isVisible = adapter.itemCount > 1 && !isPillDock
		if (isPillDock) {
			bindPillDock(binding, adapter.isPagesTabEnabled)
		}

		val menuProvider = ChapterPagesMenuProvider(viewModel, this, binding.pager, settings) {
			binding.toolbar.invalidateMenu()
		}
		chapterMenuProvider = menuProvider
		viewLifecycleOwner.lifecycle.addObserver(object : DefaultLifecycleObserver {
			override fun onDestroy(owner: LifecycleOwner) {
				menuProvider.dispose()
				chapterMenuProvider = null
				if (actionModeSheetLocked) {
					actionModeSheetLocked = false
					unlock()
				}
			}
		})
		onBackPressedDispatcher.addCallback(viewLifecycleOwner, menuProvider)
		binding.toolbar.addMenuProvider(menuProvider)

		val menuInvalidator = FlowCollector<Any?> { menuProvider.requestMenuRefresh() }
		viewModel.isChaptersReversed.observe(viewLifecycleOwner, menuInvalidator)
		viewModel.isChaptersInGridView.observe(viewLifecycleOwner, menuInvalidator)
		viewModel.isDownloadedOnly.observe(viewLifecycleOwner, menuInvalidator)
		viewModel.isMergeRepeatedChapters.observe(viewLifecycleOwner, menuInvalidator)
		viewModel.showMergeRepeatedChapters.observe(viewLifecycleOwner, menuInvalidator)

		actionModeDelegate?.addListener(this, viewLifecycleOwner)
		if (actionModeDelegate?.isActionModeStarted == true) {
			view?.post(::lockForActionModeIfActive)
		}
		addSheetCallback(this, viewLifecycleOwner)

		viewModel.newChaptersCount.observe(viewLifecycleOwner, ::onNewChaptersChanged)
		if (dialog != null) {
			viewModel.onError.observeEvent(viewLifecycleOwner, SnackbarErrorObserver(binding.pager, this))
			viewModel.onActionDone.observeEvent(viewLifecycleOwner, ReversibleActionObserver(binding.pager))
			viewModel.onDownloadStarted.observeEvent(viewLifecycleOwner, DownloadStartedObserver(binding.pager))
		} else {
			PeekHeightController(
				views = arrayOf(binding.headerBar, binding.toolbar),
				// The gap from the collapsed pills to the navigation bar, as set; 6 dp of it is the dock's own padding.
				extraBottom = if (isPillDock) {
					((settings.detailsPillDockGap - PILL_DOCK_PADDING_DP) * resources.displayMetrics.density).toInt()
				} else {
					0
				},
			).attach()
		}
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat = insets

	override fun onStateChanged(sheet: View, newState: Int) {
        val binding = viewBinding ?: return
        binding.layoutTouchBlock.isTouchEventsAllowed = dialog != null || newState != STATE_COLLAPSED
		sheetState = newState
		if (isPillDock && newState != STATE_COLLAPSED) {
			// Kototoro's compact dock belongs to the collapsed sheet only.
			binding.pillDock.setCompact(false)
		}
        if (newState == STATE_DRAGGING || newState == STATE_SETTLING) {
            return
        }
		val isActionModeStarted = actionModeDelegate?.isActionModeStarted == true
		binding.toolbar.menuView?.isVisible = newState == STATE_EXPANDED && !isActionModeStarted
		val isReadShown = newState != STATE_EXPANDED && !isActionModeStarted && viewModel is DetailsViewModel
		if (isPillDock) {
			binding.splitButtonRead.isVisible = false
			// Settled at either end; in between (half open) the last slide offset already holds.
			if (dialog == null && (newState == STATE_COLLAPSED || newState == STATE_EXPANDED)) {
				revealPillPane(if (newState == STATE_COLLAPSED) 0f else 1f)
			}
			applyPillDockState(newState)
		} else {
			binding.splitButtonRead.isVisible = isReadShown
		}
	}

	/**
	 * Kototoro's dock follows the sheet: half open it shows the read pill; fully open the read pill shrinks into the
	 * tools pill (here the toolbar's search and menu, drawn as a pill); in action mode neither shows.
	 */
	private fun applyPillDockState(state: Int) {
		val binding = viewBinding ?: return
		val dock = binding.pillDock
		val menuView = binding.toolbar.menuView
		val isActionModeStarted = actionModeDelegate?.isActionModeStarted == true
		val hasRead = viewModel is DetailsViewModel
		when {
			isActionModeStarted -> {
				menuView?.isVisible = false
				dock.setReadVisible(false)
			}

			state == STATE_EXPANDED -> {
				dock.setReadVisible(hasRead)
				if (!hasRead) {
					menuView?.isVisible = true
					return
				}
				val toolsWidth = toolsPillWidth()
				val toolsImage = toolsPillImage()
				menuView?.isVisible = false
				// Kototoro's swap: the read pill turns into the tools pill at once and shrinks to it; on arrival the real
				// tools take the place of their picture, unseen.
				dock.setToolsMode(isTools = true, toolsWidth = toolsWidth, toolsImage = toolsImage) {
					viewBinding?.toolbar?.menuView?.isVisible = true
				}
			}

			else -> {
				menuView?.isVisible = false
				dock.setReadVisible(hasRead)
				dock.setToolsMode(isTools = false, toolsWidth = toolsPillWidth())
			}
		}
	}

	override fun onSlide(sheet: View, slideOffset: Float) {
		if (isPillDock && dialog == null) {
			revealPillPane(slideOffset)
		}
	}

	override fun onDestroyView() {
		if (isPillDock && dialog == null) {
			fadeDetailsContent(0f)
			activity?.findViewById<View>(R.id.navbarDim)?.isVisible = true
		}
		super.onDestroyView()
	}

	/**
	 * Kototoro's pane under the modern dock fades in and rises 18 dp as the sheet opens:
	 * reveal = (eased(progress) - 0.04) / 0.28, with the smoothstep easing of easedOpacityProgress.
	 */
	private fun revealPillPane(progress: Float) {
		val binding = viewBinding ?: return
		val pane = binding.layoutTouchBlock
		val p = progress.coerceIn(0f, 1f)
		val eased = p * p * (3f - 2f * p)
		val reveal = ((eased - 0.04f) / 0.28f).coerceIn(0f, 1f)
		pane.alpha = reveal
		pane.translationY = PILL_PANE_RISE_DP * resources.displayMetrics.density * (1f - reveal)
		// Kototoro's dock straightens from 98 % height as the sheet opens.
		binding.pillDock.scaleY = 0.98f + 0.02f * eased
		fadeDetailsContent(p)
	}

	/**
	 * Kototoro's compact dock: scrolling the details down by 32 dp while the sheet is collapsed narrows the pills,
	 * scrolling back up by 16 dp widens them; each turn of direction starts counting anew.
	 */
	private fun watchDetailsScroll(dock: DetailsPillDock) {
		val scrollView = activity?.findViewById<View>(R.id.scrollView) ?: return
		val density = resources.displayMetrics.density
		val collapseAt = (PILL_COMPACT_COLLAPSE_DP * density).toInt()
		val expandAt = (PILL_COMPACT_EXPAND_DP * density).toInt()
		var lastY = scrollView.scrollY
		var accumulated = 0
		val listener = android.view.ViewTreeObserver.OnScrollChangedListener {
			val y = scrollView.scrollY
			val delta = y - lastY
			lastY = y
			if (delta == 0) {
				return@OnScrollChangedListener
			}
			if (sheetState != STATE_COLLAPSED) {
				accumulated = 0
				return@OnScrollChangedListener
			}
			accumulated = when {
				delta > 0 && accumulated < 0 -> delta
				delta < 0 && accumulated > 0 -> delta
				else -> accumulated + delta
			}
			when {
				accumulated >= collapseAt -> {
					dock.setCompact(true)
					accumulated = 0
				}

				accumulated <= -expandAt -> {
					dock.setCompact(false)
					accumulated = 0
				}
			}
		}
		scrollView.viewTreeObserver.addOnScrollChangedListener(listener)
		viewLifecycleOwner.lifecycle.addObserver(object : DefaultLifecycleObserver {
			override fun onDestroy(owner: LifecycleOwner) {
				scrollView.viewTreeObserver.removeOnScrollChangedListener(listener)
			}
		})
	}

	/** Kototoro fades the details screen under the sheet out as the sheet opens (alpha = 1 - expansion progress). */
	private fun fadeDetailsContent(progress: Float) {
		val activity = activity ?: return
		// The classic sheet's strip in its own colour behind the navigation bar has no place under floating pills.
		activity.findViewById<View>(R.id.navbarDim)?.isVisible = false
		val alpha = 1f - progress
		activity.findViewById<View>(R.id.appbar)?.alpha = alpha
		activity.findViewById<View>(R.id.swipeRefreshLayout)?.alpha = alpha
	}

	/** A picture of the toolbar's search and menu without their pill, which the shrinking read pill carries. */
	private fun toolsPillImage(): Bitmap? {
		val menuView = viewBinding?.toolbar?.menuView ?: return null
		val width = menuView.measuredWidth
		val height = menuView.measuredHeight
		if (width <= 0 || height <= 0) {
			return null
		}
		val wasShown = menuView.visibility
		menuView.visibility = View.VISIBLE
		menuView.layout(0, 0, width, height)
		val background = menuView.background
		menuView.background = null
		val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
		menuView.draw(Canvas(bitmap))
		menuView.background = background
		menuView.visibility = wasShown
		return bitmap
	}

	/** The width of the toolbar's search and menu as a pill, which the read pill shrinks to. */
	private fun toolsPillWidth(): Int {
		val menuView = viewBinding?.toolbar?.menuView
		val height = (PILL_HEIGHT_DP * resources.displayMetrics.density).toInt()
		val measured = menuView?.let {
			it.measure(
				View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
				View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
			)
			it.measuredWidth
		} ?: 0
		return measured.takeIf { it > 0 }
			?: (DETAILS_DOCK_TOOLS_WIDTH_DP * resources.displayMetrics.density).toInt()
	}

	/**
	 * The look of Kototoro's modern details: the pills float over the details screen without the sheet's surface
	 * behind them, the chapter list below is a card of its own, and the toolbar's actions sit on a pill.
	 */
	private fun applyPillDockChrome(binding: SheetChaptersPagesBinding) {
		val density = resources.displayMetrics.density
		fun dp(value: Float) = (value * density).toInt()
		val surface = requireContext().getThemeColor(materialR.attr.colorSurfaceContainerLow)
		// The row of the pills takes the toolbar's whole width; the tools pill ends where the read pill ends.
		// No drag handle: the floating pills are what one drags. The bar keeps its room, above the pills when collapsed
		// and under the status bar when open, as Kototoro's dock keeps the handle's.
		binding.headerBar.visibility = View.INVISIBLE
		binding.toolbar.setContentInsetsRelative(0, 0)
		binding.toolbar.setPaddingRelative(0, binding.toolbar.paddingTop, dp(8f), binding.toolbar.paddingBottom)
		binding.toolbar.background = null
		binding.toolbar.clipChildren = false
		binding.toolbar.clipToPadding = false
		(binding.pillDock.parent as? ViewGroup)?.let { row ->
			row.clipChildren = false
			(row.layoutParams as? ViewGroup.MarginLayoutParams)?.marginEnd = 0
		}
		binding.pillDock.setPaddingRelative(
			binding.pillDock.paddingStart,
			binding.pillDock.paddingTop,
			0,
			binding.pillDock.paddingBottom,
		)
		// The chapter list: a card with round corners 12 dp below the dock (ModernDetailsDockExpandedPanelGap).
		binding.layoutTouchBlock.background = MaterialShapeDrawable(
			ShapeAppearanceModel.builder().setAllCornerSizes(PILL_PANE_CORNER_DP * density).build(),
		).apply {
			fillColor = ColorStateList.valueOf(surface)
		}
		binding.layoutTouchBlock.clipToOutline = true
		binding.layoutTouchBlock.elevation = PILL_PANE_ELEVATION_DP * density
		(binding.layoutTouchBlock.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin =
			dp(PILL_PANE_GAP_DP) - binding.pillDock.paddingBottom
		// The sheet itself has no surface any more. BottomSheetBehavior sets its background on the first layout only.
		val sheet = view?.parent as? View
		if (dialog == null && sheet != null) {
			sheet.doOnLayout {
				it.background = null
				it.elevation = 0f
			}
		}
	}

	/** Kototoro's tools pill: the toolbar's search and menu on a round surface with the dock's shadow. */
	private fun styleToolsPill(binding: SheetChaptersPagesBinding) {
		val menuView = binding.toolbar.menuView ?: return
		if (menuView.getTag(R.id.pill_dock) != null) {
			return
		}
		menuView.setTag(R.id.pill_dock, true)
		val density = resources.displayMetrics.density
		menuView.background = MaterialShapeDrawable(
			ShapeAppearanceModel.builder().setAllCornerSizes(RelativeCornerSize(0.5f)).build(),
		).apply {
			fillColor = ColorStateList.valueOf(requireContext().getThemeColor(materialR.attr.colorSurfaceContainerHigh))
		}
		menuView.elevation = PILL_TOOLS_ELEVATION_DP * density
		val padding = (PILL_TOOLS_PADDING_DP * density).toInt()
		menuView.setPaddingRelative(padding, 0, padding, 0)
		menuView.layoutParams = menuView.layoutParams.apply {
			height = (PILL_HEIGHT_DP * density).toInt()
		}
	}

	/** The pill dock: its tabs follow the pager both ways, and a tap on the tab in use scrolls to the top. */
	private fun bindPillDock(binding: SheetChaptersPagesBinding, hasPages: Boolean) {
		val dock = binding.pillDock
		dock.isVisible = true
		if (dialog == null) {
			watchDetailsScroll(dock)
		}
		binding.splitButtonRead.isVisible = false
		applyPillDockChrome(binding)
		binding.toolbar.viewTreeObserver.addOnGlobalLayoutListener { viewBinding?.let(::styleToolsPill) }
		dock.setReadVisible(viewModel is DetailsViewModel)
		dock.setTabs(hasPages)
		// Without the pages tab the pager holds chapters and bookmarks; the dock always counts all three.
		fun tabOf(position: Int) = if (!hasPages && position >= TAB_PAGES) position + 1 else position
		fun positionOf(tab: Int) = if (!hasPages && tab >= TAB_PAGES) tab - 1 else tab
		dock.setSelectedTab(tabOf(binding.pager.currentItem))
		binding.pager.doOnPageChanged { dock.setSelectedTab(tabOf(it)) }
		dock.onTabClick = { tab ->
			val position = positionOf(tab)
			if (binding.pager.currentItem == position) {
				onTabReselected(null)
			} else {
				binding.pager.currentItem = position
			}
		}
	}

	override fun onActionModeStarted(mode: ActionMode) {
		viewBinding?.toolbar?.menuView?.isVisible = false
		if (isPillDock) {
			applyPillDockState(behavior?.state ?: STATE_EXPANDED)
		}
		view?.post(::lockForActionModeIfActive)
	}

	private fun lockForActionModeIfActive() {
		if (!actionModeSheetLocked && actionModeDelegate?.isActionModeStarted == true && viewBinding != null) {
			actionModeSheetLocked = true
			expandAndLock()
		}
	}

	override fun onActionModeFinished(mode: ActionMode) {
		if (actionModeSheetLocked) {
			actionModeSheetLocked = false
			unlock()
		}
		val state = behavior?.state ?: STATE_EXPANDED
		if (isPillDock) {
			applyPillDockState(state)
			return
		}
		viewBinding?.toolbar?.menuView?.isVisible = state != STATE_COLLAPSED
	}

	override fun onTabSelected(tab: TabLayout.Tab?) = Unit

	override fun onTabUnselected(tab: TabLayout.Tab?) = Unit

	override fun onTabReselected(tab: TabLayout.Tab?) {
		val f = childFragmentManager.findCurrentPagerFragment(
			viewBinding?.pager ?: return,
		) as? RecyclerViewOwner ?: return
		f.recyclerView?.smoothScrollToTop()
	}

	override fun expandAndLock() {
		super.expandAndLock()
		adjustLockState()
	}

	override fun unlock() {
		super.unlock()
		adjustLockState()
	}

	private fun adjustLockState() {
		viewBinding?.run {
			pager.isUserInputEnabled = !isLocked
			if (isPillDock) {
				pillDock.setTabsVisible(!isLocked)
				return@run
			}
			tabs.visibility = when {
				(pager.adapter?.itemCount ?: 0) <= 1 -> View.GONE
				isLocked -> View.INVISIBLE
				else -> View.VISIBLE
			}
		}
	}

	private fun onPageChanged(position: Int) {
		chapterMenuProvider?.requestMenuRefresh() ?: viewBinding?.toolbar?.invalidateMenu()
		settings.lastDetailsTab = position
	}

	private fun onNewChaptersChanged(counter: Int) {
		if (isPillDock) {
			viewBinding?.pillDock?.setNewChapters(counter)
			return
		}
		val tab = viewBinding?.tabs?.getTabAt(0) ?: return
		if (counter == 0) {
			tab.removeBadge()
		} else {
			val badge = tab.orCreateBadge
			badge.number = counter
		}
	}

	companion object {

		const val TAB_CHAPTERS = 0
		const val TAB_PAGES = 1
		const val TAB_BOOKMARKS = 2

		/** Kototoro's pane: 28 dp corners, 12 dp below the dock (ModernDetailsDockExpandedPanelGap). */
		private const val PILL_PANE_CORNER_DP = 28f
		private const val PILL_PANE_GAP_DP = 12f
		private const val PILL_PANE_ELEVATION_DP = 6f
		private const val PILL_PANE_RISE_DP = 18f

		/** ExpandedPaneUtilityDock: 52 dp high, 4 dp padding, the container's 6 dp shadow. */
		private const val PILL_DOCK_PADDING_DP = 6f
		private const val PILL_COMPACT_COLLAPSE_DP = 32f
		private const val PILL_COMPACT_EXPAND_DP = 16f
		private const val PILL_HEIGHT_DP = 52f
		private const val PILL_TOOLS_PADDING_DP = 4f
		private const val PILL_TOOLS_ELEVATION_DP = 6f
	}
}
