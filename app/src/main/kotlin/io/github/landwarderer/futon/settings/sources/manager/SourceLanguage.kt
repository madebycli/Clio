package io.github.landwarderer.futon.settings.sources.manager

import android.content.Context
import io.github.landwarderer.futon.R
import org.koitharu.kotatsu.parsers.util.toTitleCase
import java.util.Locale

/** The language key of sources that serve several languages at once (built-in "" and Mihon "all"). */
internal const val LANGUAGE_MULTI = "all"

/** The language key of Mihon sources that declare no real language. */
internal const val LANGUAGE_OTHER = "other"

/**
 * Folds the language codes that built-in parsers, novel sources and Mihon extensions declare into one key, so that
 * "pt-BR", "pt_br" and "PT-BR" are a single filter entry and "" and "all" both mean "several languages".
 */
internal fun normalizeSourceLanguage(code: String?): String {
	val value = code?.trim()?.replace('_', '-')?.lowercase(Locale.ROOT).orEmpty()
	return when (value) {
		"", "all", "multi", "mul" -> LANGUAGE_MULTI
		"other", "und", "un", "xx" -> LANGUAGE_OTHER
		else -> value
	}
}

/** The name of a language in that language ("Deutsch", "Português (Brasil)"), as the source lists show it. */
internal fun sourceLanguageDisplayName(context: Context, key: String): String = when (key) {
	LANGUAGE_MULTI -> context.getString(R.string.various_languages)
	LANGUAGE_OTHER -> context.getString(R.string.source_language_other)
	else -> {
		val locale = Locale.forLanguageTag(key)
		val name = if (locale.country.isNullOrEmpty()) {
			locale.getDisplayLanguage(locale)
		} else {
			locale.getDisplayName(locale)
		}
		if (name.isNullOrBlank() || name.equals(key, ignoreCase = true)) {
			key.uppercase(Locale.ROOT)
		} else {
			name.toTitleCase(locale)
		}
	}
}

/**
 * Orders language keys for menus and section headers: the languages of the device first (in its order of preference),
 * then the others by display name, "several languages" and "other" last.
 */
internal fun sortSourceLanguages(
	keys: Collection<String>,
	preferred: List<String>,
	displayName: (String) -> String,
): List<String> {
	val preferredRank = HashMap<String, Int>(preferred.size)
	preferred.forEachIndexed { index, code ->
		val key = normalizeSourceLanguage(code)
		preferredRank.putIfAbsent(key, index)
		// "de" on the device also ranks "de-at" sources high, and "pt-br" on the device ranks "pt".
		preferredRank.putIfAbsent(key.substringBefore('-'), index)
	}
	return keys.distinct().sortedWith(
		compareBy<String> { key ->
			when (key) {
				LANGUAGE_MULTI -> 2
				LANGUAGE_OTHER -> 3
				else -> if (preferredRank.containsKey(key) || preferredRank.containsKey(key.substringBefore('-'))) 0 else 1
			}
		}.thenBy { key ->
			preferredRank[key] ?: preferredRank[key.substringBefore('-')] ?: Int.MAX_VALUE
		}.thenBy { displayName(it).lowercase(Locale.ROOT) },
	)
}

/** The device languages, most preferred first, as plain language tags. */
internal fun deviceLanguageTags(): List<String> {
	val list = android.os.LocaleList.getDefault()
	return List(list.size()) { list[it].toLanguageTag() }
}
