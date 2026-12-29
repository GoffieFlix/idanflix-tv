package org.jellyfin.androidtv.idanflix

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import org.jellyfin.androidtv.idanflix.data.Actor
import org.jellyfin.androidtv.idanflix.data.Browse
import org.jellyfin.androidtv.idanflix.data.Collection
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Genre
import org.jellyfin.androidtv.idanflix.data.Home
import org.jellyfin.androidtv.idanflix.data.Language
import org.jellyfin.androidtv.idanflix.data.LeavingList
import org.jellyfin.androidtv.idanflix.data.RecapLabel
import org.jellyfin.androidtv.idanflix.data.Row
import org.jellyfin.androidtv.idanflix.data.SeasonRecap
import org.jellyfin.androidtv.idanflix.ui.BrowseScreen
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.CardMenuState
import org.jellyfin.androidtv.idanflix.ui.Chrome
import org.jellyfin.androidtv.idanflix.ui.EnglishOrWait
import org.jellyfin.androidtv.idanflix.ui.Episode
import org.jellyfin.androidtv.idanflix.ui.HomeScreen
import org.jellyfin.androidtv.idanflix.ui.Keyboard
import org.jellyfin.androidtv.idanflix.ui.PersonScreen
import org.jellyfin.androidtv.idanflix.ui.ProfileEntry
import org.jellyfin.androidtv.idanflix.ui.Season
import org.jellyfin.androidtv.idanflix.ui.Section
import org.jellyfin.androidtv.idanflix.ui.TitleActions
import org.jellyfin.androidtv.idanflix.ui.TitlePage
import org.jellyfin.androidtv.idanflix.ui.TitleScreen
import org.jellyfin.androidtv.idanflix.ui.WHO_MENU
import org.jellyfin.androidtv.idanflix.ui.cardKey
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** The home page and the screens around it in English: nothing in Hebrew, seen or read aloud. */
@Config(qualifiers = "en-rUS-w960dp-h540dp-land-xhdpi")
class EnglishHomeTests : ScreenBase("2026-12-26 — english") {
	private val english = Comfort().inEnglish(true)
	private val eitan = Chrome(
		"Eitan", listOf(
			ProfileEntry("1", "Eitan", listOf("art://eitan"), current = true),
			ProfileEntry("2", "Eitan & Dana", listOf("art://eitan", "art://dana"), shared = true),
		),
		clock = "20:47",
	)
	private val film = card("m1", "Lupin", progress = .4f).copy(
		overview = "A thief with a plan.", genres = listOf("Drama"), hebrew = "ready", dubbed = true, line = "12 minutes left",
	)
	private val series = card("s1", "Dark", series = true)
	private val rows = listOf(Row(Content.CONTINUE, "Continue watching", "wide", listOf(film)), Row("series", "Series", "poster", listOf(series)))

	@After
	fun backToHebrew() {
		// gone first, or the theme would put English back
		activity.setContentView(View(activity))
		Language.english = false
	}

	/** Every text and description on the screen; fails on a Hebrew letter. The key to the Hebrew keyboard keeps its letters. */
	private fun words(): List<String> {
		var view: View = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
		while (view !is ViewRootForTest) view = (view as ViewGroup).getChildAt(0)
		fun read(node: SemanticsNode): List<String> =
			node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
				node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
				node.children.flatMap { read(it) }

		val found = read((view as ViewRootForTest).semanticsOwner.unmergedRootSemanticsNode)
		assertTrue(found.isNotEmpty())
		assertEquals(emptyList<String>(), found.filter { it != Keyboard.HEBREW.label && it.any { letter -> letter in 'א'..'ת' } })
		return found
	}

	private fun inEnglish(picture: String, content: @Composable BoxScope.() -> Unit): List<String> {
		show(english, content = content)
		val found = words()
		save(picture)
		return found
	}

	private fun home() = inEnglish("en-30-home") {
		HomeScreen(Home(hero = film, rows = rows), eitan, memory, window, CardActions(), onGame = {})
	}

	@Test
	fun homePage() {
		val found = home()
		assertTrue("Add to our list" in found)
		assertTrue(found.any { "Hebrew subtitles" in it && "Dubbed in Hebrew" in it })
	}

	@Test
	fun cardMenu() {
		window.open(film, Content.CONTINUE, cardKey(Content.CONTINUE, film))
		assertTrue("Remove from Continue watching" in inEnglish("en-31-card-menu") {
			HomeScreen(Home(rows = rows), eitan, memory, window, CardActions())
		})
	}

	@Test
	fun quickSwitch() {
		memory.focus(WHO_MENU)
		assertTrue("Switch or add profile" in inEnglish("en-32-quick-switch") {
			HomeScreen(Home(rows = rows), eitan, memory, window, CardActions())
		})
	}

	@Test
	fun movies() {
		val browse = Browse(
			genres = listOf(Genre("g", "Drama")), collections = listOf(Collection("c", "Heists", listOf(film))), all = listOf(film),
		)
		assertTrue("Unwatched only" in inEnglish("en-33-movies") {
			BrowseScreen(false, browse, Section.ALL, null, null, eitan, memory, window, CardActions())
		})
		val leaving = LeavingList(items = listOf(film.copy(days = 3)), canKeep = true)
		inEnglish("en-34-leaving") {
			BrowseScreen(false, browse, Section.LEAVING, null, null, eitan, memory, CardMenuState(), CardActions(), leaving = leaving)
		}
	}

	private val title = TitlePage(
		card = series, facts = "2025 · 2 seasons · Drama", overview = "A town with a secret.", playLabel = "Play",
		seasons = listOf(Season("Season 1", listOf(Episode(card("e1", "Episode 1", "42 minutes"), null)), 1)),
		translating = true, hasTrailer = true, versions = listOf("1080p", "4K"),
		cast = listOf(Actor("a", "Ana Lee", "Detective", null)),
	)

	@Test
	fun titlePage() {
		val recap = SeasonRecap(id = 9, season = 0, label = RecapLabel("תקציר", "Recap of the first part"))
		val found = inEnglish("en-40-title") {
			TitleScreen(title, eitan, memory, window, TitleActions(), CardActions(), listOf(recap))
		}
		assertTrue("Recap of the first part" in found)
		assertTrue("Add to my list" in found)
		memory.focus("report/no_start")
		idle()
		assertTrue("What's not working?" in words())
		save("en-41-title-report")
	}

	@Test
	fun person() {
		inEnglish("en-42-person") { PersonScreen("Ana Lee", listOf(film, series), eitan, memory, window, CardActions()) }
	}

	@Test
	fun englishOrWait() {
		assertTrue("Tell me when the Hebrew is ready" in inEnglish("en-43-english-or-wait") {
			EnglishOrWait("Dark", memory, {}, {}, {})
		}.joinToString())
	}

}
