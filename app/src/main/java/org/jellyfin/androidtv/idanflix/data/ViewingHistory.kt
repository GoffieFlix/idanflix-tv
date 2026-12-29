package org.jellyfin.androidtv.idanflix.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class HistoryState(val state: String = "")

/** NOTED: written down by a server that cannot do more yet; nobody is told, so the app does not say it is being handled. */
enum class HistoryRequest { NONE, NOTED, ASKED, REFUSED }

/**
 * A person asks to have their own viewing history deleted; it happens after the owner's yes. The counts stay, without a name.
 * A server without this part (404) keeps the same request in its list of wishes, for the day the part is there.
 */
class ViewingHistory(private val service: ServiceClient) {
	/** Who asked through a wish, until the app closes: that server cannot say it. */
	private val wished = mutableSetOf<String>()

	/** What came of asking; after a refusal one may ask again. null: it cannot be asked now, or not by this profile. */
	suspend fun request(token: String): HistoryRequest? {
		val answer = service.call("GET", "/me/history", token) ?: return null
		if (answer.status == NOT_THERE) return if (token in wished) HistoryRequest.NOTED else HistoryRequest.NONE
		if (!answer.ok) return null
		return when (service.decode(answer.text, HistoryState.serializer())?.state) {
			"none" -> HistoryRequest.NONE
			"asked" -> HistoryRequest.ASKED
			"refused" -> HistoryRequest.REFUSED
			else -> null
		}
	}

	/** What the request became; null: it did not get through. */
	suspend fun ask(token: String): HistoryRequest? {
		val answer = service.call("POST", "/me/history/delete", token) ?: return null
		if (answer.status != NOT_THERE) return HistoryRequest.ASKED.takeIf { answer.ok }
		if (service.call("POST", "/wish", token, buildJsonObject { put("text", WISH) }.toString())?.ok != true) return null
		wished += token
		return HistoryRequest.NOTED
	}

	private companion object {
		const val NOT_THERE = 404
		const val WISH = "בקשה למחוק את היסטוריית הצפייה שלי" // hebrew
	}
}
