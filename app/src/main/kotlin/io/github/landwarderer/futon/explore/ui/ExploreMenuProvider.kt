package io.github.landwarderer.futon.explore.ui

import android.content.Context
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.widget.TextView
import androidx.core.view.MenuProvider
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.nav.AppRouter
import io.github.landwarderer.futon.explore.ui.preset.SourcePresetListActivity

class ExploreMenuProvider(
	private val context: Context,
	private val router: AppRouter,
	/** The number of installed extensions with an update; the toolbar shows it on the extension icon. */
	private val extensionUpdateCount: () -> Int,
) : MenuProvider {

	override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
		menuInflater.inflate(R.menu.opt_explore, menu)
		menu.findItem(R.id.action_extension_updates)?.actionView?.setOnClickListener {
			router.openExtensionDownloader()
		}
	}

	override fun onPrepareMenu(menu: Menu) {
		val item = menu.findItem(R.id.action_extension_updates) ?: return
		val count = extensionUpdateCount()
		item.isVisible = count > 0
		item.title = context.getString(R.string.extension_updates_count, count)
		item.actionView?.findViewById<TextView>(R.id.textView_count)?.text =
			if (count > MAX_BADGE_COUNT) "$MAX_BADGE_COUNT+" else count.toString()
	}

	override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
		return when (menuItem.itemId) {
			R.id.action_manage -> {
				router.openSourcesSettings()
				true
			}

			R.id.action_extension_updates -> {
				router.openExtensionDownloader()
				true
			}

			R.id.action_presets -> {
				context.startActivity(SourcePresetListActivity.newIntent(context))
				true
			}

			else -> false
		}
	}

	private companion object {

		const val MAX_BADGE_COUNT = 99
	}
}
