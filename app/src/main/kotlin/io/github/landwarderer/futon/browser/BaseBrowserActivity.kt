package io.github.landwarderer.futon.browser

import android.os.Bundle
import android.view.View
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.core.model.MangaSource
import io.github.landwarderer.futon.core.nav.AppRouter
import io.github.landwarderer.futon.core.network.CommonHeaders
import io.github.landwarderer.futon.core.network.UserAgentProvider
import io.github.landwarderer.futon.core.network.proxy.ProxyProvider
import io.github.landwarderer.futon.core.network.webview.OpenWebViewHosts
import io.github.landwarderer.futon.core.network.webview.adblock.AdBlock
import io.github.landwarderer.futon.core.parser.MangaRepository
import io.github.landwarderer.futon.core.parser.ParserMangaRepository
import io.github.landwarderer.futon.core.prefs.AppSettings
import io.github.landwarderer.futon.core.ui.BaseActivity
import io.github.landwarderer.futon.core.util.ext.configureForParser
import io.github.landwarderer.futon.core.util.ext.consumeAll
import io.github.landwarderer.futon.databinding.ActivityBrowserBinding
import io.github.landwarderer.futon.mihon.MihonMangaRepository
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.parsers.util.nullIfEmpty
import javax.inject.Inject

@AndroidEntryPoint
abstract class BaseBrowserActivity : BaseActivity<ActivityBrowserBinding>(), BrowserCallback {

	@Inject
	lateinit var proxyProvider: ProxyProvider

	@Inject
	lateinit var mangaRepositoryFactory: MangaRepository.Factory

	@Inject
	lateinit var adBlock: AdBlock

	@Inject
	lateinit var openWebViewHosts: OpenWebViewHosts

	@Inject
	lateinit var appSettings: AppSettings

	private lateinit var onBackPressedCallback: WebViewBackPressedCallback

	/** The site this screen was opened for, registered in [openWebViewHosts] until the screen is destroyed. */
	private var openedHost: String? = null

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		if (!setContentViewWebViewSafe { ActivityBrowserBinding.inflate(layoutInflater) }) {
			return
		}
		viewBinding.webView.webChromeClient = ProgressChromeClient(viewBinding.progressBar)
		onBackPressedCallback = WebViewBackPressedCallback(viewBinding.webView)
		onBackPressedDispatcher.addCallback(onBackPressedCallback)

		val mangaSource = MangaSource(intent?.getStringExtra(AppRouter.KEY_SOURCE))
		val anyRepository = mangaRepositoryFactory.create(mangaSource)
		val repository = anyRepository as? ParserMangaRepository
		// Cloudflare binds its clearance to the user agent, and the browser shares its cookies with the app: a page
		// opened with the WebView's own agent earns a clearance that the app's requests can never use. So every page
		// gets the agent the app sends, as in Kototoro (core/util/ext/Android.kt, configureForParser).
		val userAgent = browserUserAgent(
			requested = intent?.getStringExtra(AppRouter.KEY_USER_AGENT),
			sourceUserAgent = repository?.getRequestHeaders()?.get(CommonHeaders.USER_AGENT)
				?: (anyRepository as? MihonMangaRepository)?.extensionUserAgent(),
			customUserAgent = appSettings.userAgentOverride,
			appUserAgent = { UserAgentProvider.get(this) },
		)
		viewBinding.webView.configureForParser(userAgent)
		openedHost = intent?.dataString?.toHttpUrlOrNull()?.host?.also { openWebViewHosts.open(it) }

		onCreate2(savedInstanceState, mangaSource, repository)
	}

	protected abstract fun onCreate2(
		savedInstanceState: Bundle?,
		source: MangaSource,
		repository: ParserMangaRepository?
	)

	override fun onApplyWindowInsets(
		v: View,
		insets: WindowInsetsCompat
	): WindowInsetsCompat {
		val type = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
		val barsInsets = insets.getInsets(type)
		viewBinding.webView.updatePadding(
			left = barsInsets.left,
			right = barsInsets.right,
			bottom = barsInsets.bottom,
		)
		viewBinding.appbar.updatePadding(
			left = barsInsets.left,
			right = barsInsets.right,
			top = barsInsets.top,
		)
		return insets.consumeAll(type)
	}

	override fun onPause() {
		viewBinding.webView.onPause()
		super.onPause()
	}

	override fun onResume() {
		super.onResume()
		viewBinding.webView.onResume()
	}

	override fun onDestroy() {
		openedHost?.let { openWebViewHosts.close(it) }
		openedHost = null
		super.onDestroy()
		if (hasViewBinding()) {
			viewBinding.webView.stopLoading()
			viewBinding.webView.destroy()
		}
	}

	override fun onLoadingStateChanged(isLoading: Boolean) {
		viewBinding.progressBar.isVisible = isLoading
	}

	override fun onTitleChanged(title: CharSequence, subtitle: CharSequence?) {
		this.title = title
		supportActionBar?.subtitle = subtitle
	}

	override fun onHistoryChanged() {
		onBackPressedCallback.onHistoryChanged()
	}

	private fun MihonMangaRepository.extensionUserAgent(): String? = runCatching {
		getRequestHeaders().entries.firstOrNull { it.key.equals(CommonHeaders.USER_AGENT, ignoreCase = true) }?.value
	}.getOrNull()?.nullIfEmpty()
}

/**
 * The user agent of a browser screen: the one the request that opened it used, else the source's, else the one the
 * app sends by default (the custom one from the settings, or the WebView's own without its embedded-WebView markers).
 * Never the WebView's unchanged agent, which no request of the app sends.
 */
internal inline fun browserUserAgent(
	requested: String?,
	sourceUserAgent: String?,
	customUserAgent: String?,
	appUserAgent: () -> String,
): String = requested?.takeIf { it.isNotBlank() }
	?: sourceUserAgent?.takeIf { it.isNotBlank() }
	?: customUserAgent?.takeIf { it.isNotBlank() }
	?: appUserAgent()
