package io.github.landwarderer.futon.stats.domain

/**
 * Decides when a reader that reports progress continuously (the novel reader reports every scroll) writes its stats
 * row: at once for the first activity, then at most every [intervalMs]. The last activity that was not written is
 * kept, so pausing the reader writes the session up to that moment and not up to the pause itself.
 */
class ReadingActivityThrottle(private val intervalMs: Long) {

	private var lastWriteAt: Long? = null
	private var pendingAt: Long? = null

	/** Records activity at [now]; true when it should be written now. */
	fun onActivity(now: Long): Boolean {
		val last = lastWriteAt
		return if (last == null || now - last >= intervalMs) {
			lastWriteAt = now
			pendingAt = null
			true
		} else {
			pendingAt = now
			false
		}
	}

	/** The time of the last activity that was not written yet, if any; the throttle starts over afterwards. */
	fun finish(): Long? {
		val pending = pendingAt
		lastWriteAt = null
		pendingAt = null
		return pending
	}
}
