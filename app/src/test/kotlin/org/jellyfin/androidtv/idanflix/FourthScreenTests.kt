package org.jellyfin.androidtv.idanflix

import org.jellyfin.androidtv.idanflix.ui.DownScreen
import org.jellyfin.androidtv.idanflix.ui.FirstStartScreen
import org.jellyfin.androidtv.idanflix.ui.SafeHomeScreen
import org.jellyfin.androidtv.idanflix.data.CrashGuard
import org.jellyfin.androidtv.idanflix.ui.Keyboard
import org.jellyfin.androidtv.idanflix.ui.SearchScreen
import org.jellyfin.androidtv.idanflix.ui.TasteScreen
import org.jellyfin.androidtv.idanflix.ui.StillWatchingScreen
import org.jellyfin.androidtv.idanflix.ui.SettingsValues
import org.jellyfin.androidtv.idanflix.ui.SettingsScreen
import org.jellyfin.androidtv.idanflix.ui.AccessibilityScreen
import org.junit.Assert.assertTrue
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.platform.ViewRootForTest
import android.view.ViewGroup
import android.view.View
import org.jellyfin.androidtv.idanflix.ui.SettingsActions
import org.jellyfin.androidtv.idanflix.ui.AboutScreen
import org.jellyfin.androidtv.idanflix.ui.SourceOfferEnglish
import org.jellyfin.androidtv.idanflix.ui.SourceOffer
import org.jellyfin.androidtv.idanflix.ui.PrivacyScreen
import org.jellyfin.androidtv.idanflix.ui.DeleteHistoryQuestion
import org.jellyfin.androidtv.idanflix.ui.LicencesScreen
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.activity.compose.BackHandler
import org.jellyfin.androidtv.idanflix.ui.Season
import org.jellyfin.androidtv.idanflix.ui.Episode
import org.jellyfin.androidtv.idanflix.ui.ChoiceDialog
import org.jellyfin.androidtv.idanflix.ui.RecapScreen
import org.jellyfin.androidtv.idanflix.data.HistoryRequest
import org.jellyfin.androidtv.idanflix.data.RecapLabel
import org.jellyfin.androidtv.idanflix.data.SeasonRecap
import android.view.KeyEvent
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.ui.AutoOffPanel
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.CardMenuState
import org.jellyfin.androidtv.idanflix.ui.TitleActions
import org.jellyfin.androidtv.idanflix.ui.TitlePage
import org.jellyfin.androidtv.idanflix.ui.TitleScreen
import org.jellyfin.androidtv.idanflix.ui.Chrome
import org.jellyfin.androidtv.idanflix.ui.ExtendNotice
import org.jellyfin.androidtv.idanflix.ui.WhoMenu
import org.junit.Assert.assertEquals
import org.junit.Test

/** The fourth round's screens, driven with the remote. */
class FourthScreenTests : ScreenBase("2026-12-25 — fourth screens") {
	@Test
	fun autoOff() {
		var minutes = 0
		show {
			AutoOffPanel(
				episode = true, times = null, memory = memory, onEnd = {}, onMinutes = { minutes = it }, onCertain = {},
				onTime = {}, onNone = {},
			)
		}
		save("44-auto-off")
		repeat(2) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(60, minutes)

		var extended = 0
		show { ExtendNotice(memory) { extended++ } }
		save("45-auto-off-warning")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(1, extended)
	}

	@Test
	fun thePencilInTheNameMenuEditsThatProfile() {
		val done = mutableListOf<String>()
		show { WhoMenu(Chrome(name = "איתן", profiles = people, clock = "20:47", onSwitch = { done += "switch" }, onEdit = { done += it }), memory) }
		memory.focus("who-menu/2")
		idle()
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		assertEquals("who-menu/edit/2", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("2"), done)
		assertEquals("user", memory.focused)
	}

