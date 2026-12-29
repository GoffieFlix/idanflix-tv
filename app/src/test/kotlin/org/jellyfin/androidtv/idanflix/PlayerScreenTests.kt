package org.jellyfin.androidtv.idanflix

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.idanflix.player.Choice
import org.jellyfin.androidtv.idanflix.player.Mode
import org.jellyfin.androidtv.idanflix.player.Neighbour
import org.jellyfin.androidtv.idanflix.player.PlayerModel
import org.jellyfin.androidtv.idanflix.player.PlayerScreen
import org.jellyfin.androidtv.idanflix.player.Playing
import org.jellyfin.androidtv.idanflix.player.Scene
import org.jellyfin.androidtv.idanflix.player.scenes
import org.jellyfin.androidtv.idanflix.player.WallClock
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The player's layer as the remote drives it, and its pictures for comparison with mockups 08 to 25. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class PlayerScreenTests : ScreenBase("2026-12-25 — player") {
	private val film = FakeFilm().apply {
		position = 14 * 60_000 + 32_000
		duration = 48 * 60_000 + 42_000
	}
	private var now = 0L
	private val model = PlayerModel(film) { now }

	private fun start() = show {
		// stands for the film's picture
		Box(Modifier.fillMaxSize().background(Color(0xFF3B4650)))
		PlayerScreen(
			model, film,
			Playing("הדיפלומטית", "עונה 4, פרק 2", Neighbour("עונה 4, פרק 1", "p1"), Neighbour("עונה 4, פרק 3", "p3")),
			WallClock("20:47", "21:21"), memory,
		)
	}

	/** The layer's own keys first, as the activity does; the rest goes to the focused view. */
	private fun key(code: Int) {
		val down = model.key(code, true, 0)
		val up = model.key(code, false, 0)
		if (!down && !up) press(code) else idle()
	}

	private fun open(mode: Mode) {
		model.open(mode)
		idle()
	}

	@Test
	fun controlsByRemote() {
		start()
		key(KeyEvent.KEYCODE_DPAD_CENTER)
		model.mode shouldBe Mode.CONTROLS
		memory.focused shouldBe "player/play"
		save("65-player-controls")
		key(KeyEvent.KEYCODE_DPAD_UP)
		memory.focused shouldBe "player/bar"
		key(KeyEvent.KEYCODE_DPAD_DOWN)
		memory.focused shouldBe "player/play"
		key(KeyEvent.KEYCODE_DPAD_RIGHT)
		key(KeyEvent.KEYCODE_DPAD_RIGHT)
		memory.focused shouldBe "player/next"
		save("66-player-next-selected")
		key(KeyEvent.KEYCODE_DPAD_CENTER)
		film.done shouldContain "next"
	}

	@Test
	fun everyButtonUnderTheBarOpensAndComesBack() {
		start()
		key(KeyEvent.KEYCODE_DPAD_CENTER)
		key(KeyEvent.KEYCODE_DPAD_DOWN)
		for ((button, mode, picture) in listOf(
			Triple("player/subtitles", Mode.SUBTITLES, "67-player-subtitles"),
			Triple("player/quality", Mode.QUALITY, "68-player-quality"),
			Triple("player/jump", Mode.JUMP, "69-player-jump"),
			Triple("player/report", Mode.REPORT_FILM, "70-player-report"),
		)) {
			memory.focus(button)
			idle()
			key(KeyEvent.KEYCODE_DPAD_CENTER)
			model.mode shouldBe mode
			// the panel has the remote
			(memory.focused?.startsWith("player/") == true) shouldBe false
			save(picture)
			key(KeyEvent.KEYCODE_BACK)
			model.mode shouldBe Mode.CONTROLS
			memory.focused shouldBe button
		}
	}

	@Test
	fun theChosenMarkIsWholeBesideALongTechnicalName() {
		film.subtitleList = listOf(Choice("1", "עברית", "SUBRIP, HDMV_PGS_SUBTITLE, EXTERNAL", chosen = true), Choice("-1", "בלי כתוביות"))
		start()
		open(Mode.SUBTITLES)
		var view: View = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
		while (view !is ViewRootForTest) view = (view as ViewGroup).getChildAt(0)
		fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
		// a text of its own, so the technical words cannot push it out
		val mark = all((view as ViewRootForTest).semanticsOwner.unmergedRootSemanticsNode)
			.single { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } == "נבחר" }
		val drawn = mutableListOf<TextLayoutResult>()
		mark.config[SemanticsActions.GetTextLayoutResult].action?.invoke(drawn)
		drawn.single().isLineEllipsized(0) shouldBe false
	}

	@Test
	fun backFromSyncingWhileWatchingReturnsToItsLine() {
		start()
		open(Mode.SUBTITLES)
		for ((line, mode) in listOf("subtitle/live" to Mode.SYNC, "subtitle/look" to Mode.LOOK, "subtitle/report" to Mode.REPORT_SUBTITLES)) {
			memory.focus(line)
			idle()
			key(KeyEvent.KEYCODE_DPAD_CENTER)
			model.mode shouldBe mode
			key(KeyEvent.KEYCODE_BACK)
			model.mode shouldBe Mode.SUBTITLES
			memory.focused shouldBe line
		}
	}

	@Test
	fun speedAndPictureSizeGoRoundWithoutASubtitleCheck() {
		start()
		open(Mode.QUALITY)
		for ((row, first, second) in listOf(Triple("speed", "1.25", "1.0"), Triple("picture", "STRETCH", "FIT"))) {
			memory.focus("quality/$row")
			idle()
			if (row == "speed") save("68b-player-speed")
			key(KeyEvent.KEYCODE_DPAD_CENTER)
			key(KeyEvent.KEYCODE_DPAD_CENTER)
			film.done.takeLast(2) shouldBe listOf("$row $first", "$row $second")
		}
		now += 10_000
		model.tick()
		film.done.contains("reload") shouldBe false
	}

	@Test
	fun aSpeedTheSoundRefusesIsNotShownAsChosen() {
		start()
		open(Mode.QUALITY)
		memory.focus("quality/speed")
		idle()
		film.oneSpeed = true
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		idle(1_000)
		model.banner shouldBe "הקול של הסרט הזה לא מאפשר מהירות אחרת"
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		film.done.takeLast(2) shouldBe listOf("speed 1.25", "speed 1.25")
	}

	@Test
	fun subtitleReportByRemote() {
		start()
		open(Mode.REPORT_SUBTITLES)
		memory.focused shouldBe "why/general"
		save("71-player-subtitle-report")
		key(KeyEvent.KEYCODE_DPAD_DOWN)
		key(KeyEvent.KEYCODE_DPAD_CENTER)
		film.done shouldContain "report timing subtitles 872000"
		model.mode shouldBe Mode.WATCHING
	}

	@Test
	fun searchAndSync() {
		start()
		model.key(KeyEvent.KEYCODE_DPAD_RIGHT, true, 0)
		repeat(40) { model.key(KeyEvent.KEYCODE_DPAD_RIGHT, true, it + 1) }
		model.key(KeyEvent.KEYCODE_DPAD_RIGHT, false, 0)
		idle()
		save("72-player-search")
		key(KeyEvent.KEYCODE_BACK)
		open(Mode.SYNC)
		key(KeyEvent.KEYCODE_DPAD_RIGHT)
		key(KeyEvent.KEYCODE_DPAD_RIGHT)
		save("73-player-live-sync")
		key(KeyEvent.KEYCODE_DPAD_CENTER)
		film.done shouldContain "saved -200"
	}

	@Test
	fun lookPanelAndMove() {
		start()
		open(Mode.LOOK)
		memory.focused shouldBe "look/easy"
		key(KeyEvent.KEYCODE_DPAD_CENTER)
		model.look.easy shouldBe true
		key(KeyEvent.KEYCODE_DPAD_DOWN)
		memory.focused shouldBe "look/bigger"
		save("74-player-subtitle-look")
		// from more to less in one step, and holding goes on
		key(KeyEvent.KEYCODE_DPAD_LEFT)
		memory.focused shouldBe "look/smaller"
		hold(KeyEvent.KEYCODE_DPAD_CENTER)
		(model.look.size < 110) shouldBe true
		model.change(model.look.copy(size = 130))
		idle()
		key(KeyEvent.KEYCODE_DPAD_DOWN)
		memory.focused shouldBe "look/lower"
		open(Mode.MOVE)
		key(KeyEvent.KEYCODE_DPAD_RIGHT)
		save("75-player-move-subtitles")
		key(KeyEvent.KEYCODE_BACK)
		model.look.size shouldBe 130
	}

	@Test
	fun dataStaysOnAndTheBannerShows() {
		start()
		model.statsOn = true
		model.say("כתוביות סונכרנו")
		idle()
		save("76-player-data-and-synced")
	}

	@Test
	fun theSyncIsShownWhereItsResultWillBe() {
		start()
		model.jump(700_000)
		repeat(45) {
			now += 100
			model.tick()
		}
		idle()
		save("77-player-syncing")
	}

	@Test
	fun typedTime() {
		start()
		for (code in listOf(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_2)) key(code)
		model.typed shouldBe "00:11:42"
		memory.focused shouldBe "jump/go"
		save("77-player-jump-typed")
		key(KeyEvent.KEYCODE_DPAD_CENTER)
		film.done shouldContain "seek 702000"
		model.mode shouldBe Mode.WATCHING
	}

	@Test
	fun aSceneIsChosenAndPlays() {
		val marks = listOf(0L to "Chapter 01", 300_000L to "The Heist", 900_000L to "00:15:00.000", 900_000L to "twice", 9_000_000L to "after the end")
		val all = scenes(marks, film.duration)
		all shouldBe listOf(Scene(0, "סצנה 1"), Scene(300_000, "The Heist"), Scene(900_000, "סצנה 3"))
		scenes(marks.take(1), film.duration) shouldBe emptyList()
		show {
			Box(Modifier.fillMaxSize().background(Color(0xFF3B4650)))
			PlayerScreen(model, film, Playing("הדיפלומטית", "עונה 4, פרק 2", scenes = all), WallClock("20:47", "21:21"), memory)
		}
		key(KeyEvent.KEYCODE_DPAD_CENTER)
		save("71-player-with-scenes")
		memory.focus("player/scenes")
		idle()
		key(KeyEvent.KEYCODE_DPAD_CENTER)
		model.mode shouldBe Mode.SCENES
		// the film stands at ten minutes
		memory.focused shouldBe "scene/1"
		save("72-player-scenes")
		key(KeyEvent.KEYCODE_DPAD_DOWN)
		key(KeyEvent.KEYCODE_DPAD_CENTER)
		model.mode shouldBe Mode.WATCHING
		film.done.takeLast(2) shouldBe listOf("seek 900000", "resume")
	}
}
