package org.jellyfin.androidtv.idanflix.app

import android.os.SystemClock

/**
 * What the pages of the tabs showed last. Tabs open when the focus rests on them, so a person passes many pages in a
 * few seconds, and the server allows each person one question a second (30 at once). While one only moves between tabs
 * an answer of the last minutes is not asked for again; after anything else it still shows at once and is then renewed.
 */
internal object Seen {
	private class Entry(val value: Any, val at: Long, val since: Int)

	private const val FRESH_MILLIS = 3 * 60_000L

	// ponytail: all go when there are many; a library is held once for each person, kind and language
	private const val MOST = 60
	private val entries = HashMap<String, Entry>()
	private var changes = 0

	fun put(key: String, value: Any) {
		if (entries.size >= MOST) entries.clear()
		entries[key] = Entry(value, SystemClock.elapsedRealtime(), changes)
	}

	@Suppress("UNCHECKED_CAST")
	fun <T> last(key: String): T? = entries[key]?.value as T?

	fun <T> fresh(key: String): T? =
		entries[key]?.takeIf { it.since == changes && SystemClock.elapsedRealtime() - it.at < FRESH_MILLIS }?.let { last(key) }

	/** Something was opened, played or changed: every page asks again. */
	fun changed() {
		changes++
	}
}
