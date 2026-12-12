package io.github.landwarderer.futon.core.network.cookies

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CookieDeletionHeadersTest {

	@Test
	fun `a domain cookie of the request host is expired`() {
		val headers = buildCookieDeletionHeaders("cf_clearance", "comix.example", setOf("/"))

		assertTrue(headers.contains("cf_clearance=;Max-Age=0"))
		assertTrue(headers.any { "; Domain=comix.example;" in it })
		assertTrue(headers.any { "; Domain=.comix.example;" in it })
		assertTrue(headers.any { "; Domain=" !in it && "Path=/" in it })
		assertTrue(headers.drop(1).all { "Max-Age=0" in it && "Expires=Thu, 01 Jan 1970" in it && "; Secure" in it })
	}

	@Test
	fun `a cookie stored for a parent domain is expired from a subdomain`() {
		val headers = buildCookieDeletionHeaders("cf_clearance", "api.comix.example", setOf("/"))

		assertTrue(headers.any { "; Domain=api.comix.example;" in it })
		assertTrue(headers.any { "; Domain=.comix.example;" in it })
		assertTrue(headers.any { "; Domain=comix.example;" in it })
		assertFalse(headers.any { "; Domain=.example;" in it || "; Domain=example;" in it })
	}

	@Test
	fun `distinct paths are kept and invalid paths become the root`() {
		val headers = buildCookieDeletionHeaders("session", "example.test", setOf("/browse", "invalid", "/"))

		// The default-path header, then per path one host-only and two domain spellings.
		assertEquals(1 + 2 * 3, headers.size)
		assertTrue(headers.any { "Path=/browse;" in it })
		assertTrue(headers.any { "Path=/;" in it })
	}

	@Test
	fun `an IP address gets no Domain attribute`() {
		val headers = buildCookieDeletionHeaders("session", "192.168.1.20", setOf("/"))

		assertFalse(headers.any { "Domain=" in it })
		assertEquals(2, headers.size)
	}
}
