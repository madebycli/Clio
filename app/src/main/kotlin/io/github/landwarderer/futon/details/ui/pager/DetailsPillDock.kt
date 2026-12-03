// The look, the numbers and the motion follow Kototoro's modern details dock
// (https://github.com/Kototoro-app/Kototoro, Apache License 2.0):
//   app/src/main/kotlin/org/skepsun/kototoro/details/ui/compose/DetailsDock.kt
//     DetailsPaneActionsRow (the tabs dock), DetailsDockActionButton, ReadDock
//   app/src/main/kotlin/org/skepsun/kototoro/details/ui/compose/DetailsPane.kt (DetailsDockContainer)
//   app/src/main/kotlin/org/skepsun/kototoro/details/ui/compose/DetailsScreen.kt (ModernDetailsDock* sizes)
// Kototoro draws it with Jetpack Compose; Clio's details screen is built with Views, so the composables were rebuilt as
// Views with the same sizes, colours and animations. The source bar and "collapse all" below it are not part of this.
package io.github.landwarderer.futon.details.ui.pager

import android.animation.ArgbEvaluator
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.badge.BadgeDrawable
import com.google.android.material.badge.BadgeUtils
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.util.ext.getThemeColor
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import com.google.android.material.R as materialR

/** ModernDetailsDockTabButtonWidth, ModernDetailsDockTabSpacing and the dock's padding in Kototoro. */
private const val TAB_BUTTON_DP = 42f
private const val TAB_SPACING_DP = 2f
private const val TABS_PADDING_DP = 5f
private const val TABS_CORNER_DP = 32f
private const val TABS_ELEVATION_DP = 6f
private const val DOCK_GAP_DP = 8f

/** ReadDock: 52 dp high, the trailing part 40 dp wide (ModernDetailsDockMoreButtonWidth), 4 dp shadow. */
private const val READ_HEIGHT_DP = 52f
private const val MORE_WIDTH_DP = 40f
private const val READ_ELEVATION_DP = 4f
private const val READ_ICON_DP = 22f
private const val READ_LABEL_GAP_DP = 8f
private const val READ_PADDING_DP = 6f
private const val READ_ALPHA = 0.96f
private const val BADGE_ROOM_DP = 8f
private const val DIVIDER_ALPHA = 0.22f
private const val DIVIDER_HEIGHT_DP = 24f

/** The gap that opens between the two halves while the menu is shown (8 dp, 0 dp otherwise in the modern style). */
private const val OPEN_GAP_DP = 8f

/** DetailsDockActionButton: the selected colour fades over 220 ms with FastOutSlowInEasing. */
private const val SELECTION_COLOR_MS = 220L

/** Material 3's fast effects (KototoroMotion.fadeFast) for the divider. */
private const val DIVIDER_FADE_MS = 150L

/** ModernDetailsDockToolsWidth: the tools pill of the expanded sheet. */
const val DETAILS_DOCK_TOOLS_WIDTH_DP = 92f

/** ModernDetailsDockCompactPrimaryWidth: the read pill while the details are scrolled down. */
private const val COMPACT_READ_WIDTH_DP = 112f

/** The read label leaving (KototoroMotion.tweenEaseOut(320) with fadeFast) and coming back (380 ms, fadeDefault). */
private const val LABEL_EXIT_MS = 320L
private const val LABEL_EXIT_FADE_MS = 150L
private const val LABEL_ENTER_FADE_MS = 220L

/** ModernDetailsDockAnimationDurationMillis: tabs appearing, disappearing and the dock changing width. */
private const val DOCK_ANIMATION_MS = 380L

/**
 * Compose's default spring for animateIntAsState / animateDpAsState (no bounce, StiffnessMedium = 1500), which
 * Kototoro uses for the corners and the gap of the read dock. Critically damped, so it never overshoots.
 */
private const val SPRING_STIFFNESS = 1500f
private const val SPRING_DURATION_MS = 260L

/**
 * Kototoro's floating details dock above the chapter list: a pill with the Chapters, Pages and Bookmarks tabs, and the
 * read pill with the trailing menu button. While the menu is open the read pill splits into two pills: their inner
 * corners round off, a gap opens between them and the divider fades out, as in Kototoro.
 */
