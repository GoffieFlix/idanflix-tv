package org.jellyfin.androidtv.idanflix

import android.view.KeyEvent
import androidx.compose.ui.text.input.KeyboardType
import org.jellyfin.androidtv.idanflix.ui.WaitScreen
import org.jellyfin.androidtv.idanflix.data.Browse
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Genre
import org.jellyfin.androidtv.idanflix.data.Home
import org.jellyfin.androidtv.idanflix.data.Row
import org.jellyfin.androidtv.idanflix.ui.AboutScreen
import org.jellyfin.androidtv.idanflix.ui.AccessibilityScreen
import org.jellyfin.androidtv.idanflix.ui.BrowseScreen
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.ChoiceDialog
import org.jellyfin.androidtv.idanflix.ui.Chrome
import org.jellyfin.androidtv.idanflix.ui.DownScreen
import org.jellyfin.androidtv.idanflix.ui.Episode
import org.jellyfin.androidtv.idanflix.ui.Field
import org.jellyfin.androidtv.idanflix.ui.FormScreen
import org.jellyfin.androidtv.idanflix.ui.HomeScreen
import org.jellyfin.androidtv.idanflix.ui.Keyboard
import org.jellyfin.androidtv.idanflix.ui.Picture
import org.jellyfin.androidtv.idanflix.ui.PairScreen
import org.jellyfin.androidtv.idanflix.ui.PictureScreen
import org.jellyfin.androidtv.idanflix.ui.PictureTheme
import org.jellyfin.androidtv.idanflix.ui.PinScreen
import org.jellyfin.androidtv.idanflix.ui.ProfileEntry
import org.jellyfin.androidtv.idanflix.ui.SearchScreen
import org.jellyfin.androidtv.idanflix.ui.Season
import org.jellyfin.androidtv.idanflix.ui.Section
import org.jellyfin.androidtv.idanflix.ui.SettingsActions
import org.jellyfin.androidtv.idanflix.ui.SettingsScreen
import org.jellyfin.androidtv.idanflix.ui.SettingsValues
import org.jellyfin.androidtv.idanflix.ui.SignInScreen
import org.jellyfin.androidtv.idanflix.ui.TitleActions
import org.jellyfin.androidtv.idanflix.ui.TitlePage
import org.jellyfin.androidtv.idanflix.ui.TitleScreen
import org.jellyfin.androidtv.idanflix.ui.TogetherScreen
import org.jellyfin.androidtv.idanflix.ui.WhoScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The screens with made-up titles, at 1920 x 1080 in Hebrew: what they look like (saved as pictures) and how the
 * remote moves through them.
 */
class ScreenTests : ScreenBase("2026-12-24 — first TV version") {
	private fun homeScreen(actions: CardActions = CardActions()) = show {
		HomeScreen(home, chrome, memory, window, actions)
	}

