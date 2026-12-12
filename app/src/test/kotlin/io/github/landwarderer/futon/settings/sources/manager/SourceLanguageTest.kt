package io.github.landwarderer.futon.settings.sources.manager

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceLanguageTest {

	@Test
	fun spellingsOfOneLanguageBecomeOneKey() {
		assertEquals("pt-br", normalizeSourceLanguage("pt-BR"))
		assertEquals("pt-br", normalizeSourceLanguage("pt_br"))
		assertEquals("pt-br", normalizeSourceLanguage(" PT-BR "))
	}

	@Test
	fun severalLanguagesShareOneKey() {
		for (code in listOf(null, "", "all", "multi", "mul", "ALL")) {
			assertEquals(code.toString(), LANGUAGE_MULTI, normalizeSourceLanguage(code))
		}
	}

	@Test
	fun undeclaredLanguagesShareOneKey() {
		for (code in listOf("other", "und", "un", "xx")) {
			assertEquals(code, LANGUAGE_OTHER, normalizeSourceLanguage(code))
		}
	}

	@Test
	fun deviceLanguagesComeFirstThenByNameThenMultiAndOther() {
		val names = mapOf("de" to "Deutsch", "en" to "English", "fr" to "Français", "ja" to "日本語", "es" to "Español")
		val sorted = sortSourceLanguages(
			keys = listOf(LANGUAGE_OTHER, "fr", LANGUAGE_MULTI, "ja", "en", "de", "es"),
			preferred = listOf("de-DE", "en"),
		) { names[it] ?: it }
		assertEquals(listOf("de", "en", "es", "fr", "ja", LANGUAGE_MULTI, LANGUAGE_OTHER), sorted)
	}

	@Test
	fun regionalVariantsRankWithTheirDeviceLanguage() {
		val sorted = sortSourceLanguages(
			keys = listOf("fr", "pt-br", "pt"),
			preferred = listOf("pt"),
		) { it }
		assertEquals(listOf("pt", "pt-br", "fr"), sorted)
	}

	@Test
	fun duplicateKeysAreListedOnce() {
		assertEquals(listOf("en"), sortSourceLanguages(listOf("en", "en"), emptyList()) { it })
	}
}
