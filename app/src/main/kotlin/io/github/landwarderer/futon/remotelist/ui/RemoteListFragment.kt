package io.github.landwarderer.futon.remotelist.ui

import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.core.view.MenuProvider
import androidx.fragment.app.viewModels
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.model.getTitle
import io.github.landwarderer.futon.core.nav.AppRouter
import io.github.landwarderer.futon.core.nav.router
import io.github.landwarderer.futon.core.network.cookies.MutableCookieJar
import io.github.landwarderer.futon.core.prefs.SourceSettings
import io.github.landwarderer.futon.core.ui.dialog.buildAlertDialog
import io.github.landwarderer.futon.core.ui.list.ListSelectionController
import io.github.landwarderer.futon.core.ui.util.MenuInvalidator
import io.github.landwarderer.futon.core.util.ext.addMenuProvider
import io.github.landwarderer.futon.core.util.ext.getCauseUrl
import io.github.landwarderer.futon.core.util.ext.isHttpUrl
import io.github.landwarderer.futon.core.util.ext.observe
import io.github.landwarderer.futon.core.util.ext.observeEvent
import io.github.landwarderer.futon.core.util.ext.viewLifecycleScope
import io.github.landwarderer.futon.core.util.ext.withArgs
import io.github.landwarderer.futon.databinding.FragmentListBinding
import io.github.landwarderer.futon.filter.ui.FilterCoordinator
import io.github.landwarderer.futon.list.ui.MangaListFragment
import io.github.landwarderer.futon.mihon.MihonExtensionManager
import org.koitharu.kotatsu.parsers.model.MangaSource
import io.github.landwarderer.futon.search.domain.SearchKind
import javax.inject.Inject

@AndroidEntryPoint
class RemoteListFragment : MangaListFragment(), FilterCoordinator.Owner, View.OnClickListener {

    @Inject
    lateinit var mihonExtensionManager: MihonExtensionManager

    @Inject
    lateinit var cookieJar: MutableCookieJar

    override val viewModel by viewModels<RemoteListViewModel>()

    override val filterCoordinator: FilterCoordinator
        get() = viewModel.filterCoordinator

    override fun onViewBindingCreated(binding: FragmentListBinding, savedInstanceState: Bundle?) {
        super.onViewBindingCreated(binding, savedInstanceState)
        addMenuProvider(RemoteListMenuProvider())
        addMenuProvider(MangaSearchMenuProvider(filterCoordinator, viewModel))
        viewModel.isRandomLoading.observe(viewLifecycleOwner, MenuInvalidator(requireActivity()))
        viewModel.onOpenManga.observeEvent(viewLifecycleOwner) { router.openDetails(it, viewModel.source.getTitle(requireContext())) }
        viewModel.onSourceBroken.observeEvent(viewLifecycleOwner) { showSourceBrokenWarning() }
        viewModel.onCaptchaRequired.observeEvent(viewLifecycleOwner) { e ->
            if (SourceSettings(requireContext(), e.source).isCaptchaAutoResolveDisabled) {
                return@observeEvent
            }
            viewLifecycleScope.launch {
                viewModel.setCaptchaResolving(true)
                try {
                    if (exceptionResolver.resolve(e, tryAutoResolve = true)) {
                        viewModel.onRetry()
                    }
                } finally {
                    viewModel.setCaptchaResolving(false)
                }
            }
        }
        filterCoordinator.observe().distinctUntilChangedBy { it.listFilter.isEmpty() }
            .drop(1)
            .observe(viewLifecycleOwner) {
                activity?.invalidateMenu()
            }
    }

    override fun onScrolledToEnd() {
        viewModel.loadNextPage()
    }

    override fun onCreateActionMode(
        controller: ListSelectionController,
        menuInflater: MenuInflater,
        menu: Menu
    ): Boolean {
        menuInflater.inflate(R.menu.mode_remote, menu)
        return super.onCreateActionMode(controller, menuInflater, menu)
    }

    override fun onFilterClick(view: View?) {
        router.showFilterSheet()
    }

    override fun onEmptyActionClick() {
        if (filterCoordinator.isFilterApplied) {
            filterCoordinator.reset()
        } else {
            openInBrowser(null) // should never be called
        }
    }

    override fun onFooterButtonClick() {
        val filter = filterCoordinator.snapshot().listFilter
        when {
            !filter.query.isNullOrEmpty() -> router.openSearch(filter.query.orEmpty(), SearchKind.SIMPLE)
            !filter.author.isNullOrEmpty() -> router.openSearch(filter.author.orEmpty(), SearchKind.AUTHOR)
            filter.tags.size == 1 -> router.openSearch(filter.tags.singleOrNull()?.title.orEmpty(), SearchKind.TAG)
        }
    }

    override fun onSecondaryErrorActionClick(error: Throwable) {
        openInBrowser(error.getCauseUrl())
    }

    override fun onClick(v: View?) = Unit // from Snackbar, do nothing