	@Test
	fun home() {
		homeScreen()
		assertEquals("hero/play", memory.focused)
		save("01-home")

		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("continue/e1", memory.focused)
		save("02-home-continue")

		// right to left: left goes forward in a row
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		assertEquals("continue/e2", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("picks/p1", memory.focused)
		save("03-home-picks")

		// coming back to a row returns to the same card
		press(KeyEvent.KEYCODE_DPAD_UP)
		assertEquals("continue/e2", memory.focused)
		// the end of a row is a wall, not a way out
		repeat(8) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
		assertEquals("continue/e1", memory.focused)

		// across the buttons of the hero and across the top bar
		press(KeyEvent.KEYCODE_DPAD_UP)
		assertEquals("hero/play", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		assertEquals("hero/info", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_UP)
		assertEquals("tab/HOME", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		assertEquals("tab/MOVIES", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("hero/info", memory.focused)
	}

	@Test
	fun `holding OK opens the menu, Back closes it and the focus returns`() {
		var opened: Card? = null
		homeScreen(CardActions(open = { opened = it }))
		press(KeyEvent.KEYCODE_DPAD_DOWN)

		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals("e1", opened?.id)

		press(KeyEvent.KEYCODE_DPAD_CENTER, hold = 900)
		assertEquals("menu/play", memory.focused)
		save("04-long-press")

		press(KeyEvent.KEYCODE_BACK)
		assertEquals("continue/e1", memory.focused)
	}

	@Test
	fun `a finger that stays on OK opens the menu and chooses nothing in it`() {
		var played: Card? = null
		homeScreen(CardActions(play = { played = it }))
		press(KeyEvent.KEYCODE_DPAD_DOWN)

		hold(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals("menu/play", memory.focused)
		assertNull(played)

		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals("e1", played?.id)
	}

	@Test
	fun `the menu of a card high on the screen is all on the screen`() {
	
		show {
			HomeScreen(home.copy(hero = null), chrome, memory, window, CardActions())
		}
		press(KeyEvent.KEYCODE_DPAD_CENTER, hold = 900)
		assertEquals("menu/play", memory.focused)
		save("25-long-press-high")
	}

	@Test
	fun `a family of twelve reaches the settings in the quick switch`() {
		val many = Chrome("איתן", (1..12).map { ProfileEntry("$it", "בן משפחה $it", emptyList(), current = it == 1) }, clock = "20:47")
		show { HomeScreen(home, many, memory, window, CardActions()) }
		memory.focus("user")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		repeat(14) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
		assertEquals("who-menu/about", memory.focused)
		save("26-switch-large-family")
	}

	@Test
	fun `stop following removes the card, offers undo and keeps a focus`() {
		homeScreen(CardActions(hide = { _, _ -> "הוסר מ\"להמשיך לצפות\"" }))
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER, hold = 900)
		repeat(8) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
		assertEquals("menu/hide", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals("undo", memory.focused)
		save("05-undo")
		idle(11_000)
		assertEquals("continue/e2", memory.focused)
	}

	@Test
	fun `quick switch`() {
		homeScreen()
		press(KeyEvent.KEYCODE_DPAD_UP)
		memory.focused = "user"
		memory.again()
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		save("06-switch-profile")
		press(KeyEvent.KEYCODE_BACK)
		assertEquals("user", memory.focused)
	}

	@Test
	fun title() {
		show { TitleScreen(titlePage, chrome, memory, window, TitleActions(), CardActions()) }
		assertEquals("title/play", memory.focused)
		save("07-title")
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		assertEquals("title/trailer", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("season0", memory.focused?.substringBefore('/'))
		save("08-title-episodes")
	}

	@Test
	fun `a series with many seasons loads only the ones around the focus`() {
		val seen = mutableSetOf<String>()
		val long = TitlePage(
			card = titlePage.card, facts = "", overview = "", playLabel = "נגן",
			seasons = (0 until 30).map { s ->
				Season("עונה ${s + 1}", (0 until 8).map { Episode(card("s${s}e$it", "פרק $it"), "art://$s/$it") })
			},
		)
		show(artwork = { url -> url?.let { seen += it; fake(it) } }) {
			TitleScreen(long, chrome, memory, window, TitleActions(), CardActions())
		}
		val pictures = { seen.count { "/" in it.removePrefix("art://") } }
		assertTrue("${pictures()} pictures at the start", pictures() in 1..40)

		repeat(12) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
		assertEquals("season10/s10e0", memory.focused)
		save("24-many-seasons")
		assertTrue("the last season is not loaded", seen.none { it.startsWith("art://29/") })
		repeat(9) { press(KeyEvent.KEYCODE_DPAD_UP) }
		assertEquals("season1/s1e0", memory.focused)
	}

	@Test
	fun `the pencil beside a name opens what can be done with that profile`() {
		val done = mutableListOf<String>()
		show { WhoScreen(people, memory, { done += "pick $it" }, {}, { done += "edit $it" }) }
		val first = people.first().id
		memory.focus("who/$first")
		idle()
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("edit/$first", memory.focused)
		save("27-pencil")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_UP)
		assertEquals("who/$first", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("edit $first", "pick $first"), done)
	}

	@Test
	fun `waiting is an animation, still when less motion was asked for`() {
		show { WaitScreen() }
		idle(900)
		save("28-waiting")
		show(Comfort(lessMotion = true)) { WaitScreen("מתחברים") }
		idle(900)
		save("29-waiting-still")
	}

	@Test
	fun who() {
		show { WhoScreen(people, memory, {}, {}, {}) }
		save("09-who-is-watching")
	}

	@Test
	fun `connect the TV`() {
		show { PairScreen("http://10.0.0.7:41234/k7mw3xqphd", null, memory) {} }
		save("30-connect")
		assertEquals("pair/type", memory.focused)
		show { PairScreen("http://10.0.0.7:41234/k7mw3xqphd", "לא מצאנו שם את IDANFLIX. בדקו את הכתובת", memory) {} }
		save("31-connect-wrong")
	}

	@Test
	fun `sign in`() {
		show { SignInScreen("471906", 4, "http://192.0.2.1:8096/web/#/quickconnect", memory) {} }
		save("10-sign-in")
		// its only button is drawn as chosen: light, not the grey of the digits
		assertEquals("signin/password", memory.focused)
		show { SignInScreen(null, 5, "http://192.0.2.1:8096/web/#/quickconnect", memory, codeOff = true) {} }
		save("22-sign-in-without-code")
	}

	@Test
	fun `name and password with the remote`() {
		memory.focus("form/name")
		show {
			FormScreen("שם וסיסמה", null, "להתחבר", memory, {}) {
				Field("שם", "דנה", memory, "form/name", {})
				Field("סיסמה", "1234", memory, "form/password", {}, KeyboardType.Password) {}
			}
		}
		save("23-name-and-password")
		assertEquals("form/name", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("form/password", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("form/submit", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_UP)
		assertEquals("form/password", memory.focused)
	}

	@Test
	fun search() {
		memory.focused = "key/א"
		show {
			SearchScreen("הים", cards.take(6), Keyboard.HEBREW, chrome, memory, window, CardActions(), {}, {})
		}
		save("11-search")
	}

	@Test
	fun movies() {
		show {
			BrowseScreen(
				false, Browse(genres, rows = listOf(Row("new", "חדשים", items = cards)), all = cards + cards.map { it.copy(id = it.id + "b") }),
				Section.ALL, null, null, chrome, memory, window, CardActions(),
			)
		}
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		save("12-movies")
	}

	@Test
	fun settings() {
		show { SettingsScreen(SettingsValues(), chrome, memory, SettingsActions()) }
		save("13-settings")
	}

	@Test
	fun accessibility() {
		val large = Comfort(textScale = 1.3f, highContrast = true)
		show(large) { AccessibilityScreen(SettingsValues(comfort = large), chrome, memory, SettingsActions()) }
		save("14-accessibility-large-text")
	}

	@Test
	fun about() {
		show { AboutScreen("0.1.0", chrome, memory, SettingsActions()) }
		save("15-about")
	}

	@Test
	fun `server down`() {
		show { DownScreen(false, memory) {} }
		save("16-server-down")
	}

	@Test
	fun `a wrong address can be changed from the server down screen`() {
		var asked = false
		show { DownScreen(false, memory, onAddress = { asked = true }) {} }
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(true, asked)
	}

	@Test
	fun `ask together`() {
		show {
			ChoiceDialog(
				"התחלתם את תחנה אחרונה ביחד",
				listOf("ביחד, בפרופיל איתן ונועה" to {}, "רק אני" to {}), memory, {},
				text = "איך לצפות עכשיו? נשאל רק פעם אחת על הסדרה הזאת.",
				details = listOf(null, "המקום שלכם ביחד יישמר"),
			)
		}
		save("17-together-or-alone")
	}

	@Test
	fun `create a shared profile`() {
		show { TogetherScreen(people.filterNot { it.shared }, setOf("1", "2"), false, null, memory, {}, {}) }
		save("18-create-shared")
	}

	@Test
	fun `picture and code`() {
		show {
			PictureScreen(
				"איתן",
				listOf("animals", "sweets").map { theme -> PictureTheme(theme, (1..9).map { Picture("$theme/$it", "art://$theme$it") }) },
				memory,
			) {}
		}
		save("19-choose-picture")
		show { PinScreen("איתן", "12", null, memory) {} }
		save("20-code")
	}

	@Test
	fun `large text on the home page`() {
		show(Comfort(textScale = 1.3f)) { HomeScreen(home, chrome, memory, window, CardActions()) }
		save("21-home-large-text")
	}

	// -- made-up titles

	private val cards = listOf(
		"הים השקט", "תחנה אחרונה", "The Northern Line", "גן הזיכרון", "מפת הרוחות", "אור ראשון", "הבית שעל הגבעה",
	).mapIndexed { i, name -> card("m$i", name) }

	private val home = Home(
		hero = card("m0", "הים השקט").copy(
			overview = "חוקרת ימים צעירה יוצאת אל אי שאיש לא חזר ממנו, ומגלה שם תחנת מחקר שעדיין משדרת.",
			genres = listOf("הרפתקאות"), hebrew = "ready",
		),
		rows = listOf(
			Row(
				"continue", "להמשיך לצפות", "wide",
				listOf(
					card("e1", "תחנה אחרונה", "עונה 2, פרק 4 · נשארו 21 דקות", .58f, series = true),
					card("e2", "The Northern Line", "הפרק הבא · עונה 4, פרק 3", series = true),
					card("e3", "גן הזיכרון", "עונה 1, פרק 5 · נשארו 12 דקות", .74f, series = true),
					card("e4", "מפת הרוחות", "נשארו 40 דקות", .18f),
					card("e5", "אור ראשון", "נשארו 52 דקות", .48f),
				),
			),
			Row(
				"picks", "מומלצי איתן", items = cards.mapIndexed { i, it ->
					it.copy(id = "p${i + 1}", note = "קליל, מצחיק, ופרקים קצרים.", type = "series")
				},
			),
			Row("foryou", "בשבילך", items = cards.reversed()),
		),
	)

	private val genres = listOf("אקשן", "קומדיה", "דרמה", "מתח").mapIndexed { i, name -> Genre("$i", name) }

	private val titlePage = TitlePage(
		card = card("s1", "תחנה אחרונה", series = true),
		facts = "2025 · 2 עונות · דרמה · כתוביות בעברית",
		overview = "עשרים שנה אחרי שהרכבת האחרונה יצאה, מנהלת התחנה מגלה שמישהו עדיין קונה כרטיסים.",
		playLabel = "להמשיך, עונה 1, פרק 3",
		hasTrailer = true,
		seasons = listOf(
			Season(
				"עונה 1",
				listOf("נצפה" to 1f, "נצפה" to 1f, "נשארו 38 דקות" to .46f, "46 דקות" to null, "59 דקות" to null)
					.mapIndexed { i, (line, progress) ->
						Episode(card("x$i", "פרק ${i + 1}", line, progress).copy(type = "episode"), "art://ep$i")
					},
			),
		),
		similar = Row("like", "אם אהבת את זה, אולי יעניין אותך", items = cards),
	)
}