	@Test
	fun theRecapOfTheSeasonBeforeIsOfferedAndCanBeSkipped() {
		val recap = SeasonRecap(4, season = 2, label = RecapLabel("תקציר עונה 1"), seconds = 540, ask = true)
		val episodes = (1..4).map { Episode(Card(id = "e$it", type = "episode", name = "פרק $it", line = "עוד לא נצפה"), null) }
		val series = TitlePage(
			Card(id = "s1", type = "series", name = "נשמה"), "2 עונות · דרמה · כתוביות בעברית", "", "להתחיל, עונה 2 פרק 1",
			seasons = listOf(Season("עונה 2", episodes, 2)),
		)
		var watched = 0L
		show {
			TitleScreen(
				series, chrome, memory, CardMenuState(), TitleActions(recap = { watched = it.id }), CardActions(), listOf(recap),
			)
		}
		memory.focus("season0/recap-4")
		idle()
		save("51-recap-in-season")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(4L, watched)

		var chosen = ""
		show {
			ChoiceDialog(
				"להיזכר לפני שמתחילים?",
				listOf("לצפות בתקציר" to { chosen = "recap" }, "ישר לפרק 1" to { chosen = "episode" }),
				memory, {}, text = "יש תקציר עונה 1. הוא מספר מה קרה עד הסוף.",
				details = listOf("9 דקות, ואז פרק 1 מתחיל", null),
			)
		}
		save("52-recap-question")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals("recap", chosen)

		var skipped = 0
		show { RecapScreen("תקציר עונה 1", "לדלג לפרק 1", memory, { skipped++ }) {} }
		save("53-recap-playing")
		press(KeyEvent.KEYCODE_DPAD_UP)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(1, skipped)
	}

	@Test
	fun aSequelHasItsRecapOnAButton() {
		var watched = 0L
		val film = TitlePage(Card(id = "f2", name = "רובוט הבר 2"), "2026 · אנימציה", "", "נגן")
		val recap = SeasonRecap(9, label = RecapLabel("תקציר הסרט הקודם"), seconds = 300)
		show {
			TitleScreen(film, chrome, memory, CardMenuState(), TitleActions(recap = { watched = it.id }), CardActions(), listOf(recap))
		}
		memory.focus("title/recap")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(9L, watched)
		save("54-recap-of-a-film")
	}

