package org.jellyfin.androidtv.idanflix.data

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val KEPT get() = say("נשמר ל-30 ימים נוספים", "Kept for 30 more days")

/** "לשמור" on what is leaving soon, its undo, and the answer to the question (spec 4.11). */
class Leaving(private val service: ServiceClient) {
	suspend fun keep(token: String, id: String): Reply =
		reply(service.call("POST", "/leaving/$id/keep", token), KEPT, say("אי אפשר לשמור כרגע", "Can't keep it right now"))

	suspend fun undo(token: String, id: String): Reply =
		reply(service.call("DELETE", "/leaving/$id/keep", token), say("בוטל", "Undone"), say("אי אפשר לבטל כרגע", "Can't undo right now"))

	suspend fun answer(token: String, id: String, yes: Boolean): Reply = reply(
		service.call("POST", "/leaving/$id/answer", token, buildJsonObject { put("yes", yes) }.toString()),
		if (yes) KEPT else say("בסדר, זה יוסר בקרוב", "OK, it will be removed soon"),
		say("אי אפשר לענות כרגע", "Can't answer right now"),
	)

	private fun reply(answer: ServiceClient.Answer?, done: String, cannot: String): Reply {
		if (answer == null) return Reply(cannot)
		if (answer.ok) return Reply(done, done = true)
		return when (service.refusal(answer)) {
			"whose" -> Reply("", whose = true)
			"owner_decides" -> Reply(say("זה כבר אצל מנהל השירות, ממתין להחלטה", "The service is already deciding on this one"))
			"too_late" -> Reply(say("כבר מאוחר לבטל", "It's too late to undo"))
			"not_asked" -> Reply(say("כבר ענו על זה", "This was already answered"))
			else -> Reply(cannot)
		}
	}
}
