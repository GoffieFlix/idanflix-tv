package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.idanflix.data.Availability
import org.jellyfin.androidtv.idanflix.data.Extras
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.data.ServiceJson
import org.jellyfin.androidtv.idanflix.data.Tries
import org.jellyfin.androidtv.idanflix.data.Tries.Step

class LoadingTests : FunSpec({
	test("three tries in about 25 seconds, then the person is let go") {
		val tries = Tries()
		tries.tick(0, waiting = true) shouldBe Step.FINE
		tries.tick(8_000, true) shouldBe Step.FINE
		tries.tick(8_500, true) shouldBe Step.RETRY
		tries.current shouldBe 2
		tries.tick(9_000, true) shouldBe Step.SLOW
		tries.tick(17_000, true) shouldBe Step.RETRY
		tries.current shouldBe 3
		tries.tick(24_900, true) shouldBe Step.SLOW
		tries.tick(25_500, true) shouldBe Step.GIVE_UP
	}

	test("a film the server is still converting is never started again, and gets its time") {
		val tries = Tries()
		tries.tick(0, waiting = true, patient = true) shouldBe Step.FINE
		tries.tick(9_000, true, patient = true) shouldBe Step.SLOW
		tries.tick(25_500, true, patient = true) shouldBe Step.ASK
		tries.tick(26_000, true, patient = true) shouldBe Step.SLOW
		tries.tick(80_000, true, patient = true) shouldBe Step.SLOW
		tries.current shouldBe 1
		tries.tick(80_500, waiting = false) shouldBe Step.FINE
		tries.tick(100_000, true, patient = true)
		tries.tick(190_500, true, patient = true) shouldBe Step.GIVE_UP
	}

	test("a film that loads, or that the player itself starts again, is not stuck") {
		val tries = Tries()
		tries.tick(0, true, sign = 0L)
		tries.tick(8_000, true, sign = 500L) shouldBe Step.FINE
		tries.tick(16_000, true, sign = 900L) shouldBe Step.FINE
		tries.tick(24_500, true, sign = 900L) shouldBe Step.RETRY
		// the window stays while it loads, or it would come and go
		tries.tick(25_000, true, sign = 1_200L) shouldBe Step.SLOW
	}

	test("signs of life without a picture do not go on for ever") {
		val tries = Tries()
		var last = Step.FINE
		for (second in 0L..301L) last = tries.tick(second * 1_000, true, sign = second)
		last shouldBe Step.GIVE_UP
	}

	test("a picture that moves starts the count over") {
		val tries = Tries()
		tries.tick(0, true)
		tries.tick(9_000, true) shouldBe Step.RETRY
		tries.tick(9_500, waiting = false) shouldBe Step.FINE
		tries.current shouldBe 1
		tries.tick(30_000, true) shouldBe Step.FINE
		tries.tick(37_000, true) shouldBe Step.FINE
	}

	test("what cannot play, as the server says it") {
		val answer = ServiceJson.decodeFromString(
			Availability.serializer(),
			"""{"available":false,"since":"2026-12-25T10:00:00","unavailable":["a1"],"instead":{"b2":"c3"}}""",
		)
		answer.available shouldBe false
		answer.unavailable shouldBe listOf("a1")
	}

	test("tell me when it is back, and a shared card asks whose phone") {
		val service = FakeService()
		val extras = Extras(ServiceClient { service.address })
		service.answer = 200 to """{"ok":true}"""
		extras.tellMe("t").done shouldBe true
		service.asked.last() shouldBe "POST /idanflix/api/app/tell-me "
		service.answer = 409 to """{"code":"whose"}"""
		extras.tellMe("t").whose shouldBe true
		service.stop()
	}
})
