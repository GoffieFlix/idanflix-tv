package org.jellyfin.androidtv.idanflix.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RecapLabel(val he: String = "", val en: String = "")

/** A video recap of what came before a season, or before a sequel (season 0). Spec 4.4c. */
@Serializable
data class SeasonRecap(
	val id: Long,
	val season: Int = 0,
	val label: RecapLabel = RecapLabel(),
	@SerialName("duration_s") val seconds: Int = 0,
	/** This profile was not asked about it yet. */
	val ask: Boolean = false,
) {
	val minutes get() = ((seconds + 30) / 60).coerceAtLeast(1)
}

@Serializable
private data class RecapList(val recaps: List<SeasonRecap> = emptyList())

/** docs/server-needs.md: the server has the recaps but no address for the app yet, so for now there are none. */
class SeasonRecaps(private val service: ServiceClient) {
	suspend fun of(token: String, title: String): List<SeasonRecap> =
		service.get("/recap/$title", token, RecapList.serializer())?.recaps.orEmpty()

	suspend fun asked(token: String, id: Long) {
		service.call("POST", "/recap/$id/asked", token)
	}

	suspend fun wrong(token: String, id: Long): Boolean = service.call("POST", "/recap/$id/wrong", token)?.ok == true

	// built here from the number: the token goes to our own server only
	fun video(id: Long) = service.url("/recap/$id/video.mp4")
	fun subtitles(id: Long, english: Boolean) = service.url("/recap/$id/${if (english) "en" else "he"}.srt")
}

/** Episode 1 of season 2 or later, not started yet. */
fun startsSeason(season: Int?, episode: Int?, position: Long?, played: Boolean?) =
	episode == 1 && (season ?: 0) >= 2 && (position ?: 0) == 0L && played != true

/** Which recap "התקציר לא מתאים" is about: the one just watched, else the coming [season]'s, else the last. */
fun wrongRecap(recaps: List<SeasonRecap>, watched: Long?, season: Int?): Long? =
	watched ?: (recaps.firstOrNull { it.season == season } ?: recaps.lastOrNull())?.id
