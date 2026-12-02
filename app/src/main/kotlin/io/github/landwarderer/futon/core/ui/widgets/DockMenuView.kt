package io.github.landwarderer.futon.core.ui.widgets

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.annotation.ColorInt
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.bottomnavigation.BottomNavigationMenuView
import com.google.android.material.navigation.NavigationBarItemView
import com.google.android.material.navigation.NavigationBarView
import io.github.landwarderer.futon.R
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import com.google.android.material.R as materialR

/** The selection moves in one short step, as on Clio's former floating bar. */
private const val SELECTION_ANIMATION_MS = 180L

private const val BESIDE_GAP_DP = 8f
private const val BESIDE_PADDING_DP = 8f
private const val BESIDE_CAPSULE_HEIGHT_DP = 40f
private const val BESIDE_MARGIN_DP = 12f
private const val LABEL_TEXT_SP = 12f

/** Clio's floating bar (Kototoro's numbers): a 48 dp touch target per item, and spacing that tightens to fit. */
private const val FLOATING_ITEM_DP = 48f
private const val FLOATING_PILL_INSET_DP = 4f
private const val FLOATING_PILL_MAX_DP = 56f

/**
 * The dock's menu. Besides Material's item layout it can:
 *
 *  - open a gap after one item: after History, so the merged Continue button fits beside its indicator, or in the
 *    middle, for the cushion's button (Futon);
 *  - show the selected item's label beside its icon, on a capsule that grows out of the icon when the selection moves
 *    ([besideLabels], Clio);
 *  - lay its items out as Clio's former floating bar did: each as wide as it needs, a shared highlight that slides to
 *    the selected item, and a drag along the bar that moves it ([floating], Clio).
 *
 * The items stay Material's: selection, badges and accessibility are those of the NavigationBarView.
 */
@SuppressLint("RestrictedApi", "ViewConstructor")
internal class DockMenuView(context: Context) : BottomNavigationMenuView(context) {

	private val density = resources.displayMetrics.density

	/** Extra room after the gap item, in pixels, taken from the other items. */
	var extra = 0f
		set(value) {
			if (field != value) {
				field = value
				requestLayout()
			}
		}

	/** Opens the gap in the middle of the items, taken from all of them, instead of after History. */
	var isGapInMiddle = false
		set(value) {
			if (field != value) {
				field = value
				requestLayout()
			}
		}

	/**
	 * How far a middle gap has settled, from 0 to 1, eased in with the gap. With an odd number of items the halves
	 * cannot match, so History, which Continue stands in for, folds away over it and the rest balance around the gap.
	 */
	var centring = 0f
		set(value) {
			if (field != value) {
				field = value
				requestLayout()
			}
		}

	/** How the selected item's label shows beside its icon, or null when Material shows the labels. */
	var besideLabels: BesideLabels? = null
		set(value) {
			if (field != value) {
				field = value
				requestLayout()
				invalidate()
			}
		}

	/** Clio's floating bar layout, or null for Material's even split of the width. */
	var floating: Floating? = null
		set(value) {
			if (field != value) {
				field = value
				requestLayout()
				invalidate()
			}
		}

	data class BesideLabels(
		@ColorInt val textColor: Int,
		/** The capsule behind the selected icon and label, or null for none (only the colour shows the selection). */
		@ColorInt val capsuleColor: Int?,
		/** The widest a label may get, in pixels; longer ones end in an ellipsis. */
		val maxLabelWidth: Float,
	)

	data class Floating(
		/** The highlight behind the selected item, or null for none. Not used with [besideLabels]. */
		@ColorInt val pillColor: Int?,
		/** Whether Material shows labels below the icons, so the items need room for them. */
		val hasLabelsBelow: Boolean,
		/** Over the full width (Futon's Beside style): the items share the width instead of each taking its own. */
		val fillsWidth: Boolean = false,
	)

