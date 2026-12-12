package io.github.landwarderer.futon.browser

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.util.Log
import android.webkit.CookieManager
import androidx.activity.result.contract.ActivityResultContract
import androidx.lifecycle.lifecycleScope
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.core.exceptions.InteractiveActionRequiredException
import io.github.landwarderer.futon.core.exceptions.resolve.CaptchaHandler
import io.github.landwarderer.futon.core.model.MangaSource
import io.github.landwarderer.futon.core.network.CommonHeaders
import io.github.landwarderer.futon.core.network.cookies.sensitiveValueFingerprint
import io.github.landwarderer.futon.core.util.ext.processLifecycleScope
import io.github.landwarderer.futon.core.nav.AppRouter
import io.github.landwarderer.futon.core.nav.router
import io.github.landwarderer.futon.core.network.cookies.MutableCookieJar
import io.github.landwarderer.futon.core.parser.ParserMangaRepository
import io.github.landwarderer.futon.core.ui.dialog.buildAlertDialog
import io.github.landwarderer.futon.core.util.ext.getDisplayMessage
import io.github.landwarderer.futon.core.util.ext.printStackTraceDebug
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import javax.inject.Inject

@AndroidEntryPoint
class BrowserActivity : BaseBrowserActivity() {

	@Inject
	lateinit var cookieJar: MutableCookieJar

	@Inject
	lateinit var captchaHandler: CaptchaHandler

	/*
	 * The Cloudflare check opened with "Solve" (AppRouter.cloudFlareResolveIntent) runs in this browser and ends as soon
	 * as the site issues a new clearance cookie. Adapted from Kototoro (Kototoro-app/Kototoro, Apache-2.0) at
	 * bae27fb073ab6064e6dd513fa4cf8a2309631335: app/src/main/kotlin/org/skepsun/kototoro/browser/BrowserActivity.kt
	 * (success cookie, without Kototoro's script-source bridge). Modified for Clio.
	 */
	private var pendingResult = RESULT_CANCELED
	private var successCookieUrl: String? = null
	private var successCookieName: String? = null
	private var initialSuccessCookieValue: String? = null
	private var clearancePollingJob: Job? = null
	private var isVerificationCompleted = false

	override fun onCreate2(savedInstanceState: Bundle?, source: MangaSource, repository: ParserMangaRepository?) {
		setDisplayHomeAsUp(isEnabled = true, showUpAsClose = true)
		successCookieUrl = intent?.getStringExtra(AppRouter.KEY_SUCCESS_COOKIE_URL)
		successCookieName = intent?.getStringExtra(AppRouter.KEY_SUCCESS_COOKIE_NAME)
		val isCloudflareVerification = isCloudflareVerificationSession()
		// The ad blocker stays out of the check: a blocked challenge script would never pass.
		viewBinding.webView.webViewClient = BrowserClient(this, adBlock.takeUnless { isCloudflareVerification })
		initialSuccessCookieValue = getSuccessCookieValue()
		logCookieState("open", initialSuccessCookieValue)
		lifecycleScope.launch {
			try {
				proxyProvider.applyWebViewConfig()
			} catch (e: Exception) {
				e.printStackTraceDebug("BrowserActivity::onCreate2")
				Snackbar.make(viewBinding.webView, e.getDisplayMessage(resources), Snackbar.LENGTH_LONG).show()
			}
			if (isCloudflareVerification && savedInstanceState == null) {
				val cookieHttpUrl = successCookieUrl?.toHttpUrlOrNull()
				if (cookieHttpUrl != null) {
					// The rejected clearance goes first. Whatever survives the removal counts as the starting value,
					// so only a cookie the site issues now ends the check.
					withContext(Dispatchers.Default) {
						cookieJar.removeCookies(cookieHttpUrl) { cookie -> cookie.name == successCookieName }
					}
					flushBrowserCookies()
					initialSuccessCookieValue = getSuccessCookieValue()
					logCookieState("cleared", initialSuccessCookieValue)
				}
			}
			if (isCloudflareVerification) {
				startSuccessCookiePolling()
			}
			if (savedInstanceState == null) {
				val url = intent?.dataString
				if (url.isNullOrEmpty()) {
					finishAfterTransition()
				} else {
					onTitleChanged(
						intent?.getStringExtra(AppRouter.KEY_TITLE) ?: getString(R.string.loading_),
						url,
					)
					val loadHeaders = if (isCloudflareVerification) {
						repository?.getRequestHeaders()
							?.filter { (name, _) ->
								!name.equals(CommonHeaders.USER_AGENT, ignoreCase = true) &&
									!name.equals(CommonHeaders.COOKIE, ignoreCase = true)
							}
							?.toMap()
							.orEmpty()
					} else {
						emptyMap()
					}
					if (loadHeaders.isEmpty()) {
						viewBinding.webView.loadUrl(url)
					} else {
						viewBinding.webView.loadUrl(url, loadHeaders)
					}
				}
			}
		}
	}

	override fun onLoadingStateChanged(isLoading: Boolean) {
		super.onLoadingStateChanged(isLoading)
		maybeCompleteAfterVerification()
	}

	override fun onTitleChanged(title: CharSequence, subtitle: CharSequence?) {
		super.onTitleChanged(title, subtitle)
		maybeCompleteAfterVerification()
	}

	override fun onPause() {
		flushBrowserCookies()
		super.onPause()
	}

	override fun finish() {
		clearancePollingJob?.cancel()
		if (hasSuccessCookieTarget()) {
			flushBrowserCookies()
			val currentValue = getSuccessCookieValue()
			logCookieState("finish", currentValue)
			pendingResult = if (isSuccessCookieSatisfied(currentValue)) RESULT_OK else RESULT_CANCELED
			setResult(pendingResult)
			if (pendingResult == RESULT_OK) {
				discardCaptchaNotification()
			}
		}
		super.finish()
	}

