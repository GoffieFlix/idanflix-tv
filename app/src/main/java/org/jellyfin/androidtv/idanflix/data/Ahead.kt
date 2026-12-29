package org.jellyfin.androidtv.idanflix.data

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.sdk.model.api.BaseItemDto

/**
 * What a person is about to open, asked for while the focus rests on it. An answer serves for a moment only; one that is
 * still on its way is waited for, not asked again. Main thread.
 */
open class Ahead<T : Any>(
	private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
	private val now: () -> Long = SystemClock::elapsedRealtime,
) {
	private class Entry<T>(val at: Long, val answer: Deferred<T?>)

	private val entries = LinkedHashMap<String, Entry<T>>()

	fun want(key: String, read: suspend () -> T?): Deferred<T?> {
		entries[key]?.takeIf { now() - it.at < SERVES_MILLIS && !it.answer.isCancelled }?.let { return it.answer }
		val asked = scope.async {
			val found = runCatching { read() }.getOrNull()
			// no answer is not an answer: the next one asks again
			if (found == null) entries.remove(key)
			found
		}
		if (!asked.isCompleted || asked.getCompletedOrNull() != null) entries[key] = Entry(now(), asked)
		if (entries.size > MOST) entries.remove(entries.keys.first())
		return asked
	}

	/** The answer, or null after [wait]: the call goes on by itself, nobody waits for a service that hangs. */
	suspend fun <R> within(wait: Long, call: suspend () -> R): R? {
		val answer = scope.async { runCatching { call() }.getOrNull() }
		return withTimeoutOrNull(wait) { answer.await() }
	}

	/** Something was played or changed. */
	fun clear() = entries.clear()

	@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
	private fun Deferred<T?>.getCompletedOrNull() = runCatching { getCompleted() }.getOrNull()

	private companion object {
		const val SERVES_MILLIS = 20_000L
		const val MOST = 8
	}
}

/** All a title page needs before it is drawn. */
class TitleParts(val item: BaseItemDto, val episodes: List<BaseItemDto>, val next: BaseItemDto?, val hebrew: HebrewState?)

internal object Titles : Ahead<TitleParts>()

/** Which titles are grey now, asked with the press and not when the page is built. */
internal object Greyed : Ahead<Availability>()
