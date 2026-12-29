package org.jellyfin.androidtv.idanflix

import android.view.KeyEvent
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.Episode
import org.jellyfin.androidtv.idanflix.ui.Season
import org.jellyfin.androidtv.idanflix.ui.TitleActions
import org.jellyfin.androidtv.idanflix.ui.TitlePage
import org.jellyfin.androidtv.idanflix.ui.TitleScreen
import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesAheadScreenTests : ScreenBase("2026-12-28 — upcoming episodes") {
	private fun waits(id: String, name: String, day: String) = Episode(card(id, name).copy(type = "episode", label = day), "art://$id")

	private fun page(name: String) = TitlePage(
		card = card("s1", name, series = true), facts = "2025 · עונה אחת · דרמה · כתוביות בעברית",
		overview = "עשרים שנה אחרי שהרכבת האחרונה יצאה, מנהלת התחנה מגלה שמישהו עדיין קונה כרטיסים. " +
			"היא יוצאת לחפש אותו, ומוצאת עיר שלמה שמחכה לרכבת שלא אמורה להגיע.",
		playLabel = "להמשיך, עונה 1, פרק 2", hasTrailer = true,
		standing = "עונה 1 משודרת כעת", airs = "עונה 1, פרק 3, צפוי ב-9 בינואר",
		seasons = listOf(
			Season(
				"עונה 1", (1..2).map { Episode(card("e$it", "פרק $it", "46 דקות").copy(type = "episode"), "art://e$it") }, 1,
				listOf(waits("n3", "פרק 3", "צפוי ב-9 בינואר"), waits("n4", "פרק 4", "צפוי ב-16 בינואר")),
			),
			Season("עונה 2", emptyList(), 2, listOf(waits("m1", "פרק 1", "צפוי ב-5 בדצמבר 2027"))),
		),
	)

	@Test
	fun `an episode that is not here yet stands after the others and does not play`() {
		val done = mutableListOf<String>()
		show {
			TitleScreen(
				page("תחנה אחרונה"), chrome, memory, window,
				TitleActions(playEpisode = { done += "play ${it.id}" }, notYet = { done += "not yet ${it.id}" }), CardActions(),
			)
		}
		save("01-series-page")
		memory.focus("season0/e2")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		assertEquals("season0/n3", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("play e2", "not yet n3"), done)
		press(KeyEvent.KEYCODE_DPAD_CENTER, 900) // held: there is nothing to do with it
		assertEquals(null, window.menu)
		save("02-coming-episode")
	}

	@Test
	fun `a long name leaves room for the box and all the buttons`() {
		show { TitleScreen(page("התחנה האחרונה של הרכבת שיצאה בלילה ולא חזרה"), chrome, memory, window, TitleActions(), CardActions()) }
		save("03-long-name")
	}
}
