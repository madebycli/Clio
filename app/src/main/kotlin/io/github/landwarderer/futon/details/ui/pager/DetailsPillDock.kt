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
private const val DIVIDER_ALPHA = 0.22f
private const val DIVIDER_HEIGHT_DP = 24f

/** The gap that opens between the two halves while the menu is shown (8 dp, 0 dp otherwise in the modern style). */
private const val OPEN_GAP_DP = 8f

/** DetailsDockActionButton: the selected colour fades over 220 ms with FastOutSlowInEasing. */
private const val SELECTION_COLOR_MS = 220L

/** Material 3's fast effects (KototoroMotion.fadeFast) for the divider. */
private const val DIVIDER_FADE_MS = 150L

/** Material 3's default effects (KototoroMotion.fadeDefault): content fading in. */
private const val CONTENT_FADE_IN_MS = 220L

/** ModernDetailsDockToolsWidth: the tools pill of the expanded sheet. */
const val DETAILS_DOCK_TOOLS_WIDTH_DP = 92f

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
	private val readDock = LinearLayout(context)
	private val readContent = LinearLayout(context)
	private val surfaceHigh = context.getThemeColor(materialR.attr.colorSurfaceContainerHigh)
	private val readFill = ColorUtils.setAlphaComponent(primary, (READ_ALPHA * 255).roundToInt())

	/**
	 * 0 with the read pill, 1 with the tools pill: Kototoro's primary dock shrinks from the read pill to the 92 dp tools
	 * pill when the sheet is fully expanded, and grows back when it leaves that state.
	 */
	private var toolsProgress = 0f
	private var toolsAnimator: ValueAnimator? = null
	private var contentAnimator: ValueAnimator? = null
	private var isTools = false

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
		if (readDock.isVisible == isVisible) {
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
	 * Kototoro's primary dock in the fully expanded sheet: the read pill shrinks towards the end to the width of the
	 * tools pill ([toolsWidth] px) over 380 ms FastOutSlowIn, taking the tools pill's colour, while its content fades
	 * out (Material's fast effects). [onToolsShown] runs when it has arrived, to show the real tools in its place.
	 * With [isTools] false the pill grows back from the tools pill's width and its content fades in again.
	 */
	fun setToolsMode(isTools: Boolean, toolsWidth: Int, onToolsShown: () -> Unit = {}) {
		if (this.isTools == isTools) {
			if (isTools) onToolsShown()
			return
		}
		this.isTools = isTools
		toolsAnimator?.cancel()
		contentAnimator?.cancel()
		if (!isLaidOut || !readDock.isVisible && !isTools) {
			toolsProgress = if (isTools) 1f else 0f
			readDock.isVisible = !isTools
			applyToolsProgress(available = 0, toolsWidth = toolsWidth)
			if (isTools) onToolsShown()
			return
		}
		if (isTools) {
			startToolsMorph(available = readDock.width, toolsWidth = toolsWidth, target = 1f, onEnd = {
				readDock.isVisible = false
				onToolsShown()
			})
		} else {
			// The tools pill has gone; the dock gets its full width back on the next layout, and the pill grows from there.
			readDock.alpha = 0f
			readDock.isVisible = true
			resetReadDockLayout()
			doOnNextLayoutOnce {
				readDock.alpha = 1f
				startToolsMorph(available = readDock.width, toolsWidth = toolsWidth, target = 0f, onEnd = {
					resetReadDockLayout()
				})
			}
		}
	}

	private fun startToolsMorph(available: Int, toolsWidth: Int, target: Float, onEnd: () -> Unit) {
		toolsAnimator = ValueAnimator.ofFloat(toolsProgress, target).apply {
			duration = DOCK_ANIMATION_MS
			interpolator = FastOutSlowInInterpolator()
			addUpdateListener {
				toolsProgress = it.animatedValue as Float
				applyToolsProgress(available, toolsWidth)
			}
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
		// The content fades out fast on the way to the tools, and back in with the default effects on the way back.
		contentAnimator = ValueAnimator.ofFloat(readContent.alpha, if (target == 1f) 0f else 1f).apply {
			duration = if (target == 1f) DIVIDER_FADE_MS else CONTENT_FADE_IN_MS
			interpolator = FastOutSlowInInterpolator()
			addUpdateListener {
				val alpha = it.animatedValue as Float
				readContent.alpha = alpha
				moreIcon.alpha = alpha
				divider.alpha = dividerAlpha * alpha
			}
			start()
		}
	}

	/** Width, place and colour of the primary dock between the read pill (0) and the tools pill (1). */
	private fun applyToolsProgress(available: Int, toolsWidth: Int) {
		val progress = toolsProgress
		val color = ArgbEvaluator().evaluate(progress, readFill, surfaceHigh) as Int
		readPart.color = color
		morePart.color = color
		readPart.elevation = (READ_ELEVATION_DP + (TABS_ELEVATION_DP - READ_ELEVATION_DP) * progress) * density
		morePart.elevation = readPart.elevation
		if (available <= 0) {
			return
		}
		val width = (available + (toolsWidth - available) * progress).roundToInt().coerceAtLeast(dp(MORE_WIDTH_DP))
		val lp = readDock.layoutParams as LayoutParams
		lp.weight = 0f
		lp.width = width
		// The pill keeps its end where it is and shrinks towards it, as Kototoro's dock aligned to CenterEnd.
		lp.marginStart = dp(DOCK_GAP_DP) + (available - width)
		readDock.layoutParams = lp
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
