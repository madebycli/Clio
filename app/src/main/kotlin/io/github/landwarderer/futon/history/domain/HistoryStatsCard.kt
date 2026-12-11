package io.github.landwarderer.futon.history.domain

import androidx.annotation.Keep

/** What the statistics card at the top of the History tab is drawn on. */
@Keep
enum class HistoryStatsCardBackground {

	/** The cover of the most read title of the week, blurred and darkened. */
	BLURRED_COVER,

	/** The theme's primary container colour. */
	THEME,

	/** No tile: the figures sit on the screen's own background. */
	NONE,
}

/** How much the statistics card at the top of the History tab shows. */
@Keep
enum class HistoryStatsCardSize {

	/** One slim bar: total time and the three counts, without the activity chart. */
	BAR,

	/** The full card with the week's activity bars. */
	NORMAL,
}
