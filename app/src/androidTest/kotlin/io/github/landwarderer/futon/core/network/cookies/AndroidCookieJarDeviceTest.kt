package io.github.landwarderer.futon.core.network.cookies

import android.webkit.CookieManager
import androidx.core.util.Predicate
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * [AndroidCookieJar] against the device's WebView [CookieManager], which only returns `name=value` pairs: a cookie
 * stored for the parent domain (as Cloudflare stores `cf_clearance`) must be removable through the jar, and clearing
 * every cookie must work from the dispatchers the app calls it on.
 */
@RunWith(AndroidJUnit4::class)
class AndroidCookieJarDeviceTest {

	private lateinit var cookieManager: CookieManager
	private val jar = AndroidCookieJar()

	@Before
	fun setUp() {
		InstrumentationRegistry.getInstrumentation().runOnMainSync {
			cookieManager = CookieManager.getInstance()
			cookieManager.setAcceptCookie(true)
		}
		clearOnMain()
	}

	@Test
	fun clearanceStoredForTheParentDomainIsRemoved() {
		val url = "https://www.example.com/manga/1".toHttpUrl()
		cookieManager.setCookie("https://www.example.com/", "cf_clearance=old; Domain=.example.com; Path=/; Secure; Max-Age=3600")
		cookieManager.setCookie("https://www.example.com/", "session=keep; Domain=.example.com; Path=/; Secure; Max-Age=3600")
		assertTrue(cookiesOf(url.toString()).contains("cf_clearance=old"))

		runBlocking(Dispatchers.IO) { jar.removeCookies(url, Predicate<Cookie> { it.name == "cf_clearance" }) }

		val left = cookiesOf(url.toString())
		assertFalse("cf_clearance survived the removal: $left", left.contains("cf_clearance"))
		assertTrue("Other cookies must stay: $left", left.contains("session=keep"))
	}

	@Test
	fun clearanceOfTheParentDomainIsRemovedFromASubdomainRequest() {
		val url = "https://api.example.org/v1/list".toHttpUrl()
		cookieManager.setCookie("https://example.org/", "cf_clearance=old; Domain=example.org; Path=/; Secure; Max-Age=3600")
		assertTrue(cookiesOf(url.toString()).contains("cf_clearance=old"))

		runBlocking(Dispatchers.IO) { jar.removeCookies(url, null) }

		val left = cookiesOf(url.toString())
		assertFalse("cf_clearance survived the removal: $left", left.contains("cf_clearance"))
		assertFalse("cf_clearance survived on the parent domain", cookiesOf("https://example.org/").contains("cf_clearance"))
	}

	@Test
	fun hostOnlyCookieWithAPathIsRemoved() {
		val url = "https://site.example.net/a/b".toHttpUrl()
		cookieManager.setCookie("https://site.example.net/a/", "cf_clearance=old; Path=/a; Secure; Max-Age=3600")
		assertTrue(cookiesOf(url.toString()).contains("cf_clearance=old"))

		runBlocking(Dispatchers.IO) { jar.removeCookies(url, null) }

		assertFalse(cookiesOf(url.toString()).contains("cf_clearance"))
	}

	/** Settings > Manga sources > Clear cookies runs [AndroidCookieJar.clear] on [Dispatchers.Default]. */
	@Test
	fun clearWorksOnTheDefaultDispatcher() {
		cookieManager.setCookie("https://www.example.com/", "cf_clearance=old; Path=/; Secure; Max-Age=3600")
		val result = runBlocking { withTimeout(10_000) { withContext(Dispatchers.Default) { jar.clear() } } }
		assertTrue(result)
		assertEquals("", cookiesOf("https://www.example.com/"))
	}

	/** Settings > Data cleanup > Clear cookies runs [AndroidCookieJar.clear] on the main thread. */
	@Test
	fun clearWorksOnTheMainThread() {
		cookieManager.setCookie("https://www.example.com/", "cf_clearance=old; Path=/; Secure; Max-Age=3600")
		val result = runBlocking { withTimeout(10_000) { withContext(Dispatchers.Main) { jar.clear() } } }
		assertTrue(result)
		assertEquals("", cookiesOf("https://www.example.com/"))
	}

	private fun cookiesOf(url: String): String = cookieManager.getCookie(url).orEmpty()

	private fun clearOnMain() {
		runBlocking { withContext(Dispatchers.Main) { jar.clear() } }
	}
}
