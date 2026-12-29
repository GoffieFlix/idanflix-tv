package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.idanflix.data.Extras
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.data.endOf
import org.jellyfin.androidtv.idanflix.data.weeksAway
import java.time.LocalDateTime

class WhereTests : FunSpec({
	test("where we were, and nothing when the server has no summary") {
		val service = FakeService()
		val extras = Extras(ServiceClient { service.address })
		service.answer = 200 to """{"show":true,"lines":["a","b"],"next":{"id":"n1","type":"episode","name":"S"},
			"previous":{"id":"p1","seconds":3000}}"""
		extras.where("t", "s1")?.previous?.id shouldBe "p1"
		service.asked.last() shouldBe "POST /idanflix/api/app/where/s1 "
		service.answer = 200 to """{"show":false}"""
		extras.where("t", "s1") shouldBe null
		service.answer = 503 to """{"code":"x"}"""
		extras.where("t", "s1") shouldBe null
		service.stop()
	}

	test("the last three minutes, in the player's ticks") {
		endOf(3000) shouldBe 2820L * 10_000_000
		endOf(100) shouldBe 0L
	}

	test("the weeks away, said only when there are some") {
		val now = LocalDateTime.of(2026, 12, 25, 20, 0)
		weeksAway(now.minusDays(36), now) shouldBe 5
		weeksAway(now.minusDays(6), now) shouldBe null
		weeksAway(null, now) shouldBe null
	}
})