	private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
		textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LABEL_TEXT_SP, resources.displayMetrics)
		typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
	}
	private val capsulePaint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val capsuleRect = RectF()
	private val tempRect = Rect()

	// The selection as drawn: it moves from [fromId] to [toId] while [progress] runs from 0 to 1.
	private var fromId = View.NO_ID
	private var toId = View.NO_ID
	private var progress = 1f
	private var selectionAnimator: ValueAnimator? = null

	// Dragging along the floating bar moves the highlight with the finger (Clio's former floating bar, from Kototoro).
	private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
	private var downX = 0f
	private var dragX = Float.NaN
	private var dragItem: View? = null

	/** The floating bar's spacing between items and inside its ends, chosen in [floatingWidth]. */
	private var floatingSpacing = 0f
	private var floatingPadding = 0f

	val visibleItems: List<View>
		get() = (0 until childCount).map { getChildAt(it) }.filter { it.visibility != GONE }

	private fun dp(value: Float) = value * density

	private fun View.itemId(): Int = (this as? NavigationBarItemView)?.itemData?.itemId ?: View.NO_ID

	/** With an odd number of items around a middle gap, the History item that folds away to even them up. */
	fun foldedItem(items: List<View>): View? {
		if (!isGapInMiddle || items.size < 3 || items.size % 2 == 0) {
			return null
		}
		val history = findItemView(R.id.nav_history)
		return items.firstOrNull { it === history }
	}

	/** The item the gap follows, or null when there is none to follow. */
	fun gapItem(items: List<View>): View? {
		if (items.size < 2) {
			return null
		}
		if (isGapInMiddle) {
			val folded = foldedItem(items)
			val rest = if (folded != null) items - folded else items
			// Without a fold, an odd count puts the fewer items first, so with five the gap falls after the second.
			return rest[rest.size / 2 - 1]
		}
		val history = findItemView(R.id.nav_history)
		return items.firstOrNull { it === history }
	}

	// ---- The selection and its animation --------------------------------------------------------------------------

	/** How far [item]'s label shows beside its icon, from 0 to 1. */
	private fun labelShare(item: View): Float {
		val id = item.itemId()
		return when (id) {
			toId -> if (fromId == toId) 1f else progress
			fromId -> 1f - progress
			else -> 0f
		}
	}

	/** Follows the menu's selection; a change after the first layout animates. */
	private fun syncSelection() {
		val selected = selectedItemId
		if (selected == toId) {
			return
		}
		val isAnimated = isLaidOut && toId != View.NO_ID && (besideLabels != null || floating != null)
		selectionAnimator?.cancel()
		if (!isAnimated) {
			fromId = selected
			toId = selected
			progress = 1f
			return
		}
		fromId = toId
		toId = selected
		progress = 0f
		selectionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
			duration = SELECTION_ANIMATION_MS
			interpolator = FastOutSlowInInterpolator()
			addUpdateListener {
				progress = it.animatedValue as Float
				requestLayout()
				invalidate()
			}
			start()
		}
	}

	override fun onDetachedFromWindow() {
		selectionAnimator?.cancel()
		selectionAnimator = null
		progress = 1f
		fromId = toId
		super.onDetachedFromWindow()
	}

	// ---- Labels beside the icons ----------------------------------------------------------------------------------

	private fun labelOf(item: View): CharSequence = (item as? NavigationBarItemView)?.itemData?.title ?: ""

	private fun labelWidth(item: View, beside: BesideLabels): Float =
		min(ceil(textPaint.measureText(labelOf(item).toString())), beside.maxLabelWidth)

	/** The room the label takes beside the icon when fully shown: the gap and the label. */
	private fun labelRoom(item: View, beside: BesideLabels): Float = dp(BESIDE_GAP_DP) + labelWidth(item, beside)

	/**
	 * The width the selected item needs: its icon, its label and the capsule's padding, and on Futon's styles a margin
	 * that keeps the capsule off the item's edges, where the cushion has its tufts.
	 */
	private fun besideWidth(item: View, beside: BesideLabels, share: Float): Float {
		val icon = iconView(item)?.width?.takeIf { it > 0 }?.toFloat() ?: dp(24f)
		val margin = if (floating != null) 0f else dp(BESIDE_MARGIN_DP) * 2
		return icon + labelRoom(item, beside) * share + dp(BESIDE_PADDING_DP) * 2 + margin
	}

	private fun iconView(item: View): View? = item.findViewById(materialR.id.navigation_bar_item_icon_view)

	/**
	 * What moves aside to make room for the label: the item's whole content. The icon's own container would be cut off
	 * by its parent, which is only as wide as the icon.
	 */
	private fun iconContainer(item: View): View? = item.findViewById(materialR.id.navigation_bar_item_content_container)

	/**
	 * Widens the items whose label shows beside the icon, taking the room evenly from the others, so the selected one
	 * fits its icon and label. [widths] are the widths before, as Material and the gap left them.
	 */
	private fun widenForLabels(items: List<View>, widths: FloatArray, beside: BesideLabels, keep: View?) {
		for ((i, item) in items.withIndex()) {
			val share = labelShare(item)
			if (share <= 0f) {
				continue
			}
			val need = besideWidth(item, beside, share)
			val missing = need - widths[i]
			if (missing <= 0f) {
				continue
			}
			val donors = items.indices.filter { it != i && items[it] !== keep && widths[it] > 0f }
			val available = donors.sumOf { (widths[it] - dp(FLOATING_ITEM_DP)).coerceAtLeast(0f).toDouble() }.toFloat()
			val taken = min(missing, available)
			if (taken <= 0f) {
				continue
			}
			for (d in donors) {
				val room = (widths[d] - dp(FLOATING_ITEM_DP)).coerceAtLeast(0f)
				widths[d] -= taken * room / available
			}
			widths[i] += taken
		}
	}

	// ---- Measuring ------------------------------------------------------------------------------------------------

	/**
	 * The floating bar's width for at most [maxWidth] pixels: Clio's former floating bar, which takes the roomiest
	 * spacing that fits, and with the label beside the icon keeps the width the widest selection needs.
	 */
	fun floatingWidth(maxWidth: Int): Int {
		val items = visibleItems
		if (items.isEmpty()) {
			return 0
		}
		val n = items.size
		for ((spacing, padding) in FLOATING_DENSITIES) {
			val width = floatingContentWidth(items, dp(spacing), dp(padding))
			if (width <= maxWidth) {
				floatingSpacing = dp(spacing)
				floatingPadding = dp(padding)
				return ceil(width).toInt()
			}
		}
		val (spacing, padding) = FLOATING_DENSITIES.last()
		floatingSpacing = dp(spacing)
		floatingPadding = dp(padding)
		return min(maxWidth, ceil(floatingContentWidth(items, floatingSpacing, floatingPadding)).toInt()).coerceAtLeast(n)
	}

	private fun floatingContentWidth(items: List<View>, spacing: Float, padding: Float): Float {
		val gaps = spacing * (items.size - 1) + padding * 2
		val beside = besideLabels
		return if (beside != null) {
			val widest = items.maxOf { besideWidth(it, beside, 1f) }
			dp(FLOATING_ITEM_DP) * (items.size - 1) + max(widest, dp(FLOATING_ITEM_DP)) + gaps
		} else {
			floatingSlot(items) * items.size + gaps
		}
	}

	/** Every item of the floating bar gets the same slot, as wide as the widest label below an icon needs. */
	private fun floatingSlot(items: List<View>): Float {
		if (floating?.hasLabelsBelow != true) {
			return dp(FLOATING_ITEM_DP)
		}
		val padding = dp(if (floating?.pillColor != null) BESIDE_PADDING_DP else 1f) * 2
		val widest = items.maxOf { item ->
			val label = item.findViewById<android.widget.TextView>(materialR.id.navigation_bar_item_large_label_view)
			label?.paint?.measureText(labelOf(item).toString()) ?: 0f
		}
		return max(dp(FLOATING_ITEM_DP), ceil(widest) + padding)
	}

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		syncSelection()
		super.onMeasure(widthMeasureSpec, heightMeasureSpec)
		val items = visibleItems
		if (items.isEmpty()) {
			return
		}
		val beside = besideLabels
		if (floating != null) {
			measureFloating(items, beside)
			return
		}
		val widths = FloatArray(items.size) { items[it].measuredWidth.toFloat() }
		if (beside != null) {
			// Material widens its selected item itself (shifting mode); the label beside the icon makes its own room,
			// growing out of an even split, or the two would add up while the selection moves.
			val even = widths.sum() / items.size
			widths.fill(even)
		}
		val gapItem = gapItem(items)
		var folded: View? = null
		if (extra > 0f && gapItem != null) {
			if (isGapInMiddle) {
				folded = foldedItem(items)
				if (folded != null) {
					measureFolding(items, folded, widths)
				} else {
					measureAroundMiddle(items, items.indexOf(gapItem) + 1, widths)
				}
			} else {
				// History keeps its width so its indicator stays whole, and the other items give up the room.
				val others = items.filter { it !== gapItem }
				val total = others.sumOf { widths[items.indexOf(it)].toDouble() }.toFloat()
				for (child in others) {
					val i = items.indexOf(child)
					widths[i] = (widths[i] - extra * widths[i] / total).coerceAtLeast(0f)
				}
			}
		}
		if (beside != null) {
			widenForLabels(items, widths, beside, keep = folded)
		}
		if (extra > 0f || beside != null) {
			items.forEachIndexed { i, child -> child.setExactWidth(widths[i].toInt()) }
		}
	}

	private fun measureFloating(items: List<View>, beside: BesideLabels?) {
		if (floating?.fillsWidth == true) {
			// The full width is shared evenly inside the bar's padding; the label beside the icon makes its own room.
			val (_, padding) = FLOATING_DENSITIES.first()
			floatingSpacing = 0f
			floatingPadding = dp(padding)
			val even = (measuredWidth - floatingPadding * 2) / items.size
			val widths = FloatArray(items.size) { even }
			if (beside != null) {
				widenForLabels(items, widths, beside, keep = null)
			}
			items.forEachIndexed { i, child -> child.setExactWidth(widths[i].toInt()) }
			return
		}
		val widths = if (beside != null) {
			FloatArray(items.size) { i ->
				max(dp(FLOATING_ITEM_DP), besideWidth(items[i], beside, labelShare(items[i])))
			}
		} else {
			val slot = floatingSlot(items)
			FloatArray(items.size) { slot }
		}
		// Squeezed into less room than the bar needs, the items shrink alike.
		val room = measuredWidth - floatingPadding * 2 - floatingSpacing * (items.size - 1)
		val sum = widths.sum()
		if (sum > room && sum > 0f) {
			for (i in widths.indices) {
				widths[i] *= room / sum
			}
		}
		items.forEachIndexed { i, child -> child.setExactWidth(widths[i].toInt()) }
	}

	/** Shares what the gap leaves between the [before] items ahead of it and the rest, the gap ending up centred. */
	private fun measureAroundMiddle(items: List<View>, before: Int, widths: FloatArray) {
		val total = widths.sum()
		val left = total - extra
		val even = left / items.size
		val centred = left / 2f / before
		val start = even + (centred - even) * centring
		val end = (left - start * before) / (items.size - before)
		for (i in items.indices) {
			widths[i] = (if (i < before) start else end).coerceAtLeast(0f)
		}
	}

	/** Narrows [folded] to nothing as the gap settles, the others sharing what it and the gap leave evenly. */
	private fun measureFolding(items: List<View>, folded: View, widths: FloatArray) {
		val total = widths.sum()
		val foldedWidth = total / items.size * (1f - centring)
		val each = (total - extra - foldedWidth) / (items.size - 1)
		items.forEachIndexed { i, child ->
			widths[i] = (if (child === folded) foldedWidth else each).coerceAtLeast(0f)
		}
	}

	private fun View.setExactWidth(width: Int) = measure(
		MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
		MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY),
	)

	// ---- Layout ---------------------------------------------------------------------------------------------------

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
		val items = visibleItems
		val gapItem = gapItem(items)
		val folded = if (extra > 0f) foldedItem(items) else null
		for (child in items) {
			child.alpha = if (child === folded) 1f - centring else 1f
		}
		val isFloating = floating != null
		val isCustom = isFloating || besideLabels != null || (extra > 0f && gapItem != null)
		if (!isCustom) {
			super.onLayout(changed, left, top, right, bottom)
			placeLabels(items)
			return
		}
		val width = right - left
		val height = bottom - top
		val isRtl = layoutDirection == LAYOUT_DIRECTION_RTL
		val spacing = if (isFloating) floatingSpacing else 0f
		val content = items.sumOf { it.measuredWidth } + spacing * (items.size - 1) +
			(if (gapItem != null && !isFloating) extra else 0f)
		// The floating bar centres its items; Material's split fills the width.
		var used = if (isFloating) ((width - content) / 2f).coerceAtLeast(floatingPadding) else 0f
		if (!isFloating && content < width) {
			used = (width - content) / 2f
		}
		for (child in items) {
			val childWidth = child.measuredWidth
			val start = used.roundToInt()
			if (isRtl) {
				child.layout(width - start - childWidth, 0, width - start, height)
			} else {
				child.layout(start, 0, start + childWidth, height)
			}
			used += childWidth + spacing + if (child === gapItem && !isFloating) extra else 0f
		}
		placeLabels(items)
	}

	/** Moves each icon aside by half the room its label takes, so icon and label are centred in the item together. */
	private fun placeLabels(items: List<View>) {
		val beside = besideLabels
		val direction = if (layoutDirection == LAYOUT_DIRECTION_RTL) 1f else -1f
		for (item in items) {
			val container = iconContainer(item) ?: continue
			container.translationX = if (beside != null) direction * labelRoom(item, beside) * labelShare(item) / 2f else 0f
		}
	}

	// ---- Drawing --------------------------------------------------------------------------------------------------

	/** Where [item]'s icon is drawn, in this view's coordinates, its translation included. */
	private fun iconBounds(item: View, out: RectF): Boolean {
		val icon = iconView(item) ?: return false
		tempRect.set(0, 0, icon.width, icon.height)
		offsetDescendantRectToMyCoords(icon, tempRect)
		val shift = iconContainer(item)?.translationX ?: 0f
		out.set(tempRect)
		out.offset(shift, 0f)
		return true
	}

	/**
	 * The capsule behind [item]'s icon and its label beside it, in this view's coordinates, or false for none. Used by
	 * the merged style to put Continue right next to it.
	 */
	fun besideCapsule(item: View, out: RectF): Boolean {
		val beside = besideLabels ?: return false
		val share = labelShare(item)
		if (share <= 0f || !iconBounds(item, out)) {
			return false
		}
		val room = labelRoom(item, beside) * share
		val isRtl = layoutDirection == LAYOUT_DIRECTION_RTL
		val padding = dp(BESIDE_PADDING_DP)
		val half = dp(BESIDE_CAPSULE_HEIGHT_DP) / 2f
		val centerY = out.centerY()
		if (isRtl) {
			out.set(out.left - room - padding, centerY - half, out.right + padding, centerY + half)
		} else {
			out.set(out.left - padding, centerY - half, out.right + room + padding, centerY + half)
		}
		return true
	}

	/** The capsule's height with the label beside the icon. */
	val besideCapsuleHeight: Int
		get() = dp(BESIDE_CAPSULE_HEIGHT_DP).roundToInt()

	override fun dispatchDraw(canvas: Canvas) {
		val items = visibleItems
		val beside = besideLabels
		if (beside != null) {
			beside.capsuleColor?.let { color ->
				for (item in items) {
					val share = labelShare(item)
					if (share > 0f && besideCapsule(item, capsuleRect)) {
						capsulePaint.color = color
						capsulePaint.alpha = (android.graphics.Color.alpha(color) * min(1f, share * 2f)).roundToInt()
						val radius = capsuleRect.height() / 2f
						canvas.drawRoundRect(capsuleRect, radius, radius, capsulePaint)
					}
				}
			}
		} else {
			drawFloatingPill(canvas, items)
		}
		super.dispatchDraw(canvas)
		if (beside != null) {
			drawLabels(canvas, items, beside)
		}
	}

	/** The highlight of the floating bar: the whole item, inset from the bar's edge, sliding to the new selection. */
	private fun drawFloatingPill(canvas: Canvas, items: List<View>) {
		val color = floating?.pillColor ?: return
		val target = dragItem ?: items.firstOrNull { it.itemId() == toId } ?: return
		val from = items.firstOrNull { it.itemId() == fromId } ?: target
		fun bounds(item: View) = RectF(item.left.toFloat(), 0f, item.right.toFloat(), 0f)
		val a = bounds(from)
		val b = bounds(target)
		val t = if (dragItem != null) 1f else progress
		var left = a.left + (b.left - a.left) * t
		var right = a.right + (b.right - a.right) * t
		if (!dragX.isNaN()) {
			val half = (target.width / 2f)
			val center = dragX.coerceIn(half, width - half)
			left = center - half
			right = center + half
		}
		val height = (target.height - dp(FLOATING_PILL_INSET_DP) * 2).coerceIn(0f, dp(FLOATING_PILL_MAX_DP))
		val top = target.top + (target.height - height) / 2f
		capsuleRect.set(left, top, right, top + height)
		capsulePaint.color = color
		canvas.drawRoundRect(capsuleRect, height / 2f, height / 2f, capsulePaint)
	}

	private fun drawLabels(canvas: Canvas, items: List<View>, beside: BesideLabels) {
		val isRtl = layoutDirection == LAYOUT_DIRECTION_RTL
		for (item in items) {
			val share = labelShare(item)
			if (share <= 0f || !iconBounds(item, capsuleRect)) {
				continue
			}
			val maxWidth = labelWidth(item, beside)
			val text = TextUtils.ellipsize(labelOf(item), textPaint, maxWidth, TextUtils.TruncateAt.END)
			val textWidth = textPaint.measureText(text, 0, text.length)
			val gap = dp(BESIDE_GAP_DP)
			val x = if (isRtl) capsuleRect.left - gap - textWidth else capsuleRect.right + gap
			val baseline = capsuleRect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
			textPaint.color = beside.textColor
			textPaint.alpha = (255 * share).roundToInt()
			// The label is cut where the room it is given ends, so it seems to come out of the icon.
			canvas.save()
			if (isRtl) {
				canvas.clipRect(capsuleRect.left - gap - maxWidth * share, 0f, capsuleRect.left, height.toFloat())
			} else {
				canvas.clipRect(capsuleRect.right, 0f, capsuleRect.right + gap + maxWidth * share, height.toFloat())
			}
			canvas.drawText(text, 0, text.length, x, baseline, textPaint)
			canvas.restore()
		}
	}

	// ---- Dragging along the floating bar --------------------------------------------------------------------------

	private val isDraggable: Boolean
		get() = floating?.pillColor != null && besideLabels == null

	override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
		if (!isDraggable) {
			return super.onInterceptTouchEvent(ev)
		}
		when (ev.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				downX = ev.x
				dragX = Float.NaN
			}

			MotionEvent.ACTION_MOVE -> if (dragX.isNaN() && abs(ev.x - downX) > touchSlop) {
				dragX = ev.x
				parent?.requestDisallowInterceptTouchEvent(true)
				return true
			}
		}
		return super.onInterceptTouchEvent(ev)
	}

	@SuppressLint("ClickableViewAccessibility")
	override fun onTouchEvent(event: MotionEvent): Boolean {
		if (dragX.isNaN()) {
			return super.onTouchEvent(event)
		}
		when (event.actionMasked) {
			MotionEvent.ACTION_MOVE -> {
				dragX = event.x
				val item = visibleItems.firstOrNull { event.x >= it.left && event.x < it.right }
				if (item != null && item !== dragItem) {
					dragItem = item
					item.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
				}
				invalidate()
			}

			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
				val target = dragItem
				dragX = Float.NaN
				dragItem = null
				if (event.actionMasked == MotionEvent.ACTION_UP && target != null) {
					val id = target.itemId()
					// From where the finger was, the highlight settles on the item it was let go on.
					fromId = id
					toId = id
					(parent as? NavigationBarView)?.selectedItemId = id
				}
				invalidate()
			}
		}
		return true
	}

	private companion object {

		/** Item spacing and end padding of the floating bar, in dp, from roomy to as tight as it gets. */
		val FLOATING_DENSITIES = listOf(5.8f to 6.2f, 4f to 4f, 2f to 0f)
	}
}
