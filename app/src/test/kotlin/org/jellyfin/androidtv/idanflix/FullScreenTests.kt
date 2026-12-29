package org.jellyfin.androidtv.idanflix

import org.jellyfin.androidtv.idanflix.data.Comfort
import org.junit.Assert.assertTrue
import android.graphics.Color
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.jellyfin.androidtv.idanflix.ui.Tab
import org.jellyfin.androidtv.idanflix.ui.Chrome
import org.jellyfin.androidtv.idanflix.data.Actor
import org.jellyfin.androidtv.idanflix.data.Browse
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Collection
import org.jellyfin.androidtv.idanflix.data.Genre
import org.jellyfin.androidtv.idanflix.data.Home
import org.jellyfin.androidtv.idanflix.data.Note
import org.jellyfin.androidtv.idanflix.data.Row
import org.jellyfin.androidtv.idanflix.ui.BrowseScreen
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.FinishedScreen
import org.jellyfin.androidtv.idanflix.ui.HomeScreen
import org.jellyfin.androidtv.idanflix.ui.MessageScreen
import org.jellyfin.androidtv.idanflix.ui.PersonScreen
import org.jellyfin.androidtv.idanflix.ui.Section
import org.jellyfin.androidtv.idanflix.ui.SortBy
import org.jellyfin.androidtv.idanflix.ui.TitleActions
import org.jellyfin.androidtv.idanflix.ui.TitlePage
import org.jellyfin.androidtv.idanflix.ui.TitleScreen
import org.jellyfin.androidtv.idanflix.ui.arranged
import org.jellyfin.androidtv.idanflix.data.Look
import org.jellyfin.androidtv.idanflix.ui.UpdateDialog
import org.junit.Assert.assertEquals
import org.junit.Test
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import org.jellyfin.androidtv.idanflix.ui.LocalArtwork

/** The parts that complete the app: the owner's words, actors, sorting, the end of a season. */
class FullScreenTests : ScreenBase("2026-12-25 — full screens") {
	private val names = listOf("נשמה", "דיונה", "אופנהיימר", "רובוט הבר", "ברבי", "גלדיאטור", "קוקו", "לוקה")
	private val films = names.mapIndexed { i, name -> card("f$i", name).copy(year = 2018 + i) }
	private val series = card("s1", "לופין", series = true)
	private val done = mutableListOf<String>()

	@Test
	fun `a section moves below its bar and leaves one unchanged top menu with the focus on the section`() {
		var section by mutableStateOf(Section.ALL)
		val browse = Browse(all = films, collections = listOf(Collection("set", "אוסף", films)))
		timedShow {
			BrowseScreen(false, browse, section, null, null, chrome, memory, window, CardActions(), onSection = { section = it })
		}
		val before = pixels()
		memory.focus("section/COLLECTIONS")
		section = Section.COLLECTIONS
		tick(224)
		assertTrue(memory.movement.busy)
		val during = pixels()
		for (y in 20 until 120) for (x in 0 until before.width) {
			assertEquals("the menu at $x,$y", before.getPixel(x, y), during.getPixel(x, y))
		}
		assertEquals("section/COLLECTIONS", memory.focused)
		tick(640)
		assertEquals(false, memory.movement.busy)
		memory.focus("set/f0")
		tick(80)
		assertEquals("set/f0", memory.focused)
	}

	@Test
	fun `the genre that slides out keeps its own cards until it is gone`() {
		val drama = Genre("d", "דרמה")
		val action = Genre("a", "אקשן")
		fun rows(id: String) = listOf(Row("row-$id", "", items = listOf(films[0].copy(id = id, key = id))))
		var genre by mutableStateOf("d")
		var rows by mutableStateOf<List<Row>?>(rows("old"))
		val there = mutableSetOf<String>()
		timedShow {
			CompositionLocalProvider(LocalArtwork provides { url ->
				url?.let {
					DisposableEffect(it) { there += it; onDispose { there -= it } }
					fake(it)
				}
			}) {
				BrowseScreen(false, Browse(all = films, genres = listOf(drama, action)), Section.GENRES, genre, rows, chrome, memory, window, CardActions())
			}
		}
		assertTrue(there.any { "old" in it })
		genre = "a"
		rows = rows("new")
		tick(224)
		assertTrue(memory.movement.busy)
		assertTrue("the leaving half", there.any { "old" in it })
		assertTrue("the coming half", there.any { "new" in it })
		tick(640)
		assertEquals(false, there.any { "old" in it })
		assertTrue(there.any { "new" in it })
	}

