package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.idanflix.data.Reports
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import java.io.File
import java.util.UUID

class ReportsTests : FunSpec({
	val service = FakeService()
	val file = File.createTempFile("reports", ".json").apply { deleteOnExit() }
	val client = ServiceClient { service.address }
	val user = UUID.randomUUID()
	var time = 0L
	fun reports() = Reports(client, file, { "t" }, { time })
	afterSpec { service.stop() }
	beforeTest {
		file.delete()
		service.asked.clear()
		time = 0
	}

	test("sent at once when the service is there") {
		service.answer = 200 to """{"id":1}"""
		reports().report(user, "m1", "sound") shouldContain "נשלח."
		file.isFile shouldBe false
	}

	test("waits while the service is down and goes once it is back") {
		service.answer = 502 to ""
		reports().report(user, "m1", "sound") shouldContain "נשמר"
		reports().report(user, "m1", "sound")
		service.answer = 200 to """{"id":1}"""
		service.asked.clear()
		// a new object: the app was closed in between
		reports().sendWaiting()
		service.asked shouldBe
			listOf("""POST /idanflix/api/app/report {"item_id":"m1","reason":"sound","at":"1970-01-01T00:00:00Z"}""")
		reports().sendWaiting()
		service.asked.size shouldBe 1
	}

	test("a disk that takes nothing promises nothing") {
		service.answer = 502 to ""
		// its folder is a file
		val nowhere = File(File.createTempFile("full", "").apply { deleteOnExit() }, "reports.json")
		Reports(client, nowhere, { "t" }, { time }).report(user, "m1", "sound") shouldBe Reports.FAILED
	}

	test("a page that closes while the report is on its way keeps it, and nothing goes twice") {
		service.answer = 502 to ""
		service.wait = 300
		val page = launch(Dispatchers.Default) { reports().report(user, "m1", "sound") }
		delay(100)
		page.cancelAndJoin()
		file.readText() shouldContain "m1"

		reports().report(user, "m2", "sound")
		service.asked.clear()
		service.answer = 200 to "{}"
		val home = launch(Dispatchers.Default) { reports().sendWaiting() }
		delay(100)
		home.cancelAndJoin()
		service.wait = 0
		reports().sendWaiting()
		service.asked.count { "\"at\"" in it } shouldBe 2
		file.readText() shouldBe "[]"
	}

	test("one person who sent too many does not hold the others") {
		val other = UUID.randomUUID()
		service.answer = 502 to ""
		reports().report(user, "m1", "sound")
		reports().report(other, "m2", "sound")
		service.answer = 429 to ""
		service.asked.clear()
		reports().sendWaiting()
		service.asked.size shouldBe 2
		file.readText() shouldContain "m1"
	}

	test("refused by a service that is there: nothing is promised. Off altogether: kept, and said so") {
		service.answer = 404 to ""
		reports().report(user, "m1", "sound") shouldBe Reports.FAILED
		file.isFile shouldBe false
		client.call("GET", "/me", "t")
		client.off shouldBe true
		reports().report(user, "m1", "sound") shouldContain "נשמר בטלוויזיה"
		service.answer = 200 to "{}"
		reports().sendWaiting()
		client.off shouldBe false
		file.readText() shouldBe "[]"
	}

	test("kept through a 404, dropped when refused or a month old") {
		service.answer = 502 to ""
		reports().report(user, "m1", "sound")
		reports().report(user, "m2", "picture")
		service.answer = 404 to ""
		reports().sendWaiting()
		file.readText() shouldContain "m2"
		service.answer = 422 to ""
		reports().sendWaiting()
		file.readText() shouldBe "[]"

		service.answer = 502 to ""
		reports().report(user, "m3", "sound")
		time = 31L * 24 * 60 * 60 * 1000
		service.asked.clear()
		reports().sendWaiting()
		service.asked shouldBe emptyList()
		file.readText() shouldBe "[]"
	}
})
