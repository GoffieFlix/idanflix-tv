package org.jellyfin.androidtv.idanflix.data

import kotlinx.serialization.Serializable
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** "Where were we" (POST /where/{series}, spec 4.13). */
@Serializable
data class Where(val show: Boolean = false, val lines: List<String> = emptyList(), val previous: Previous? = null, val next: Card? = null)

/** The last episode watched to its end. */
@Serializable
data class Previous(val id: String, val seconds: Long = 0)

private const val END_SECONDS = 180L
private const val TICKS_PER_SECOND = 10_000_000L

/** Where the last three minutes of an episode of [seconds] begin, in the player's ticks. */
fun endOf(seconds: Long): Long = (seconds - END_SECONDS).coerceAtLeast(0) * TICKS_PER_SECOND

fun weeksAway(last: LocalDateTime?, now: LocalDateTime = LocalDateTime.now()): Int? =
	last?.let { ChronoUnit.WEEKS.between(it, now).toInt() }?.takeIf { it >= 2 }
