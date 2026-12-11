package io.github.landwarderer.futon.explore.ui

import java.util.concurrent.TimeUnit

/** How long "Remind me later" and "Open without updating" keep the update question of an extension away. */
internal val EXTENSION_UPDATE_SNOOZE_MILLIS = TimeUnit.HOURS.toMillis(6)

/** Reads the stored snooze list: package to the time until which the question stays away. */
internal fun parseUpdatePromptSnooze(value: String?): Map<String, Long> {
	if (value.isNullOrEmpty()) return emptyMap()
	return value.split(',').mapNotNull { entry ->
		val pkg = entry.substringBeforeLast(':', "")
		val until = entry.substringAfterLast(':', "").toLongOrNull()
		if (pkg.isEmpty() || until == null) null else pkg to until
	}.toMap()
}

/** Whether a tap on [pkg] in the explore grid should ask about its update at [now]. */
internal fun isUpdatePromptDue(snooze: Map<String, Long>, pkg: String, now: Long): Boolean =
	(snooze[pkg] ?: 0L) <= now

/**
 * Snoozes [pkg] until [now] plus [EXTENSION_UPDATE_SNOOZE_MILLIS] and writes the list back; entries that have run out
 * are dropped, so the stored value does not grow.
 */
internal fun snoozeUpdatePrompt(value: String?, pkg: String, now: Long): String =
	(parseUpdatePromptSnooze(value).filterValues { it > now } + (pkg to now + EXTENSION_UPDATE_SNOOZE_MILLIS))
		.entries
		.sortedBy { it.key }
		.joinToString(",") { "${it.key}:${it.value}" }
