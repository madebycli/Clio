package io.github.landwarderer.futon.settings.sources.manager

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.widget.SearchView
import androidx.core.graphics.Insets
import androidx.core.view.MenuProvider
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.tabs.TabLayoutMediator
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.ui.BaseActivity
import io.github.landwarderer.futon.core.util.ext.observe
import io.github.landwarderer.futon.databinding.ActivitySourcesManagerBinding
import io.github.landwarderer.futon.main.ui.owners.AppBarOwner
import io.github.landwarderer.futon.settings.sources.manager.active.ActiveSourcesFragment
import io.github.landwarderer.futon.settings.sources.manager.kotatsu.KotatsuSourcesFragment
import io.github.landwarderer.futon.settings.sources.manager.mihon.MihonExtensionsFragment

/**
 * "Sources & extensions": the enabled sources, Mihon extensions and the built-in sources in three tabs. It replaces the
 * former source manager, extension manager and source catalog, and takes the repository links they took.
 */
@AndroidEntryPoint
class SourcesManagerActivity : BaseActivity<ActivitySourcesManagerBinding>(), AppBarOwner {

	override val appBar: AppBarLayout
		get() = viewBinding.appbar

	private val viewModel by viewModels<SourcesManagerViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(ActivitySourcesManagerBinding.inflate(layoutInflater))
		setDisplayHomeAsUp(isEnabled = true, showUpAsClose = false)
		setTitle(R.string.sources_and_extensions)
		val tabs = SourcesManagerTab.entries
		with(viewBinding.pager) {
			adapter = PagerAdapter(this@SourcesManagerActivity)
			// All three tabs stay alive: the extension tab keeps its download states and the badge its count.
			offscreenPageLimit = tabs.size - 1
		}
		TabLayoutMediator(viewBinding.tabs, viewBinding.pager) { tab, position ->
			// Own view: the title stays centred and the update count follows it on the same line.
			tab.setCustomView(R.layout.item_sources_manager_tab)
			tab.customView?.findViewById<TextView>(android.R.id.text1)?.setTextColor(viewBinding.tabs.tabTextColors)
			tab.setText(tabs[position].titleResId)
		}.attach()
		viewModel.mihonUpdates.observe(this) { count ->
			val badge = viewBinding.tabs.getTabAt(SourcesManagerTab.MIHON.ordinal)
				?.customView?.findViewById<TextView>(R.id.textView_badge) ?: return@observe
			badge.isVisible = count > 0
			badge.text = if (count > MAX_BADGE_COUNT) "$MAX_BADGE_COUNT+" else count.toString()
		}
		if (savedInstanceState == null) {
			val initial = intent.getStringExtra(EXTRA_TAB)
				?.let { name -> tabs.firstOrNull { it.name == name } }
			if (initial != null) {
				viewBinding.pager.setCurrentItem(initial.ordinal, false)
			}
			handleRepoLink(intent)
		}
		addMenuProvider(SearchMenuProvider())
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		setIntent(intent)
		intent.getStringExtra(EXTRA_TAB)
			?.let { name -> SourcesManagerTab.entries.firstOrNull { it.name == name } }
			?.let { viewBinding.pager.setCurrentItem(it.ordinal, true) }
		handleRepoLink(intent)
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
		viewBinding.appbar.updatePadding(left = bars.left, right = bars.right, top = bars.top)
		viewBinding.pager.updatePadding(left = bars.left, right = bars.right)
		// The lists scroll behind the navigation bar and keep their last row clear of it.
		viewModel.setBottomInset(bars.bottom)
		return WindowInsetsCompat.Builder(insets)
			.setInsets(WindowInsetsCompat.Type.systemBars(), Insets.NONE)
			.setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.NONE)
			.build()
	}

	fun selectTab(tab: SourcesManagerTab) {
		viewBinding.pager.setCurrentItem(tab.ordinal, true)
	}

	/** A repository link (mihon://add-repo?url=..., tachiyomi://..., futon://...) opens the extensions tab and asks. */
	private fun handleRepoLink(intent: Intent?) {
		val data = intent?.data ?: return
		val url = data.getQueryParameter("url")
			?: data.getQueryParameter("repo")
			?: data.getQueryParameter("index")
		viewBinding.pager.setCurrentItem(SourcesManagerTab.MIHON.ordinal, false)
		if (!url.isNullOrBlank()) {
			viewModel.offerRepoUrl(url)
		}
	}

	private class PagerAdapter(activity: SourcesManagerActivity) : FragmentStateAdapter(activity) {

		override fun getItemCount(): Int = SourcesManagerTab.entries.size

		override fun createFragment(position: Int): Fragment = when (SourcesManagerTab.entries[position]) {
			SourcesManagerTab.SOURCES -> ActiveSourcesFragment()
			SourcesManagerTab.MIHON -> MihonExtensionsFragment()
			SourcesManagerTab.KOTATSU -> KotatsuSourcesFragment()
		}
	}

	private inner class SearchMenuProvider :
		MenuProvider,
		MenuItem.OnActionExpandListener,
		SearchView.OnQueryTextListener {

		override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
			menuInflater.inflate(R.menu.opt_sources_manager, menu)
			val searchMenuItem = menu.findItem(R.id.action_search)
			searchMenuItem.setOnActionExpandListener(this)
			val searchView = searchMenuItem.actionView as SearchView
			searchView.setOnQueryTextListener(this)
			searchView.setIconifiedByDefault(false)
			searchView.queryHint = getString(R.string.search_sources_and_extensions)
			val query = viewModel.query.value
			if (query.isNotEmpty()) {
				searchMenuItem.expandActionView()
				searchView.setQuery(query, false)
			}
		}

		override fun onMenuItemSelected(menuItem: MenuItem): Boolean = false

		override fun onMenuItemActionExpand(item: MenuItem): Boolean {
			viewBinding.appbar.setExpanded(true, true)
			return true
		}

		override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
			(item.actionView as SearchView).setQuery("", false)
			viewModel.setQuery(null)
			return true
		}

		override fun onQueryTextSubmit(query: String?): Boolean = false

		override fun onQueryTextChange(newText: String?): Boolean {
			viewModel.setQuery(newText)
			return true
		}
	}

	companion object {

		private const val MAX_BADGE_COUNT = 99

		const val EXTRA_TAB = "tab"

		fun newIntent(context: Context, tab: SourcesManagerTab? = null): Intent =
			Intent(context, SourcesManagerActivity::class.java).apply {
				if (tab != null) putExtra(EXTRA_TAB, tab.name)
			}
	}
}
