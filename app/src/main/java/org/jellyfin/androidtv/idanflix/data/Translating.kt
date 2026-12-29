package org.jellyfin.androidtv.idanflix.data

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A title whose Hebrew subtitles are still being made (spec 4.4b, T23). */
class Translating(private val service: ServiceClient) {
	/** null when our service cannot say: then nothing about it is shown and Play just plays. */
	suspend fun state(token: String, id: String, words: String = ""): HebrewState? =
		service.get("/hebrew/$id" + if (words.isEmpty()) "" else "?$words", token, HebrewState.serializer())

	/** Watching with English: not asked again for this film or series. */
	suspend fun english(token: String, id: String) {
		choose(token, id, "english")
	}

	/** One message when the Hebrew is ready. */
	suspend fun tell(token: String, id: String): Reply {
		val answer = choose(token, id, "tell") ?: return Reply(CANNOT)
		if (answer.ok) {
			val text = service.decode(answer.text, Told.serializer())?.text
			return Reply(text ?: say("תישלח הודעה כשהעברית מוכנה", "You'll get a message when the Hebrew is ready"), done = true)
		}
		return when (service.refusal(answer)) {
			"whose" -> Reply("", whose = true)
			"not_translating" -> Reply(say("התרגום כבר לא בהכנה", "The translation is no longer in progress"))
			else -> Reply(CANNOT)
		}
	}

	private suspend fun choose(token: String, id: String, choice: String) =
		service.call("POST", "/hebrew/$id", token, buildJsonObject { put("choice", choice) }.toString())

	private companion object {
		val CANNOT get() = say("אי אפשר לרשום את זה כרגע", "Can't save that right now")
	}
}