	override fun onCreateOptionsMenu(menu: Menu): Boolean {
		super.onCreateOptionsMenu(menu)
		menuInflater.inflate(R.menu.opt_browser, menu)
		return true
	}

	override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
		android.R.id.home -> {
			viewBinding.webView.stopLoading()
			finishAfterTransition()
			true
		}

		R.id.action_browser -> {
			if (!router.openExternalBrowser(viewBinding.webView.url.orEmpty(), item.title)) {
				Snackbar.make(viewBinding.webView, R.string.operation_not_supported, Snackbar.LENGTH_SHORT).show()
			}
			true
		}

		R.id.action_reload -> {
			viewBinding.webView.reload()
			true
		}

		R.id.action_clear_site_cookies -> {
			confirmClearSiteCookies()
			true
		}

		else -> super.onOptionsItemSelected(item)
	}

	/**
	 * Removes the cookies of the page shown, under every domain they can be stored for, and loads it again: a fresh
	 * sign-in or Cloudflare check for this site only. Adapted from Kototoro 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f,
	 * `browser/BrowserActivity.kt`.
	 */
	private fun confirmClearSiteCookies() {
		val url = viewBinding.webView.url?.toHttpUrlOrNull() ?: return
		buildAlertDialog(this) {
			setTitle(R.string.clear_site_cookies)
			setMessage(getString(R.string.clear_site_cookies_prompt, url.host))
			setNegativeButton(android.R.string.cancel, null)
			setPositiveButton(R.string.clear) { _, _ ->
				lifecycleScope.launch {
					withContext(Dispatchers.Default) { cookieJar.removeCookies(url, null) }
					CookieManager.getInstance().flush()
					viewBinding.webView.reload()
					Snackbar.make(viewBinding.webView, R.string.site_cookies_cleared, Snackbar.LENGTH_SHORT).show()
				}
			}
		}.show()
	}

	class Contract : ActivityResultContract<InteractiveActionRequiredException, Unit>() {
		override fun createIntent(
			context: Context,
			input: InteractiveActionRequiredException
		): Intent = AppRouter.browserIntent(
			context = context,
			url = input.url,
			source = input.source,
			title = null,
		)

		override fun parseResult(resultCode: Int, intent: Intent?): Unit = Unit
	}

	private fun maybeCompleteAfterVerification() {
		if (isVerificationCompleted || !hasSuccessCookieTarget() || isFinishing) return
		val currentValue = getSuccessCookieValue()
		if (!isSuccessCookieSatisfied(currentValue)) return
		isVerificationCompleted = true
		logCookieState("auto_complete", currentValue)
		// finish() sets the result, flushes the cookies and reports the solve.
		finish()
	}

	private fun isSuccessCookieSatisfied(currentValue: String?): Boolean =
		isNewSuccessCookie(currentValue, initialSuccessCookieValue)

	private fun hasSuccessCookieTarget(): Boolean =
		!successCookieUrl.isNullOrBlank() && !successCookieName.isNullOrBlank()

	private fun isCloudflareVerificationSession(): Boolean =
		hasSuccessCookieTarget() && successCookieName == AppRouter.CF_CLEARANCE_COOKIE

	private fun getSuccessCookieValue(): String? {
		val cookieUrl = successCookieUrl ?: return null
		val cookieName = successCookieName ?: return null
		return cookieValueOf(CookieManager.getInstance().getCookie(cookieUrl), cookieName)
	}

	private fun startSuccessCookiePolling() {
		if (clearancePollingJob?.isActive == true) return
		clearancePollingJob = lifecycleScope.launch {
			while (isActive && !isFinishing && !isVerificationCompleted) {
				delay(CLEARANCE_POLL_INTERVAL_MS)
				maybeCompleteAfterVerification()
			}
		}
	}

	private fun flushBrowserCookies() {
		runCatching { CookieManager.getInstance().flush() }
	}

	/** Not tied to this screen: closing it must not cancel the update of the captcha notifications. */
	private fun discardCaptchaNotification() {
		val source = intent?.getStringExtra(AppRouter.KEY_SOURCE) ?: return
		processLifecycleScope.launch {
			runCatchingCancellable {
				captchaHandler.discard(MangaSource(source))
			}.onFailure {
				it.printStackTraceDebug("BrowserActivity::discardCaptchaNotification")
			}
		}
	}

	private fun logCookieState(stage: String, cookieValue: String?) {
		if (!hasSuccessCookieTarget()) return
		Log.d(
			TAG,
			"cookie_state stage=$stage host=${successCookieUrl?.toHttpUrlOrNull()?.host} " +
				"fingerprint=${sensitiveValueFingerprint(cookieValue)} hasCookie=${!cookieValue.isNullOrEmpty()}",
		)
	}

	companion object {

		const val TAG = "BrowserActivity"
		private const val CLEARANCE_POLL_INTERVAL_MS = 500L
	}
}

/** Only a cookie the site issued after the check started counts; one that survived the removal is the start value. */
internal fun isNewSuccessCookie(currentValue: String?, initialValue: String?): Boolean =
	!currentValue.isNullOrEmpty() && currentValue != initialValue

/** The value of [name] in a `Cookie` header as [CookieManager.getCookie] returns it. */
internal fun cookieValueOf(rawCookieHeader: String?, name: String): String? = rawCookieHeader
	?.split(';')
	?.asSequence()
	?.map { it.trim() }
	?.firstOrNull { it.startsWith("$name=") }
	?.substringAfter('=')
	?.takeIf { it.isNotEmpty() }
