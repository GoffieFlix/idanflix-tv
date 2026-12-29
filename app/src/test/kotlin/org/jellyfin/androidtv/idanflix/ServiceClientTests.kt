package org.jellyfin.androidtv.idanflix

import com.sun.net.httpserver.HttpServer
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.idanflix.data.Home
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import java.net.InetSocketAddress

class ServiceClientTests : FunSpec({
	test("off is what the server says of our part, not one missing title, an error or silence") {
		val service = FakeService()
		val client = ServiceClient { service.address }
		for ((answer, path, off) in listOf(
			Triple(404, "/hide/x", false), Triple(502, "/me", false), Triple(404, "/me", true), Triple(502, "/home?lang=he", true),
			Triple(200, "/availability", false), Triple(404, "/home?lang=he", true),
		)) {
			service.answer = answer to "{}"
			client.call("GET", path, "t")
			client.off shouldBe off
		}
		service.stop()
	}

	var answer = 200 to "{}"
	val asked = mutableListOf<String>()
	val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
		createContext("/") { exchange ->
			asked += "${exchange.requestMethod} ${exchange.requestURI.path}"
			val body = answer.second.encodeToByteArray()
			exchange.sendResponseHeaders(answer.first, body.size.toLong())
			exchange.responseBody.use { it.write(body) }
		}
		start()
	}
	val live = "http://127.0.0.1:${server.address.port}/"
	afterSpec { server.stop(0) }

	test("a refusal, an error and half an answer are 'no answer', never a crash") {
		val service = ServiceClient { live }
		for (bad in listOf(401 to "", 403 to "{}", 404 to "<html>", 500 to "", 502 to "x", 200 to "{\"rows\":[{\"id\"", 200 to "<html>")) {
			answer = bad
			service.get("/home", "token", Home.serializer()) shouldBe null
		}
		answer = 200 to "{}"
		service.get("/home", "token", Home.serializer()) shouldBe Home()
	}

	test("too many questions: one is asked again in a moment, what a person does is not sent twice") {
		val service = ServiceClient { live }
		answer = 429 to """{"code":"rate"}"""
		asked.clear()
		service.call("POST", "/wish", "token", "{}")?.status shouldBe 429
		asked.size shouldBe 1
		val later = launch {
			delay(1_000)
			answer = 200 to "{}"
		}
		service.call("GET", "/home", "token")?.ok shouldBe true
		asked.size shouldBe 3
		later.join()
	}

	test("when the service gives no answer the next screens do not wait for it, but what a person does is still sent") {
		var address = "http://127.0.0.1:1"
		val service = ServiceClient { address }
		service.call("GET", "/home", "token") shouldBe null

		address = live
		answer = 200 to "{}"
		asked.clear()
		service.call("GET", "/home", "token") shouldBe null
		asked shouldBe emptyList()

		service.call("POST", "/pin/check", "token", "{}")?.ok shouldBe true
		service.call("GET", "/home", "token")?.ok shouldBe true
		asked shouldBe listOf("POST /idanflix/api/app/pin/check", "GET /idanflix/api/app/home")
	}
})
