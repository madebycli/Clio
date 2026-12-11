package io.github.landwarderer.futon.settings.nav

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.Menu
import android.view.MotionEvent
import android.widget.LinearLayout
import androidx.core.view.isVisible
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.prefs.ContinueScreens
import io.github.landwarderer.futon.core.prefs.DockStyle
import io.github.landwarderer.futon.core.prefs.NavItem
import io.github.landwarderer.futon.core.ui.widgets.SlidingBottomNavigationView
import org.koitharu.kotatsu.parsers.model.Manga

private const val FAB_MARGIN_DP = 16
private const val MAX_HEIGHT_DP = 400

/**
 * A look at the navigation bar as the History tab shows it, built from the real bar, so it follows the colour scheme
 * and every setting. It only shows, and touches go to whatever holds it, unless [isTabSelectable]: then a tab can be
 * picked, and Continue comes and goes as the main screen would show it there.
 */
class NavBarPreviewView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

	/** The Classic style's floating Continue button, which sits above the bar rather than in it. */
	private val fab = ExtendedFloatingActionButton(context).apply {
		setText(R.string._continue)
		setIconResource(R.drawable.ic_read)
		isClickable = false
		isFocusable = false
		isVisible = false
	}

	private val bar = SlidingBottomNavigationView(context).apply {
		isClickable = false
		isFocusable = false
		importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
	}

	private var tabs: List<NavItem> = emptyList()
	private var look: NavBarLook? = null
	private var style = DockStyle.FLOATING

	/** The tab picked in the preview, or null for History. */
	private var selectedTabId: Int? = null

	/** Whether a tab of the preview can be picked, to see where Continue shows. */
	var isTabSelectable = false
		set(value) {
			field = value
			bar.isClickable = value
		}

	/** The system navigation below the bar, which the bar pads itself by as on the main screen. */
	var systemBottomInset = 0
		set(value) {
			if (field != value) {
				field = value
				bar.setPadding(bar.paddingLeft, bar.paddingTop, bar.paddingRight, value)
			}
		}

	init {
		orientation = VERTICAL
		val margin = (FAB_MARGIN_DP * resources.displayMetrics.density).toInt()
		addView(
			fab,
			LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
				gravity = Gravity.END
				marginEnd = margin
				bottomMargin = margin
			},
		)
		addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
		bar.setOnItemSelectedListener { item ->
			selectedTabId = item.itemId
			applyContinue()
			true
		}
	}

	fun bind(style: DockStyle, look: NavBarLook, continueManga: Manga? = null) {
		val tabs = look.tabs
		if (tabs != this.tabs) {
			this.tabs = tabs
			bar.menu.clear()
			for (item in tabs.take(bar.maxItemCount)) {
				bar.menu.add(Menu.NONE, item.id, Menu.NONE, item.title).setIcon(item.icon)
			}
		}
		this.look = look
		this.style = style
		// The same appearance the main screen applies for this style.
		bar.appearance = look.appearance(style)
		val selected = selectedTabId?.takeIf { id -> tabs.any { it.id == id } }
			?: NavItem.HISTORY.id.takeIf { NavItem.HISTORY in tabs }
		selectedTabId = selected
		if (selected != null && bar.selectedItemId != selected) {
			bar.selectedItemId = selected
		}
		bar.setContinueManga(continueManga)
		applyContinue()
	}

	/** Continue shows on the History tab, or on every tab when so set. */
	private fun applyContinue() {
		val look = look ?: return
		val isOnHistory = selectedTabId == NavItem.HISTORY.id
		val isContinueShown = look.isContinueEnabled && (isOnHistory || look.continueScreens == ContinueScreens.ALL)
		bar.setContinueVisible(isContinueShown)
		fab.isVisible = isContinueShown && !style.isDocked
	}

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		// A list measures its rows with no height limit, and the bar would then collapse to nothing.
		val heightSpec = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
			MeasureSpec.makeMeasureSpec((MAX_HEIGHT_DP * resources.displayMetrics.density).toInt(), MeasureSpec.AT_MOST)
		} else {
			heightMeasureSpec
		}
		super.onMeasure(widthMeasureSpec, heightSpec)
	}

	override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = !isTabSelectable

	@SuppressLint("ClickableViewAccessibility")
	override fun onTouchEvent(event: MotionEvent): Boolean = false
}
