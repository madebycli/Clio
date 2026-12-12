package io.github.landwarderer.futon.core.network.webview

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenWebViewHostsTest {

	private val hosts = OpenWebViewHosts()

	@Test
	fun anOpenSiteCoversItsSubdomainsAndParentDomain() {
		hosts.open("comix.li")
		assertTrue(hosts.isOpen("comix.li"))
		assertTrue(hosts.isOpen("www.comix.li"))
		assertTrue(hosts.isOpen("COMIX.LI."))
		assertFalse(hosts.isOpen("notcomix.li"))
		assertFalse(hosts.isOpen("example.org"))

		val subdomain = OpenWebViewHosts().apply { open("api.example.org") }
		assertTrue(subdomain.isOpen("example.org"))
	}

	@Test
	fun aSiteStaysOpenUntilEveryScreenOfItIsClosed() {
		hosts.open("example.org")
		hosts.open("example.org")
		hosts.close("example.org")
		assertTrue(hosts.isOpen("example.org"))
		hosts.close("example.org")
		assertFalse(hosts.isOpen("example.org"))
		// A close without an open must not underflow or throw.
		hosts.close("example.org")
		assertFalse(hosts.isOpen("example.org"))
	}
}
