package org.jellyfin.androidtv.idanflix.data

private const val DAY = 24 * 60 * 60 * 1000L
private const val MOST_DAYS = 7

/** Whether to say that there is a new version (spec 9): not at all, with "remind me tomorrow", or without it. */
enum class UpdateAsk { NO, MAY_WAIT, NOW }

/** [first]: when this TV first heard of [newest]; [later]: when the person last put it off. Null: never. */
fun updateAsk(newest: Int?, mine: Int, first: Long?, later: Long?, now: Long): UpdateAsk = when {
	newest == null || newest <= mine -> UpdateAsk.NO
	// a clock that went back must not make it wait for years
	first != null && now - first >= MOST_DAYS * DAY -> UpdateAsk.NOW
	later != null && now - later in 0 until DAY -> UpdateAsk.NO
	else -> UpdateAsk.MAY_WAIT
}
