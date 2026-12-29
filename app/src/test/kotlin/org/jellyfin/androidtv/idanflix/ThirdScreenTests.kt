package org.jellyfin.androidtv.idanflix

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Row
import org.jellyfin.androidtv.idanflix.ui.AwayDialog
import org.jellyfin.androidtv.idanflix.ui.LoadingScreen
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.Chrome
import org.jellyfin.androidtv.idanflix.data.GameStep
import org.jellyfin.androidtv.idanflix.data.GameStep.How
import org.jellyfin.androidtv.idanflix.data.Home
import org.jellyfin.androidtv.idanflix.ui.GameChooser
import org.jellyfin.androidtv.idanflix.ui.GameTurn
import org.jellyfin.androidtv.idanflix.ui.GamePass
import org.jellyfin.androidtv.idanflix.ui.GameResult
import org.jellyfin.androidtv.idanflix.ui.HomeScreen
import org.jellyfin.androidtv.idanflix.ui.WhereDialog
import org.junit.Assert.assertEquals
import org.junit.Test

/** The screens of the third round: discover, requests, loading, the extra library, the game, where were we. */
class ThirdScreenTests : ScreenBase("2026-12-25 — third screens") {
	private val top = Chrome(name = "דנה", profiles = people, clock = "20:47")
	private val names = listOf("כוכבי הכלב", "המרד", "מקלט", "קופסת גפרורים", "יום חדש", "תחנה אחרונה", "מפת הרוחות")
	@Test
	fun `loading that takes long, with the try and a way out`() {
		var cancelled = 0
		// the ring stands still here: a turning one never lets the test clock come to rest
		show(Comfort(lessMotion = true)) { LoadingScreen("לופין", 2, "art://lupin", memory, onCancel = { cancelled++ }) }
		assertEquals("loading/cancel", memory.focused)
		save("25-loading")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(1, cancelled)
	}

	@Test
	fun `the extra library is off`() {
		var told = 0
		show { AwayDialog("לופין", reported = true, memory, onClose = {}, onTell = { told++ }) }
		assertEquals("dialog/0", memory.focused)
		save("26-extra-library-off")
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(1, told)
	}

	private fun film(id: String, name: String) = card(id, name).copy(
		genres = listOf("מדע בדיוני"), hebrew = "ready", minutes = 120,
		line = "טייס וכלב חיים לבד אחרי מגפה, עד שקול עולה ברדיו.", overview = "טייס וכלב חיים לבד אחרי מגפה, עד שקול עולה ברדיו.",
	)

	private val knight = film("g1", "אביר שבע הממלכות").copy(type = "series", seasons = 1, episodes = 6, genres = listOf("פנטזיה"))
	private val dog = film("g2", "כוכבי הכלב")

	@Test
	fun `the first question of the game`() {
		var asked: Pair<Boolean, Int?>? = null
		show { GameChooser(null, memory) { series, minutes -> asked = series to minutes } }
		assertEquals("game/movies/0", memory.focused)
		save("27-game-question")
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(true to 35, asked)
	}

	@Test
	fun `one turn of the game, with left, right and neither`() {
		val picks = mutableListOf<Int?>()
		val trailers = mutableListOf<String?>()
		val turn = GameStep.Pick(0, 1, 5, listOf(knight, dog), false)
		show { GameTurn("איתן", turn, memory, onPick = { picks += it }, onTrailer = { trailers += it.id }) }
		assertEquals("game/0", memory.focused)
		save("28-game-turn")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals(listOf(0, 1, null), picks)
		hold(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("g2"), trailers)
		assertEquals(3, picks.size)
	}

	@Test
	fun `the remote passes, and the result`() {
		var ready = 0
		show { GamePass("נועה", "איתן", listOf("art://noa"), memory) { ready++ } }
		assertEquals("game/ready", memory.focused)
		save("29-game-pass")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(1, ready)
		var played = 0
		val end = GameStep.End(knight, listOf(dog, film("g3", "טבעות הכוח")), How.ALL)
		show { GameResult(end, 2, memory, onPlay = { played++ }) }
		assertEquals("game/play", memory.focused)
		save("30-game-result")
		val long = knight.copy(name = "אביר שבע הממלכות והדרך הארוכה חזרה הביתה", line = "טייס וכלב חיים לבד אחרי מגפה, ".repeat(6))
		show { GameResult(GameStep.End(long, end.near, How.DRAWN), 2, memory) }
		save("34-game-result-long")
		show { GameResult(end, 2, memory, onPlay = { played++ }) }
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("near/g2", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_UP)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(1, played)
	}

	@Test
	fun `the home of a shared profile starts the game, and grey titles`() {
		var games = 0
		val gone = card("u1", "לופין", line = "לא זמין כרגע", series = true).copy(unavailable = true)
		val home = Home(
			hero = knight.copy(overview = knight.line),
			rows = listOf(
				Row("continue", "להמשיך לצפות ביחד", "wide", listOf(gone, card("u2", "ילוסטון", line = "נשארו 40 דקות", progress = .6f))),
			),
		)
		show { HomeScreen(home, top, memory, window, CardActions(), onGame = { games++ }) }
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("hero/game", memory.focused)
		save("31-home-together")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(1, games)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("continue/u1", memory.focused)
		save("32-home-greyed")
	}

	@Test
	fun `where were we`() {
		val pressed = mutableListOf<String>()
		show {
			WhereDialog(
				"הדיפלומטית, עד סוף עונה 4, פרק 2. עברו 5 שבועות.",
				listOf("קייט מגלה מי עמד מאחורי הפיצוץ, והאל מסתיר ממנה שיחה.", "הפרק נעצר כשראש הממשלה מזמין אותה לבדה."),
				"להמשיך לפרק 3", "לראות את הסוף של פרק 2", "art://diplomat", sent = null, memory,
				onDismiss = { pressed += "back" }, onNext = { pressed += "next" },
				onEnd = { pressed += "end" }, onWrong = { pressed += "wrong" },
			)
		}
		assertEquals("dialog/0", memory.focused)
		save("33-where-were-we")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("next", "end", "wrong"), pressed)
	}
}

