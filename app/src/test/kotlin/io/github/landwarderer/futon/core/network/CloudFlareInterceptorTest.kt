package io.github.landwarderer.futon.core.network

import android.os.Looper
import android.util.Log
import io.github.landwarderer.futon.core.exceptions.CloudFlareBlockedException
import io.github.landwarderer.futon.core.exceptions.CloudFlareProtectedException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.skepsun.kototoro.core.network.CloudflareHostCooldown
import org.skepsun.kototoro.core.network.cloudflare.ClearanceSolver
import org.skepsun.kototoro.core.network.webview.CloudflareSolveCoordinator
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class CloudFlareInterceptorTest {

	private fun createClient(mockResponse: (Request) -> Response): OkHttpClient {
		return OkHttpClient.Builder()
			.addInterceptor(CloudFlareInterceptor())
			.addInterceptor { chain -> mockResponse(chain.request()) }
			.build()
	}

	@Test
	fun testDdosGuard503ThrowsCaptchaException() {
		val client = createClient { request ->
			Response.Builder()
				.request(request)
				.protocol(Protocol.HTTP_1_1)
				.code(503)
				.message("Service Unavailable")
				.header("server", "ddos-guard")
				.body(
					"""
					<script>document.cookie = "browser_check=v1:...";</script>
					<html><head><title>Just a moment...</title></head><body><form></form></body></html>
					""".trimIndent().toResponseBody("text/html; charset=utf-8".toMediaType())
				)
				.build()
		}

		assertThrows(CloudFlareProtectedException::class.java) {
			client.newCall(Request.Builder().url("https://ranobes.net/").build()).execute()
		}
	}

	@Test
	fun testJustAMoment503ThrowsCaptchaException() {
		val client = createClient { request ->
			Response.Builder()
				.request(request)
				.protocol(Protocol.HTTP_1_1)
				.code(503)
				.message("Service Unavailable")
				.header("server", "cloudflare")
				.header("cf-ray", "123456789")
				.body(
					"""
					<!DOCTYPE html><html><head><title>Just a moment...</title></head><body></body></html>
					""".trimIndent().toResponseBody("text/html; charset=utf-8".toMediaType())
				)
				.build()
		}

		assertThrows(CloudFlareProtectedException::class.java) {
			client.newCall(Request.Builder().url("https://ranobes.top/").build()).execute()
		}
	}

	@Test
	fun testBlockedHeadlineThrowsBlockedException() {
		val client = createClient { request ->
			Response.Builder()
				.request(request)
				.protocol(Protocol.HTTP_1_1)
				.code(403)
				.message("Forbidden")
				.header("server", "cloudflare")
				.header("cf-ray", "123456789")
				.body(
					"""
					<html><body><h2 data-translate="blocked_why_headline">Access denied</h2></body></html>
					""".trimIndent().toResponseBody("text/html; charset=utf-8".toMediaType())
				)
				.build()
		}

		assertThrows(CloudFlareBlockedException::class.java) {
			client.newCall(Request.Builder().url("https://example.com/").build()).execute()
		}
	}

	@Test
	fun testSuccessfulResponsePassesThrough() {
		val client = createClient { request ->
			Response.Builder()
				.request(request)
				.protocol(Protocol.HTTP_1_1)
				.code(200)
				.message("OK")
				.body("Hello World".toResponseBody("text/plain".toMediaType()))
				.build()
		}

		val response = client.newCall(Request.Builder().url("https://example.com/").build()).execute()
		assertEquals(200, response.code)
		assertEquals("Hello World", response.body?.string())
	}

	@Test
	fun test200OkWithChallengeMarkersPassesThrough() {
		val bodyText = """{"text":"Just a moment, the turnstile and challenge-platform browser_check were mentioned."}"""
		val client = createClient { request ->
			Response.Builder()
				.request(request)
				.protocol(Protocol.HTTP_1_1)
				.code(200)
				.message("OK")
				.body(bodyText.toResponseBody("application/json".toMediaType()))
				.build()
		}

		val response = client.newCall(Request.Builder().url("https://example.com/api").build()).execute()
		assertEquals(200, response.code)
		assertEquals(bodyText, response.body?.string())
	}

	@Test
	fun `a challenge solved off-screen is retried once and passes`() = withAndroidStubs {
		val requests = AtomicInteger()
		val solves = AtomicInteger()
		val client = solvingClient(ClearanceSolver { solves.incrementAndGet(); true }) { request ->
			if (requests.incrementAndGet() == 1) challenge(request) else ok(request)
		}

		val response = client.newCall(Request.Builder().url("https://built-in.example/list").build()).execute()

		assertEquals(200, response.code)
		assertEquals("ok", response.body?.string())
		assertEquals(1, solves.get())
		assertEquals(2, requests.get())
	}

	@Test
	fun `an unsolved challenge reaches the screen`() = withAndroidStubs {
		val requests = AtomicInteger()
		val client = solvingClient(ClearanceSolver { false }) { requests.incrementAndGet(); challenge(it) }

		val error = execute(client, "https://built-in.example/list")

		assertTrue(error.toString(), error is CloudFlareProtectedException)
		assertEquals("https://built-in.example/list", (error as CloudFlareProtectedException).url)
		assertEquals(1, requests.get())
	}

	@Test
	fun `a retry that is still challenged reaches the screen`() = withAndroidStubs {
		val requests = AtomicInteger()
		val client = solvingClient(ClearanceSolver { true }) { requests.incrementAndGet(); challenge(it) }

		val error = execute(client, "https://built-in.example/list")

		assertTrue(error.toString(), error is CloudFlareProtectedException)
		assertEquals(2, requests.get())
	}

	@Test
	fun `a retry that is blocked reports the block`() = withAndroidStubs {
		val requests = AtomicInteger()
		val client = solvingClient(ClearanceSolver { true }) { request ->
			if (requests.incrementAndGet() == 1) challenge(request) else blocked(request)
		}

		val error = execute(client, "https://built-in.example/list")

		assertTrue(error.toString(), error is CloudFlareBlockedException)
	}

	@Test
	fun `a failing solver falls back to the screen`() = withAndroidStubs {
		val client = solvingClient(ClearanceSolver { throw IllegalStateException("no WebView") }) { challenge(it) }

		val error = execute(client, "https://built-in.example/list")

		assertTrue(error.toString(), error is CloudFlareProtectedException)
	}

	private fun solvingClient(solver: ClearanceSolver, server: (Request) -> Response) = OkHttpClient.Builder()
		.addInterceptor(
			CloudFlareInterceptor(
				clearanceSolver = solver,
				solveCoordinator = CloudflareSolveCoordinator(CloudflareHostCooldown().apply { cooldownMillis = 0L }),
			),
		)
		.addInterceptor { chain -> server(chain.request()) }
		.build()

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
		.body(
			"<html><head><title>Just a moment...</title></head></html>"
				.toResponseBody("text/html; charset=utf-8".toMediaType()),
		)
		.build()

	private fun blocked(request: Request): Response = Response.Builder().request(request)
		.protocol(Protocol.HTTP_1_1).code(403).message("Forbidden")
		.header("Server", "cloudflare").header("cf-ray", "fixture")
		.body(
			"<html><body><h2 data-translate=\"blocked_why_headline\">Blocked</h2></body></html>"
				.toResponseBody("text/html; charset=utf-8".toMediaType()),
		)
		.build()

	private fun ok(request: Request): Response = Response.Builder().request(request)
		.protocol(Protocol.HTTP_1_1).code(200).message("OK").body("ok".toResponseBody("text/plain".toMediaType()))
		.build()

	private fun withAndroidStubs(block: () -> Unit) = mockStatic(Log::class.java).use {
		mockStatic(Looper::class.java).use { loopers ->
			loopers.`when`<Looper> { Looper.getMainLooper() }.thenReturn(mock(Looper::class.java))
			block()
		}
	}
}
