package io.github.landwarderer.futon.explore.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionUpdatePromptTest {

	@Test
	fun withoutSnoozeTheQuestionIsAsked() {
		assertTrue(isUpdatePromptDue(parseUpdatePromptSnooze(""), "dex", now = 1_000))
	}

	@Test
	fun aSnoozeKeepsTheQuestionAwayForSixHoursOfThatPackageOnly() {
		val now = 1_000_000L
		val stored = parseUpdatePromptSnooze(snoozeUpdatePrompt("", "dex", now))
		assertFalse(isUpdatePromptDue(stored, "dex", now + EXTENSION_UPDATE_SNOOZE_MILLIS - 1))
		assertTrue(isUpdatePromptDue(stored, "dex", now + EXTENSION_UPDATE_SNOOZE_MILLIS))
		assertTrue(isUpdatePromptDue(stored, "comick", now))
	}

	@Test
	fun runOutEntriesAreDroppedWhenAnotherIsSnoozed() {
		val first = snoozeUpdatePrompt("", "old", now = 0)
		val second = snoozeUpdatePrompt(first, "new", now = EXTENSION_UPDATE_SNOOZE_MILLIS + 1)
		assertEquals(setOf("new"), parseUpdatePromptSnooze(second).keys)
	}

	@Test
	fun brokenEntriesAreIgnored() {
		assertEquals(mapOf("a.b" to 5L), parseUpdatePromptSnooze("a.b:5,broken,:7,c:x"))
	}
}
