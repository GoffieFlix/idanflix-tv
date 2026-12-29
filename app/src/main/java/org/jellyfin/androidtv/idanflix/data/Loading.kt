package org.jellyfin.androidtv.idanflix.data

import kotlinx.serialization.Serializable

/** What cannot play while the extra library is off (GET /availability). */
@Serializable
data class Availability(val available: Boolean = true, val unavailable: List<String> = emptyList())

/** A film the player gave up on, for the page that comes back to say so. */
class Failed(val id: String, val name: String)

/**
 * Spec 5.6: no endless loading. Three tries, about 25 seconds together. A film the server still converts is not
 * started again, which would only begin the work anew: it gets [PATIENT_MILLIS] without a sign of life.
 */
class Tries {
	/** ASK: a good moment to ask whether the film's library is there at all. */
	enum class Step { FINE, SLOW, RETRY, ASK, GIVE_UP }

	private var first: Long? = null
	private var since = 0L
	private var seen: Any? = null
	private var shown = false
	private var asked = false

	/** 1, 2 or 3. */
	var current = 1
		private set

	/**
	 * [waiting]: the person wants the picture to move and it does not. [patient]: the server is preparing the film.
	 * [sign]: when it changes, something is loading or was started again, and the count of this try begins anew.
	 */
	fun tick(now: Long, waiting: Boolean, patient: Boolean = false, sign: Any? = null): Step {
		if (!waiting) {
			first = null
			current = 1
			shown = false
			asked = false
			return Step.FINE
		}
		if (first == null || sign != seen) since = now
		seen = sign
		val start = first ?: now.also { first = it }
		val still = now - since
		val step = when {
			now - start >= LONGEST_MILLIS -> Step.GIVE_UP
			patient && still >= PATIENT_MILLIS -> Step.GIVE_UP
			patient && still >= EACH_MILLIS * LAST && !asked -> Step.ASK.also { asked = true }
			!patient && still >= EACH_MILLIS && current == LAST -> Step.GIVE_UP
			!patient && still >= EACH_MILLIS -> Step.RETRY.also {
				current++
				since = now
			}
			shown || still >= EACH_MILLIS -> Step.SLOW
			else -> Step.FINE
		}
		if (step != Step.FINE) shown = true
		return step
	}

	private companion object {
		const val EACH_MILLIS = 8_334L
		const val LAST = 3
		const val PATIENT_MILLIS = 90_000L
		const val LONGEST_MILLIS = 300_000L
	}
}
