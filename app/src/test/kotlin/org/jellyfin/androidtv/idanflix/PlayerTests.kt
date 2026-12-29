package org.jellyfin.androidtv.idanflix

import android.view.KeyEvent
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.idanflix.player.Mode
import org.jellyfin.androidtv.idanflix.player.PlayerModel
import org.jellyfin.androidtv.idanflix.player.Subtitles
import org.jellyfin.androidtv.idanflix.player.clock
import org.jellyfin.androidtv.idanflix.player.delta
import org.jellyfin.androidtv.idanflix.player.shiftText

private class Rig {
	val film = FakeFilm()
	var now = 0L
	val model = PlayerModel(film) { now }

	fun down(key: Int, repeat: Int = 0) = model.key(key, true, repeat)
	fun up(key: Int) = model.key(key, false, 0)
	fun press(key: Int) = down(key).also { up(key) }

	/** Time passes, with the film moving when it plays. */
	fun pass(millis: Long) {
		var left = millis
		while (left > 0) {
			now += 100
			left -= 100
			if (film.playing) film.position += 100
			model.tick()
		}
	}
}

class PlayerTests : FunSpec({
	test("quick presses of left and right are added up and loaded once") {
		val rig = Rig()
		repeat(3) { rig.press(KeyEvent.KEYCODE_DPAD_RIGHT) }
		rig.press(KeyEvent.KEYCODE_DPAD_LEFT)
		rig.film.done shouldBe emptyList<String>()
		rig.pass(1_000)
		rig.film.done shouldBe listOf("seek 620000")
		rig.model.mode shouldBe Mode.WATCHING
	}

	test("holding an arrow searches without loading, plays by OK and goes back by Back") {
		val rig = Rig()
		rig.down(KeyEvent.KEYCODE_DPAD_RIGHT)
		repeat(20) { rig.down(KeyEvent.KEYCODE_DPAD_RIGHT, it + 1) }
		rig.up(KeyEvent.KEYCODE_DPAD_RIGHT)
		rig.model.mode shouldBe Mode.SCRUB
		rig.film.done shouldBe listOf("pause")
		// 10 s steps, then 30, then a minute
		(rig.model.target > 600_000 + 20 * 10_000) shouldBe true
		rig.press(KeyEvent.KEYCODE_BACK) shouldBe true
		rig.model.mode shouldBe Mode.WATCHING
		rig.film.done shouldBe listOf("pause", "resume")

		rig.down(KeyEvent.KEYCODE_DPAD_LEFT)
		rig.down(KeyEvent.KEYCODE_DPAD_LEFT, 1)
		rig.up(KeyEvent.KEYCODE_DPAD_LEFT)
		val target = rig.model.target
		rig.press(KeyEvent.KEYCODE_DPAD_CENTER)
		rig.film.done.takeLast(2) shouldBe listOf("seek $target", "resume")
	}

	test("search left open plays by itself after six seconds") {
		val rig = Rig()
		rig.down(KeyEvent.KEYCODE_DPAD_RIGHT)
		rig.down(KeyEvent.KEYCODE_DPAD_RIGHT, 1)
		rig.up(KeyEvent.KEYCODE_DPAD_RIGHT)
		rig.pass(5_900)
		rig.model.mode shouldBe Mode.SCRUB
		rig.pass(200)
		rig.model.mode shouldBe Mode.WATCHING
		rig.film.playing shouldBe true
	}

	test("the subtitles are checked four seconds of playback after the last jump, once") {
		val rig = Rig()
		rig.press(KeyEvent.KEYCODE_DPAD_RIGHT)
		rig.pass(3_000)
		rig.press(KeyEvent.KEYCODE_DPAD_RIGHT)
		rig.pass(4_500)
		rig.film.done.count { it == "reload" } shouldBe 0
		rig.pass(1_000)
		rig.film.done.count { it == "reload" } shouldBe 1
		// not said before the lines were really read again
		rig.model.banner shouldBe null
		rig.model.syncing shouldBe true
		rig.pass(1_200)
		rig.model.syncing shouldBe false
		rig.model.banner shouldBe "כתוביות סונכרנו"
		rig.pass(3_100)
		rig.model.banner shouldBe null
		rig.pass(10_000)
		rig.film.done.count { it == "reload" } shouldBe 1
	}

	test("a jump while the subtitles are synced starts the wait again and says nothing") {
		val rig = Rig()
		rig.model.jump(700_000)
		rig.pass(4_500)
		rig.model.syncing shouldBe true
		rig.model.jump(800_000)
		rig.model.syncing shouldBe false
		rig.pass(3_000)
		rig.model.banner shouldBe null
	}

	test("a converted film gets the reload and no promise, and without subtitles nothing is said") {
		val rig = Rig().apply { film.onClock = false }
		rig.model.jump(700_000)
		rig.pass(4_500)
		rig.model.syncing shouldBe false
		rig.pass(6_000)
		rig.film.done shouldContain "reload"
		rig.model.banner shouldBe null

		val bare = Rig().apply { film.subtitles = Subtitles.NONE }
		bare.model.jump(700_000)
		bare.pass(5_000)
		bare.film.done shouldNotContain "reload"
		bare.model.banner shouldBe null
	}

	test("the time is typed and a time past the end is refused with the length") {
		val rig = Rig()
		rig.press(KeyEvent.KEYCODE_1)
		rig.model.mode shouldBe Mode.JUMP
		listOf(KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_5).forEach { rig.press(it) }
		rig.model.typed shouldBe "01:23:45"
		rig.model.enter()
		rig.model.mode shouldBe Mode.JUMP
		rig.model.refusal shouldBe "אורך הסרט 1:00:00"
		repeat(5) { rig.model.erase() }
		listOf("1", "2", "0", "0").forEach { rig.model.digit(it.toInt()) }
		rig.model.typed shouldBe "00:12:00"
		rig.model.refusal shouldBe null
		rig.model.enter()
		rig.model.mode shouldBe Mode.WATCHING
		rig.film.done shouldContain "seek ${12 * 60_000}"
	}

	test("a press on the jump button before any digit does not throw the film to its start") {
		val rig = Rig()
		rig.press(KeyEvent.KEYCODE_1)
		rig.model.erase()
		rig.model.enter()
		rig.model.mode shouldBe Mode.JUMP
		rig.model.refusal shouldBe "קודם מקישים זמן"
		rig.film.done.none { it.startsWith("seek") } shouldBe true
	}

	test("OK pauses and shows the controls, Back goes one step at a time") {
		val rig = Rig()
		rig.press(KeyEvent.KEYCODE_DPAD_CENTER) shouldBe true
		rig.film.playing shouldBe false
		rig.model.mode shouldBe Mode.CONTROLS
		rig.model.open(Mode.SUBTITLES)
		rig.model.open(Mode.LOOK)
		rig.press(KeyEvent.KEYCODE_BACK)
		rig.model.mode shouldBe Mode.SUBTITLES
		rig.press(KeyEvent.KEYCODE_BACK)
		rig.model.mode shouldBe Mode.CONTROLS
		rig.press(KeyEvent.KEYCODE_BACK)
		rig.model.mode shouldBe Mode.WATCHING
		// with nothing open Back is upstream's: it leaves the player
		rig.model.key(KeyEvent.KEYCODE_BACK, true, 0) shouldBe false
	}

	test("the controls go away by themselves while the film runs, and stay in a pause") {
		val rig = Rig()
		rig.press(KeyEvent.KEYCODE_DPAD_DOWN)
		rig.model.mode shouldBe Mode.CONTROLS
		rig.pass(6_100)
		rig.model.mode shouldBe Mode.WATCHING
		rig.press(KeyEvent.KEYCODE_DPAD_CENTER)
		rig.pass(30_000)
		rig.model.mode shouldBe Mode.CONTROLS
	}

	test("sync while watching: a tenth of a second a press, OK keeps, Back cancels") {
		val rig = Rig()
		rig.model.open(Mode.SYNC)
		repeat(3) { rig.press(KeyEvent.KEYCODE_DPAD_RIGHT) }
		rig.film.shift shouldBe -300
		rig.press(KeyEvent.KEYCODE_DPAD_LEFT)
		rig.film.shift shouldBe -200
		rig.press(KeyEvent.KEYCODE_BACK)
		rig.film.shift shouldBe 0
		rig.film.done shouldBe emptyList<String>()
		rig.model.open(Mode.SYNC)
		rig.press(KeyEvent.KEYCODE_DPAD_LEFT)
		rig.press(KeyEvent.KEYCODE_DPAD_CENTER)
		rig.film.done shouldBe listOf("saved 100")
		rig.model.mode shouldBe Mode.WATCHING
	}

	test("the film the controls paused goes on while its subtitles are synced") {
		val rig = Rig()
		rig.press(KeyEvent.KEYCODE_DPAD_CENTER)
		rig.film.playing shouldBe false
		rig.model.open(Mode.SYNC)
		rig.film.playing shouldBe true
		rig.model.playing shouldBe true
	}

	test("moving the subtitles on the film keeps by OK and undoes by Back") {
		val rig = Rig()
		rig.model.open(Mode.MOVE)
		rig.press(KeyEvent.KEYCODE_DPAD_UP)
		rig.press(KeyEvent.KEYCODE_DPAD_RIGHT)
		rig.model.look.height shouldBe rig.film.look.height + 2
		rig.model.look.size shouldBe 110
		rig.press(KeyEvent.KEYCODE_BACK)
		rig.model.look shouldBe rig.film.look
		rig.model.open(Mode.MOVE)
		repeat(20) { rig.press(KeyEvent.KEYCODE_DPAD_LEFT) }
		rig.model.look.size shouldBe 60
		rig.press(KeyEvent.KEYCODE_DPAD_CENTER)
		rig.film.done.last() shouldBe "look 60 ${rig.film.look.height} saved"
	}

	test("a report is of the moment it was opened, and the film goes on from there") {
		val rig = Rig()
		rig.model.open(Mode.REPORT_FILM)
		rig.film.playing shouldBe false
		rig.pass(3_000)
		rig.model.report("sound")
		rig.film.done shouldContain "report sound film 600000"
		rig.film.playing shouldBe true
		rig.model.mode shouldBe Mode.WATCHING
	}

	test("a film in a pause stays in it after a jump, and a pause right after a press holds") {
		val rig = Rig()
		rig.press(KeyEvent.KEYCODE_DPAD_RIGHT)
		rig.press(KeyEvent.KEYCODE_DPAD_CENTER)
		rig.pass(1_000)
		rig.film.done.last() shouldBe "pause"
		rig.film.playing shouldBe false
		rig.film.position shouldBe 610_000
	}

	test("a jump still waiting does not start the film under the report panel") {
		val rig = Rig()
		rig.press(KeyEvent.KEYCODE_DPAD_RIGHT)
		rig.model.open(Mode.REPORT_FILM)
		rig.pass(2_000)
		rig.film.playing shouldBe false
		rig.model.report("sound")
		rig.film.playing shouldBe true
		rig.film.done.count { it.startsWith("seek") } shouldBe 1
	}

	test("while the film loads its unknown length does not send a jump to the beginning") {
		val rig = Rig()
		rig.model.tick()
		rig.film.duration = 0
		rig.film.load()
		rig.press(KeyEvent.KEYCODE_DPAD_RIGHT)
		rig.pass(1_000)
		rig.film.done.first() shouldBe "seek 610000"
	}

	test("OK pauses a film that is loading") {
		val rig = Rig()
		rig.film.load()
		rig.press(KeyEvent.KEYCODE_DPAD_CENTER)
		rig.film.going shouldBe false
		rig.model.playPause()
		rig.film.going shouldBe true
	}

	test("a search whose release was lost still plays by itself, and the play key plays from the chosen point") {
		val rig = Rig()
		rig.down(KeyEvent.KEYCODE_DPAD_RIGHT)
		rig.down(KeyEvent.KEYCODE_DPAD_RIGHT, 1)
		rig.pass(6_100)
		rig.model.mode shouldBe Mode.WATCHING
		rig.film.playing shouldBe true

		rig.down(KeyEvent.KEYCODE_DPAD_RIGHT)
		rig.down(KeyEvent.KEYCODE_DPAD_RIGHT, 1)
		rig.press(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
		val target = rig.model.target
		rig.press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
		rig.model.mode shouldBe Mode.WATCHING
		rig.film.done.takeLast(2) shouldBe listOf("seek $target", "resume")
	}

	test("a film that ended takes its panel and its waiting jump with it") {
		val rig = Rig()
		rig.model.open(Mode.SUBTITLES)
		rig.model.skip(10_000)
		rig.model.leave()
		rig.pass(2_000)
		rig.model.mode shouldBe Mode.WATCHING
		rig.film.done shouldNotContain "seek 610000"
	}

	test("times and differences in words") {
		clock(14 * 60_000 + 32_000) shouldBe "14:32"
		clock(3_600_000 + 14 * 60_000 + 20_000) shouldBe "1:14:20"
		delta(45 * 60_000) shouldBe "45 דקות קדימה"
		delta(-20_000) shouldBe "20 שניות אחורה"
		delta(1_000) shouldBe "שנייה קדימה"
		delta(-60_000) shouldBe "דקה אחורה"
		shiftText(-300) shouldBe "מוקדם ב-0.3 שנ'"
		shiftText(1_200) shouldBe "מאוחר ב-1.2 שנ'"
		shiftText(0) shouldBe "בלי שינוי"
	}
})
