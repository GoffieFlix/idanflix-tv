package org.jellyfin.androidtv.idanflix

import org.jellyfin.androidtv.idanflix.ui.EnglishOrWait
import org.jellyfin.androidtv.idanflix.ui.TitleActions
import org.jellyfin.androidtv.idanflix.ui.TitlePage
import org.jellyfin.androidtv.idanflix.ui.TitleScreen
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.CodeQuestion
import org.jellyfin.androidtv.idanflix.ui.PinScreen
import org.jellyfin.androidtv.idanflix.ui.SettingsActions
import org.jellyfin.androidtv.idanflix.ui.SettingsScreen
import org.jellyfin.androidtv.idanflix.ui.SettingsValues
import org.junit.Assert.assertEquals
import org.junit.Test
import org.jellyfin.androidtv.idanflix.ui.Section
import org.jellyfin.androidtv.idanflix.ui.HomeScreen
import org.jellyfin.androidtv.idanflix.ui.CardMenuState
import org.jellyfin.androidtv.idanflix.ui.BrowseScreen
import org.jellyfin.androidtv.idanflix.data.Row
import org.jellyfin.androidtv.idanflix.data.LeavingList
import org.jellyfin.androidtv.idanflix.data.Home
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Browse

/** The screens of the second round: codes, requests, next episodes, leaving soon, dubbed and translating, reports. */
class NextScreenTests : ScreenBase("2026-12-25 — next screens") {
	@Test
	fun `the personal code in the settings`() {
		var asked = false
		show { SettingsScreen(SettingsValues(), chrome, memory, SettingsActions(code = { asked = true }), code = false) }
		repeat(17) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
		assertEquals("set/out", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_UP)
		assertEquals("set/code", memory.focused)
		save("01-settings-code")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(true, asked)

		memory.focus("pin/1")
		show { PinScreen("בוחרים קוד חדש", "12", null, memory, hint = "4 ספרות") {} }
		save("02-new-code")

		memory.focus("dialog/0")
		show { CodeQuestion(memory, {}, {}) }
		save("03-change-or-remove")
	}

	private fun upcoming(i: Int, name: String, line: String, state: String) =
		card("u$i", name, line, series = true).copy(state = state)

	@Test
	fun `next episodes and leaving soon on the home page`() {
		val home = Home(
			rows = listOf(
				Row(
					"upcoming", "הפרקים הבאים",
					items = listOf(
						upcoming(1, "תחנה אחרונה", "עונה 2, פרק 5, משודר ביום שבת, 26 בדצמבר", "coming"),
						upcoming(2, "גן הזיכרון", "עונה 2, פרק 7, בדרך", "on_the_way"),
						upcoming(3, "מפת הרוחות", "עונה 3, עוד אין תאריך", "no_date"),
					),
				),
				Row("leaving", "עוזב בקרוב", items = names.mapIndexed { i, name -> card("v$i", name).copy(days = 6 + i * 5) }),
			),
		)
		show { HomeScreen(home, chrome, memory, window, CardActions()) }
		assertEquals("upcoming/u1", memory.focused)
		save("10-home-next-episodes")
	}

	@Test
	fun `a title that comes in first is seen at the start of its row`() {
		val cards = List(12) { card("n$it", "סרט $it") }
		var list by mutableStateOf(Home(rows = listOf(Row("mine", "בשבילך", items = cards.map { it.copy(id = "m${it.id}") }), Row("new", "חדש", items = cards))))
		show { HomeScreen(list, chrome, memory, window, CardActions()) }
		list = list.copy(rows = listOf(list.rows[0], list.rows[1].copy(items = listOf(card("n99", "הכי חדש")) + cards)))
		idle(1_000)
		assertEquals(0, memory.list("new").firstVisibleItemIndex)
		assertEquals("mine/mn0", memory.focused)
	}

	@Test
	fun `leaving soon, keep and undo`() {
		val list = LeavingList(
			items = names.mapIndexed { i, name -> card("l$i", name).copy(days = 6 + i * 5, line = "עוזב בעוד ${6 + i * 5} ימים") },
			kept = listOf(card("k1", "אור ראשון").copy(kept = true, days = 36, line = "נשאר עד 30 בינואר")),
			canKeep = true,
		)
		var kept: Card? = null
		var undone = false
		show {
			BrowseScreen(
				false, Browse(), Section.LEAVING, null, null, chrome, memory, window, CardActions(),
				leaving = list,
				onLeaving = { card, _ ->
					kept = card
					window.undo = CardMenuState.Undo("נשמר ל-30 ימים נוספים") { undone = true }
				},
			)
		}
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("leaving/l0", memory.focused)
		save("11-leaving-soon")

		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals("l0", kept?.id)
		assertEquals("undo", memory.focused)
		save("12-kept-undo")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(true, undone)
		assertEquals("leaving/l0", memory.focused)
	}

