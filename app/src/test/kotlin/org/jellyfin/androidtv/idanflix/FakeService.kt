package org.jellyfin.androidtv.idanflix

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress

/** Our service on this computer: every call gets [answer], and is written down with its body. */
class FakeService {
	@Volatile
	var answer = 200 to "{}"
	/** Another answer for one path, by its end. */
	val answers = mutableMapOf<String, Pair<Int, String>>()
	@Volatile
	var wait = 0L
	val asked = mutableListOf<String>()
	/** What came after the "?" of the last call. */
	@Volatile
	var query: String? = null
	private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
		createContext("/") { exchange ->
			val sent = exchange.requestBody.use { it.readBytes().decodeToString() }
			asked += "${exchange.requestMethod} ${exchange.requestURI.path} $sent"
			query = exchange.requestURI.query
			if (wait > 0) Thread.sleep(wait)
			val answer = answers.entries.firstOrNull { exchange.requestURI.path.endsWith(it.key) }?.value ?: answer
			val body = answer.second.encodeToByteArray()
			exchange.sendResponseHeaders(answer.first, body.size.toLong())
			exchange.responseBody.use { it.write(body) }
		}
		start()
	}
	val address get() = "http://127.0.0.1:${server.address.port}/"

	fun stop() = server.stop(0)
}
