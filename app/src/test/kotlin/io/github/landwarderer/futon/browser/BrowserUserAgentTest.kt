package io.github.landwarderer.futon.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserUserAgentTest {

	private val app = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36"

	@Test
	fun aPageOpenedWithoutSourceUsesTheAgentTheAppSends() {
		// "Open in browser" from an error passes neither an agent nor a source. The WebView's own agent would earn a
		// Cloudflare clearance that the app's requests cannot use.
		assertEquals(app, browserUserAgent(requested = null, sourceUserAgent = null, customUserAgent = null) { app })
	}

	@Test
	fun theCustomAgentFromTheSettingsComesBeforeTheDefault() {
		assertEquals("custom", browserUserAgent(null, null, customUserAgent = "custom") { app })
	}

	@Test
	fun theSourceAgentComesBeforeTheAppDefault() {
		assertEquals("source", browserUserAgent(null, sourceUserAgent = "source", customUserAgent = "custom") { app })
	}

	@Test
	fun theAgentOfTheChallengedRequestWins() {
		assertEquals("request", browserUserAgent("request", "source", "custom") { app })
		assertEquals("source", browserUserAgent(" ", "source", null) { app })
	}
}
