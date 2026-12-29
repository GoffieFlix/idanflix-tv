package org.jellyfin.androidtv.idanflix.data


// ponytail: the address line has a length; older rounds may come back after six
private const val GAME_SKIP = 60
/** What to tell, and what the server made of it. [whose]: a shared profile has to say who is asking. */
class Reply(val said: String, val done: Boolean = false, val whose: Boolean = false)

/** The small questions to our service that have no page of their own. The token says who asks. */
class Extras(private val service: ServiceClient) {
	/** Null when there is nothing to say. The server offers it once per return to the series. */
	suspend fun where(token: String, series: String): Where? {
		val answer = service.call("POST", "/where/$series", token, question = true)
		if (answer?.ok != true) return null
		return service.decode(answer.text, Where.serializer())?.takeIf { it.show && it.lines.isNotEmpty() && it.previous != null }
	}

	/** The titles for "what shall we watch together"; [skip] were offered before. null: the service cannot say. */
	suspend fun game(token: String, series: Boolean, minutes: Int?, skip: List<String>): GameTitles? {
		val query = listOfNotNull(
			minutes?.let { "minutes=$it" },
			skip.takeLast(GAME_SKIP).takeIf { it.isNotEmpty() }?.joinToString(",", "skip="),
		).joinToString("&")
		val path = "/game/" + (if (series) "series" else "movies") + if (query.isEmpty()) "" else "?$query"
		return service.get(path, token, GameTitles.serializer())
	}

	/** One WhatsApp message when the extra library is back (spec 5.6). */
	suspend fun tellMe(token: String): Reply {
		val answer = service.call("POST", "/tell-me", token)
		return when {
			answer?.ok == true -> Reply(say("נעדכן אותך בוואטסאפ כשיחזור", "We'll message you on WhatsApp when it's back"), done = true)
			answer?.status == 409 -> Reply(say("בשם מי?", "In whose name?"), whose = true)
			else -> Reply(say("לא הצלחנו. נסו שוב מאוחר יותר", "That didn't work. Try again later"))
		}
	}
}
