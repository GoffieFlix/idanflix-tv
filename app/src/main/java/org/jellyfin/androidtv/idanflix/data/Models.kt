package org.jellyfin.androidtv.idanflix.data

import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Answers of our service under /idanflix/api/app. Unknown fields are ignored: the server may be newer than the TV. */
val ServiceJson = Json {
	ignoreUnknownKeys = true
	coerceInputValues = true
}

@Serializable
data class Art(val primary: String? = null, val backdrop: String? = null)

@Serializable
data class Card(
	val id: String? = null,
	val key: String = "",
	val type: String = "movie",
	val name: String = "",
	val year: Int? = null,
	val image: Art = Art(),
	@SerialName("series_id") val seriesId: String? = null,
	val line: String? = null,
	val note: String? = null,
	val progress: Float? = null,
	val next: Boolean = false,
	val unavailable: Boolean = false,
	/** Position in ticks on the copy that plays instead (extra library off). */
	val start: Long? = null,
	/** The version of the same title that plays instead (extra library off). */
	val source: String? = null,
	val overview: String? = null,
	val genres: List<String> = emptyList(),
	val hebrew: String? = null,
	/** An episode waited for: coming, on_the_way, no_date. */
	val state: String? = null,
	/** Leaving soon: days left, whether this person kept it, and the question at the end of a keep. */
	val days: Int? = null,
	val kept: Boolean = false,
	val question: String? = null,
	@SerialName("owner_decides") val ownerDecides: Boolean = false,
	/** A Hebrew sound track on a title of another language. */
	val dubbed: Boolean = false,
	/** Words for the poster while translating. */
	val label: String? = null,
	/** Pictures on our service, and the day of an episode that is waited for. */
	val poster: String? = null,
	val backdrop: String? = null,
	val date: String? = null,
	/** For the picking game: a film's or an episode's length, and how much of a series there is. */
	val minutes: Int? = null,
	val seasons: Int? = null,
	val episodes: Int? = null,
) {
	val isSeries get() = type == "series"
	val isEpisode get() = type == "episode"

	/** The film or series this card belongs to: pictures and the title page are its. */
	val titleId get() = seriesId ?: id
}

// the lines of the server, in either language
private val AIRS = Regex(", (?:משודר|airs) ") // hebrew
private val ON_THE_WAY = Regex(", (?:בדרך|on the way)$") // hebrew

/** What is under a card: the day an episode airs is already on its picture (mockup 68). */
val Card.under get() = when (state) {
	"coming" -> line?.split(AIRS)?.first()
	"on_the_way" -> line?.replace(ON_THE_WAY, "")
	else -> line
}

private val MONTHS = listOf(
	"ינואר", "פברואר", "מרץ", "אפריל", "מאי", "יוני", "יולי", "אוגוסט", "ספטמבר", "אוקטובר", "נובמבר", "דצמבר", // hebrew
)
private const val NEAR_DAYS = 60

internal fun month(day: LocalDate) = say(MONTHS[day.monthValue - 1], day.month.getDisplayName(TextStyle.FULL, Locale.US))
private fun weekday(day: LocalDate) = say(DAYS[day.dayOfWeek.value - 1], day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US))

/** "8 בינואר" for a day that is near, the month for a far one, nothing for a day that came. */
fun comingOn(date: String?, today: LocalDate = LocalDate.now()): String? {
	val day = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.takeIf { it.isAfter(today) } ?: return null
	val name = month(day)
	if (ChronoUnit.DAYS.between(today, day) > NEAR_DAYS) return name
	return say("${day.dayOfMonth} ב$name", "$name ${day.dayOfMonth}")
}

private val DAYS = listOf("שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת", "ראשון") // hebrew
private const val WEEK = 7L

/** The small words on a picture: what is leaving, what is coming. */
fun Card.badge(): String? = when {
	question != null -> say("עדיין רוצים?", "Still want it?")
	kept -> line?.removePrefix("נשאר ")?.removePrefix("Stays ")?.replaceFirstChar(Char::uppercaseChar) // hebrew
	days != null -> when (days) {
		0 -> say("היום", "Today")
		1 -> say("עוד יום", "1 day left")
		else -> say("עוד $days ימים", "$days days left")
	}
	state == "coming" -> expected(date) ?: line?.split(AIRS)?.getOrNull(1)?.ifEmpty { null }
		?.let { if (it == "היום" || it == "today") say("משודר היום", "Airs today") else it.removePrefix("ב") } // hebrew
		?: say("משודר", "Airing")
	state == "on_the_way" -> say("בדרך", "On the way")
	label != null -> label
	dubbed -> say("מדובב", "Hebrew dub")
	else -> null
}