	private fun walk(key: Int, times: Int): Set<String?> = buildSet {
		add(memory.focused)
		repeat(times) {
			press(key)
			add(memory.focused)
		}
	}

	@Test
	fun `the owner's banner and message on the home page`() {
		val home = Home(hero = films[0], rows = listOf(Row("new", "חדש", items = films)), banners = listOf(Note(1, "ביום שישי בבוקר יהיה עדכון קצר")))
		var message by mutableStateOf(false)
		show {
			HomeScreen(home, chrome, memory, window, CardActions())
			if (message) MessageScreen("איתן", "העלינו את כל העונה החדשה", memory) { done += "seen" }
		}
		assertEquals("hero/play", memory.focused)
		save("01-home-banner")
		message = true
		idle()
		assertEquals("message/seen", memory.focused)
		save("02-home-message")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("seen"), done)
	}

	@Test
	fun `a shared home without a large title still has the game`() {
		show { HomeScreen(Home(rows = listOf(Row("new", "חדש", items = films))), chrome, memory, window, CardActions(), onGame = { done += "game" }) }
		memory.focus("hero/game")
		idle()
		save("03-home-no-hero")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("game"), done)
	}

	private val cast = listOf("ג'יימי פוקס", "טינה פיי", "גרהם נורטון").mapIndexed { i, name -> Actor("a$i", name, "תפקיד", "art://a$i".takeIf { i < 2 }) }

	@Test
	fun `every button of a title's page can be reached and works`() {
		val page = TitlePage(
			films[0], "2020 · שעה ו-40 דקות · אנימציה", "מוזיקאי מגלה מה באמת חשוב.", "להמשיך", hasTrailer = true, started = true,
			cast = cast, versions = listOf("1080p", "4K"), similar = Row("like", "אם אהבת את זה, אולי יעניין אותך", items = films.drop(1)),
		)
		val actions = TitleActions(
			versions = { done += "version" },
			actor = { done += it.name },
		)
		show { TitleScreen(page, chrome, memory, window, actions, CardActions()) }
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		val seen = walk(KeyEvent.KEYCODE_DPAD_LEFT, 10) + walk(KeyEvent.KEYCODE_DPAD_RIGHT, 10)
		assertEquals(
			listOf("version", "report", "like", "dislike", "more").map { "title/$it" }.toSet(), seen,
		)
		save("04-title-buttons")
		memory.focus("title/version")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("version"), done)
		repeat(3) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
		assertEquals("cast/a0", memory.focused)
		save("05-title-cast")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals("ג'יימי פוקס", done.last())
	}

	@Test
	fun `the menu of a title's own page takes it out of continue watching`() {
		val actions = CardActions(
			play = { done += "play ${it.start}" }, hide = { card, on -> "הוסר".also { done += "hide ${card.id} $on" } },
		)
		show { TitleScreen(TitlePage(films[0].copy(progress = .4f), "", "", "להמשיך", started = true), chrome, memory, window, TitleActions(), actions) }
		memory.focus("title/more")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals("menu/play", memory.focused)
		save("06-title-more")
		val lines = walk(KeyEvent.KEYCODE_DPAD_DOWN, 8)
		assertEquals(false, "menu/open" in lines)
		memory.focus("menu/start")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		memory.focus("menu/hide")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("play 0", "hide f0 true"), done)
	}

	@Test
	fun `sorting the library and leaving out what was watched`() {
		assertEquals(films.reversed().map { it.id }, films.arranged(SortBy.YEAR, null).map { it.id })
		assertEquals(listOf("f1"), films.take(2).arranged(SortBy.NAME, setOf("f0")).map { it.id })
		var sort by mutableStateOf(SortBy.NAME)
		var watched by mutableStateOf<Set<String>?>(null)
		show {
			BrowseScreen(
				false, Browse(rows = listOf(Row("new", "חדש", items = films)), all = films), Section.ALL, null, null, chrome, memory, window,
				CardActions(), sort = sort, onSort = { sort = it }, watched = watched, onUnwatched = { watched = setOf("f0", "f7") },
			)
		}
		save("10-sort")
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("sort/NAME", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals("sort/unwatched", memory.focused)
		save("11-sorted-unwatched")
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_RIGHT)
		assertEquals(true, memory.focused?.startsWith("all0/"))
	}

	@Test
	fun `more with an actor`() {
		var titles by mutableStateOf<List<Card>?>(null)
		show { PersonScreen("ג'יימי פוקס", titles, chrome, memory, window, CardActions(open = { done += it.name })) }
		titles = films
		// a TV draws all the time, and only what was drawn once can take the focus
		repeat(6) { idle(100) }
		save("12-actor")
		assertEquals("with0/f0", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("נשמה"), done)
		// up skips the name, which is not a button
		press(KeyEvent.KEYCODE_DPAD_UP)
		assertEquals("user", memory.focused)
	}

	@Test
	fun `the end of a season`() {
		show {
			FinishedScreen(
				series, 1, Row("like", "", items = films), chrome, memory, window, CardActions(open = { done += it.name }),
				onLike = { done += "like $it" }, onSeries = { done += "series" },
			)
		}
		assertEquals("done/like", memory.focused)
		save("13-season-finished")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("like true", "נשמה"), done)
	}

	@Test
	fun `one of a shared profile's people did not see it`() {
		val actions = CardActions(
			look = { Look(watched = true) }, members = listOf(1 to "איתן", 2 to "נועה"),
			notSeen = { card, member -> true.also { done += "${card.id} $member" } },
		)
		show { TitleScreen(TitlePage(films[0], "", "", "נגן"), chrome, memory, window, TitleActions(), actions) }
		memory.focus("title/more")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		memory.focus("menu/asleep")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		save("14-not-seen")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("f0 2"), done)
	}

	@Test
	fun `a new version can wait, and in the end cannot`() {
		var wait by mutableStateOf(true)
		show {
			HomeScreen(Home(hero = films[0], rows = listOf(Row("new", "חדש", items = films))), chrome, memory, window, CardActions())
			UpdateDialog(wait, memory, { done += "update" }) { done += "later" }
		}
		memory.focus("dialog/0")
		idle()
		save("15-update")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("update", "later"), done)
		wait = false
		idle()
		memory.focus("dialog/0")
		idle()
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("dialog/0", memory.focused)
	}

	@Test
	fun `fast steps up end at the top of the page`() {
		val rows = List(5) { Row("r$it", "שורה $it", items = films.map { film -> film.copy(id = "${film.id}-$it") }) }
		show { HomeScreen(Home(hero = films[0], rows = rows), chrome, memory, window, CardActions()) }
		repeat(5) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
		assertEquals(true, memory.scroll.value > 0)
		repeat(8) {
			activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP))
			activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_UP))
			idle(32)
		}
		idle(1500)
		assertEquals(0, memory.band)
		assertEquals(0, memory.scroll.value)
		assertEquals("tab/HOME", memory.focused)
	}

	@Test
	fun `down from the collections tab lands on the first card, then where the row was left`() {
		val browse = Browse(genres = listOf(Genre("g", "דרמה")), collections = listOf(Collection("c", "אוסף", films)), all = films)
		show { BrowseScreen(false, browse, Section.COLLECTIONS, null, null, chrome, memory, window, CardActions()) }
		memory.focus("section/COLLECTIONS")
		idle()
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("c/f0", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		assertEquals("c/f1", memory.focused)
		memory.focus("section/COLLECTIONS")
		idle()
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("c/f1", memory.focused)
	}

	@Test
	fun `up from the films page comes to its own tab`() {
		show {
			BrowseScreen(
				false, Browse(rows = listOf(Row("new", "חדש", items = films)), all = films), Section.ALL, null, null, chrome, memory, window, CardActions(),
			)
		}
		memory.focus("new/f3")
		idle()
		repeat(3) { press(KeyEvent.KEYCODE_DPAD_UP) }
		assertEquals("tab/MOVIES", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		assertEquals("tab/SERIES", memory.focused)
		// and down goes back into the page
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("in the page, not on ${memory.focused}", true, memory.focused?.startsWith("tab/") == false && memory.focused != "user")
	}

	private fun tap(key: Int) {
		activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
		activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
		idle(64)
	}

	@Test
	fun `resting on a tab opens it without OK, passing over one does not`() {
		val reached = mutableListOf<Tab>()
		val top = Chrome(name = "איתן", profiles = people, clock = "20:47", onReach = { reached += it })
		show { BrowseScreen(false, Browse(all = films), Section.ALL, null, null, top, memory, window, CardActions()) }
		memory.focus("tab/MOVIES")
		idle()
		assertEquals("the open one does not open again", emptyList<Tab>(), reached)
		// series on the way to search. A rest is timed on the real clock: on a busy PC a tap can be as long as one
		val quick = (1..8).any {
			memory.focus("tab/MOVIES")
			idle()
			reached.clear()
			val longest = (1..2).maxOf {
				val from = System.nanoTime()
				tap(KeyEvent.KEYCODE_DPAD_LEFT)
				(System.nanoTime() - from) / 1_000_000
			}
			idle()
			longest < 200
		}
		assertTrue("no try was quick enough to say anything", quick)
		assertEquals("tab/SEARCH", memory.focused)
		assertEquals(listOf(Tab.SEARCH), reached)
	}

	@Test
	fun `the fill goes with the arrow at once, before the page opens`() {
		val reached = mutableListOf<Tab>()
		val top = Chrome(name = "איתן", profiles = people, clock = "20:47", onReach = { reached += it })
		show { BrowseScreen(false, Browse(all = films), Section.ALL, null, null, top, memory, window, CardActions()) }
		memory.focus("tab/MOVIES")
		idle()
		// along the top edge of the pills, above the letters
		fun white() = pixels().let { screen -> (600..1320).filter { Color.green(screen.getPixel(it, 56)) > 200 } }
		val movies = white()
		activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
		activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT))
		idle(112)
		val way = white()
		assertEquals("no page opened yet", emptyList<Tab>(), reached)
		assertTrue("moving: ${movies.first()} to ${way.first()}", way.first() < movies.first())
		save("18-slide-on-the-way")
		idle(400)
		val series = white()
		assertTrue("all of it has moved: ${series.last()}, ${movies.first()}", series.last() < movies.first() + 20)
		assertEquals(listOf(Tab.SERIES), reached)
		// the page it opened did not come: back in the page, the open tab is marked again
		memory.focus("section/ALL")
		idle()
		assertTrue(white().last() > movies.last() - 20)
	}

	@Test
	fun `the fill of the genres goes with the arrow, and with less motion it is there at once`() {
		var genre by mutableStateOf("g1")
		val browse = Browse(genres = (1..30).map { Genre("g$it", "ז'אנר $it") }, all = films)
		show(Comfort(lessMotion = true)) {
			BrowseScreen(
				false, browse, Section.GENRES, genre, listOf(Row("r", "", items = films)), chrome, memory, window, CardActions(),
				onGenre = { genre = it.id },
			)
		}
		memory.focus("genre/g1")
		idle()
		// a long way, past the edge of the screen: the mark comes along
		repeat(14) { tap(KeyEvent.KEYCODE_DPAD_LEFT) }
		idle()
		assertEquals("genre/g15", memory.focused)
		assertEquals("g15", genre)
		save("19-slide-genres")
	}

	@Test
	fun `a tab does not open again when a message over it closes`() {
		val reached = mutableListOf<Tab>()
		val top = Chrome(name = "איתן", profiles = people, clock = "20:47", onReach = { reached += it })
		show { BrowseScreen(false, Browse(all = films), Section.ALL, null, null, top, memory, window, CardActions()) }
		memory.focus("tab/SERIES")
		idle()
		assertEquals(listOf(Tab.SERIES), reached)
		memory.focused = "message"
		idle()
		memory.focus("tab/SERIES")
		idle()
		assertEquals(listOf(Tab.SERIES), reached)
	}

	@Test
	fun `parts and genres open without OK, and coming down lands on the open one`() {
		var section by mutableStateOf(Section.GENRES)
		var genre by mutableStateOf("g3")
		val browse = Browse(genres = (1..4).map { Genre("g$it", "ז'אנר $it") }, collections = listOf(Collection("c", "אוסף", films)), all = films)
		show {
			BrowseScreen(
				false, browse, section, genre, listOf(Row("r", "", items = films)), chrome, memory, window, CardActions(),
				onSection = { section = it }, onGenre = { genre = it.id },
			)
		}
		memory.focus("tab/MOVIES")
		idle()
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		idle()
		assertEquals("section/GENRES", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		idle()
		assertEquals("genre/g3", memory.focused)
		assertEquals("nothing was changed on the way", Section.GENRES to "g3", section to genre)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		idle()
		assertEquals("g4", genre)
		assertEquals("genre/g4", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_UP)
		assertEquals("section/GENRES", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		assertEquals("section/COLLECTIONS", memory.focused)
		idle()
		assertEquals(Section.COLLECTIONS, section)
		save("17-follow-collections")
	}

}