	@Test
	fun `undo is sent once, and its time does not start again on the way back`() {
		val list = Home(rows = listOf(Row("new", "חדש", items = names.mapIndexed { i, name -> card("n$i", name) })))
		var undone = 0
		show { HomeScreen(list, chrome, memory, window, CardActions()) }
		window.undo = CardMenuState.Undo("נשמר") { undone++; kotlinx.coroutines.delay(2_000) }
		idle()
		assertEquals("undo", memory.focused)
		repeat(3) { press(KeyEvent.KEYCODE_DPAD_CENTER) }
		idle(1_500)
		assertEquals(1, undone)
		assertEquals(null, window.undo)

		window.undo = CardMenuState.Undo("נשמר") { undone++ }
		idle()
		show { }
		assertEquals(null, window.undo)
		assertEquals("new/n0", memory.focused)
	}

	@Test
	fun `the leaving part goes away while it is open`() {
		var list by mutableStateOf<LeavingList?>(LeavingList(items = listOf(card("l0", "סרט").copy(days = 1))))
		val all = Browse(all = names.mapIndexed { i, name -> card("a$i", name) })
		show {
			BrowseScreen(false, all, Section.LEAVING, null, null, chrome, memory, window, CardActions(), leaving = list)
		}
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("leaving/l0", memory.focused)
		list = LeavingList()
		idle()
		assertEquals("section/ALL", memory.focused)
	}

	private val names = listOf("הים השקט", "תחנה אחרונה", "The Northern Line", "גן הזיכרון", "מפת הרוחות")

	@Test
	fun `dubbed and being translated on the home page`() {
		val home = Home(
			rows = listOf(
				Row(
					"picks", "מומלצי איתן",
					items = names.mapIndexed { i, name ->
						card("d$i", name).copy(dubbed = i == 0, label = "בתרגום".takeIf { i == 1 })
					},
				),
				Row("new", "חדש", items = names.mapIndexed { i, name -> card("n$i", name).copy(dubbed = i == 2, label = "בתרגום".takeIf { i == 0 }) }),
			),
		)
		show { HomeScreen(home, chrome, memory, window, CardActions()) }
		save("13-dubbed-and-translating")
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		save("14-translating-card")
	}

	@Test
	fun `the title page while the Hebrew is being made`() {
		val page = TitlePage(
			card = card("o1", "האודיסאה"), facts = "2026 · שעתיים ו-52 דקות · כתוביות באנגלית",
			overview = "אודיסאוס יוצא מטרויה אל הדרך הביתה לאיתקה. בדרך מחכים לו הקיקלופ, הסירנות וקירקה.",
			playLabel = "נגן", hasTrailer = true, translating = true,
		)
		show { TitleScreen(page, chrome, memory, window, TitleActions(), CardActions()) }
		assertEquals("title/play", memory.focused)
		save("15-translating-title")
	}

	@Test
	fun `English is chosen by itself after four seconds`() {
		var english = 0
		show { EnglishOrWait("האודיסאה", memory, { english++ }, {}, {}) }
		idle(1_500)
		assertEquals("dialog/0", memory.focused)
		save("16-english-countdown")
		idle(3_500)
		assertEquals(1, english)
	}

	@Test
	fun `moving to the other choice stops the countdown for good`() {
		var english = 0
		var told = 0
		show { EnglishOrWait("האודיסאה", memory, { english++ }, { told++ }, {}) }
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("dialog/1", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_UP)
		idle(5_000)
		assertEquals(0, english)
		save("17-countdown-stopped")
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(1, told)
	}

	@Test
	fun `a report that waits says so`() {
		val home = Home(rows = listOf(Row("new", "חדש", items = names.mapIndexed { i, name -> card("n$i", name) })))
		show { HomeScreen(home, chrome, memory, window, CardActions()) }
		window.message = "אין חיבור כרגע. הדיווח נשמר ויישלח לבד"
		idle()
		save("18-report-waits")
	}
}
