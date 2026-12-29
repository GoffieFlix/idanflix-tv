package org.jellyfin.androidtv.idanflix

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.GameStep
import org.jellyfin.androidtv.idanflix.data.Language
import org.jellyfin.androidtv.idanflix.ui.AutoOffPanel
import org.jellyfin.androidtv.idanflix.ui.Chrome
import org.jellyfin.androidtv.idanflix.ui.DownScreen
import org.jellyfin.androidtv.idanflix.ui.GameChooser
import org.jellyfin.androidtv.idanflix.ui.GamePass
import org.jellyfin.androidtv.idanflix.ui.GameResult
import org.jellyfin.androidtv.idanflix.ui.GameTurn
import org.jellyfin.androidtv.idanflix.ui.Picture
import org.jellyfin.androidtv.idanflix.ui.PictureScreen
import org.jellyfin.androidtv.idanflix.ui.PictureTheme
import org.jellyfin.androidtv.idanflix.ui.PinScreen
import org.jellyfin.androidtv.idanflix.ui.ProfileEntry
import org.jellyfin.androidtv.idanflix.ui.SignInScreen
import org.jellyfin.androidtv.idanflix.ui.TasteScreen
import org.jellyfin.androidtv.idanflix.ui.TogetherScreen
import org.jellyfin.androidtv.idanflix.ui.WhereDialog
import org.jellyfin.androidtv.idanflix.ui.WhoScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Profiles and the game in English: nothing in Hebrew, seen or read aloud. */
@Config(qualifiers = "en-rUS-w960dp-h540dp-land-xhdpi")
class EnglishProfileTests : ScreenBase("2026-12-26 — english") {
	private val comfort = Comfort().inEnglish(true)
	private val family = listOf(
		ProfileEntry("1", "Eitan", listOf("art://eitan"), current = true),
		ProfileEntry("2", "Noa", listOf("art://noa")),
		ProfileEntry("3", "Eitan & Noa", listOf("art://eitan", "art://noa"), shared = true),
	)
	private val top = Chrome("Eitan", family, clock = "20:47")
	@After
	fun backToHebrew() {
		// gone first, or the theme would put English back
		activity.setContentView(View(activity))
		Language.english = false
	}

	/** Every text and description on the screen; fails on a Hebrew letter. */
	private fun words(): List<String> {
		var view: View = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
		while (view !is ViewRootForTest) view = (view as ViewGroup).getChildAt(0)
		fun read(node: SemanticsNode): List<String> =
			node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
				node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
				listOfNotNull(node.config.getOrNull(SemanticsProperties.StateDescription)) +
				node.children.flatMap { read(it) }

		val found = read((view as ViewRootForTest).semanticsOwner.unmergedRootSemanticsNode)
		assertTrue(found.isNotEmpty())
		assertEquals(emptyList<String>(), found.filter { text -> text.any { it in 'א'..'ת' } })
		return found
	}

	private fun inEnglish(picture: String, content: @Composable BoxScope.() -> Unit) {
		memory.focused = null
		show(comfort, content = content)
		words()
		save(picture)
	}

	@Test
	fun whoIsWatchingAndTogether() {
		inEnglish("en-40-who") { WhoScreen(family, memory, {}, {}, {}) }
		assertTrue("Who's watching?" in words())
		inEnglish("en-41-together") { TogetherScreen(family.filterNot { it.shared }, setOf("1", "2"), false, null, memory, {}, {}) }
	}

	@Test
	fun codePictureSignInAndServerDown() {
		inEnglish("en-42-pin") { PinScreen("Eitan", "12", null, memory) {} }
		inEnglish("en-43-picture") {
			PictureScreen(
				"Eitan",
				listOf("animals", "sweets").map { theme -> PictureTheme(theme, (1..9).map { Picture("$theme/$it", "art://$theme$it") }) },
				memory,
			) {}
		}
		inEnglish("en-44-sign-in") { SignInScreen("471906", 4, "http://192.0.2.1:8096/web/#/quickconnect", memory) {} }
		inEnglish("en-45-down") { DownScreen(false, memory, onAddress = {}) {} }
	}

	@Test
	fun autoOff() {
		inEnglish("en-52-auto-off") {
			AutoOffPanel(
				episode = true, times = null, memory = memory, onEnd = {}, onMinutes = {}, onCertain = {}, onTime = {}, onNone = {},
			)
		}
	}

	@Test
	fun theGame() {
		val series = Card(
			id = "g1", type = "series", name = "The Northern Line", year = 2025, genres = listOf("Drama"), hebrew = "ready",
			seasons = 1, episodes = 1,
		)
		val film = Card(id = "g2", name = "The Quiet Sea", year = 2024, minutes = 80)
		inEnglish("en-53-game-chooser") { GameChooser(null, memory) { _, _ -> } }
		inEnglish("en-54-game-turn") { GameTurn("Eitan", GameStep.Pick(0, 1, 5, listOf(series, film), false), memory, {}, {}) }
		words().let {
			assertTrue("1 season, 1 episode" in it)
			assertTrue("1 hour 20 minutes" in it)
		}
		inEnglish("en-55-game-pass") { GamePass("Noa", "Eitan", listOf("art://noa"), memory) {} }
		inEnglish("en-56-game-result") { GameResult(GameStep.End(series, listOf(film), GameStep.How.ALL), 2, memory) }
	}

	@Test
	fun aNewPersonAndWhereWereWe() {
		val titles = (1..6).map { card("t$it", "Title $it") }
		inEnglish("en-57-taste") { TasteScreen(titles, setOf("t1"), memory, {}, {}, {}) }
		inEnglish("en-58-where") {
			WhereDialog(
				"The Diplomat, up to season 4, episode 2.", listOf("Kate learns who was behind the blast."),
				"Continue to episode 3", "Watch the end of episode 2", null, sent = null, memory,
				onDismiss = {}, onNext = {}, onEnd = {}, onWrong = {},
			)
		}
	}

	private fun english(check: () -> Unit) {
		Language.english = true
		try {
			check()
		} finally {
			Language.english = false
		}
	}

}