@Serializable
data class LeavingList(
	val items: List<Card> = emptyList(),
	val kept: List<Card> = emptyList(),
	@SerialName("kept_title") private val sentTitle: String? = null,
	@SerialName("can_keep") val canKeep: Boolean = false,
) {
	/** Films and series have their own part each. */
	fun of(series: Boolean) = copy(items = items.filter { it.isSeries == series }, kept = kept.filter { it.isSeries == series })

	val keptTitle get() = sentTitle ?: say("נשמרו לבקשתך", "Kept at your request")

	val isEmpty get() = items.isEmpty() && kept.isEmpty()
}

val TRANSLATING get() = say("מתרגם כעת, עברית בזמן הקרוב", "Translating now, Hebrew coming soon")

@Serializable
data class Airs(
	val line: String = "", val state: String? = null, val date: String? = null, val season: Int? = null, val episode: Int? = null,
) {
	/** The day it is expected here; the server's own line has the day it airs. */
	val here get() = expected(date).takeIf { state == "coming" && season != null && episode != null }
		?.let { say("עונה $season, פרק $episode, $it", "Season $season, episode $episode, ${it.replaceFirstChar(Char::lowercaseChar)}") } ?: line
}

@Serializable
data class TitleWords(val name: String? = null, val overview: String? = null, val genres: List<String>? = null)

/** How the Hebrew of one title stands (GET /hebrew/{id}). */
@Serializable
data class HebrewState(
	/** ready, translating or none. */
	val hebrew: String = "none",
	/** What Play would start. */
	val play: String? = null,
	/** Play first asks: English now, or a message when the Hebrew is ready. */
	val ask: Boolean = false,
	val dubbed: Boolean = false,
	/** The episode a series waits for. */
	val airs: Airs? = null,
	val episodes: Map<String, String> = emptyMap(),
	/** The words of the title page in the person's language; what is missing comes from Jellyfin. */
	val title: TitleWords? = null,
) {
	val translating get() = hebrew == "translating"
}

@Serializable
data class Told(val text: String? = null)

/** Somebody who plays in a title. */
data class Actor(val id: String, val name: String, val part: String, val picture: String?)

@Serializable
data class Note(val id: Int, val text: String)

@Serializable
data class Row(
	/** The row under a title comes without one. */
	val id: String = "",
	val title: String,
	val style: String = "poster",
	val items: List<Card> = emptyList(),
)

@Serializable
data class Home(
	val hero: Card? = null,
	val rows: List<Row> = emptyList(),
	/** The owner's words: a banner stays until its date, a message until "ראיתי" (spec 8). */
	val banners: List<Note> = emptyList(),
	val messages: List<Note> = emptyList(),
	/** What the owner turned off, for everybody, a person, a TV or a model. */
	val switches: Map<String, Boolean> = emptyMap(),
	/** The newest version of this app that can be installed, by its number. */
	@SerialName("app_version") val appVersion: Int? = null,
) {
	/** Rows this version knows how to draw; the rest are skipped (spec 10, "unknown row"), as is a row sent twice. */
	fun drawable(): Home = copy(
		rows = rows.map { row -> row.copy(items = row.items.filter { it.titleId != null }) }
			.filter { it.style in KNOWN_STYLES && it.items.isNotEmpty() }.distinctBy { it.id },
	)

	companion object {
		private val KNOWN_STYLES = setOf("wide", "poster")
	}
}

@Serializable
data class Genre(val id: String, val name: String)

@Serializable
data class Collection(val id: String, val title: String, val items: List<Card> = emptyList())

@Serializable
data class Browse(
	val genres: List<Genre> = emptyList(),
	val collections: List<Collection> = emptyList(),
	val rows: List<Row> = emptyList(),
	val all: List<Card> = emptyList(),
)

@Serializable
data class GenreRows(val rows: List<Row> = emptyList())

@Serializable
data class SearchResult(
	val library: List<Card> = emptyList(),
)

@Serializable
data class Refusal(val code: String = "")

@Serializable
data class LikeThis(val row: Row? = null)

@Serializable
data class SharedCard(@SerialName("user_id") val userId: String, val name: String = "")

@Serializable
data class Together(val cards: List<SharedCard> = emptyList())

@Serializable
data class MePart(val id: Int? = null, val name: String = "", val picture: String? = null)

@Serializable
data class Me(
	val name: String = "",
	val shared: Boolean = false,
	val pin: Boolean = false,
	/** The server's mark on a child's profile. This version has none, and never opens one. */
	val child: Boolean = false,
	val picture: String? = null,
	val members: List<MePart> = emptyList(),
	@SerialName("member_id") val memberId: Int? = null,
)

@Serializable
data class Pictures(val themes: Map<String, List<String>>)

/** A switch of the owner: what the server says, else open. */
fun switchedOn(switches: Map<String, Boolean>, feature: String): Boolean = switches[feature] ?: true