	@Test
	fun privacyOpensFromAboutAndBackReturns() {
		var open by mutableStateOf(false)
		show {
			if (open) {
				BackHandler {
					open = false
					memory.focus("about/privacy")
				}
				PrivacyScreen(memory)
			} else AboutScreen("1.0", chrome, memory, SettingsActions(privacy = { open = true }))
		}
		assertEquals("about/licences", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("about/privacy", memory.focused)
		save("55-about")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals("privacy", memory.focused)
		save("56-privacy")
		press(KeyEvent.KEYCODE_BACK)
		assertEquals("about/privacy", memory.focused)
	}

	@Test
	fun theViewingHistoryIsDeletedOnlyAfterAQuestion() {
		var request by mutableStateOf<HistoryRequest?>(HistoryRequest.NONE)
		var question by mutableStateOf(false)
		show {
			PrivacyScreen(memory, request) { question = true }
			if (question) DeleteHistoryQuestion(memory, {
				question = false
				request = HistoryRequest.ASKED
				memory.focus("privacy")
			}) {
				question = false
				memory.focus("privacy/delete")
			}
		}
		repeat(12) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
		assertEquals("privacy/delete", memory.focused)
		save("57-privacy-delete")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals("dialog/0", memory.focused)
		save("58-privacy-question")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(HistoryRequest.NONE, request)
		assertEquals("privacy/delete", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(HistoryRequest.ASKED, request)
		assertEquals("privacy", memory.focused)
		save("59-privacy-asked")
		// refused: it says so, and one may ask again
		request = HistoryRequest.REFUSED
		repeat(12) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
		assertEquals("privacy/delete", memory.focused)
		save("60-privacy-refused")
	}

	@Test
	fun theLicencesBeginWithTheOfferOfTheSource() {
		show { LicencesScreen("GNU GENERAL PUBLIC LICENSE", memory) }
		val words = buildList {
			fun walk(node: SemanticsNode) {
				node.config.getOrNull(SemanticsProperties.Text)?.forEach { add(it.text) }
				node.children.forEach(::walk)
			}
			walk((composeRoot() as ViewRootForTest).semanticsOwner.rootSemanticsNode)
		}
		assertEquals(listOf("רישיונות וקוד המקור", SourceOffer, SourceOfferEnglish), words.take(3))
		save("57-licences")
	}

	/** Spec 15.3: a screen reader has a name for everything the remote can reach. */
	private fun everythingHasAName() {
		val names = buildList {
			fun walk(node: SemanticsNode) {
				if (SemanticsActions.OnClick in node.config) add(
					node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString().ifBlank {
						node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString()
					}
				)
				node.children.forEach(::walk)
			}
			walk((composeRoot() as ViewRootForTest).semanticsOwner.rootSemanticsNode)
		}
		assertTrue("nothing to press was found", names.isNotEmpty())
		assertTrue("unnamed: $names", names.none { it.isBlank() })
	}

	private fun composeRoot(): View {
		var view: View = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
		while (view !is ViewRootForTest) view = (view as ViewGroup).getChildAt(0)
		return view
	}

	@Test
	fun accessibilityByTheMockup() {
		var values = SettingsValues()
		val actions = SettingsActions(change = { values = it })
		show { AccessibilityScreen(SettingsValues(), chrome, memory, actions) }
		save("57-accessibility")
		assertEquals("a11y/size", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_RIGHT)
		assertEquals(1.15f, values.comfort.textScale)
		repeat(3) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
		assertEquals("a11y/described", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertTrue(values.comfort.audioDescription)
		everythingHasAName()
		show(Comfort(textScale = 1.3f)) { SettingsScreen(SettingsValues(stillWatching = true), chrome, memory, SettingsActions()) }
		save("58-settings-large")
		everythingHasAName()
	}

	@Test
	fun stillWatchingAndANewPerson() {
		var yes = 0
		show { StillWatchingScreen("נשמה, עונה 2 פרק 4", memory, { yes++ }, {}) }
		save("59-still-watching")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(1, yes)
		everythingHasAName()

		var picked = emptyList<String>()
		var done = 0
		val titles = (1..6).map { card("t$it", "סרט $it") }
		show { TasteScreen(titles, setOf("t1", "t3"), memory, { picked += it }, { done++ }, {}) }
		save("60-new-person")
		assertEquals("taste/t1", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("t2"), picked)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertTrue(done == 1 || memory.focused == "taste/skip")
		everythingHasAName()
	}

	@Test
	fun twoCrashesAtStartLeadToTheSafeHome() {
		val store = activity.getSharedPreferences("safety-test", 0)
		var now = 0L
		fun start(version: Int = 1) = CrashGuard(store, version) { now }
		start().crashed(IllegalStateException("x"))
		assertTrue(!start().safe)
		start().crashed(IllegalStateException("x"))
		assertTrue(start().safe)
		start().survived()
		assertTrue("the safe home says nothing about the usual one", start().safe)
		start().tryUsual()
		assertTrue(!start().safe)
		start().crashed(IllegalStateException("x"))
		assertTrue(start().safe)
		assertTrue("an update starts clean", !start(version = 2).safe)
		// a crash late in the evening is not a crash at start
		start(2).let { guard ->
			now = 120_000
			guard.crashed(IllegalStateException("x"))
			guard.crashed(IllegalStateException("x"))
			assertTrue(!guard.safe)
			assertTrue(guard.lastError != null)
		}
		start(2).let { guard ->
			guard.crashed(IllegalStateException("x"))
			guard.survived()
			guard.crashed(IllegalStateException("x"))
			assertTrue(!guard.safe)
		}
	}

	@Test
	fun safeHomeFirstStartAndAWrongClock() {
		var played = 0
		var usual = 0
		val started = listOf(card("s1", "נשמה"), card("s2", "הדרך צפונה"))
		show { SafeHomeScreen(started, memory, { played++ }, {}, { usual++ }) }
		save("62-safe-home")
		assertEquals("safe/s1", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(1, played)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertTrue(memory.focused == "safe/search" || memory.focused == "safe/usual")
		everythingHasAName()
		memory.focused = null
		show { SafeHomeScreen(emptyList(), memory, {}, {}, {}) }
		assertEquals("safe/search", memory.focused)

		var done = 0
		show { FirstStartScreen(memory) { done++ } }
		save("63-first-start")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(1, done)
		everythingHasAName()

		show { DownScreen(false, memory, wrongClock = true) {} }
		save("64-wrong-clock")
		everythingHasAName()
	}

	@Test
	fun `down from the tabs comes to the first letter`() {
		show { SearchScreen("", null, Keyboard.HEBREW, chrome, memory, window, CardActions(), {}, {}) }
		memory.focus("tab/SEARCH")
		idle()
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("key/א", memory.focused)
	}

	@Test
	fun searchCanBeSpoken() {
		var spoken = 0
		memory.focused = "key/לדבר"
		show { SearchScreen("", null, Keyboard.HEBREW, chrome, memory, window, CardActions(), {}, {}, onSpeak = { spoken++ }) }
		save("61-search-voice")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(1, spoken)
		everythingHasAName()
	}
}
