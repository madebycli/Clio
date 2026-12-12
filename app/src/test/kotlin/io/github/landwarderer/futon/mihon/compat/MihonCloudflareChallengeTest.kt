package io.github.landwarderer.futon.mihon.compat

import android.os.Looper
import android.util.Log
import io.github.landwarderer.futon.core.network.CloudflareHostCooldown
import io.github.landwarderer.futon.core.network.cloudflare.ClearanceSolver
import io.github.landwarderer.futon.core.network.webview.CloudflareSolveCoordinator
import io.github.landwarderer.futon.core.exceptions.CloudFlareBlockedException
import io.github.landwarderer.futon.core.exceptions.CloudFlareProtectedException
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Kototoro's MIHON Cloudflare strategy as Clio runs it for extension requests. */
class MihonCloudflareChallengeTest {

	@Test
	fun `an unsolved challenge asks the user to solve it, every time`() = withAndroidStubs {
		// The same stale clearance on every attempt: Clio used to turn the second attempt into "blocked".
		val helper = helper(solver = ClearanceSolver { false }, cookies = FixedClearanceJar("stale"))
		val client = helper.client.newBuilder().addInterceptor { challenge(it.request()) }.build()
		val url = "https://comix.example/api/v2/manga?page=1"

		repeat(3) {
			val error = execute(client, url)
			assertTrue("attempt $it: $error", error is CloudFlareProtectedException)
			// API and document paths are kept: Cloudflare rules can be path-specific.
			assertEquals(url, (error as CloudFlareProtectedException).url)
			assertEquals(url, error.originalUrl)
		}
	}

	@Test
	fun `a retry that is still challenged asks the user`() = withAndroidStubs {
		val requests = AtomicInteger()
		val helper = helper(solver = ClearanceSolver { true })
		val client = helper.client.newBuilder().addInterceptor {
			requests.incrementAndGet()
			challenge(it.request())
		}.build()

		val error = execute(client, "https://still.example/")

		assertTrue(error.toString(), error is CloudFlareProtectedException)
		assertEquals(2, requests.get())
	}

	@Test
	fun `a blocked retry is reported as blocked`() = withAndroidStubs {
		val requests = AtomicInteger()
		val helper = helper(solver = ClearanceSolver { true })
		val client = helper.client.newBuilder().addInterceptor {
			if (requests.incrementAndGet() == 1) challenge(it.request()) else blocked(it.request())
		}.build()

		val error = execute(client, "https://blocked.example/")

		assertTrue(error.toString(), error is CloudFlareBlockedException)
	}

	@Test
	fun `an asset challenge opens the site root`() = withAndroidStubs {
		val helper = helper(solver = ClearanceSolver { false })
		val client = helper.client.newBuilder().addInterceptor { challenge(it.request()) }.build()

		val error = execute(client, "https://cdn.comix.example/covers/1.webp")

		assertEquals("https://comix.example/", (error as CloudFlareProtectedException).url)
	}

	@Test
	fun `the default user agent is read for every request`() = withAndroidStubs {
		val agent = AtomicReference("Agent/1")
		val seen = mutableListOf<String?>()
		val helper = MihonNetworkHelper(OkHttpClient(), CookieJar.NO_COOKIES, userAgentProvider = { agent.get() })
		val client = helper.client.newBuilder().addInterceptor {
			seen += it.request().header("User-Agent")
			ok(it.request())
		}.build()

		client.newCall(Request.Builder().url("https://agent.example/").build()).execute().close()
		agent.set("Agent/2")
		client.newCall(Request.Builder().url("https://agent.example/").build()).execute().close()

		assertEquals(listOf("Agent/1", "Agent/2"), seen)
	}

	private fun helper(solver: ClearanceSolver, cookies: CookieJar = CookieJar.NO_COOKIES) = MihonNetworkHelper(
		baseClient = OkHttpClient(),
		cookieJar = cookies,
		clearanceSolver = solver,
		solveCoordinator = CloudflareSolveCoordinator(CloudflareHostCooldown().apply { cooldownMillis = 0L }),
	)

	private fun execute(client: OkHttpClient, url: String): Throwable {
		try {
			client.newCall(Request.Builder().url(url).build()).execute().close()
		} catch (e: IOException) {
			return e
		}
		throw AssertionError("The request was expected to fail")
	}

	private fun challenge(request: Request): Response = Response.Builder().request(request)
		.protocol(Protocol.HTTP_1_1).code(403).message("Forbidden")
		.header("Server", "cloudflare").header("cf-ray", "fixture").header("cf-mitigated", "challenge")
		.header("Content-Type", "text/html")
		.body("<html><head><title>Just a moment...</title></head></html>".toResponseBody()).build()

	private fun blocked(request: Request): Response = Response.Builder().request(request)
		.protocol(Protocol.HTTP_1_1).code(403).message("Forbidden")
		.header("Server", "cloudflare").header("cf-ray", "fixture").header("Content-Type", "text/html")
		.body("<html><body><h2 data-translate=\"blocked_why_headline\">Blocked</h2></body></html>".toResponseBody())
		.build()

	private fun ok(request: Request): Response = Response.Builder().request(request)
		.protocol(Protocol.HTTP_1_1).code(200).message("OK").body("ok".toResponseBody()).build()

	private class FixedClearanceJar(private val value: String) : CookieJar {
		override fun loadForRequest(url: HttpUrl): List<Cookie> =
			listOf(Cookie.Builder().name("cf_clearance").value(value).domain(url.host).build())

		override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
	}

	private fun withAndroidStubs(block: () -> Unit) = mockStatic(Log::class.java).use {
		mockStatic(Looper::class.java).use { loopers ->
			loopers.`when`<Looper> { Looper.getMainLooper() }.thenReturn(mock(Looper::class.java))
			block()
		}
	}
}
