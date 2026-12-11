package io.github.landwarderer.futon.stats.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingActivityThrottleTest {

	@Test
	fun `first activity is written at once and later ones at most every interval`() {
		val throttle = ReadingActivityThrottle(intervalMs = 10_000)
		assertTrue(throttle.onActivity(1_000))
		assertFalse(throttle.onActivity(5_000))
		assertFalse(throttle.onActivity(10_999))
		assertTrue(throttle.onActivity(11_000))
		assertFalse(throttle.onActivity(12_000))
	}

	@Test
	fun `finish returns the last unwritten activity and starts over`() {
		val throttle = ReadingActivityThrottle(intervalMs = 10_000)
		throttle.onActivity(1_000)
		throttle.onActivity(4_000)
		throttle.onActivity(7_000)
		assertEquals(7_000L, throttle.finish())
		assertNull(throttle.finish())
		assertTrue(throttle.onActivity(8_000))
	}

	@Test
	fun `finish has nothing to write when the last activity was written`() {
		val throttle = ReadingActivityThrottle(intervalMs = 10_000)
		throttle.onActivity(1_000)
		assertNull(throttle.finish())
	}
}
