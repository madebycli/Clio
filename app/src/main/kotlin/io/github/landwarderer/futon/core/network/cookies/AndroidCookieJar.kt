package io.github.landwarderer.futon.core.network.cookies

import android.webkit.CookieManager
import androidx.annotation.WorkerThread
import androidx.core.util.Predicate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.HttpUrl
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

class AndroidCookieJar : MutableCookieJar {

	private val cookieManager = CookieManager.getInstance()

	@WorkerThread
	override fun loadForRequest(url: HttpUrl): List<Cookie> {
		val rawCookie = cookieManager.getCookie(url.toString()) ?: return emptyList()
		return rawCookie.split(';').mapNotNull {
			Cookie.parse(url, it)
		}.distinctBy { it.name to it.value }
	}

	@WorkerThread
	override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
		if (cookies.isEmpty()) {
			return
		}
		val urlString = url.toString()
		for (cookie in cookies) {
			cookieManager.setCookie(urlString, cookie.toString())
		}
	}

	/**
	 * CookieManager only returns `name=value` pairs, so the domain and path a cookie was stored with cannot be read
	 * back. Cloudflare, for example, stores `cf_clearance` with `Domain=.example.com`: an expired copy written for the
	 * request host alone would be a different cookie and leave the original in place. Every identity the cookie can
	 * have for this URL is expired instead (see [buildCookieDeletionHeaders]).
	 */
	@WorkerThread
	override fun removeCookies(url: HttpUrl, predicate: Predicate<Cookie>?) {
		val cookies = loadForRequest(url)
		if (cookies.isEmpty()) {
			return
		}
		val urlString = url.toString()
		for (c in cookies) {
			if (predicate != null && !predicate.test(c)) {
				continue
			}
			for (header in buildCookieDeletionHeaders(c.name, url.host, setOf(c.path, "/"))) {
				cookieManager.setCookie(urlString, header)
			}
		}
		cookieManager.flush()
	}

	/**
	 * CookieManager delivers the result of [CookieManager.removeAllCookies] on the calling thread's Looper and throws
	 * on a thread without one, so the call is made on the main thread whatever dispatcher the caller uses.
	 */
	override suspend fun clear() = withContext(Dispatchers.Main.immediate) {
		suspendCoroutine<Boolean> { continuation ->
			cookieManager.removeAllCookies(continuation::resume)
		}
	}
}

/*
 * Adapted from Kototoro (Kototoro-app/Kototoro, Apache-2.0) at 81071b72b14c4ae6aa2114ad21ae6e1ff102c86f:
 * app/src/main/kotlin/org/skepsun/kototoro/core/network/cookies/AndroidCookieJar.kt (buildCookieDeletionHeaders).
 * Clio also expires the cookie on every parent domain of the host, as a request to a subdomain receives cookies
 * stored for the parent domain too.
 */
internal fun buildCookieDeletionHeaders(
	name: String,
	host: String,
	paths: Set<String>,
): List<String> {
	val normalizedPaths = paths.mapTo(LinkedHashSet()) { path ->
		path.takeIf { it.startsWith('/') } ?: "/"
	}
	val domains = LinkedHashSet<String>()
	if (!host.isIpAddress()) {
		var domain = host
		while (domain.count { it == '.' } >= 1) {
			domains += domain
			domains += ".$domain"
			domain = domain.substringAfter('.')
		}
	}
	return buildList {
		// CookieManager's default-path deletion, as Mihon does it.
		add("$name=;Max-Age=0")
		for (path in normalizedPaths) {
			val base = "$name=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=$path"
			add("$base; Secure")
			for (domain in domains) {
				add("$base; Domain=$domain; Secure")
			}
		}
	}.distinct()
}

private fun String.isIpAddress(): Boolean = ':' in this || all { it.isDigit() || it == '.' }
