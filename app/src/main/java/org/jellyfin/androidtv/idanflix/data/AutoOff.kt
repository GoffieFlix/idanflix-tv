package org.jellyfin.androidtv.idanflix.data

private const val MINUTE = 60_000L
private const val WARN_MILLIS = 5 * MINUTE
private const val GONE_MILLIS = MINUTE
const val EXTEND_MINUTES = 30

/**
 * Spec 4.1b, "כיבוי אוטומטי": a grown person's own timer in the player. It stops the film, not the TV.
 * Times are the TV's time since start, in milliseconds.
 */
class AutoOff {
	enum class Tick { NONE, WARN, STOP }

	private var at: Long? = null
	private var item: String? = null
	private var warned = false
	private var finished = false
	private var gone: Long? = null

	val on get() = at != null || item != null

	fun inMinutes(now: Long, minutes: Int) {
		off()
		at = now + minutes * MINUTE
	}

	/** At the end of what plays now. */
	fun endOf(playing: String) {
		off()
		item = playing
	}

	fun off() {
		at = null
		item = null
		warned = false
		finished = false
		gone = null
	}

	/** The app was away and is on the screen again: what passed meanwhile must not stop what somebody starts now. */
	fun back(now: Long) {
		if (finished || at?.let { it <= now } == true) off()
	}

	fun extend(now: Long) {
		at = maxOf(at ?: now, now) + EXTEND_MINUTES * MINUTE
		warned = false
	}

	/** The player finished a film or episode. True: it was to be the last, and nothing else may start. */
	fun ended(): Boolean {
		if (item == null) return false
		item = null
		finished = true
		return true
	}

	/** [playing] is the item on the screen, null with no player. */
	fun tick(now: Long, playing: String?): Tick {
		if (finished) {
			off()
			return Tick.STOP
		}
		val time = at
		if (time != null) {
			if (now >= time) {
				if (playing != null) {
					off()
					return Tick.STOP
				}
				// between two episodes the next one is about to start; longer than that nothing is playing
				if (now - time >= GONE_MILLIS) off()
				return Tick.NONE
			}
			if (playing != null && !warned && time - now <= WARN_MILLIS) {
				warned = true
				return Tick.WARN
			}
		}
		val last = item ?: return Tick.NONE
		if (playing == null) {
			// between two episodes there is a moment with no player; longer than that the person left
			val since = gone ?: now.also { gone = it }
			if (now - since >= GONE_MILLIS) off()
			return Tick.NONE
		}
		gone = null
		if (playing == last) return Tick.NONE
		// the end of the film comes through ended(): this one a person chose, and nobody asked to stop it
		off()
		return Tick.NONE
	}
}
