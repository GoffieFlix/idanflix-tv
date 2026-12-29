package org.jellyfin.androidtv.idanflix.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.UUID

private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
private const val WAIT_MILLIS = 30 * DAY_MILLIS
private const val WAITING_MOST = 20

/**
 * Problem reports (spec 6). One that finds no service waits on the TV and goes later, in the name of the person who
 * made it (spec 3).
 *
 * ponytail: sent when the home page loads, no background job; a TV that is not opened for a month drops them.
 */
class Reports(
	private val service: ServiceClient,
	private val file: File,
	private val token: (UUID) -> String?,
	private val now: () -> Long = System::currentTimeMillis,
) {
	@Serializable
	private data class Waiting(
		val user: String,
		val item: String,
		/** Empty for the general subtitle report. */
		val reason: String,
		val at: Long,
		/** From the player's subtitle panel: another door of the server. */
		val subtitle: Boolean = false,
		val position: Long? = null,
		val said: Map<String, String> = emptyMap(),
	)

	private enum class Sent { YES, LATER, NEVER }

	private val lock = Mutex()

	/** What to tell the person. Leaving the page meanwhile does not lose the report. */
	suspend fun report(
		user: UUID?,
		item: String,
		reason: String,
		subtitle: Boolean = false,
		position: Long? = null,
		said: Map<String, String> = emptyMap(),
	): String = withContext(NonCancellable) {
		if (user == null) return@withContext FAILED
		val report = Waiting(user.toString(), item, reason, now(), subtitle, position, said)
		val answer = post(report)
		when {
			answer?.ok == true -> SENT
			// no service now or at all, or too many this hour: it keeps
			answer == null || answer.status >= 500 || answer.status == 429 || service.off -> {
				val kept = lock.withLock {
					write(waiting().filterNot { it.same(report) } + report)
				}
				when {
					!kept -> FAILED
					service.off -> say(
						"הדיווח נשמר בטלוויזיה, ויישלח כשהשירות שלנו יחזור",
						"The report is saved on this TV and will be sent when our service is back",
					)
					else -> say(
						"אין חיבור כרגע. הדיווח נשמר ויישלח לבד",
						"No connection right now. The report is saved and will be sent automatically",
					)
				}
			}
			// refused: nothing is promised
			else -> FAILED
		}
	}

	private fun Waiting.same(other: Waiting) =
		user == other.user && item == other.item && reason == other.reason && subtitle == other.subtitle

	/** What a signed-in TV says about itself (POST /tv): the box, the app's version, and its last crash. */
	suspend fun tv(token: String, device: String, model: String, version: String, error: String?): Boolean {
		fun line(text: String, most: Int) = text.replace(Regex("\\s+"), " ").trim().take(most)
		val body = buildJsonObject {
			put("device", device)
			put("model", line(model, 60))
			put("version", line(version, 40))
			if (error != null) put("error", line(error, 200))
		}
		return service.call("POST", "/tv", token, body.toString())?.ok == true
	}

	suspend fun sendWaiting() = lock.withLock {
		var left = waiting()
		for (report in left) {
			// sent and crossed off go together: a page that closes in between would send it again
			val sent = withContext(NonCancellable) {
				send(report).also {
					if (it == Sent.YES) {
						left = left - report
						write(left)
					}
				}
			}
			if (sent == Sent.LATER) break
		}
	}

	/** NEVER: not for now (signed out, service off, too many from this person); the others still get their turn. */
	private suspend fun send(report: Waiting): Sent {
		if (now() - report.at > WAIT_MILLIS) return Sent.YES
		val answer = post(report, waited = true) ?: return Sent.LATER
		return when {
			// taken, or a "no" that will not change
			answer.ok || answer.status == 400 || answer.status == 403 || answer.status == 422 -> Sent.YES
			answer.status >= 500 -> Sent.LATER
			else -> Sent.NEVER
		}
	}

	private suspend fun post(report: Waiting, waited: Boolean = false): ServiceClient.Answer? {
		val token = token(UUID.fromString(report.user)) ?: return ServiceClient.Answer(401, ByteArray(0))
		val body = buildJsonObject {
			put("item_id", report.item)
			report.position?.let { put("position_ms", it) }
			if (report.subtitle) {
				if (report.reason.isNotEmpty()) put("why", report.reason)
			} else {
				put("reason", report.reason)
				report.said.forEach { (name, value) -> put(name, value) }
				if (waited) put("at", Instant.ofEpochMilli(report.at).toString())
			}
		}
		return if (report.subtitle) service.call("POST", "/api/subtitle-report", token, body.toString(), area = "/idanflix")
		else service.call("POST", "/report", token, body.toString())
	}

	private suspend fun waiting(): List<Waiting> = withContext(Dispatchers.IO) {
		try {
			if (!file.isFile) emptyList() else service.decode(file.readText(), ListSerializer(Waiting.serializer())).orEmpty()
		} catch (error: IOException) {
			Timber.w("Reports not read: %s", error.javaClass.simpleName)
			emptyList()
		}
	}

	/** Beside the old file and then over it: a full disk leaves what was kept before. False: not kept. */
	private suspend fun write(reports: List<Waiting>): Boolean = withContext(Dispatchers.IO) {
		try {
			file.parentFile?.mkdirs()
			val next = File(file.path + ".new")
			next.writeText(ServiceJson.encodeToString(ListSerializer(Waiting.serializer()), reports.takeLast(WAITING_MOST)))
			next.renameTo(file) || file.delete() && next.renameTo(file)
		} catch (error: IOException) {
			Timber.w("Report not kept: %s", error.javaClass.simpleName)
			false
		}
	}

	companion object {
		val SENT get() = say("הדיווח נשלח. תודה", "Report sent. Thank you")
		val FAILED get() = say("לא הצלחנו. נסו שוב מאוחר יותר", "That didn't work. Try again later")
	}
}