    private fun openInBrowser(url: String?) {
        if (url?.isHttpUrl() == true) {
            router.openBrowser(
                url = url,
                source = viewModel.source,
                title = viewModel.source.getTitle(requireContext()),
            )
        } else {
            showOperationNotSupported()
        }
    }

    /**
     * Manual escape hatch for Mihon sources when Cloudflare cannot be solved automatically.
     * BrowserActivity uses the same application cookie store as the Mihon OkHttp client. Passing
     * Mihon's exact default User-Agent keeps cf_clearance bound to the same browser identity.
     */
    /**
     * Opens the extension's site in the browser with the user agent the extension sends: Cloudflare binds its clearance
     * to the agent that solved the check, so a check solved under another agent would not let the extension in.
     */
    private fun openMihonCloudflareWebView() {
        val source = currentMihonSource()
        val url = source?.getHomeUrl()?.takeIf { it.isHttpUrl() } ?: run {
            showOperationNotSupported()
            return
        }
        val userAgent = source.headers[USER_AGENT_HEADER] ?: settings.userAgentOverride
        startActivity(
            AppRouter.browserIntent(
                context = requireContext(),
                url = url,
                source = viewModel.source,
                title = viewModel.source.getTitle(requireContext()),
            ).apply {
                if (userAgent != null) putExtra(AppRouter.KEY_USER_AGENT, userAgent)
            },
        )
    }

    private fun currentMihonSource(): HttpSource? {
        val sourceName = viewModel.source.name
        if (!sourceName.startsWith(MIHON_SOURCE_PREFIX)) return null
        return mihonExtensionManager.getMihonMangaSourceByName(sourceName)?.catalogueSource as? HttpSource
    }

    private fun currentMihonHomeUrl(): String? = currentMihonSource()?.getHomeUrl()?.takeIf { it.isHttpUrl() }

    /** The site whose cookies "Clear cookies" removes: the extension's home page, or the built-in source's domain. */
    private fun sourceCookieUrl(): HttpUrl? = currentMihonHomeUrl()?.toHttpUrlOrNull() ?: viewModel.parserCookieUrl()

    private fun confirmClearSourceCookies() {
        val url = sourceCookieUrl() ?: run {
            showOperationNotSupported()
            return
        }
        buildAlertDialog(requireContext()) {
            setTitle(R.string.clear_cookies)
            setMessage(getString(R.string.clear_site_cookies_prompt, url.host))
            setNegativeButton(android.R.string.cancel, null)
            setPositiveButton(R.string.clear) { _, _ ->
                viewLifecycleScope.launch {
                    withContext(Dispatchers.Default) { cookieJar.removeCookies(url, null) }
                    viewBinding?.recyclerView?.let {
                        Snackbar.make(it, R.string.site_cookies_cleared, Snackbar.LENGTH_SHORT).show()
                    }
                    viewModel.onRetry()
                }
            }
        }.show()
    }

    private fun showOperationNotSupported() {
        Snackbar.make(requireViewBinding().recyclerView, R.string.operation_not_supported, Snackbar.LENGTH_SHORT)
            .show()
    }

    private fun showSourceBrokenWarning() {
        val snackbar = Snackbar.make(
            viewBinding?.recyclerView ?: return,
            R.string.source_broken_warning,
            Snackbar.LENGTH_INDEFINITE,
        )
        snackbar.setAction(R.string.got_it, this)
        snackbar.show()
    }

    private inner class RemoteListMenuProvider : MenuProvider {

        override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
            menuInflater.inflate(R.menu.opt_list_remote, menu)
        }

        override fun onMenuItemSelected(menuItem: MenuItem): Boolean = when (menuItem.itemId) {
            R.id.action_source_settings -> {
                router.openSourceSettings(viewModel.source)
                true
            }

            R.id.action_solve_cloudflare_webview -> {
                openMihonCloudflareWebView()
                true
            }

            R.id.action_clear_source_cookies -> {
                confirmClearSourceCookies()
                true
            }

            R.id.action_random -> {
                viewModel.openRandom()
                true
            }

            R.id.action_filter -> {
                onFilterClick(null)
                true
            }

            R.id.action_filter_reset -> {
                filterCoordinator.reset()
                true
            }

            else -> false
        }

        override fun onPrepareMenu(menu: Menu) {
            super.onPrepareMenu(menu)
            menu.findItem(R.id.action_random)?.isEnabled = !viewModel.isRandomLoading.value
            menu.findItem(R.id.action_filter_reset)?.isVisible = filterCoordinator.isFilterApplied
            menu.findItem(R.id.action_solve_cloudflare_webview)?.isVisible = currentMihonHomeUrl() != null
            menu.findItem(R.id.action_clear_source_cookies)?.isVisible = sourceCookieUrl() != null
        }
    }

    companion object {

        const val ARG_SOURCE = "provider"
        private const val MIHON_SOURCE_PREFIX = "MIHON_"
        private const val USER_AGENT_HEADER = "User-Agent"

        fun newInstance(source: MangaSource) = RemoteListFragment().withArgs(1) {
            putString(ARG_SOURCE, source.name)
        }
    }
}
