package org.jellyfin.androidtv.idanflix

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Home
import org.jellyfin.androidtv.idanflix.data.Look
import org.jellyfin.androidtv.idanflix.data.Row
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.Episode
import org.jellyfin.androidtv.idanflix.ui.HomeScreen
import org.jellyfin.androidtv.idanflix.ui.Season
import org.jellyfin.androidtv.idanflix.ui.SettingsActions
import org.jellyfin.androidtv.idanflix.ui.SettingsScreen
import org.jellyfin.androidtv.idanflix.ui.SettingsValues
import org.jellyfin.androidtv.idanflix.ui.TitleActions
import org.jellyfin.androidtv.idanflix.ui.TitlePage
import org.jellyfin.androidtv.idanflix.ui.TitleScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** docs/BUTTONS.md: every line of a menu does something, says so, and leaves the focus on the screen. */
class ButtonTests : ScreenBase("2026-12-25 — buttons") {
	private val log = mutableListOf<String>()
	private var works = true
	private var slow = 0L
	private var look = Look()
	private val actions = CardActions(
		play = { log += "play ${it.id}" },
		open = { log += "open ${it.id}" },
		look = { look },
		watched = { card, on -> delay(slow); log += "watched ${card.id} $on"; works },
		like = { card, likes -> log += "like ${card.id} $likes"; works },
		list = { card, on -> log += "list ${card.id} $on"; if (works) look = Look(saved = on); works },
		report = { card, reason -> log += "report ${card.id} $reason"; "הדיווח נשלח. תודה" },
		hide = { card, on -> delay(slow); log += "hide ${card.id} $on"; "הוסר".takeIf { works } },
		changed = { log += "changed" },
	)
	private val film = card("m1", "דיונה", progress = .4f)
	private val series = card("s1", "לופין", series = true)

	private fun home() = show {
		HomeScreen(
			Home(rows = listOf(
				Row(Content.CONTINUE, "להמשיך לצפות", "wide", listOf(film, card("m2", "ארבע", progress = .2f))),
				Row("series", "סדרות", "poster", listOf(series)),
			)),
			chrome, memory, window, actions,
		)
	}

	private fun menu(from: String, line: String) {
		memory.focus(from)
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER, hold = 900)
		assertEquals("menu/play", memory.focused)
		repeat(10) { if (memory.focused != line) press(KeyEvent.KEYCODE_DPAD_DOWN) }
		assertEquals(line, memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		idle()
	}

