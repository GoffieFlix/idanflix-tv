package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Leaving
import org.jellyfin.androidtv.idanflix.data.LeavingList
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.data.ServiceJson
import org.jellyfin.androidtv.idanflix.data.badge
import org.jellyfin.androidtv.idanflix.data.under

class LeavingTests : FunSpec({
	val service = FakeService()
	afterSpec { service.stop() }
	val leaving = Leaving(ServiceClient { service.address })

	test("keep, undo and the answer go to the title, and a shared profile is asked whose") {
		leaving.keep("t", "a1").said shouldBe "נשמר ל-30 ימים נוספים"
		service.asked.last() shouldBe "POST /idanflix/api/app/leaving/a1/keep "
		leaving.answer("t", "a1", false).done shouldBe true
		service.asked.last() shouldBe """POST /idanflix/api/app/leaving/a1/answer {"yes":false}"""

		service.answer = 409 to """{"code":"too_late"}"""
		leaving.undo("t", "a1").said shouldBe "כבר מאוחר לבטל"
		service.answer = 409 to """{"code":"whose"}"""
		leaving.keep("t", "a1").whose shouldBe true
		service.answer = 404 to ""
		leaving.keep("t", "a1").said shouldBe "אי אפשר לשמור כרגע"
	}

	test("films and series have their own part, and every card says what its date means") {
		val list = ServiceJson.decodeFromString(
			LeavingList.serializer(),
			"""{"items":[{"id":"m","type":"movie","days":6},{"id":"s","type":"series","days":1}],"kept":[],"can_keep":true}""",
		)
		list.of(series = true).items.map { it.id } shouldBe listOf("s")
		list.of(series = false).items.map { it.badge() } shouldBe listOf("עוד 6 ימים")
		list.of(series = true).items.map { it.badge() } shouldBe listOf("עוד יום")
		Card(kept = true, days = 36, line = "נשאר עד 23 בינואר").badge() shouldBe "עד 23 בינואר"
		Card(state = "coming").badge() shouldBe "משודר"
		val soon = Card(state = "coming", line = "עונה 2, פרק 5, משודר ביום רביעי, 30 בדצמבר")
		soon.badge() shouldBe "יום רביעי, 30 בדצמבר"
		soon.under shouldBe "עונה 2, פרק 5"
		Card(state = "coming", line = "עונה 2, פרק 5, משודר היום").badge() shouldBe "משודר היום"
		Card(state = "on_the_way", line = "עונה 2, פרק 7, בדרך").under shouldBe "עונה 2, פרק 7"
		Card(state = "no_date").badge() shouldBe null
	}
})
