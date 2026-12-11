package io.github.landwarderer.futon.settings.sources.manager

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.CheckBox
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.ui.widgets.ChipsView.ChipModel
import io.github.landwarderer.futon.databinding.DialogFilterChoicesBinding

/**
 * A list of choices with check boxes; [onResult] gets the checked keys when the dialog is confirmed, and an empty set
 * when "Reset" (beside the title) is tapped. Nothing changes when the dialog is cancelled. Lists longer than
 * [SEARCH_MIN_CHOICES] get a search field; a search only hides rows, the checks of hidden rows are kept.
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
	val binding = DialogFilterChoicesBinding.inflate(LayoutInflater.from(context))
	val labels = keys.map(label)
	val checked = BooleanArray(keys.size) { keys[it] in selected }
	val adapter = FilterChoicesAdapter(labels, checked)
	binding.textViewTitle.setText(titleResId)
	binding.recyclerView.adapter = adapter
	val dialog = MaterialAlertDialogBuilder(context)
		.setView(binding.root)
		.setPositiveButton(android.R.string.ok) { _, _ ->
			onResult(keys.filterIndexed { index, _ -> checked[index] }.toSet())
		}
		.setNegativeButton(android.R.string.cancel, null)
		.create()
	binding.buttonReset.setOnClickListener {
		onResult(emptySet())
		dialog.dismiss()
	}
	if (keys.size > SEARCH_MIN_CHOICES) {
		binding.layoutSearch.isVisible = true
		binding.editTextSearch.doAfterTextChanged { text ->
			adapter.setQuery(text?.toString().orEmpty())
			binding.textViewEmpty.isVisible = adapter.itemCount == 0
		}
	}
	dialog.show()
}

private class FilterChoicesAdapter(
	private val labels: List<String>,
	private val checked: BooleanArray,
) : RecyclerView.Adapter<FilterChoicesAdapter.Holder>() {

	private var visible: List<Int> = labels.indices.toList()

	@SuppressLint("NotifyDataSetChanged")
	fun setQuery(query: String) {
		val q = query.trim()
		visible = if (q.isEmpty()) labels.indices.toList() else labels.indices.filter { labels[it].contains(q, ignoreCase = true) }
		notifyDataSetChanged()
	}

	override fun getItemCount(): Int = visible.size

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
		val box = LayoutInflater.from(parent.context).inflate(R.layout.item_filter_choice, parent, false) as CheckBox
		val holder = Holder(box)
		box.setOnCheckedChangeListener { _, isChecked ->
			val index = holder.index
			if (index >= 0) checked[index] = isChecked
		}
		return holder
	}

	override fun onBindViewHolder(holder: Holder, position: Int) {
		val index = visible[position]
		holder.index = -1 // no write-back while the recycled box is set
		holder.box.text = labels[index]
		holder.box.isChecked = checked[index]
		holder.index = index
	}

	class Holder(val box: CheckBox) : RecyclerView.ViewHolder(box) {

		var index: Int = -1
	}
}

private const val SEARCH_MIN_CHOICES = 8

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