	@Test
	fun `every line of the menu on a card does what it says and returns to the card`() {
		home()
		menu("continue/m1", "menu/play")
		menu("continue/m1", "menu/open")
		menu("continue/m1", "menu/like")
		assertEquals("continue/m1", memory.focused)
		menu("continue/m1", "menu/dislike")
		menu("continue/m1", "menu/report")
		assertEquals("report/no_start", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		idle()
		assertEquals("הדיווח נשלח. תודה", window.message)
		assertEquals("continue/m1", memory.focused)
		assertEquals(listOf("play m1", "open m1", "like m1 true", "like m1 false", "report m1 no_start"), log)
	}

	@Test
	fun `library cards can be added and removed from my list without requesting`() {
		look = Look(saved = false)
		home()
		menu("continue/m1", "menu/list")
		assertEquals("continue/m1", memory.focused)
		menu("continue/m1", "menu/list")
		assertEquals(listOf("list m1 true", "changed", "list m1 false", "changed"), log)
		works = false
		menu("continue/m1", "menu/list")
		assertEquals("לא הצלחנו. נסו שוב מאוחר יותר", window.message)
	}

	@Test
	fun `what was done already is offered the other way round`() {
		look = Look(watched = true, liked = true)
		home()
		menu("continue/m1", "menu/like")
		menu("continue/m1", "menu/watched")
		assertEquals("like m1 null", log[0])
		assertEquals("watched m1 false", log[1])
	}

	@Test
	fun `marked as watched can be taken back at once`() {
		home()
		menu("continue/m1", "menu/watched")
		assertEquals("undo", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		idle()
		assertEquals(listOf("watched m1 true", "changed", "watched m1 false", "changed"), log)
		assertEquals("continue/m1", memory.focused)
	}

	@Test
	fun `a whole series is marked only after a question`() {
		home()
		menu("series/s1", "menu/watched")
		assertEquals("dialog/0", memory.focused)
		save("01-whole-series")
		press(KeyEvent.KEYCODE_BACK)
		assertEquals(emptyList<String>(), log)
		assertEquals("series/s1", memory.focused)
		menu("series/s1", "menu/watched")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		idle()
		assertEquals(listOf("watched s1 true", "changed"), log)
		assertNull(window.undo)
	}

	@Test
	fun `a slow answer leaves the focus on the card and says that it is on its way`() {
		slow = 3_000
		home()
		menu("continue/m1", "menu/hide")
		assertEquals("continue/m1", memory.focused)
		assertEquals(1, window.running)
		save("02-on-its-way")
		idle(3_000)
		assertEquals("undo", memory.focused)
		press(KeyEvent.KEYCODE_BACK)
		assertEquals("continue/m2", memory.focused)
	}

	@Test
	fun `an undo that fails says so and does not bring the card back`() {
		home()
		menu("continue/m1", "menu/hide")
		works = false
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		idle()
		assertEquals("לא הצלחנו. נסו שוב מאוחר יותר", window.message)
		assertTrue("m1" in window.hidden)
	}

	@Test
	fun `a removal that fails says so and keeps the card`() {
		works = false
		home()
		menu("continue/m1", "menu/hide")
		assertEquals("אי אפשר להסיר כרגע. נסו שוב מאוחר יותר", window.message)
		assertEquals("continue/m1", memory.focused)
	}

	@Test
	fun `an episode on its series' page has a menu too`() {
		val episode = Card(id = "e3", type = "episode", name = "פרק 3", seriesId = "s1")
		val page = TitlePage(series, "", "", "נגן", seasons = listOf(Season("עונה 1", listOf(Episode(episode, "art://e3")), 1)))
		show { TitleScreen(page, chrome, memory, window, TitleActions(), actions) }
		memory.focus("season0/e3")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER, hold = 900)
		save("03-episode-menu")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		menu("season0/e3", "menu/watched")
		assertEquals("play e3", log[0])
		assertEquals("watched e3 true", log[1])
	}

	@Test
	fun `a half-watched episode can be played from the start`() {
		// the second one does not say where it stands: Jellyfin does
		val episodes = listOf(
			Card(id = "e3", type = "episode", name = "פרק 3", seriesId = "s1", progress = .5f),
			Card(id = "e4", type = "episode", name = "פרק 4", seriesId = "s1"),
		)
		val played = mutableListOf<Pair<String?, Long?>>()
		val from = CardActions(play = { played += it.id to it.start }, look = { Look(place = it.id == "e4") })
		val page = TitlePage(series, "", "", "נגן", seasons = listOf(Season("עונה 1", episodes.map { Episode(it, "art://${it.id}") }, 1)))
		show { TitleScreen(page, chrome, memory, window, TitleActions(), from) }
		menu("season0/e3", "menu/start")
		menu("season0/e4", "menu/start")
		assertEquals(listOf<Pair<String?, Long?>>("e3" to 0L, "e4" to 0L), played)
	}

	@Test
	fun `settings without our service offer nothing that comes from it, and every other line works`() {
		var changes = 0
		var others = 0
		show {
			SettingsScreen(
				SettingsValues(), chrome, memory,
				SettingsActions({ changes++ }, { others++ }, { others += 100 }, { others++ }, {}, {}), null, service = false,
			)
		}
		val seen = mutableListOf<String?>()
		repeat(17) {
			if (memory.focused !in seen) {
				seen += memory.focused
				press(KeyEvent.KEYCODE_DPAD_CENTER)
			}
			press(KeyEvent.KEYCODE_DPAD_DOWN)
		}
		assertEquals(listOf(
			"next", "intro", "recap", "credits", "still", "lang", "subs", "stereo", "stats", "opening", "wallpaper", "language", "access", "out",
		).map { "set/$it" }, seen)
		assertEquals(12 to 2, changes to others)
	}
}
