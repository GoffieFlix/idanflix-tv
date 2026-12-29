package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.idanflix.data.UpdateAsk
import org.jellyfin.androidtv.idanflix.data.updateAsk

class UpdateTests : FunSpec({
	val day = 24 * 60 * 60 * 1000L
	val now = 100 * day

	test("nothing is said without a newer version") {
		updateAsk(null, 5, null, null, now) shouldBe UpdateAsk.NO
		updateAsk(5, 5, null, null, now) shouldBe UpdateAsk.NO
		updateAsk(4, 5, now - 30 * day, null, now) shouldBe UpdateAsk.NO
	}

	test("it waits a day at a time, and after seven days not any more") {
		updateAsk(6, 5, now, null, now) shouldBe UpdateAsk.MAY_WAIT
		updateAsk(6, 5, now - 2 * day, now - day / 2, now) shouldBe UpdateAsk.NO
		updateAsk(6, 5, now - 2 * day, now - day, now) shouldBe UpdateAsk.MAY_WAIT
		updateAsk(6, 5, now - 7 * day, now - 1, now) shouldBe UpdateAsk.NOW
	}

	test("a clock that went back does not hide it") {
		updateAsk(6, 5, now, now + 300 * day, now) shouldBe UpdateAsk.MAY_WAIT
	}
})
