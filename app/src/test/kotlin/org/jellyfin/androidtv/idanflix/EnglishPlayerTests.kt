package org.jellyfin.androidtv.idanflix

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.HistoryRequest
import org.jellyfin.androidtv.idanflix.data.Language
import org.jellyfin.androidtv.idanflix.data.Row
import org.jellyfin.androidtv.idanflix.player.Choice
import org.jellyfin.androidtv.idanflix.player.Film
import org.jellyfin.androidtv.idanflix.player.Mode
import org.jellyfin.androidtv.idanflix.player.Neighbour
import org.jellyfin.androidtv.idanflix.player.NextCard
import org.jellyfin.androidtv.idanflix.player.PlayerModel
import org.jellyfin.androidtv.idanflix.player.PlayerScreen
import org.jellyfin.androidtv.idanflix.player.Playing
import org.jellyfin.androidtv.idanflix.player.Scene
import org.jellyfin.androidtv.idanflix.player.UpstreamFilm
import org.jellyfin.androidtv.idanflix.player.WallClock
import org.jellyfin.androidtv.idanflix.player.beforeNext
import org.jellyfin.androidtv.idanflix.player.delta
import org.jellyfin.androidtv.idanflix.player.shiftText
import org.jellyfin.androidtv.idanflix.ui.AboutScreen
import org.jellyfin.androidtv.idanflix.ui.AccessibilityScreen
import org.jellyfin.androidtv.idanflix.ui.AwayDialog
import org.jellyfin.androidtv.idanflix.ui.CONTACT
import org.jellyfin.androidtv.idanflix.ui.SOURCE
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.Chrome
import org.jellyfin.androidtv.idanflix.ui.DeleteHistoryQuestion
import org.jellyfin.androidtv.idanflix.ui.FinishedScreen
import org.jellyfin.androidtv.idanflix.ui.FirstStartScreen
import org.jellyfin.androidtv.idanflix.ui.LicencesScreen
import org.jellyfin.androidtv.idanflix.ui.LoadingScreen
import org.jellyfin.androidtv.idanflix.ui.PrivacyScreen
import org.jellyfin.androidtv.idanflix.ui.ProfileEntry
import org.jellyfin.androidtv.idanflix.ui.SafeHomeScreen
import org.jellyfin.androidtv.idanflix.ui.SettingsActions
import org.jellyfin.androidtv.idanflix.ui.SettingsScreen
import org.jellyfin.androidtv.idanflix.ui.SettingsValues
import org.jellyfin.androidtv.idanflix.ui.StillWatchingScreen
import org.jellyfin.androidtv.idanflix.ui.UpdateDialog
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import java.util.UUID

/** A film as the player shows it to a person who reads English. */
private class EnglishFilm : Film by FakeFilm() {
	override fun subtitleChoices() = listOf(
		Choice("1", "Hebrew", chosen = true), Choice("2", "English"), Choice("3", "French"), Choice("-1", "No subtitles"),
	)
	override fun audioChoices() = listOf(Choice("3", "English", "5.1", chosen = true))
	override fun qualityChoices() = listOf(Choice("100", "Full quality", "1080p", chosen = true), Choice("4", "Medium", "720p"))
	override fun speedChoices() = listOf(Choice("1.0", "Normal", chosen = true), Choice("1.25", "1.25"))
	override fun pictureChoices() = listOf(Choice("FIT", "Whole picture", chosen = true))
	override fun stats() = listOf("Playback method" to "Direct Play", "Buffered" to "42 s")
}

