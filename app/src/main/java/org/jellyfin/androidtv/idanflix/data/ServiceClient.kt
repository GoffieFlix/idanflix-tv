package org.jellyfin.androidtv.idanflix.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import org.jellyfin.androidtv.BuildConfig
import timber.log.Timber
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Our own service next to Jellyfin (docs/phase6/APP-LAYOUT.md). Every call carries the person's own Jellyfin token.
 * [serverAddress] is the signed-in server: the service shares its address unless `idanflix.service` says otherwise.
 */
class ServiceClient(private val serverAddress: () -> String?) {
	class Answer(val status: Int, val body: ByteArray) {
		val ok get() = status in 200..299
		val text get() = body.decodeToString()
	}

	private val base: String?
		get() = (BuildConfig.IDANFLIX_SERVICE.ifBlank { null } ?: serverAddress())?.trimEnd('/')

	fun url(path: String, area: String = SERVICE): String? = base?.let { "$it$area$path" }

	/**
	 * A picture address from an answer, always on the server this TV is signed in to, else null: no other server is
	 * asked, or given the token. Behind the gateway the service may name itself by another scheme or port.
	 */
	fun own(address: String?): String? = address?.let(OWN::matchEntire)?.let { url(it.groupValues[1]) }

	/** After a call that got no answer, questions are not asked for a while: every screen would wait for each of them. */
	@Volatile
	private var silentSince: Long? = null

	/**
	 * The server says that our part is not there (404 on what every version of it has). What cannot work without it is
	 * then not offered. Silence or an error is not that: it can pass at any moment.
	 */
	var off by mutableStateOf(false)
		private set

	/** The last try failed on the TV's own date. */
	@Volatile
	var clockBehind = false
		private set

	/** Asks once, when a screen is about to say that nothing answers. */
	suspend fun checkClock(): Boolean {
		if (!clockBehind) call("GET", "/about", "", question = false)
		return clockBehind
	}

	/**
	 * null: the service cannot be reached. [question]: it may go unasked while the service is silent. A question that
	 * came too soon after many others (429) is asked again in a moment; the screen meanwhile stays as it is.
	 * [patience]: how long the answer may take.
	 */
	suspend fun call(
		method: String, path: String, token: String, json: String? = null, question: Boolean = method == "GET",
		area: String = SERVICE, patience: Int = READ_TIMEOUT,
	): Answer? {
		var answer = once(method, path, token, json, question, area, patience)
		var tries = 0
		while (answer?.status == TOO_MANY && method == "GET" && tries++ < TRIES) {
			delay(BUSY_MILLIS)
			answer = once(method, path, token, json, question, area, patience)
		}
		return answer
	}

	private suspend fun once(
		method: String, path: String, token: String, json: String?, question: Boolean, area: String, patience: Int,
	): Answer? = withContext(Dispatchers.IO) {
		val address = url(path, area) ?: return@withContext null
		if (question && silentSince?.let { System.nanoTime() - it < SILENT_NANOS } == true) return@withContext null
		try {
			val connection = URL(address).openConnection() as HttpURLConnection
			try {
				connection.requestMethod = method
				connection.connectTimeout = CONNECT_TIMEOUT
				connection.readTimeout = patience
				// never follow a redirect with the token in the header
				connection.instanceFollowRedirects = false
				connection.setRequestProperty("Authorization", authorization(token))
				if (json != null) {
					connection.doOutput = true
					connection.setRequestProperty("Content-Type", "application/json")
					connection.outputStream.use { it.write(json.encodeToByteArray()) }
				}
				val status = connection.responseCode
				val stream = if (status in 200..299) connection.inputStream else connection.errorStream
				silentSince = null
				clockBehind = false
				if (status in 200..299) off = false
				else if (status == HTTP_NOT_FOUND && (path == "/me" || path.startsWith("/home?"))) off = true
				Answer(status, stream?.use { it.readBytes() } ?: ByteArray(0))
			} finally {
				connection.disconnect()
			}
		} catch (error: IOException) {
			Timber.i("Service not reachable: %s", error.javaClass.simpleName)
			silentSince = System.nanoTime()
			clockBehind = clockBehind(error)
			null
		}
	}

	suspend fun <T> get(path: String, token: String, type: DeserializationStrategy<T>): T? {
		val answer = call("GET", path, token) ?: return null
		if (!answer.ok) return null
		return decode(answer.text, type)
	}

	/** The server's word for a "no", e.g. whose, too_late. */
	fun refusal(answer: Answer): String? = decode(answer.text, Refusal.serializer())?.code

	fun <T> decode(text: String, type: DeserializationStrategy<T>): T? =
		runCatching { ServiceJson.decodeFromString(type, text) }
			.onFailure { Timber.w("Unreadable answer: %s", it.javaClass.simpleName) }
			.getOrNull()

	companion object {
		private const val SERVICE = "/idanflix/api/app"
		private val OWN = Regex("(?:https?://[^/]+)?$SERVICE(/.+)")
		private const val HTTP_NOT_FOUND = 404
		private const val TOO_MANY = 429
		private const val TRIES = 2
		private const val BUSY_MILLIS = 3_000L
		private const val CONNECT_TIMEOUT = 3_000
		private const val READ_TIMEOUT = 8_000
		private const val SILENT_NANOS = 30_000_000_000L

		fun authorization(token: String) = "MediaBrowser Token=\"$token\""
	}
}
