package org.jellyfin.androidtv.idanflix.data

import java.util.UUID

/** Spec 4.1: "who is watching" after 4 hours without use, when there is a choice or a code to ask. */
object Gate {
	const val IDLE_MILLIS = 4 * 60 * 60 * 1000L

	/** A profile with a code opens by itself only for [viewer], who was let in last. */
	fun askAtStart(profiles: List<Profile>, last: UUID, lastUsed: Long, now: Long, viewer: String?): Boolean {
		val pin = profiles.any { it.id == last && it.hasPin }
		return pin && viewer != last.toString() ||
			askWhoIsWatching(profiles.size, pin, lastUsed, now)
	}

	/** Back in an app that was left running. */
	fun askOnReturn(profiles: List<Profile>, current: UUID?, lastUsed: Long, now: Long): Boolean =
		askWhoIsWatching(profiles.size, profiles.any { it.id == current && it.hasPin }, lastUsed, now)

	fun askWhoIsWatching(profiles: Int, hasPin: Boolean, lastUsed: Long, now: Long): Boolean =
		(profiles > 1 || hasPin) && (now - lastUsed >= IDLE_MILLIS || now < lastUsed)
}