/** The player, the settings and the screens around them in English: nothing in Hebrew, seen or read aloud. */
@Config(qualifiers = "en-rUS-w960dp-h540dp-land-xhdpi")
class EnglishPlayerTests : ScreenBase("2026-12-26 — english") {
	private val comfort = Comfort().inEnglish(true)
	private val values = SettingsValues(comfort = comfort)
	private val eitan = Chrome("Eitan", listOf(ProfileEntry("1", "Eitan", listOf("art://eitan"), current = true)), clock = "20:47")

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
		show(comfort, content = content)
		words()
		save(picture)
	}

	@Test
	fun settings() = inEnglish("en-01-settings") { SettingsScreen(values, eitan, memory, SettingsActions(), code = true) }

	@Test
	fun accessibility() = inEnglish("en-02-accessibility") { AccessibilityScreen(values, eitan, memory, SettingsActions()) }

	@Test
	fun aboutAndLicences() {
		inEnglish("en-03-about") { AboutScreen("1.0", eitan, memory, SettingsActions()) }
		inEnglish("en-04-licences") { LicencesScreen("GNU GENERAL PUBLIC LICENSE", memory) }
		assertTrue(words().any { it.endsWith("It is here: $SOURCE. You can also ask for it at: $CONTACT.") })
	}

	@Test
	fun privacy() {
		inEnglish("en-05-privacy") { PrivacyScreen(memory, HistoryRequest.NONE) }
		assertTrue(words().any { "through the page $CONTACT" in it })
		inEnglish("en-06-privacy-question") {
			PrivacyScreen(memory, HistoryRequest.REFUSED)
			DeleteHistoryQuestion(memory, {}, {})
		}
	}

	@Test
	fun safeUpdateAndFirstStart() {
		inEnglish("en-07-safe-home") { SafeHomeScreen(listOf(card("1", "Lupin")), memory, {}, {}, {}) }
		inEnglish("en-08-update") { UpdateDialog(true, memory, {}, {}) }
		inEnglish("en-09-first-start") { FirstStartScreen(memory) {} }
	}

	@Test
	fun loadingAwayAndStillWatching() {
		inEnglish("en-10-loading") { LoadingScreen("Lupin", 2, null, memory) {} }
		inEnglish("en-11-away") { AwayDialog("Lupin", reported = true, memory, onClose = {}, onTell = {}) }
		inEnglish("en-12-still-watching") { StillWatchingScreen("Lupin, season 2, episode 1", memory, {}, {}) }
	}

	@Test
	fun finishedAndNext() {
		inEnglish("en-13-finished") {
			FinishedScreen(
				card("s", "The Diplomat", series = true), 1, Row("like", "", items = listOf(card("1", "Lupin"))), eitan,
				memory, window, CardActions(), onLike = {}, onSeries = {},
			)
		}
		inEnglish("en-14-next") { NextCard("Season 4, episode 3", "p3", null, memory, {}, {}) }
	}

	@Test
	fun everyPartOfThePlayer() {
		val film = EnglishFilm()
		val model = PlayerModel(film) { 0L }
		model.statsOn = true
		show(comfort) {
			Box(Modifier.fillMaxSize().background(Color(0xFF3B4650)))
			PlayerScreen(
				model, film,
				Playing(
					"The Diplomat", "Season 4, episode 2", Neighbour("Season 4, episode 1", "p1"),
					Neighbour("Season 4, episode 3", "p3"), scenes = listOf(Scene(0, "Opening"), Scene(60_000, "The summit")),
				),
				WallClock("20:47", "21:21"), memory,
			)
		}
		listOf(
			Mode.CONTROLS, Mode.SUBTITLES, Mode.SYNC, Mode.LOOK, Mode.MOVE, Mode.QUALITY, Mode.JUMP, Mode.SCENES,
			Mode.REPORT_SUBTITLES, Mode.REPORT_FILM,
		).forEachIndexed { index, mode ->
			model.open(mode)
			idle()
			val found = words()
			// the two languages of the film stay in front of the others, by their English names
			if (mode == Mode.SUBTITLES) {
				assertTrue("More languages" in found)
				assertFalse("French" in found)
			}
			save("en-${15 + index}-player-${mode.name.lowercase()}")
		}
		model.open(Mode.WATCHING)
		model.key(KeyEvent.KEYCODE_DPAD_RIGHT, true, 1)
		idle()
		words()
		save("en-25-player-search")
	}

	@Test
	fun timesAndPluralsInEnglish() {
		Language.english = true
		assertEquals("1 second forward", delta(1_000))
		assertEquals("20 seconds back", delta(-20_000))
		assertEquals("1 minute back", delta(-60_000))
		assertEquals("45 minutes forward", delta(45 * 60_000))
		assertEquals("No change", shiftText(0))
		assertEquals("0.3 s earlier", shiftText(-300))
		assertEquals("1.2 s later", shiftText(1_200))
		assertEquals("Hebrew", UpstreamFilm.language("he"))
		assertEquals("Unknown language", UpstreamFilm.language("und"))
	}

	@Test
	fun theNextEpisodeSaysWhyInEnglish() {
		Language.english = true
		fun episode(number: Int, code: String) = BaseItemDto(
			id = UUID.randomUUID(), type = BaseItemKind.EPISODE, parentIndexNumber = 4, indexNumber = number,
			mediaStreams = listOf(
				mockk<MediaStream> {
					every { type } returns MediaStreamType.SUBTITLE
					every { language } returns code
				},
			),
		)
		assertEquals("This episode doesn't have Hebrew subtitles yet", beforeNext(episode(2, "heb"), episode(3, "eng")))
		assertEquals("Episode 3 is missing, next is episode 4", beforeNext(episode(2, "heb"), episode(4, "heb")))
	}

	@Test
	fun inEnglishTheLeftArrowIsEarlier() {
		Language.english = true
		val film = FakeFilm()
		val model = PlayerModel(film) { 0L }
		model.open(Mode.SYNC)
		model.key(KeyEvent.KEYCODE_DPAD_LEFT, true, 0)
		assertEquals(-100L, film.shift)
		model.key(KeyEvent.KEYCODE_DPAD_RIGHT, true, 0)
		model.key(KeyEvent.KEYCODE_DPAD_RIGHT, true, 0)
		assertEquals(100L, film.shift)
		model.open(Mode.JUMP)
		model.enter()
		assertEquals("Enter a time first", model.refusal)
	}
}
