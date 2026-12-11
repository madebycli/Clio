package io.github.landwarderer.futon.history.ui.views

import android.view.View
import io.github.landwarderer.futon.history.domain.model.HistoryEntry
import io.github.landwarderer.futon.history.ui.stats.HistoryStatsCardModel
import java.util.concurrent.TimeUnit

interface HistoryModeView {

	/** Views that do not scroll cannot collapse the app bar, so they must fit above it being expanded. */
	val scrollsVertically: Boolean

	fun setState(state: HistoryViewsState)

	/** Room to leave below the content for the navigation dock and system bars. */
	fun setBottomInset(inset: Int)

	/**
	 * Shows the statistics card as the first row, or removes it with null. Views that do not scroll leave the card to
	 * their host, which places it above them.
	 */
	fun setStatsCard(model: HistoryStatsCardModel?) = Unit
}

internal fun View.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

internal fun HistoryEntry.readingTimeSince(from: Long): Long =
	sessions.sumOf { if (it.startedAt >= from) it.duration else 0L }

internal fun lastWeekStart(now: Long = System.currentTimeMillis()): Long = now - TimeUnit.DAYS.toMillis(7)
