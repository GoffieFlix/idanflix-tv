package org.jellyfin.androidtv.idanflix

import android.view.KeyEvent
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.idanflix.player.NextCard
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The card after an episode (mockup 11). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class NextEpisodeCardTests : ScreenBase("2026-12-25 — player") {
	@Test
	fun nextEpisodeCountsDownAndAsksWhenItShould() {
		var started = 0
		var later = 0
		show { NextCard("עונה 4, פרק 3", "p3", null, memory, { started++ }, { later++ }) }
		memory.focused shouldBe "next/start"
		save("78-player-next-episode")
		idle(12_500)
		started shouldBe 1
		show { NextCard("עונה 4, פרק 3", "p3", "לפרק הזה אין עדיין כתוביות בעברית", memory, { started++ }, { later++ }) }
		idle(13_000)
		started shouldBe 1
		save("79-player-next-without-hebrew")
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		later shouldBe 1
	}

	@Test
	fun theCountStandsUnderAnotherWindow() {
		var started = 0
		var covered = true
		show { NextCard("עונה 4, פרק 3", "p3", null, memory, { started++ }, {}, covered = { covered }) }
		idle(13_500)
		started shouldBe 0
		covered = false
		idle(13_000)
		started shouldBe 1
	}

	@Test
	fun withTheNextEpisodeTurnedOffTheCardWaitsAndOneDoublePressStartsOnce() {
		var started = 0
		show { NextCard("עונה 4, פרק 3", "p3", null, memory, { started++ }, {}, byItself = false) }
		idle(13_000)
		started shouldBe 0
		save("80-player-next-without-countdown")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		started shouldBe 1
	}
}
