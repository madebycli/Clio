// Ported and adapted from Kototoro (Kototoro-app/Kototoro, Apache-2.0) at
// 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f: app/src/main/kotlin/org/skepsun/kototoro/core/network/webview/WebViewClearanceSolver.kt
// (earlier adaptations: f32242d649471627d8906a523511bc69217897eb, f4f37a5b7290da05c10b9325912f2a37ebeff0f9).
package io.github.landwarderer.futon.core.network.webview

import android.content.Context
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import androidx.core.util.Predicate
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.landwarderer.futon.core.network.cloudflare.CLEARANCE_COOKIE_NAMES
import io.github.landwarderer.futon.core.network.cloudflare.ClearanceSolveDecision
import io.github.landwarderer.futon.core.network.cloudflare.ClearanceSolveTracker
import io.github.landwarderer.futon.core.network.cloudflare.ClearanceSolver
import io.github.landwarderer.futon.core.network.cloudflare.safeForBrowser
import io.github.landwarderer.futon.core.network.webview.CF_PAGE_STATE_JS
import io.github.landwarderer.futon.core.network.webview.parseCloudFlarePageState
import io.github.landwarderer.futon.core.network.UserAgentProvider
import io.github.landwarderer.futon.core.network.cookies.MutableCookieJar
import io.github.landwarderer.futon.core.network.proxy.ProxyProvider
import io.github.landwarderer.futon.core.prefs.AppSettings
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.CookieJar
import okhttp3.Request
import org.koitharu.kotatsu.parsers.network.CloudFlareHelper
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Off-screen Cloudflare solver of the Mihon extension network stack (Mihon's own approach).
 *
 * The request URL and its browser-safe headers are loaded in a new WebView laid out at screen size, with the same
 * user agent as OkHttp and Clio's Android cookie store. Cloudflare runs its challenge in that WebView; once a new
 * `cf_clearance` is written the caller retries the original request. No Activity is opened by this class.
 *
 * Besides the page events, the page state is polled: a hard block, or a checkbox challenge that stays past
 * [ClearanceSolveTracker.INTERACTIVE_GRACE_MS], fails early so the user can be asked to solve it.
 *
 * [solve] is cancellable: when the last caller waiting for a host goes away, the coroutine is cancelled, which
 * stops and destroys the WebView. The WebView is created, polled and destroyed on the main thread.
 */
@Singleton
class WebViewClearanceSolver @Inject constructor(
	@ApplicationContext private val context: Context,
	private val cookieJar: CookieJar,
	private val proxyProvider: ProxyProvider,
	private val settings: AppSettings,
	private val openWebViewHosts: OpenWebViewHosts,
) : ClearanceSolver {

	private val executor = ContextCompat.getMainExecutor(context)

	/**
	 * Solves the challenge of [request] in an off-screen WebView. Returns true only if a `cf_clearance` that
	 * differs from the one before the solve is stored. The old clearance is removed first, so a new cookie is the
	 * success signal. A timeout ([SOLVE_TIMEOUT_MS]) or cancellation returns false and destroys the WebView.
	 * While the site is open in a browser screen ([OpenWebViewHosts]) nothing is solved here.
	 */
	override suspend fun solve(request: Request): Boolean {
		val url = request.url.toString()
		if (openWebViewHosts.isOpen(request.url.host)) {
			Log.i(TAG, "Clearance solve skipped host=${request.url.host}: the site is open in a browser screen")
			return false
		}
		runCatchingCancellable { proxyProvider.applyWebViewConfig() }.onFailure {
			Log.w(TAG, "Proxy configuration for the WebView failed host=${request.url.host} type=${it.javaClass.simpleName}")
		}
		val oldClearance = CloudFlareHelper.getClearanceCookie(cookieJar, url)
		removeClearance(request)
		val headers = request.headers.safeForBrowser()

		val result = withTimeoutOrNull(SOLVE_TIMEOUT_MS) {
			var session: SolveSession? = null
			try {
				suspendCancellableCoroutine { continuation ->
					val created = SolveSession(url, oldClearance, request, headers) { solved ->
						if (continuation.isActive) continuation.resume(solved)
					}
					session = created
					continuation.invokeOnCancellation { created.destroy() }
					created.start()
				}
			} finally {
				session?.destroy()
			}
		}
		if (result == null) {
			Log.w(TAG, "Clearance solve timed out host=${request.url.host}")
		}
		return result ?: false
	}

	private fun removeClearance(request: Request) {
		(cookieJar as? MutableCookieJar)?.removeCookies(
			request.url,
			Predicate { it.name in CLEARANCE_COOKIE_NAMES },
		)
		runCatching { CookieManager.getInstance().flush() }
	}

	private fun createWebView(request: Request): WebView = WebView(context.applicationContext).apply {
		// Same user agent as the request: Cloudflare binds its cookie to it.
		configureCloudflareWebViewBase(
			userAgent = request.header("User-Agent") ?: UserAgentProvider.get(context),
			cacheMode = WebSettings.LOAD_NO_CACHE,
		)
		// Turnstile measures the viewport; a WebView that was never laid out has none.
		layoutOffscreenForChallenge()
	}

	/**
	 * Owns one off-screen WebView solve: create and load on the main thread, settle exactly once, destroy at most
	 * once. [destroy] is safe to call from any thread, before or after the WebView was created.
	 */
	private inner class SolveSession(
		private val url: String,
		private val oldClearance: String?,
		private val request: Request,
		private val headers: Map<String, String>,
		private val onSettled: (Boolean) -> Unit,
	) {
		@Volatile
		private var webView: WebView? = null

		/** Mihon's solve rules, shared with the other Cloudflare solvers. */
		private val tracker = ClearanceSolveTracker(url)

		private val mainHandler = Handler(Looper.getMainLooper())
		private val settled = AtomicBoolean(false)
		private val destroyed = AtomicBoolean(false)

		private val pollRunnable = object : Runnable {
			override fun run() {
				if (settled.get() || destroyed.get()) return
				val activeView = webView
				if (activeView == null) {
					decide(ClearanceSolveDecision.FAILED, "no WebView")
					return
				}
				if (hasNewClearance()) {
					settle(true)
					return
				}
				if (openWebViewHosts.isOpen(request.url.host)) {
					decide(ClearanceSolveDecision.FAILED, "the site was opened in a browser screen")
					return
				}
				activeView.evaluateJavascript(CF_PAGE_STATE_JS) { raw ->
					if (settled.get() || destroyed.get()) return@evaluateJavascript
					val state = parseCloudFlarePageState(raw)
					decide(tracker.onPageState(state, hasNewClearance(), System.currentTimeMillis()), "page state $state")
					if (!settled.get() && !destroyed.get()) {
						mainHandler.postDelayed(this, CF_STATE_POLL_INTERVAL_MS)
					}
				}
			}
		}

		fun start() {
			executor.execute {
				// Cancelled before the WebView was created.
				if (destroyed.get()) return@execute
				val created = try {
					createWebView(request)
				} catch (e: Exception) {
					Log.w(TAG, "createWebView failed host=${request.url.host} type=${e.javaClass.simpleName}")
					settle(false)
					return@execute
				}
				webView = created
				if (destroyed.get()) {
					// destroy() raced with the creation.
					created.destroySafely()
					return@execute
				}
				created.webViewClient = object : WebViewClient() {
					override fun onPageFinished(view: WebView, finishedUrl: String) {
						decide(tracker.onPageFinished(finishedUrl, hasNewClearance()), "page finished")
					}

					override fun onReceivedHttpError(
						view: WebView?,
						request: WebResourceRequest?,
						errorResponse: WebResourceResponse?,
					) {
						if (request?.isForMainFrame == true) {
							// 403/503 is the challenge page: wait for its JS. Any other error cannot be solved here.
							val status = errorResponse?.statusCode ?: 0
							decide(tracker.onMainFrameHttpError(status), "main frame HTTP $status")
						}
					}

					override fun onReceivedError(
						view: WebView?,
						request: WebResourceRequest?,
						error: WebResourceError?,
					) {
						if (request?.isForMainFrame != true) return
						if (hasNewClearance()) {
							settle(true)
							return
						}
						val errorCode = error?.errorCode
						// A challenge that navigates while loading can report a transient unknown error.
						if (errorCode == ERROR_UNKNOWN) return
						decide(ClearanceSolveDecision.FAILED, "main frame error $errorCode")
					}

					override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
						if (settings.isSSLBypassEnabled) {
							handler?.proceed()
							return
						}
						handler?.cancel()
						decide(ClearanceSolveDecision.FAILED, "SSL error")
					}
				}
				created.loadUrl(url, headers)
				if (!settled.get() && !destroyed.get()) {
					mainHandler.postDelayed(pollRunnable, CF_STATE_POLL_INTERVAL_MS)
				}
			}
		}

		private fun hasNewClearance(): Boolean {
			val current = CloudFlareHelper.getClearanceCookie(cookieJar, url)
			return current != null && current != oldClearance
		}

		fun destroy() {
			if (!destroyed.compareAndSet(false, true)) return
			mainHandler.removeCallbacks(pollRunnable)
			executor.execute { webView?.destroySafely() }
		}

		private fun decide(decision: ClearanceSolveDecision, reason: String) {
			when (decision) {
				ClearanceSolveDecision.SOLVED -> settle(true)
				ClearanceSolveDecision.FAILED -> {
					if (!settled.get()) Log.w(TAG, "Clearance solve failed host=${request.url.host}: $reason")
					settle(false)
				}

				ClearanceSolveDecision.WAIT -> Unit
			}
		}

		private fun settle(result: Boolean) {
			if (settled.compareAndSet(false, true)) {
				mainHandler.removeCallbacks(pollRunnable)
				if (result) {
					runCatching { CookieManager.getInstance().flush() }
				}
				onSettled(result)
			}
		}
	}

	private companion object {
		const val TAG = "WebViewClearanceSolver"
		const val CF_STATE_POLL_INTERVAL_MS = 500L

		/**
		 * Kototoro and Mihon wait 30 s, and the list keeps loading for all of it before the Solve action appears. A
		 * checkbox fails earlier anyway ([ClearanceSolveTracker.INTERACTIVE_GRACE_MS]); 15 s still leaves room for a
		 * slow challenge that passes by itself.
		 */
		const val SOLVE_TIMEOUT_MS = 15_000L
		const val ERROR_UNKNOWN = WebViewClient.ERROR_UNKNOWN
	}
}
