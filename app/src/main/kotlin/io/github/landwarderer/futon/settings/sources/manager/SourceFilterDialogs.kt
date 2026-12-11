package io.github.landwarderer.futon.settings.sources.manager

import android.content.Context
import androidx.annotation.StringRes
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.ui.widgets.ChipsView.ChipModel

/**
 * A list of choices with check boxes; [onResult] gets the checked keys when the dialog is confirmed. "Reset" clears the
 * filter at once. Nothing changes when the dialog is cancelled.
 */
internal fun <K> showMultiChoiceFilterDialog(
	context: Context,
	@StringRes titleResId: Int,
	keys: List<K>,
	label: (K) -> String,
	selected: Set<K>,
	onResult: (Set<K>) -> Unit,
) {
	if (keys.isEmpty()) return
	val checked = BooleanArray(keys.size) { keys[it] in selected }
	MaterialAlertDialogBuilder(context)
		.setTitle(titleResId)
		.setMultiChoiceItems(keys.map(label).toTypedArray(), checked) { _, which, isChecked ->
			checked[which] = isChecked
		}
		.setPositiveButton(android.R.string.ok) { _, _ ->
			onResult(keys.filterIndexed { index, _ -> checked[index] }.toSet())
		}
		.setNeutralButton(R.string.reset) { _, _ -> onResult(emptySet()) }
		.setNegativeButton(android.R.string.cancel, null)
		.show()
}

/** A list of choices with radio buttons; [onResult] gets the choice as soon as it is tapped. */
internal fun <K> showSingleChoiceFilterDialog(
	context: Context,
	@StringRes titleResId: Int,
	keys: List<K>,
	label: (K) -> String,
	selected: K,
	onResult: (K) -> Unit,
) {
	if (keys.isEmpty()) return
	MaterialAlertDialogBuilder(context)
		.setTitle(titleResId)
		.setSingleChoiceItems(keys.map(label).toTypedArray(), keys.indexOf(selected)) { dialog, which ->
			onResult(keys[which])
			dialog.dismiss()
		}
		.setNegativeButton(android.R.string.cancel, null)
		.show()
}

/**
 * A dropdown chip for a filter with several choices: its plain [titleResId] while nothing is chosen, the choice's name
 * for one choice, and the first name with the number of the others ("Deutsch +2") for more.
 */
internal fun <K> multiChoiceChip(
	context: Context,
	@StringRes titleResId: Int,
	selected: Collection<K>,
	label: (K) -> String,
	icon: Int,
	data: Any,
): ChipModel {
	val title = when (selected.size) {
		0 -> context.getString(titleResId)
		1 -> label(selected.first())
		else -> context.getString(R.string.filter_chip_more, label(selected.first()), selected.size - 1)
	}
	return ChipModel(
		title = title,
		icon = icon,
		isChecked = selected.isNotEmpty(),
		isDropdown = true,
		data = data,
	)
}

/** The keys a [ChipModel] of the filter bar carries, so a click knows which filter it belongs to. */
internal enum class FilterChip {
	LANGUAGE,
	CONTENT_TYPE,
	ORIGIN_MIHON,
	ORIGIN_KOTATSU,
	STATUS,
	REPOSITORY,
	NSFW,
	NEW_ONLY,
	RESET,
}
