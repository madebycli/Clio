// Screen structure adapted from Kototoro app/src/main/kotlin/org/skepsun/kototoro/stats/ui/StatsScreen.kt at
// 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f (v2.6.5), modified: Android Views, Clio's category filter kept.
// Upstream project: Kototoro-app/Kototoro, Apache-2.0 (docs/licenses/Kototoro-Apache-2.0.txt).
package io.github.landwarderer.futon.stats.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.widget.PopupMenu
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.view.updatePaddingRelative
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.model.FavouriteCategory
import io.github.landwarderer.futon.core.nav.router
import io.github.landwarderer.futon.core.ui.BaseActivity
import io.github.landwarderer.futon.core.ui.dialog.buildAlertDialog
import io.github.landwarderer.futon.core.ui.util.ReversibleActionObserver
import io.github.landwarderer.futon.core.util.ext.end
import io.github.landwarderer.futon.core.util.ext.observe
import io.github.landwarderer.futon.core.util.ext.observeEvent
import io.github.landwarderer.futon.core.util.ext.showOrHide
import io.github.landwarderer.futon.core.util.ext.start
import io.github.landwarderer.futon.databinding.ActivityStatsBinding
import io.github.landwarderer.futon.stats.domain.StatsContentKind
import io.github.landwarderer.futon.stats.domain.StatsPeriod

@AndroidEntryPoint
class StatsActivity : BaseActivity<ActivityStatsBinding>() {

	private val viewModel: StatsViewModel by viewModels()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(ActivityStatsBinding.inflate(layoutInflater))
		setDisplayHomeAsUp(isEnabled = true, showUpAsClose = false)
		val adapter = StatsAdapter { manga -> router.showStatisticSheet(manga) }
		viewBinding.recyclerView.adapter = adapter
		viewBinding.buttonPeriod.setOnClickListener { showPeriodSelector() }
		with(viewBinding.selectorKind) {
			setOptions(StatsContentKind.entries.map { getString(it.titleResId) })
			onOptionSelected = { index -> viewModel.kind.value = StatsContentKind.entries[index] }
		}

		viewModel.period.observe(this) { viewBinding.buttonPeriod.setText(it.titleResId) }
		viewModel.kind.observe(this) { viewBinding.selectorKind.selectedIndex = it.ordinal }
		viewModel.categories.observe(this, ::bindCategories)
		viewModel.isRefreshing.observe(this) { viewBinding.progressBar.showOrHide(it) }
		viewModel.onActionDone.observeEvent(this, ReversibleActionObserver(viewBinding.recyclerView))
		viewModel.content.observe(this) { items ->
			viewBinding.textViewEmpty.isVisible = items != null && items.isEmpty()
			adapter.items = items.orEmpty()
		}
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
		viewBinding.appbar.updatePaddingRelative(
			start = bars.start(v),
			top = bars.top,
			end = bars.end(v),
		)
		val padding = resources.getDimensionPixelOffset(R.dimen.stats_screen_padding)
		viewBinding.recyclerView.updatePaddingRelative(
			start = padding + bars.start(v),
			end = padding + bars.end(v),
		)
		viewBinding.recyclerView.updatePadding(bottom = padding + bars.bottom)
		viewBinding.textViewEmpty.updatePadding(bottom = bars.bottom)
		return WindowInsetsCompat.Builder(insets)
			.setInsets(WindowInsetsCompat.Type.systemBars(), Insets.NONE)
			.setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.NONE)
			.build()
	}

	override fun onCreateOptionsMenu(menu: Menu?): Boolean {
		menuInflater.inflate(R.menu.opt_stats, menu)
		return super.onCreateOptionsMenu(menu)
	}

	override fun onOptionsItemSelected(item: MenuItem): Boolean {
		return when (item.itemId) {
			R.id.action_clear -> {
				showClearConfirmDialog()
				true
			}

			else -> super.onOptionsItemSelected(item)
		}
	}

	private fun bindCategories(categories: List<FavouriteCategory>) {
		val container = viewBinding.layoutChips
		viewBinding.scrollViewChips.isVisible = categories.isNotEmpty()
		val checked = viewModel.selectedCategories.value
		container.removeAllViews()
		for (category in categories) {
			val chip = Chip(this)
			chip.setChipDrawable(ChipDrawable.createFromAttributes(this, null, 0, R.style.Widget_Futon_Chip_Filter))
			chip.text = category.title
			chip.isChecked = category.id in checked
			chip.setOnCheckedChangeListener { _, isChecked -> viewModel.setCategoryChecked(category, isChecked) }
			container.addView(chip)
		}
	}

	private fun showClearConfirmDialog() {
		buildAlertDialog(this, isCentered = true) {
			setMessage(R.string.clear_stats_confirm)
			setTitle(R.string.clear_stats)
			setIcon(R.drawable.ic_delete_all)
			setNegativeButton(android.R.string.cancel, null)
			setPositiveButton(R.string.clear) { _, _ -> viewModel.clearStats() }
		}.show()
	}

	private fun showPeriodSelector() {
		val menu = PopupMenu(this, viewBinding.buttonPeriod)
		val selected = viewModel.period.value
		for ((i, period) in StatsPeriod.entries.withIndex()) {
			val item = menu.menu.add(R.id.group_period, Menu.NONE, i, period.titleResId)
			item.isCheckable = true
			item.isChecked = selected == period
		}
		menu.menu.setGroupCheckable(R.id.group_period, true, true)
		menu.setOnMenuItemClickListener { item ->
			StatsPeriod.entries.getOrNull(item.order)?.also { viewModel.period.value = it } != null
		}
		menu.show()
	}

	companion object {

		const val EXTRA_KIND = "kind"

		fun newIntent(context: Context, kind: StatsContentKind = StatsContentKind.ALL): Intent =
			Intent(context, StatsActivity::class.java).putExtra(EXTRA_KIND, kind.name)
	}
}
