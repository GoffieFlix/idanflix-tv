package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.idanflix.data.AutoOff

private const val MINUTE = 60_000L

class AutoOffTests : FunSpec({
	test("auto-off warns five minutes before, stops once, and can be extended") {
		val off = AutoOff()
		off.inMinutes(now = 0, minutes = 30)
		off.tick(20 * MINUTE, "a") shouldBe AutoOff.Tick.NONE
		off.tick(25 * MINUTE, "a") shouldBe AutoOff.Tick.WARN
		off.tick(26 * MINUTE, "a") shouldBe AutoOff.Tick.NONE
		off.extend(26 * MINUTE)
		off.tick(31 * MINUTE, "a") shouldBe AutoOff.Tick.NONE
		off.tick(60 * MINUTE, "a") shouldBe AutoOff.Tick.STOP
		off.on shouldBe false
		off.tick(61 * MINUTE, "a") shouldBe AutoOff.Tick.NONE
	}

	test("auto-off at the end of the episode stops there, never an episode somebody chose, and forgets when the person left") {
		val off = AutoOff()
		off.endOf("a")
		off.tick(0, "a") shouldBe AutoOff.Tick.NONE
		off.tick(1000, "b") shouldBe AutoOff.Tick.NONE
		off.on shouldBe false

		off.endOf("a")
		off.tick(0, null) shouldBe AutoOff.Tick.NONE
		off.tick(2 * MINUTE, null) shouldBe AutoOff.Tick.NONE
		off.on shouldBe false

		off.endOf("a")
		off.ended() shouldBe true
		off.tick(0, null) shouldBe AutoOff.Tick.STOP
		off.ended() shouldBe false
	}

	test("a time that passed with nothing playing turns off quietly") {
		val off = AutoOff()
		off.inMinutes(now = 0, minutes = 30)
		off.tick(40 * MINUTE, null) shouldBe AutoOff.Tick.NONE
		off.on shouldBe false
	}

	test("a time that passed while the app was away does not stop the film somebody comes back to") {
		val off = AutoOff()
		off.inMinutes(now = 0, minutes = 30)
		off.back(20 * MINUTE)
		off.on shouldBe true
		off.back(120 * MINUTE)
		off.tick(120 * MINUTE, "b") shouldBe AutoOff.Tick.NONE

		off.endOf("a")
		off.ended() shouldBe true
		off.back(121 * MINUTE)
		off.tick(121 * MINUTE, "b") shouldBe AutoOff.Tick.NONE
	}

	test("a time that comes between two episodes stops the next one") {
		val off = AutoOff()
		off.inMinutes(now = 0, minutes = 30)
		off.tick(30 * MINUTE, null) shouldBe AutoOff.Tick.NONE
		off.tick(30 * MINUTE + 5_000, "b") shouldBe AutoOff.Tick.STOP
	}
})
