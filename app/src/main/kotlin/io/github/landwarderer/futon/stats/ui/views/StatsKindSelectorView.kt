// Adapted from Kototoro core-ui/src/commonMain/kotlin/org/skepsun/kototoro/core/ui/stats/StatsKindSelector.kt
// at 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified: Android View, the options share the full width.
// Upstream project: Kototoro-app/Kototoro, Apache-2.0 (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.stats.ui.views

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.TextViewCompat
import io.github.landwarderer.futon.core.util.ext.getThemeColor
import io.github.landwarderer.futon.core.util.ext.getThemeResId
import com.google.android.material.R as materialR

/** A segmented pill: one capsule per option inside a tonal capsule, the selected one filled with the primary colour. */
class StatsKindSelectorView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

	private val density = resources.displayMetrics.density
	private val selectedColor = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
	private val onSelectedColor = context.getThemeColor(materialR.attr.colorOnPrimary)
	private val textColor = context.getThemeColor(materialR.attr.colorOnSurfaceVariant)

	var onOptionSelected: ((Int) -> Unit)? = null

	var selectedIndex: Int = 0
		set(value) {
			field = value
			updateSelection()
		}

	init {
		orientation = HORIZONTAL
		gravity = Gravity.CENTER_VERTICAL
		val padding = (4 * density).toInt()
		setPadding(padding, padding, padding, padding)
		background = pill(context.getThemeColor(materialR.attr.colorSurfaceContainerHigh))
	}

	fun setOptions(labels: List<String>) {
		removeAllViews()
		val margin = (1 * density).toInt()
		labels.forEachIndexed { index, label ->
			val option = TextView(context).apply {
				text = label
				gravity = Gravity.CENTER
				maxLines = 1
				TextViewCompat.setTextAppearance(this, context.getThemeResId(materialR.attr.textAppearanceLabelLarge, 0))
				setPadding((13 * density).toInt(), 0, (13 * density).toInt(), 0)
				isClickable = true
				isFocusable = true
				setOnClickListener {
					if (selectedIndex != index) {
						selectedIndex = index
						onOptionSelected?.invoke(index)
					}
				}
			}
			addView(option, LayoutParams(0, (40 * density).toInt(), 1f).apply { setMargins(margin, 0, margin, 0) })
		}
		updateSelection()
	}

	private fun updateSelection() {
		for (i in 0 until childCount) {
			val option = getChildAt(i) as TextView
			val isSelected = i == selectedIndex
			option.isSelected = isSelected
			option.background = if (isSelected) pill(selectedColor) else null
			option.setTextColor(if (isSelected) onSelectedColor else textColor)
		}
	}

	private fun pill(color: Int) = GradientDrawable().apply {
		cornerRadius = 100f * density
		setColor(color)
	}
}
