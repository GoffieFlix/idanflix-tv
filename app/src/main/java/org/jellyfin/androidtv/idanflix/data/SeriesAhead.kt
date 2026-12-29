package org.jellyfin.androidtv.idanflix.data

import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private const val FAR_DAYS = 300

/** After it airs, an episode still has to be downloaded and translated: it is promised this many days later. */
const val READY_DAYS = 2L

/** "צפוי ב-9 בינואר" for an episode that airs on the 7th; a day that is most of a year away says its year too. */
fun expected(airs: LocalDate, today: LocalDate = LocalDate.now()): String {
	val day = airs.plusDays(READY_DAYS)
	if (!day.isAfter(today)) return say("צפוי היום", "Expected today")
	val year = if (ChronoUnit.DAYS.between(today, day) > FAR_DAYS) " ${day.year}" else ""
	return say("צפוי ב-${day.dayOfMonth} ב${month(day)}", "Expected ${month(day)} ${day.dayOfMonth}") + year
}

/** The same for the day in an answer of the service; null: it has none. */
fun expected(date: String?): String? = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { expected(it) }

/** Of the episodes that are not here, those still to be expected, each once, in order. */
fun ahead(missing: List<BaseItemDto>, held: List<BaseItemDto>, today: LocalDate = LocalDate.now()): List<BaseItemDto> {
	val here = held.mapTo(mutableSetOf()) { it.parentIndexNumber to it.indexNumber }
	return missing
		.filter { (it.parentIndexNumber ?: 0) > 0 && it.indexNumber != null }
		.filter { it.premiereDate?.toLocalDate()?.isBefore(today.minusDays(READY_DAYS)) == false }
		.filter { (it.parentIndexNumber to it.indexNumber) !in here }
		.distinctBy { it.parentIndexNumber to it.indexNumber }
		.sortedWith(compareBy({ it.parentIndexNumber }, { it.indexNumber }))
}

/** Whether a series is over, in the middle of a season, or has another one coming; null: nobody told us. */
fun standing(series: BaseItemDto, held: List<BaseItemDto>, ahead: List<BaseItemDto>, airs: Airs? = null): String? {
	if (series.type != BaseItemKind.SERIES) return null
	val last = held.maxOfOrNull { it.parentIndexNumber ?: 0 } ?: 0
	// Jellyfin lists no future episodes of a series that is seasons behind here; the service still knows the next one
	val (next, episode) = ahead.firstOrNull()?.let { it.parentIndexNumber to it.indexNumber }
		?: airs?.takeIf { it.state == "coming" }.let { it?.season to it?.episode }
	return when {
		// a date in the calendar is newer than the word "ended"
		next != null && next > last && (episode ?: 1) <= 1 -> say("עונה $next בדרך", "Season $next is coming")
		next != null -> say("עונה $next משודרת כעת", "Season $next is airing now")
		series.status == "Ended" -> say("הסדרה הסתיימה", "The series has ended")
		// running, with no date: another season is likely, not promised
		series.status == "Continuing" -> say("הסדרה ממשיכה", "The series continues")
		else -> null
	}
}
