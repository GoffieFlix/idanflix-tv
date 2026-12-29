package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.idanflix.data.HistoryRequest
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.data.ViewingHistory

class ViewingHistoryTests : FunSpec({
	val service = FakeService()
	afterSpec { service.stop() }
	val history = ViewingHistory(ServiceClient { service.address })

	test("offered, asked, or not there at all") {
		service.answer = 200 to """{"state":"none"}"""
		history.request("t") shouldBe HistoryRequest.NONE
		service.answer = 200 to """{"state":"asked"}"""
		history.request("t") shouldBe HistoryRequest.ASKED
		service.answer = 200 to """{"state":"refused"}"""
		history.request("t") shouldBe HistoryRequest.REFUSED
		service.answer = 200 to "{}"
		history.request("t") shouldBe null
		service.answer = 503 to ""
		history.request("t") shouldBe null
	}

	test("a request counts only when the server took it") {
		service.answer = 200 to """{"ok":true}"""
		history.ask("t") shouldBe HistoryRequest.ASKED
		service.asked.last() shouldBe "POST /idanflix/api/app/me/history/delete "
		service.answer = 503 to ""
		history.ask("t") shouldBe null
	}

	test("a server without this part keeps it as a wish") {
		service.answer = 404 to ""
		history.request("t") shouldBe HistoryRequest.NONE
		// this server knows no wish either: nothing is promised
		history.ask("t") shouldBe null
		service.asked.last() shouldBe """POST /idanflix/api/app/wish {"text":"בקשה למחוק את היסטוריית הצפייה שלי"}"""
		// written down is not "being handled"
		service.answers["/wish"] = 200 to """{"text":"נרשם, תודה"}"""
		history.ask("t") shouldBe HistoryRequest.NOTED
		history.request("t") shouldBe HistoryRequest.NOTED
		history.request("somebody else") shouldBe HistoryRequest.NONE
	}
})
