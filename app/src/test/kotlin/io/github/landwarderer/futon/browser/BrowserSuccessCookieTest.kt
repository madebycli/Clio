package io.github.landwarderer.futon.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserSuccessCookieTest {

	@Test
	fun aClearanceThatSurvivedTheRemovalDoesNotEndTheCheck() {
		// The removal could not expire this copy: it is the start value, not a solve.
		assertFalse(isNewSuccessCookie(currentValue = "rejected", initialValue = "rejected"))
	}

	@Test
	fun aClearanceIssuedDuringTheCheckEndsIt() {
		assertTrue(isNewSuccessCookie(currentValue = "fresh", initialValue = null))
		assertTrue(isNewSuccessCookie(currentValue = "fresh", initialValue = "rejected"))
	}

	@Test
	fun noClearanceDoesNotEndTheCheck() {
		assertFalse(isNewSuccessCookie(currentValue = null, initialValue = null))
		assertFalse(isNewSuccessCookie(currentValue = "", initialValue = "rejected"))
	}

	@Test
	fun readsTheNamedCookieFromTheCookieHeader() {
		val header = "__cf_bm=abc; cf_clearance=v1.2-x=y; theme=dark"
		assertEquals("v1.2-x=y", cookieValueOf(header, "cf_clearance"))
		assertNull(cookieValueOf("xcf_clearance=1; theme=dark", "cf_clearance"))
		assertNull(cookieValueOf(null, "cf_clearance"))
		assertNull(cookieValueOf("cf_clearance=", "cf_clearance"))
	}
}
