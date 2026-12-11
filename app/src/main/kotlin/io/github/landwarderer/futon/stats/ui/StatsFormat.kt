package io.github.landwarderer.futon.stats.ui

import android.content.Context
import android.content.res.Resources
import android.text.format.DateFormat
import androidx.annotation.AttrRes
import androidx.annotation.StringRes
import io.github.landwarderer.futon.R
import io.github.landwarderer.futon.stats.domain.StatsContentKind
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import com.google.android.material.R as materialR

/** Hours with the minutes that matter, minutes alone under an hour, as Kototoro's statistics round them. */
fun Resources.formatStatsDuration(durationMs: Long): String {
	val totalMinutes = TimeUnit.MILLISECONDS.toMinutes(durationMs).coerceAtLeast(0L)
	val hours = totalMinutes / 60
	val minutes = totalMinutes % 60
	return when {
		hours > 0L && minutes > 0L -> getString(R.string.stats_duration_hours_minutes, hours, minutes)
		hours > 0L -> getString(R.string.stats_duration_hours, hours)
		else -> getString(R.string.stats_duration_minutes, minutes)
	}
}

@get:StringRes
val StatsContentKind.titleResId: Int
	get() = when (this) {
		StatsContentKind.ALL -> R.string.stats_kind_all
		StatsContentKind.MANGA -> R.string.stats_kind_manga
		StatsContentKind.NOVEL -> R.string.stats_kind_novel
	}

@get:AttrRes
val StatsContentKind.colorAttr: Int
	get() = when (this) {
		StatsContentKind.ALL, StatsContentKind.MANGA -> androidx.appcompat.R.attr.colorPrimary
		StatsContentKind.NOVEL -> materialR.attr.colorTertiary
	}

/** Pages for manga, chapters for novels. */
fun Resources.formatStatsUnits(kind: StatsContentKind, units: Int): String = when (kind) {
	StatsContentKind.NOVEL -> getQuantityString(R.plurals.stats_chapters, units, units)
	else -> getQuantityString(R.plurals.stats_pages, units, units)
}

/** A short day label such as "12 Mar" in the user's locale. */
fun Context.shortDateFormatter(): DateTimeFormatter {
	val locale = resources.configuration.locales[0] ?: Locale.getDefault()
	return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMM"), locale)
}