class DetailsPillDock @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

	private val density = resources.displayMetrics.density
	private fun dp(value: Float) = (value * density).roundToInt()

	private val onSurface = context.getThemeColor(materialR.attr.colorOnSurface)
	private val primary = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
	private val onPrimary = context.getThemeColor(materialR.attr.colorOnPrimary)

	/** Called with the tab's index (0 chapters, 1 pages, 2 bookmarks) when a tab is tapped. */
	var onTabClick: ((index: Int) -> Unit)? = null

	/** Called when the read pill is tapped. */
	var onReadClick: (() -> Unit)? = null

	/** Called with the trailing button when it is tapped, to show the menu anchored to it. */
	var onMenuClick: ((anchor: View) -> Unit)? = null

	private val tabsDock = PillContainer(context).apply {
		radius = TABS_CORNER_DP * density
		color = context.getThemeColor(materialR.attr.colorSurfaceContainerHigh)
		elevation = TABS_ELEVATION_DP * density
	}
	private val tabsRow = LinearLayout(context).apply {
		orientation = HORIZONTAL
		gravity = Gravity.CENTER_VERTICAL
		setPadding(dp(TABS_PADDING_DP), dp(TABS_PADDING_DP), dp(TABS_PADDING_DP), dp(TABS_PADDING_DP))
	}
	private val tabs = ArrayList<TabButton>(3)
	private var selectedTab = -1

	private val readPart = PillContainer(context)
	private val morePart = PillContainer(context)
	private val readIcon = ImageView(context)
	private val readLabel = TextView(context)
	private val moreIcon = ImageView(context)
	private val divider = View(context)
	/** The read pill and its menu part; while it is the shrinking tools pill it carries their picture at its end. */
	private val readDock = object : LinearLayout(context) {
		override fun dispatchDraw(canvas: Canvas) {
			super.dispatchDraw(canvas)
			toolsDrawable?.draw(canvas)
		}
	}
	private val readContent = LinearLayout(context)
	private val surfaceHigh = context.getThemeColor(materialR.attr.colorSurfaceContainerHigh)
	private val readFill = ColorUtils.setAlphaComponent(primary, (READ_ALPHA * 255).roundToInt())

	/** Whether the primary dock is the tools pill of the fully expanded sheet (see [setToolsMode]). */
	private var isTools = false
	/** What [setReadVisible] last asked for, which the tools pill of the expanded sheet overrides while it shows. */
	private var isReadShown = true
	private var toolsAnimator: ValueAnimator? = null
	private var toolsDrawable: android.graphics.drawable.Drawable? = null

	/**
	 * Kototoro's compact dock (isModernDockCompact): 0 normal, 1 while the details are scrolled down with the sheet
	 * collapsed. The tabs dock shrinks to the selected tab and the read pill to an icon pill at the end.
	 */
	private var compactProgress = 0f
	private var isCompact = false
	private var compactAnimator: ValueAnimator? = null
	private var labelAnimator: ValueAnimator? = null
	private var compactTabsFrom = 0
	private var compactReadFrom = 0

	/** 0 while the menu is closed, 1 while it is open; drives the corners and the gap. */
	private var openProgress = 0f
	private var dividerAlpha = DIVIDER_ALPHA
	private var openAnimator: ValueAnimator? = null
	private var dividerAnimator: ValueAnimator? = null

	init {
		orientation = HORIZONTAL
		gravity = Gravity.CENTER_VERTICAL
		clipChildren = false
		clipToPadding = false
		// Room for the shadows of the pills.
		val shadow = dp(TABS_ELEVATION_DP)
		setPadding(dp(8f), shadow / 2, dp(8f), shadow)

		tabsDock.addView(tabsRow, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

		addView(tabsDock, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

		readDock.orientation = HORIZONTAL
		readDock.clipChildren = false
		readDock.clipToPadding = false
		addView(
			readDock,
			LayoutParams(0, dp(READ_HEIGHT_DP), 1f).apply { marginStart = dp(DOCK_GAP_DP) },
		)
		setUpReadPart()
		setUpMorePart()
		applyReadShapes()
	}

	private fun setUpReadPart() {
		readPart.color = readFill
		readPart.elevation = READ_ELEVATION_DP * density
		val content = readContent.apply {
			orientation = HORIZONTAL
			gravity = Gravity.CENTER
		}
		readIcon.setImageResource(R.drawable.ic_read)
		readIcon.imageTintList = ColorStateList.valueOf(onPrimary)
		content.addView(readIcon, LinearLayout.LayoutParams(dp(READ_ICON_DP), dp(READ_ICON_DP)))
		TextViewCompat.setTextAppearance(readLabel, materialR.style.TextAppearance_Material3_LabelLarge)
		readLabel.setTextColor(onPrimary)
		readLabel.maxLines = 1
		readLabel.ellipsize = android.text.TextUtils.TruncateAt.END
		content.addView(
			readLabel,
			LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
				marginStart = dp(READ_LABEL_GAP_DP)
			},
		)
		readPart.setPadding(dp(READ_PADDING_DP), 0, dp(READ_PADDING_DP), 0)
		readPart.addView(
			content,
			FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER),
		)
		readPart.isClickable = true
		readPart.isFocusable = true
		readPart.setOnClickListener { onReadClick?.invoke() }
		readDock.addView(readPart, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
	}

	private fun setUpMorePart() {
		morePart.color = readFill
		morePart.elevation = READ_ELEVATION_DP * density
		divider.setBackgroundColor(onPrimary)
		divider.alpha = dividerAlpha
		morePart.addView(
			divider,
			FrameLayout.LayoutParams(dp(1f), dp(DIVIDER_HEIGHT_DP), Gravity.START or Gravity.CENTER_VERTICAL),
		)
		moreIcon.setImageResource(R.drawable.ic_keyboard_arrow_down)
		moreIcon.imageTintList = ColorStateList.valueOf(onPrimary)
		morePart.addView(
			moreIcon,
			FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER),
		)
		morePart.contentDescription = context.getString(R.string.show_menu)
		morePart.isClickable = true
		morePart.isFocusable = true
		morePart.setOnClickListener { onMenuClick?.invoke(it) }
		readDock.addView(morePart, LinearLayout.LayoutParams(dp(MORE_WIDTH_DP), LayoutParams.MATCH_PARENT))
	}

	/**
	 * The tabs to show: chapters, and pages and bookmarks when present. Tabs that come or go grow or shrink from their
	 * start, as Kototoro's AnimatedVisibility(expandHorizontally / shrinkHorizontally) does.
	 */
	fun setTabs(hasPages: Boolean) {
		if (tabs.isEmpty()) {
			addTab(R.drawable.ic_list, R.string.chapters)
			addTab(R.drawable.ic_grid, R.string.pages)
			addTab(R.drawable.ic_bookmark, R.string.bookmarks)
		}
		val pages = tabs[1]
		if (pages.isVisible != hasPages) {
			if (isLaidOut) {
				android.transition.TransitionManager.beginDelayedTransition(
					this,
					android.transition.TransitionSet()
						.addTransition(android.transition.ChangeBounds())
						.addTransition(android.transition.Fade())
						.setDuration(DOCK_ANIMATION_MS)
						.setInterpolator(FastOutSlowInInterpolator()),
				)
			}
			pages.isVisible = hasPages
		}
		updateTabSpacing()
	}

	private fun addTab(@DrawableRes icon: Int, @StringRes title: Int) {
		val index = tabs.size
		val button = TabButton(context, icon, context.getString(title))
		button.setOnClickListener { onTabClick?.invoke(index) }
		tabs += button
		tabsRow.addView(button, LinearLayout.LayoutParams(dp(TAB_BUTTON_DP), dp(TAB_BUTTON_DP)))
	}

	/** 2 dp after every visible tab but the last. */
	private fun updateTabSpacing() {
		val visible = tabs.filter { it.isVisible }
		for (tab in tabs) {
			(tab.layoutParams as LinearLayout.LayoutParams).marginEnd =
				if (tab !== visible.lastOrNull()) dp(TAB_SPACING_DP) else 0
		}
		tabsRow.requestLayout()
	}

	/** Hides the tabs while the sheet is locked (in action mode), keeping their room. */
	fun setTabsVisible(isVisible: Boolean) {
		tabsDock.visibility = if (isVisible) VISIBLE else INVISIBLE
	}

	/** The tab in use, by index among all three; its icon turns to the accent colour. */
	fun setSelectedTab(index: Int) {
		if (index == selectedTab) {
			return
		}
		val isAnimated = selectedTab != -1 && isLaidOut
		selectedTab = index
		for ((i, tab) in tabs.withIndex()) {
			tab.setTint(if (i == index) primary else onSurface, isAnimated)
		}
		if (compactProgress > 0f) {
			fadeCompactTabs(compactProgress)
			tabsRow.animate().translationX(compactTabsShift() * compactProgress)
				.setDuration(DOCK_ANIMATION_MS).setInterpolator(FastOutSlowInInterpolator()).start()
		}
	}

	/** The new chapters counter on the chapters tab, or none at 0. */
	@SuppressLint("UnsafeOptInUsageError")
	fun setNewChapters(count: Int) {
		val tab = tabs.firstOrNull() ?: return
		tab.post {
			if (count <= 0) {
				tab.badge?.let { BadgeUtils.detachBadgeDrawable(it, tab) }
				tab.badge = null
			} else {
				val badge = tab.badge ?: BadgeDrawable.create(context).also {
					tab.badge = it
					BadgeUtils.attachBadgeDrawable(it, tab)
				}
				badge.number = count
			}
		}
	}

	fun setReadLabel(@StringRes label: Int) {
		readLabel.setText(label)
		readPart.contentDescription = readLabel.text
	}

	fun setReadIcon(@DrawableRes icon: Int) {
		readIcon.setImageResource(icon)
	}

	/** As in Kototoro, a disabled pill keeps its look (the label says "Loading…") and only stops taking taps. */
	fun setReadEnabled(isEnabled: Boolean) {
		readPart.isEnabled = isEnabled
		morePart.isEnabled = isEnabled
	}

	/** Shows or hides the read pill, the tabs taking its place, with Kototoro's dock motion. */
	fun setReadVisible(isVisible: Boolean) {
		isReadShown = isVisible
		if (isTools || readDock.isVisible == isVisible) {
			// With the tools pill the read pill is away anyway and comes back, or not, when the tools pill goes.
			return
		}
		if (isLaidOut) {
			android.transition.TransitionManager.beginDelayedTransition(
				this,
				android.transition.TransitionSet()
					.addTransition(android.transition.ChangeBounds())
					.addTransition(android.transition.Fade())
					.setDuration(DOCK_ANIMATION_MS)
					.setInterpolator(FastOutSlowInInterpolator()),
			)
		}
		readDock.isVisible = isVisible
	}

	/**
	 * Kototoro's primary dock in the fully expanded sheet. Kototoro swaps the read pill for the tools pill at once, at
	 * the read pill's width, and animates that width to the tools pill's (ModernDetailsDockToolsWidth) over 380 ms
	 * FastOutSlowIn, the pill keeping its end. Here the swap shows [toolsImage], a picture of the real tools pill, at
	 * the end of the shrinking pill; [onToolsShown] runs on arrival and puts the real tools in its place. With
	 * [isTools] false the read pill comes back at once at the tools pill's width and grows to its own.
	 */
	fun setToolsMode(isTools: Boolean, toolsWidth: Int, toolsImage: Bitmap? = null, onToolsShown: () -> Unit = {}) {
		if (this.isTools == isTools) {
			if (isTools) onToolsShown()
			return
		}
		this.isTools = isTools
		toolsAnimator?.cancel()
		if (compactProgress > 0f || isCompact) {
			isCompact = false
			compactAnimator?.cancel()
			labelAnimator?.cancel()
			applyCompact(0f)
			showLabel(1f)
		}
		val canMorph = isLaidOut && isReadShown && (!isTools || readDock.isVisible)
		if (!canMorph) {
			showReadLook()
			resetReadDockLayout()
			readDock.alpha = 1f
			readDock.isVisible = !isTools && isReadShown
			if (isTools) onToolsShown()
			return
		}
		if (isTools) {
			// The whole place of the read pill, also when its growing back was cut short.
			val available = readDock.width + (readDock.layoutParams as LayoutParams).marginStart - dp(DOCK_GAP_DP)
			readDock.alpha = 1f
			showToolsLook(toolsImage)
			startToolsMorph(available, from = readDock.width, to = toolsWidth) {
				readDock.isVisible = false
				showReadLook()
				resetReadDockLayout()
				onToolsShown()
			}
		} else {
			// The tools pill has gone and the dock gets its full width back on the next layout; the read pill grows from
			// the tools pill's width to that.
			showReadLook()
			readLabel.ellipsize = null
			readLabel.setHorizontallyScrolling(true)
			readDock.alpha = 0f
			readDock.isVisible = true
			resetReadDockLayout()
			doOnNextLayoutOnce {
				if (this.isTools) return@doOnNextLayoutOnce
				val available = readDock.width
				applyReadDockWidth(available, toolsWidth)
				readDock.alpha = 1f
				startToolsMorph(available, from = toolsWidth, to = available) {
					readLabel.setHorizontallyScrolling(false)
					readLabel.ellipsize = android.text.TextUtils.TruncateAt.END
					resetReadDockLayout()
				}
			}
		}
	}

	/** The read pill as the tools pill: its surface and shadow, its own content hidden, the tools at its end. */
	private fun showToolsLook(toolsImage: Bitmap?) {
		readPart.color = surfaceHigh
		morePart.color = surfaceHigh
		readPart.elevation = TABS_ELEVATION_DP * density
		morePart.elevation = TABS_ELEVATION_DP * density
		readContent.visibility = INVISIBLE
		moreIcon.visibility = INVISIBLE
		divider.visibility = INVISIBLE
		toolsDrawable = toolsImage?.let { android.graphics.drawable.BitmapDrawable(resources, it) }
		placeToolsDrawable(readDock.width)
	}

	private fun showReadLook() {
		readPart.color = readFill
		morePart.color = readFill
		readPart.elevation = READ_ELEVATION_DP * density
		morePart.elevation = READ_ELEVATION_DP * density
		readContent.visibility = VISIBLE
		moreIcon.visibility = VISIBLE
		divider.visibility = VISIBLE
		readLabel.setHorizontallyScrolling(false)
		readLabel.ellipsize = android.text.TextUtils.TruncateAt.END
		toolsDrawable = null
		readDock.invalidate()
	}

	/** The picture of the tools sits at the end of the pill, as the tools sit at the end of Kototoro's tools pill. */
	private fun placeToolsDrawable(width: Int) {
		val drawable = toolsDrawable ?: return
		val w = drawable.intrinsicWidth
		val h = drawable.intrinsicHeight
		val top = (readDock.height - h) / 2
		drawable.setBounds(width - w, top, width, top + h)
		readDock.invalidate()
	}

	private fun startToolsMorph(available: Int, from: Int, to: Int, onEnd: () -> Unit) {
		toolsAnimator = ValueAnimator.ofInt(from, to).apply {
			duration = DOCK_ANIMATION_MS
			interpolator = FastOutSlowInInterpolator()
			addUpdateListener { applyReadDockWidth(available, it.animatedValue as Int) }
			addListener(object : android.animation.AnimatorListenerAdapter() {
				private var isCancelled = false
				override fun onAnimationCancel(animation: android.animation.Animator) {
					isCancelled = true
				}

				override fun onAnimationEnd(animation: android.animation.Animator) {
					if (!isCancelled) onEnd()
				}
			})
			start()
		}
	}

	/** The primary dock [width] px wide, its end where the full-width pill ends (Kototoro aligns it to CenterEnd). */
	private fun applyReadDockWidth(available: Int, width: Int) {
		val w = width.coerceIn(dp(MORE_WIDTH_DP), available.coerceAtLeast(dp(MORE_WIDTH_DP)))
		val lp = readDock.layoutParams as LayoutParams
		lp.weight = 0f
		lp.width = w
		lp.marginStart = dp(DOCK_GAP_DP) + (available - w)
		readDock.layoutParams = lp
		placeToolsDrawable(w)
	}

	private fun resetReadDockLayout() {
		val lp = readDock.layoutParams as LayoutParams
		lp.weight = 1f
		lp.width = 0
		lp.marginStart = dp(DOCK_GAP_DP)
		readDock.layoutParams = lp
	}

	private fun doOnNextLayoutOnce(action: () -> Unit) {
		addOnLayoutChangeListener(object : OnLayoutChangeListener {
			override fun onLayoutChange(
				v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int,
			) {
				removeOnLayoutChangeListener(this)
				post(action)
			}
		})
		requestLayout()
	}

	/**
	 * Kototoro's compact dock, for the details scrolled down while the sheet is collapsed: the tabs dock narrows to the
	 * selected tab (5 + 42 + 5 dp) and the read pill to 112 dp at the end, its label going; both in 380 ms
	 * FastOutSlowIn. Scrolling back up brings them back.
	 */
	fun setCompact(isCompact: Boolean) {
		if (this.isCompact == isCompact || isTools) {
			return
		}
		this.isCompact = isCompact
		compactAnimator?.cancel()
		if (!isLaidOut) {
			applyCompact(if (isCompact) 1f else 0f)
			showLabel(if (isCompact) 0f else 1f)
			return
		}
		if (compactProgress == 0f) {
			compactTabsFrom = tabsDock.width
			compactReadFrom = readDock.width
		}
		compactAnimator = ValueAnimator.ofFloat(compactProgress, if (isCompact) 1f else 0f).apply {
			duration = DOCK_ANIMATION_MS
			interpolator = FastOutSlowInInterpolator()
			addUpdateListener { applyCompact(it.animatedValue as Float) }
			start()
		}
		animateLabel(isShown = !isCompact)
	}

	/** Shift of the tab row that brings the selected tab to the start of the narrowed tabs dock. */
	private fun compactTabsShift(): Float {
		val visible = tabs.filter { it.isVisible }
		val index = visible.indexOf(tabs.getOrNull(selectedTab)).coerceAtLeast(0)
		return -index * (dp(TAB_BUTTON_DP) + dp(TAB_SPACING_DP)).toFloat()
	}

	/** The tabs beside the selected one fade out over the first half of the narrowing. */
	private fun fadeCompactTabs(progress: Float) {
		val others = (1f - progress * 2f).coerceIn(0f, 1f)
		val selected = tabs.getOrNull(selectedTab)
		for (tab in tabs) {
			tab.alpha = if (tab === selected) 1f else others
		}
	}

	private fun applyCompact(progress: Float) {
		compactProgress = progress
		tabsDock.isClippingContent = progress > 0f
		val tabsLp = tabsDock.layoutParams as LayoutParams
		val rowLp = tabsRow.layoutParams as FrameLayout.LayoutParams
		if (progress <= 0f) {
			tabsLp.width = LayoutParams.WRAP_CONTENT
			tabsDock.layoutParams = tabsLp
			rowLp.width = LayoutParams.WRAP_CONTENT
			tabsRow.layoutParams = rowLp
			tabsRow.translationX = 0f
			fadeCompactTabs(0f)
			if (!isTools) {
				resetReadDockLayout()
			}
			return
		}
		val inner = width - paddingLeft - paddingRight
		val tabsFrom = compactTabsFrom.takeIf { it > 0 } ?: tabsDock.width
		val tabsTo = 2 * dp(TABS_PADDING_DP) + dp(TAB_BUTTON_DP)
		val tabsWidth = lerp(tabsFrom, tabsTo, progress)
		// The row keeps its full width inside the narrowing pill, which clips it to the selected tab.
		rowLp.width = tabsFrom
		tabsRow.layoutParams = rowLp
		tabsLp.width = tabsWidth
		tabsDock.layoutParams = tabsLp
		tabsRow.translationX = compactTabsShift() * progress
		fadeCompactTabs(progress)
		if (readDock.isVisible) {
			val readFrom = compactReadFrom.takeIf { it > 0 } ?: (inner - tabsFrom - dp(DOCK_GAP_DP))
			val readWidth = lerp(readFrom, dp(COMPACT_READ_WIDTH_DP), progress)
			val lp = readDock.layoutParams as LayoutParams
			lp.weight = 0f
			lp.width = readWidth
			// The read pill keeps its end at the dock's end (Kototoro aligns it to CenterEnd).
			lp.marginStart = (inner - tabsWidth - readWidth).coerceAtLeast(dp(DOCK_GAP_DP))
			readDock.layoutParams = lp
		}
	}

	private fun lerp(from: Int, to: Int, progress: Float) = (from + (to - from) * progress).roundToInt()

	private fun animateLabel(isShown: Boolean) {
		labelAnimator?.cancel()
		val from = labelShown
		labelAnimator = ValueAnimator.ofFloat(from, if (isShown) 1f else 0f).apply {
			duration = if (isShown) DOCK_ANIMATION_MS else LABEL_EXIT_MS
			interpolator = if (isShown) FastOutSlowInInterpolator() else android.view.animation.DecelerateInterpolator()
			addUpdateListener { showLabel(it.animatedValue as Float) }
			start()
		}
	}

	private var labelShown = 1f
	private var labelWidth = 0

	/** The read label at [share] of its width and gap, fading faster than it shrinks as Kototoro's does. */
	private fun showLabel(share: Float) {
		labelShown = share
		val lp = readLabel.layoutParams as LinearLayout.LayoutParams
		if (share >= 1f) {
			readLabel.isVisible = true
			readLabel.alpha = 1f
			lp.width = LayoutParams.WRAP_CONTENT
			lp.marginStart = dp(READ_LABEL_GAP_DP)
			readLabel.layoutParams = lp
			labelWidth = 0
			return
		}
		if (labelWidth <= 0) {
			labelWidth = readLabel.width.takeIf { it > 0 } ?: readLabel.paint.measureText(readLabel.text.toString()).roundToInt()
		}
		readLabel.isVisible = share > 0f
		lp.width = (labelWidth * share).roundToInt()
		lp.marginStart = (dp(READ_LABEL_GAP_DP) * share).roundToInt()
		readLabel.layoutParams = lp
		// Leaving it is gone after 150 of 320 ms; coming back it is there after 220 of 380 ms.
		readLabel.alpha = if (isCompact) {
			((share - (1f - LABEL_EXIT_FADE_MS.toFloat() / LABEL_EXIT_MS)) / (LABEL_EXIT_FADE_MS.toFloat() / LABEL_EXIT_MS))
		} else {
			share * DOCK_ANIMATION_MS / LABEL_ENTER_FADE_MS
		}.coerceIn(0f, 1f)
	}

	override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
		super.onSizeChanged(w, h, oldw, oldh)
		if (compactProgress > 0f && oldw != 0 && w != oldw) {
			post { applyCompact(compactProgress) }
		}
	}

	/** The menu of the read pill opened or closed: split into two pills, or join them again. */
	fun setMenuExpanded(isExpanded: Boolean) {
		val target = if (isExpanded) 1f else 0f
		openAnimator?.cancel()
		openAnimator = ValueAnimator.ofFloat(openProgress, target).apply {
			duration = SPRING_DURATION_MS
			interpolator = CriticalSpringInterpolator
			addUpdateListener {
				openProgress = it.animatedValue as Float
				applyReadShapes()
			}
			start()
		}
		dividerAnimator?.cancel()
		dividerAnimator = ValueAnimator.ofFloat(dividerAlpha, if (isExpanded) 0f else DIVIDER_ALPHA).apply {
			duration = DIVIDER_FADE_MS
			interpolator = FastOutSlowInInterpolator()
			addUpdateListener {
				dividerAlpha = it.animatedValue as Float
				divider.alpha = dividerAlpha
			}
			start()
		}
	}

	/** Outer corners always round; the inner corners round off with the menu, and the gap between them opens. */
	private fun applyReadShapes() {
		readPart.setCorners(start = 1f, end = openProgress)
		morePart.setCorners(start = openProgress, end = 1f)
		(morePart.layoutParams as? LinearLayout.LayoutParams)?.let {
			val gap = (OPEN_GAP_DP * density * openProgress).roundToInt()
			if (it.marginStart != gap) {
				it.marginStart = gap
				morePart.layoutParams = it
			}
		}
	}

	/** A tab of the dock: a 42 dp icon button whose colour fades to the accent when selected. */
	private class TabButton(context: Context, @DrawableRes icon: Int, title: String) : ImageView(context) {

		var badge: BadgeDrawable? = null
		private var tint = context.getThemeColor(materialR.attr.colorOnSurface)
		private var tintAnimator: ValueAnimator? = null

		init {
			setImageDrawable(AppCompatResources.getDrawable(context, icon))
			scaleType = ScaleType.CENTER
			contentDescription = title
			isClickable = true
			isFocusable = true
			// The ripple of an icon button: a circle on the button.
			val ripple = TypedValue()
			context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
			setBackgroundResource(ripple.resourceId)
			imageTintList = ColorStateList.valueOf(tint)
		}

		fun setTint(color: Int, isAnimated: Boolean) {
			tintAnimator?.cancel()
			if (!isAnimated) {
				tint = color
				imageTintList = ColorStateList.valueOf(color)
				return
			}
			tintAnimator = ValueAnimator.ofObject(ArgbEvaluator(), tint, color).apply {
				duration = SELECTION_COLOR_MS
				interpolator = FastOutSlowInInterpolator()
				addUpdateListener {
					tint = it.animatedValue as Int
					imageTintList = ColorStateList.valueOf(tint)
				}
				start()
			}
		}
	}

	/**
	 * A surface with a solid fill whose corners are a share (0 to 1) of half its height on the start and end side,
	 * casting its shadow through a matching outline, like Compose's Surface with a RoundedCornerShape in percent.
	 */
	private class PillContainer(context: Context) : FrameLayout(context) {

		var color = 0
			set(value) {
				field = value
				paint.color = value
				invalidate()
			}
		/** A fixed radius in px, or a negative value to use the percentages below. */
		var radius = -1f

		/**
		 * Clips the content to the pill's width, for the compact dock narrowing the pill over its tab row
		 * (clipChildren only clips a child to its own bounds).
		 */
		var isClippingContent = false
			set(value) {
				if (field != value) {
					field = value
					invalidate()
				}
			}
		private var startShare = 1f
		private var endShare = 1f
		private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
		private val path = Path()
		private val rect = RectF()
		private val radii = FloatArray(8)

		init {
			setWillNotDraw(false)
			clipChildren = false
			outlineProvider = object : ViewOutlineProvider() {
				override fun getOutline(view: View, outline: Outline) {
					buildPath(view.width, view.height)
					if (android.os.Build.VERSION.SDK_INT >= 30) {
						outline.setPath(path)
					} else {
						@Suppress("DEPRECATION")
						outline.setConvexPath(path)
					}
					outline.alpha = android.graphics.Color.alpha(color) / 255f
				}
			}
			clipToOutline = true
		}

		fun setCorners(start: Float, end: Float) {
			if (start == startShare && end == endShare) {
				return
			}
			startShare = start
			endShare = end
			invalidateOutline()
			invalidate()
		}

		private fun buildPath(width: Int, height: Int) {
			val half = height / 2f
			val isRtl = layoutDirection == LAYOUT_DIRECTION_RTL
			val start = if (radius >= 0f) radius else half * startShare
			val end = if (radius >= 0f) radius else half * endShare
			val left = if (isRtl) end else start
			val right = if (isRtl) start else end
			radii[0] = left; radii[1] = left
			radii[2] = right; radii[3] = right
			radii[4] = right; radii[5] = right
			radii[6] = left; radii[7] = left
			rect.set(0f, 0f, width.toFloat(), height.toFloat())
			path.reset()
			path.addRoundRect(rect, radii, Path.Direction.CW)
		}

		override fun dispatchDraw(canvas: Canvas) {
			if (!isClippingContent) {
				super.dispatchDraw(canvas)
				return
			}
			// Sideways only, and with room for the badge, which stands out of the selected tab to the top and the end.
			// The other tabs have faded out by then, so no rounded clip is needed.
			val count = canvas.save()
			val badgeRoom = (BADGE_ROOM_DP * resources.displayMetrics.density).roundToInt()
			if (layoutDirection == LAYOUT_DIRECTION_RTL) {
				canvas.clipRect(-badgeRoom, -height, width, height * 2)
			} else {
				canvas.clipRect(0, -height, width + badgeRoom, height * 2)
			}
			super.dispatchDraw(canvas)
			canvas.restoreToCount(count)
		}

		override fun onDraw(canvas: Canvas) {
			buildPath(width, height)
			canvas.drawPath(path, paint)
			super.onDraw(canvas)
		}

		override fun setEnabled(enabled: Boolean) {
			super.setEnabled(enabled)
			for (i in 0 until childCount) {
				getChildAt(i).isEnabled = enabled
			}
		}

		init {
			val ripple = TypedValue()
			context.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
			foreground = AppCompatResources.getDrawable(context, ripple.resourceId)
		}
	}

	/** Position over time of a critically damped spring released from rest, scaled so that it ends at exactly 1. */
	private object CriticalSpringInterpolator : TimeInterpolator {

		private val omega = sqrt(SPRING_STIFFNESS)
		private val end = position(SPRING_DURATION_MS / 1000f)

		private fun position(seconds: Float): Float = 1f - (1f + omega * seconds) * exp(-omega * seconds)

		override fun getInterpolation(input: Float): Float =
			position(input * SPRING_DURATION_MS / 1000f) / end
	}

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		super.onMeasure(widthMeasureSpec, heightMeasureSpec)
		// The read pill keeps the height of the tabs dock (ModernDetailsDockChromeHeight).
		val tabsHeight = tabsDock.measuredHeight
		if (tabsHeight > 0 && readDock.layoutParams.height != max(tabsHeight, dp(READ_HEIGHT_DP))) {
			readDock.layoutParams.height = max(tabsHeight, dp(READ_HEIGHT_DP))
			super.onMeasure(widthMeasureSpec, heightMeasureSpec)
		}
	}

	override fun generateDefaultLayoutParams(): LayoutParams =
		LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
}
