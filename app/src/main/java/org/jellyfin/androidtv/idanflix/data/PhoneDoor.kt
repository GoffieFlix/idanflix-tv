package org.jellyfin.androidtv.idanflix.data

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom

/**
 * A small page that the TV itself shows to a phone on the same network, so that the server's address is pasted there and
 * not typed with the remote. It is open only until somebody is signed in, and only for whoever scanned the code: the path
 * is a new secret each time. Nothing but the address passes here; signing in happens on the server's own page.
 */
class PhoneDoor private constructor(private val socket: ServerSocket, host: String, private val onAddress: (String) -> Unit) {
	private val secret = SecureRandom().let { random -> (1..SECRET).map { LETTERS[random.nextInt(LETTERS.length)] }.joinToString("") }
	val url = "http://$host:${socket.localPort}/$secret"

	/** Where the phone goes on to: the server's page that signs the TV in. */
	@Volatile var next: String? = null

	/** What was wrong with the address, said on the phone as on the TV. */
	@Volatile private var fault: String? = null

	fun refuse(text: String) {
		fault = text
	}

	fun close() = try {
		socket.close()
	} catch (error: IOException) {
		Timber.i(error, "The phone's page did not close")
	}

	private fun listen(scope: CoroutineScope) = scope.launch(Dispatchers.IO) {
		while (!socket.isClosed) {
			val phone = try {
				socket.accept()
			} catch (_: IOException) {
				break // closed
			}
			launch {
				try {
					phone.use(::answer)
				} catch (error: IOException) {
					Timber.i(error, "A phone went away")
				}
			}
		}
	}

	private fun answer(phone: Socket) {
		phone.soTimeout = PATIENCE
		val input = phone.getInputStream().buffered()
		val (method, path) = line(input).split(' ').let { it[0] to it.getOrElse(1) { "" } }
		var length = 0
		for (count in 0..HEADERS) {
			val header = line(input).ifEmpty { break }
			if (header.startsWith("content-length:", ignoreCase = true)) length = header.substringAfter(':').trim().toIntOrNull() ?: 0
			if (count == HEADERS) throw IOException("Too many headers")
		}
		val reply = when {
			path != "/$secret" && path != "/$secret/next" -> "404 Not Found" to ""
			method == "POST" && length in 1..LONGEST -> {
				val body = ByteArray(length)
				var read = 0
				while (read < length) read += input.read(body, read, length - read).also { if (it < 0) throw IOException("Cut off") }
				val address = address(String(body, Charsets.US_ASCII))
				if (address == null) fault = say("זו לא נראית כמו כתובת. מדביקים אותה כמו שהיא", "That doesn't look like an address. Paste it as it is")
				else {
					fault = null
					next = null
					onAddress(address)
				}
				"303 See Other" to "/$secret/next"
			}
			next != null -> "303 See Other" to next.orEmpty()
			path.endsWith("/next") && fault == null -> "200 OK" to page(waiting())
			else -> "200 OK" to page(form())
		}
		val (status, content) = reply
		val moved = status.startsWith("303")
		val bytes = if (moved) ByteArray(0) else content.toByteArray()
		val head = "HTTP/1.1 $status\r\n" + (if (moved) "Location: $content\r\n" else "") +
			"Content-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
			"Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n"
		phone.getOutputStream().apply { write(head.toByteArray()); write(bytes); flush() }
	}

	private fun line(input: InputStream): String {
		val out = StringBuilder()
		while (true) {
			val next = input.read()
			if (next < 0 || next == '\n'.code) return out.toString().trimEnd('\r')
			if (out.length >= LONGEST) throw IOException("Line too long")
			out.append(next.toChar())
		}
	}

	private fun form() = """
		<h1>${say("מחברים את הטלוויזיה", "Connect the TV")}</h1>
		<p>${say("מדביקים כאן את הכתובת מההזמנה שקיבלתם.", "Paste the address from the invitation you got.")}</p>
		${fault?.let { "<p class=no role=alert>${it.escaped()}</p>" }.orEmpty()}
		<form method=post action="/$secret"><label for=a>${say("הכתובת", "The address")}</label>
		<input id=a name=address dir=ltr required maxlength=200 autofocus autocomplete=off autocapitalize=none spellcheck=false inputmode=url>
		<button>${say("חיבור", "Connect")}</button></form>"""

	private fun waiting() = """<meta http-equiv=refresh content=2>
		<h1>${say("מתחברים", "Connecting")}</h1>
		<p>${say("עוד רגע ייפתח כאן העמוד שבו מתחברים.", "The sign-in page opens here in a moment.")}</p>"""

	private fun page(body: String) = """<!DOCTYPE html><html lang="${say("he", "en")}" dir="${say("rtl", "ltr")}"><head><meta charset=utf-8>
		<meta name=viewport content="width=device-width,initial-scale=1"><title>IDANFLIX</title><style>
		body{font:18px/1.5 system-ui,sans-serif;background:#111214;color:#f3f1ec;margin:0 auto;padding:40px 24px;max-width:440px}
		h1{font-size:30px;line-height:1.2}p{color:#c9c6bf}.no{color:#ffb4a8}label{display:block;margin-top:24px}
		input{box-sizing:border-box;width:100%;font:inherit;padding:14px;margin:8px 0 16px;border-radius:10px;border:1px solid #6d6a63;background:#24262b;color:inherit}
		button{width:100%;font:inherit;font-weight:600;padding:14px;border:0;border-radius:10px;background:#f3f1ec;color:#16171a}
		</style></head><body>$body</body></html>"""

	companion object {
		private const val SECRET = 10
		private const val LETTERS = "abcdefghjkmnpqrstuvwxyz23456789"
		private const val PATIENCE = 5_000
		private const val LONGEST = 2_000
		private const val HEADERS = 60

		/** null: the TV is on no home network, and the address is typed with the remote. */
		fun open(context: Context, scope: CoroutineScope, onAddress: (String) -> Unit): PhoneDoor? {
			val network = context.getSystemService(ConnectivityManager::class.java)
			val host = network?.getLinkProperties(network.activeNetwork)?.linkAddresses
				?.map { it.address }?.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress ?: return null
			return open(host, scope, onAddress)
		}

		internal fun open(host: String, scope: CoroutineScope, onAddress: (String) -> Unit): PhoneDoor? = try {
			PhoneDoor(ServerSocket(0), host, onAddress).also { it.listen(scope) }
		} catch (error: IOException) {
			Timber.w(error, "No page for the phone")
			null
		}

		/** Out of `address=...`: also out of a whole message that was pasted, and with or without https. */
		internal fun address(body: String): String? {
			val text = body.split('&').firstOrNull { it.startsWith("address=") }?.substringAfter('=') ?: return null
			val typed = try {
				URLDecoder.decode(text, "UTF-8")
			} catch (_: IllegalArgumentException) {
				return null
			}
			return Regex("""(https?://)?[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\.[A-Za-z0-9-]*[A-Za-z0-9])+(?::\d{1,5})?""", RegexOption.IGNORE_CASE)
				.find(typed)?.value
		}

		private fun String.escaped() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
	}
}
