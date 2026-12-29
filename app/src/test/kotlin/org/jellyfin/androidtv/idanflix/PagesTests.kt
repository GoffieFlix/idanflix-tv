package org.jellyfin.androidtv.idanflix

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentFactory
import coil3.ImageLoader
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import java.time.Duration
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.data.compat.StreamInfo
import org.jellyfin.androidtv.idanflix.app.BrowsePage
import org.jellyfin.androidtv.idanflix.app.Curtain
import org.jellyfin.androidtv.idanflix.app.GamePage
import org.jellyfin.androidtv.idanflix.app.HomePage
import org.jellyfin.androidtv.idanflix.app.IdanPage
import org.jellyfin.androidtv.idanflix.app.PROFILE_ORIGIN
import org.jellyfin.androidtv.idanflix.app.TitlePageFragment
import org.jellyfin.androidtv.idanflix.app.Watching
import org.jellyfin.androidtv.idanflix.app.guardLoading
import org.jellyfin.androidtv.idanflix.data.AutoOff
import org.jellyfin.androidtv.idanflix.data.Availability
import org.jellyfin.androidtv.idanflix.data.Browse
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Failed
import org.jellyfin.androidtv.idanflix.data.GameStep
import org.jellyfin.androidtv.idanflix.data.GameTitles
import org.jellyfin.androidtv.idanflix.data.Genre
import org.jellyfin.androidtv.idanflix.data.Greyed
import org.jellyfin.androidtv.idanflix.data.HebrewState
import org.jellyfin.androidtv.idanflix.data.Home
import org.jellyfin.androidtv.idanflix.data.Household
import org.jellyfin.androidtv.idanflix.data.Loaded
import org.jellyfin.androidtv.idanflix.data.Look
import org.jellyfin.androidtv.idanflix.data.Me
import org.jellyfin.androidtv.idanflix.data.Previous
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.idanflix.data.Reports
import org.jellyfin.androidtv.idanflix.data.Extras
import org.jellyfin.androidtv.idanflix.data.Row
import org.jellyfin.androidtv.idanflix.data.SeasonRecap
import org.jellyfin.androidtv.idanflix.data.SeasonRecaps
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.data.Source
import org.jellyfin.androidtv.idanflix.data.Titles
import org.jellyfin.androidtv.idanflix.data.Translating
import org.jellyfin.androidtv.idanflix.data.Where
import org.jellyfin.androidtv.idanflix.data.compact
import org.jellyfin.androidtv.idanflix.ui.Act
import org.jellyfin.androidtv.idanflix.ui.ActionButton
import org.jellyfin.androidtv.idanflix.ui.Chrome
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.jellyfin.androidtv.idanflix.ui.Section
import org.jellyfin.androidtv.idanflix.ui.Tab
import org.jellyfin.androidtv.idanflix.ui.TopBar
import org.jellyfin.androidtv.ui.browsing.DestinationFragmentView
import org.jellyfin.androidtv.ui.navigation.NavigationAction
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.navigation.fragmentDestination
import org.jellyfin.androidtv.ui.playback.CustomPlaybackOverlayFragment
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.jellyfin.androidtv.util.PlaybackHelper
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.UserItemDataDto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

/** A page with one button. */
class OneButtonPage : IdanPage() {
	val at get() = memory
	val said get() = window.message
	fun start(play: () -> Unit) = withHebrew("f1", "סרט", play)
	fun recap(play: () -> Unit) = withRecap("s1", "סדרה", play = play)
	fun season(first: BaseItemDto, play: () -> Unit) = beforeSeason(first, play)
	var loads = 0
	override suspend fun load() {
		loads++
	}
	fun ahead(id: String) = aheadOf(id)
	fun picture(card: Card) {
		pictured = card
	}
	fun player(id: UUID) = playItem(requireContext(), id, name = "לופין")

	@Composable
	override fun BoxScope.Screen() {
		LaunchedEffect(Unit) { if (memory.focused == null) memory.focus("here") }
		ActionButton("נגן", {}, memory = memory, key = "here")
	}
}

/** The name button comes first on every page, so Android marks it first. */
class TwoButtonPage : IdanPage() {
	val at get() = memory

	@Composable
	override fun BoxScope.Screen() {
		Column {
			ActionButton("שם", {}, memory = memory, key = "user")
			ActionButton("נגן", {}, memory = memory, key = "here")
		}
	}
}

/** Plain colours expose a gap or opacity change in the real fragment host. */
class SlidingTestPage : IdanPage() {
	val at get() = memory
	val top get() = motion?.bar
	var presses = 0
	var shown by mutableStateOf(0)
	var composed = false
	var onStarted: (() -> Unit)? = null

	override fun onStart() {
		super.onStart()
		onStarted?.invoke()
	}
	override val ownTab get() = arguments?.getString("tab")?.let(Tab::valueOf)
	override suspend fun load() = Unit

	@Composable
	override fun BoxScope.Screen() {
		DisposableEffect(Unit) { composed = true; onDispose { composed = false } }
		val color = if (ownTab == Tab.HOME) Color.Red else Color.Blue
		Box(Modifier.fillMaxSize().background(color))
		TopBar(Chrome("Viewer", clock = "20:47"), memory, ownTab)
		ActionButton("Action $shown", { presses++ }, memory = memory, key = "here")
		LaunchedEffect(Unit) { if (memory.focused == null) memory.focus("here") }
	}
}

/** The question before Play, with a service that hangs and a person who leaves. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "iw-rIL-w960dp-h540dp-land-xhdpi")
class PagesTests {
	private val translating = mockk<Translating>()
	private val controller by lazy { Robolectric.buildActivity(FragmentActivity::class.java).setup() }
	private val page = OneButtonPage()
	private var played = 0
	private val film = UUID.randomUUID()
	private val playback = mockk<PlaybackHelper>(relaxed = true)
	private val content = mockk<Content>(relaxed = true)
	private val extras = spyk(Extras(ServiceClient { null }))
	private val recaps = mockk<SeasonRecaps>(relaxed = true) { every { video(any()) } returns null }
	private val profiles = mockk<Profiles>(relaxed = true) { every { me(any()) } returns null }

	/** Android's clock also drives ValueAnimator; no elapsed wall time participates in these checks. */
	private fun frames(millis: Long = 16) {
		repeat(((millis + 15) / 16).toInt()) {
			shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
			draw()
		}
	}

	private fun navigationHost() = DestinationFragmentView(controller.get()).also {
		// otherwise a running animation moves the clock itself, and is over within one frame
		ShadowChoreographer.setPaused(true)
		ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
		if (page.isAdded) controller.get().supportFragmentManager.beginTransaction().detach(page).commitNow()
		controller.get().setContentView(it)
	}

	private fun DestinationFragmentView.tab(tab: Tab, origin: Rect? = null): SlidingTestPage {
		val destination = fragmentDestination<SlidingTestPage> {
			if (origin == null) putString("tab", tab.name)
			else putFloatArray(PROFILE_ORIGIN, floatArrayOf(origin.left, origin.top, origin.right, origin.bottom))
		}
		navigate(NavigationAction.NavigateFragment(destination, true, false, false))
		controller.get().supportFragmentManager.executePendingTransactions()
		return controller.get().supportFragmentManager.fragments.filterIsInstance<SlidingTestPage>().last { it.isAdded }
	}

	private fun DestinationFragmentView.pages() = (getChildAt(0) as ViewGroup).let { container ->
		(0 until container.childCount).map(container::getChildAt)
	}

	@Test
	fun `a page without a menu slides its whole content forward and Back in both languages`() {
		for (english in listOf(false, true)) {
			every { content.comfort() } returns Comfort(english = english)
			val host = navigationHost()
			val home = host.tab(Tab.HOME)
			frames(160)
			host.navigate(NavigationAction.NavigateFragment(fragmentDestination<GamePage>(), true, false, false))
			controller.get().supportFragmentManager.executePendingTransactions()
			val game = controller.get().supportFragmentManager.fragments.filterIsInstance<GamePage>().single { it.isAdded }
			frames(224)
			assertEquals(english, game.requireView().translationX > 0f)
			assertEquals(1f, home.requireView().alpha, 0f)
			assertEquals(1f, game.requireView().alpha, 0f)
			frames(640)
			assertTrue(host.goBack())
			frames(224)
			assertEquals(english, home.requireView().translationX < 0f)
			frames(640)
			assertEquals(0f, home.requireView().translationX, 0f)
		}
	}

	@Test
	fun `opening a title in the real host still waits for Curtain and Back still shrinks its picture`() {
		Titles.clear()
		Greyed.clear()
		val host = navigationHost()
		host.tab(Tab.HOME)
		frames(160)
		titled(film, "Title")
		var opened = 0
		val scene = Curtain.Scene(Act.GROW, Card(id = film.compact(), name = "Title"), Rect(300f, 500f, 528f, 842f), Comfort()) { "t" }
		Curtain.raise(controller.get(), scene) {
			opened++
			host.navigate(NavigationAction.NavigateFragment(fragmentDestination<TitlePageFragment> {
				putString("ItemId", film.toString())
			}, true, false, false))
		}
		frames(208)
		assertEquals(0, opened)
		frames(224)
		assertEquals(1, opened)
		assertEquals(Act.GROW, Curtain.scene?.act)
		assertEquals(1, host.pages().size)
		assertTrue(host.goBack())
		controller.get().supportFragmentManager.executePendingTransactions()
		assertEquals(Act.SHRINK, Curtain.scene?.act)
		Curtain.clear()
	}

	@Test
	fun `a page response is applied after movement and a cancelled genre answer never replaces the chosen genre`() {
		val response = CompletableDeferred<Browse?>()
		coEvery { content.browse(any()) } coAnswers { response.await() }
		coEvery { content.leaving() } returns null
		val browse = put(BrowsePage())
		val turn = Any()
		browse.movement.begin(turn)
		response.complete(Browse(genres = listOf(Genre("a", "A"), Genre("b", "B"))))
		frames(80)
		val shown = BrowsePage::class.java.getDeclaredMethod("getBrowse").apply { isAccessible = true }
		assertNull(shown.invoke(browse))
		browse.movement.finish(turn)
		frames(80)
		assertTrue(shown.invoke(browse) is Browse)
		val slow = CompletableDeferred<List<Row>?>()
		coEvery { content.genre(any(), "a") } coAnswers { withContext(NonCancellable) { slow.await() } }
		val wanted = listOf(Row("b", "", items = listOf(Card("b1", "B"))))
		coEvery { content.genre(any(), "b") } returns wanted
		BrowsePage::class.java.getDeclaredMethod("setSection", Section::class.java)
			.apply { isAccessible = true }.invoke(browse, Section.GENRES)
		val choose = BrowsePage::class.java.getDeclaredMethod("choose", Genre::class.java).apply { isAccessible = true }
		choose.invoke(browse, Genre("a", "A"))
		choose.invoke(browse, Genre("b", "B"))
		slow.complete(listOf(Row("a", "", items = listOf(Card("a1", "A")))))
		frames(720)
		val rows = BrowsePage::class.java.getDeclaredMethod("getGenreRows").apply { isAccessible = true }.invoke(browse)
		assertEquals(wanted, rows)
		away(browse)
	}

	@Test
	fun `the actual fragment host slides opaque neighbours in both languages and settles Back`() {
		for (english in listOf(false, true)) {
			every { content.comfort() } returns Comfort(english = english)
			val host = navigationHost()
			val home = host.tab(Tab.HOME)
			frames(160)
			val button = home.top!!.user
			val next = host.tab(Tab.MOVIES)
			frames(224)
			val old = home.requireView()
			val view = next.requireView()
			assertEquals(listOf(old, view).toSet(), host.pages().toSet())
			assertEquals(View.VISIBLE, old.visibility)
			assertEquals(View.VISIBLE, view.visibility)
			assertTrue(home.composed)
			assertEquals(View.LAYER_TYPE_HARDWARE, old.layerType)
			assertEquals(View.LAYER_TYPE_HARDWARE, view.layerType)
			assertEquals(1f, old.alpha, 0f)
			assertEquals(1f, view.alpha, 0f)
			if (english) assertEquals(old.translationX + host.width, view.translationX, .01f)
			else assertEquals(view.translationX + host.width, old.translationX, .01f)
			assertEquals(button, next.top!!.user)
			assertEquals(1, (0 until host.childCount).map(host::getChildAt).filterIsInstance<ComposeView>().size)
			frames(640)
			assertEquals(0f, view.translationX, 0f)
			assertEquals(0f, old.translationX, 0f)
			assertEquals(View.LAYER_TYPE_NONE, old.layerType)
			assertEquals(View.LAYER_TYPE_NONE, view.layerType)
			assertEquals(listOf(view), host.pages())
			assertFalse(home.composed)
			assertTrue(next.top!!.visible)
			assertTrue(host.goBack())
			frames(224)
			assertEquals("Back moves the other way", english, home.requireView().translationX < 0f)
			frames(640)
			assertEquals(0f, home.requireView().translationX, 0f)
		}
	}

	@Test
	fun `Back during a slide reuses the live home and returns ownership of its still bar`() {
		val host = navigationHost()
		val home = host.tab(Tab.HOME)
		frames(160)
		val original = home.requireView()
		val movies = host.tab(Tab.MOVIES)
		frames(160)
		assertTrue(host.goBack())
		controller.get().supportFragmentManager.executePendingTransactions()
		frames(224)
		assertTrue(original === home.requireView())
		assertTrue(home.top!!.visible)
		frames(640)
		assertEquals("tab/HOME", home.top!!.slide.at)
		assertEquals(listOf(original), host.pages())
		assertFalse(movies.composed)
		assertTrue(home.top!!.visible)
	}

	@Test
	fun `settings scale from the measured name button and shrink over the waiting page with focus on the name`() {
		for (english in listOf(false, true)) {
			every { content.comfort() } returns Comfort(english = english)
			val host = navigationHost()
			val home = host.tab(Tab.HOME)
			frames(160)
			val from = home.top!!.user!!
			home.at.focus("user")
			val settings = host.tab(Tab.HOME, from)
			frames(48)
			val view = settings.requireView()
			assertTrue(view.scaleX < 1f && view.scaleY < 1f)
			assertTrue(view.translationX >= 0f && view.translationX <= from.left)
			frames(640)
			assertEquals(1f, view.scaleX, 0f)
			assertEquals(1f, view.scaleY, 0f)
			assertTrue(host.goBack())
			frames(224)
			val shrinking = settings.requireView()
			assertTrue(shrinking.scaleX < 1f && shrinking.scaleY < 1f)
			assertEquals("the page underneath waits at home", 0f, home.requireView().translationX, 0f)
			frames(640)
			assertEquals("user", home.at.focused)
			assertEquals(listOf(home.requireView()), host.pages())
			assertFalse(settings.composed)
			assertTrue(home.top!!.visible)
		}
	}

	@Test
	fun `on the name no tab is marked, and back on a tab it is`() {
		val home = navigationHost().tab(Tab.HOME)
		frames(160)
		home.at.focus("tab/MOVIES")
		frames(48)
		home.at.focus("user")
		frames(320)
		assertEquals(null, home.top!!.slide.at)
		home.at.focus("tab/HOME")
		frames(320)
		assertEquals("tab/HOME", home.top!!.slide.at)
	}

	@Test
	fun `an arrow pressed at any moment while a tab opens is never lost`() {
		for (wait in listOf(0L, 16L, 32L, 48L, 80L, 240L)) {
			val host = navigationHost()
			host.tab(Tab.HOME)
			frames(160)
			val movies = host.tab(Tab.MOVIES)
			movies.at.focus("tab/MOVIES")
			if (wait > 0) frames(wait)
			for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) host.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_LEFT))
			frames(720)
			assertEquals("pressed after $wait ms", "tab/SERIES", movies.at.focused)
		}
	}

	@Test
	fun `the page that slid out never comes back over the one that arrived`() {
		val host = navigationHost()
		val home = host.tab(Tab.HOME)
		frames(160)
		val old = home.requireView()
		host.tab(Tab.MOVIES)
		var moved = false
		repeat(60) {
			frames(16)
			if (old.translationX != 0f) moved = true
			else if (moved && old.parent != null) assertEquals("frame $it", View.GONE, old.visibility)
		}
		assertTrue(moved)
	}

	@Test
	fun `ten interrupted page presses end at the last tab with one page that takes keys and stop finishes a slide`() {
		val host = navigationHost()
		host.tab(Tab.HOME)
		frames(160)
		var last: SlidingTestPage? = null
		repeat(10) {
			last = host.tab(if (it % 2 == 0) Tab.MOVIES else Tab.SEARCH)
			frames(32)
		}
		frames(640)
		val current = last!!
		assertEquals(Tab.SEARCH, current.pageTab)
		assertEquals(1, controller.get().supportFragmentManager.fragments.filterIsInstance<SlidingTestPage>().count { it.isAdded })
		current.at.focus("here")
		frames(80)
		for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) host.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_CENTER))
		frames(80)
		assertEquals(1, current.presses)
		val next = host.tab(Tab.MOVIES)
		frames(224)
		controller.pause().stop()
		controller.start().resume()
		frames(80)
		assertEquals(0f, next.requireView().translationX, 0f)
		assertFalse(next.movement.busy)
	}

	@Test
	fun `navigation from onStart is queued without executing another transaction inside the callback`() {
		val host = navigationHost()
		val home = host.tab(Tab.HOME)
		frames(160)
		val manager = controller.get().supportFragmentManager
		manager.fragmentFactory = object : FragmentFactory() {
			override fun instantiate(classLoader: ClassLoader, className: String) = super.instantiate(classLoader, className).also {
				if (it is SlidingTestPage) it.onStarted = {
					it.onStarted = null
					host.navigate(NavigationAction.NavigateFragment(fragmentDestination<OneButtonPage>(), true, false, false))
				}
			}
		}
		host.tab(Tab.MOVIES)
		frames(800)
		assertEquals(1, host.pages().size)
		assertFalse(home.composed)
		assertTrue(manager.fragments.filterIsInstance<OneButtonPage>().any { it.isAdded })
		assertFalse("a destination without TopBar must not inherit the old bar", home.top!!.visible)
	}

	@Test
	fun `a page that never draws releases queued keys within a second and ordinary keys are never queued`() {
		val host = navigationHost()
		val home = host.tab(Tab.HOME)
		frames(160)
		val ok = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
		assertFalse(home.motion!!.key(ok))
		val next = host.tab(Tab.MOVIES)
		// what is not visible is never drawn
		next.requireView().visibility = View.GONE
		assertTrue(host.dispatchKeyEvent(ok))
		assertTrue(next.movement.busy)
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1_010))
		assertFalse(next.movement.busy)
		assertEquals(View.LAYER_TYPE_NONE, home.view?.layerType ?: View.LAYER_TYPE_NONE)
		next.requireView().visibility = View.VISIBLE
		frames(96)
		assertTrue(next.top!!.visible)
		next.at.focus("here")
		frames(48)
		val before = next.presses
		for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) host.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_CENTER))
		frames(48)
		assertEquals(before + 1, next.presses)
	}

	@Before
	fun open() {
		val user = UUID.randomUUID()
		every { content.userId } returns user
		every { content.comfort() } returns Comfort()
		every { content.off } returns emptySet()
		every { content.takeFailed() } returns null
		coEvery { content.item(any()) } returns null
		coEvery { content.favourites() } returns null
		startKoin {
			modules(module {
				single { content }
				single { extras }
				single { mockk<Household>(relaxed = true) { every { token(any()) } returns "t"; every { list() } returns emptyList() } }
				single { profiles }
				single { recaps }
				single { mockk<UserRepository>(relaxed = true) { every { currentUser } returns MutableStateFlow(null) } }
				single { AutoOff() }
				single { Watching() }
				single { mockk<ApiClient>(relaxed = true) }
				single { mockk<NavigationRepository>(relaxed = true) }
				single { playback }
				single { mockk<Reports>(relaxed = true) }
				// a real one: a mock's answer is no transition, and the first card with a picture then ends the whole page
				single { ImageLoader(controller.get()) }
				single { ServiceClient { null } }
				single { translating }
				single { container }
			})
		}
		controller.get().supportFragmentManager.beginTransaction().add(android.R.id.content, page).commitNow()
		idle(500)
	}

	@After
	fun close() {
		controller.get().supportFragmentManager.beginTransaction().remove(page).commitNow()
		idle(100)
		controller.pause().stop().destroy()
		idle(100)
		stopKoin()
	}

	private fun idle(millis: Long) {
		repeat((millis / 16).toInt()) {
			// resting on a tab is timed on the real clock
			Thread.sleep(if (millis > 1_000) 4 else 16)
			shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
			// a slow TV: what is new is laid out some frames later
			if (it % 6 == 5) draw()
		}
		draw()
	}

	private fun draw() {
		controller.get().window.decorView.draw(Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)))
	}

	private fun ok() {
		for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
			controller.get().window.decorView.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_CENTER))
			idle(50)
		}
	}

	@Test
	fun `Play waits a moment for a service that hangs, and then plays`() {
		coEvery { translating.state(any(), any(), any()) } coAnswers { awaitCancellation() }
		page.start { played++ }
		idle(1_000)
		assertEquals(0, played)
		idle(2_000)
		assertEquals(1, played)
		page.start { played++ }
		idle(3_000)
		assertEquals("the hung question of before does not hold the next press", 2, played)
	}

	@Test
	fun `nothing starts after the person left`() {
		coEvery { translating.state(any(), any(), any()) } coAnswers { awaitCancellation() }
		page.start { played++ }
		idle(500)
		controller.pause().stop()
		idle(4_000)
		controller.start().resume()
		assertEquals(0, played)
	}

	@Test
	fun `leaving during the countdown stops it and gives the focus back`() {
		coEvery { translating.state(any(), any(), any()) } returns HebrewState("translating", ask = true)
		page.start { played++ }
		idle(1_000)
		assertEquals("dialog/0", page.at.focused)
		controller.pause().stop()
		idle(5_000)
		controller.start().resume()
		idle(500)
		assertEquals(0, played)
		assertEquals("here", page.at.focused)
	}

	@Test
	fun `English starts once, also when the service does not take the choice`() {
		coEvery { translating.state(any(), any(), any()) } returns HebrewState("translating", ask = true)
		coEvery { translating.english(any(), any()) } coAnswers { awaitCancellation() }
		page.start { played++ }
		idle(1_000)
		ok()
		ok()
		idle(3_000)
		assertEquals(1, played)
	}

	@Test
	fun `a service that hangs holds Play once, not for every question`() {
		coEvery { extras.where(any(), "s1") } coAnswers { awaitCancellation() }
		coEvery { translating.state(any(), any(), any()) } coAnswers { awaitCancellation() }
		page.recap { page.start { played++ } }
		idle(3_000)
		assertEquals(1, played)
	}

	private fun <T : IdanPage> put(next: T): T {
		controller.get().supportFragmentManager.beginTransaction().replace(android.R.id.content, next).commitNow()
		idle(500)
		return next
	}

	private fun away(from: IdanPage) = from.parentFragmentManager.beginTransaction().remove(from).commitNow()

	private fun home(answer: Home = Home(rows = listOf(Row("list", "My list", items = listOf(Card(id = "here", name = "Here")))))): HomePage {
		every { content.poster(any()) } returns null
		every { content.backdrop(any(), any()) } returns null
		every { content.keptHome() } returns null
		coEvery { content.tasteOffer() } returns null
		every { profiles.welcomed } returns true
		coEvery { content.home() } returns Loaded(answer, Source.SERVICE)
		return put(HomePage())
	}


	@Test
	fun `a list arriving above the focus waits until home is shown again`() {
		val found = CompletableDeferred<List<Card>?>()
		coEvery { content.favourites() } coAnswers { found.await() }
		val rows = listOf("continue", "upcoming", "films", "series").map { Row(it, it, items = listOf(Card(id = it, name = it))) }
		val page = home(Home(rows = rows))
		val memory = page.at("memory")
		memory.focus("films/films")
		idle(1_000)
		val scroll = memory.scroll.value
		found.complete(listOf(Card(id = "here", name = "Here")))
		idle(1_000)
		assertEquals("films/films", memory.focused)
		assertEquals(scroll, memory.scroll.value)
		assertEquals(false, memory.here.containsKey("list/here"))
		controller.pause().stop().start().resume()
		idle(1_000)
		assertEquals(true, memory.here.containsKey("list/here"))
		away(page)
	}

	private fun titled(id: UUID, name: String): TitlePageFragment {
		coEvery { translating.state(any(), any(), any()) } returns HebrewState("ready")
		val found = BaseItemDto(id = id, type = BaseItemKind.MOVIE, name = name, mediaType = MediaType.VIDEO)
		coEvery { content.item(any()) } returns found
		coEvery { content.similar(any()) } returns null
		every { content.card(any(), any(), any()) } returns Card(id = id.compact(), name = name)
		every { content.backdrop(any(), any()) } returns null
		every { content.poster(any(), any()) } returns null
		return TitlePageFragment().apply { arguments = Bundle().apply { putString("ItemId", id.toString()) } }
	}

	@Test
	fun `the picture lies over a title page until it is drawn, and back it returns into the card`() {
		Titles.clear()
		Greyed.clear()
		val fragment = titled(film, "הסרט")
		val from = Rect(100f, 100f, 328f, 442f)
		Curtain.raise(controller.get(), Curtain.Scene(Act.GROW, Card(id = film.compact(), name = "הסרט"), from, Comfort()) { "t" })
		val opened = put(fragment)
		idle(1_500)
		assertNull("the page is there", Curtain.scene)
		away(opened)
		assertEquals(Act.SHRINK, Curtain.scene?.act)
		idle(1_500)
		assertNull(Curtain.scene)
	}

	@Test
	fun `a page asked for ahead is not asked for again, and Play waits for nothing more than before`() {
		Titles.clear()
		Greyed.clear()
		val fragment = titled(film, "הסרט")
		page.ahead(film.compact())
		idle(200)
		coVerify(exactly = 1) { content.item(film.compact()) }
		val opened = put(fragment)
		coVerify(exactly = 1) { content.item(film.compact()) }
		away(opened)
		idle(1_000)
	}

	@Test
	fun `a title page comes up although our service hangs`() {
		Titles.clear()
		Greyed.clear()
		val fragment = titled(film, "הסרט")
		// a call that cannot even be stopped
		coEvery { translating.state(any(), any(), any()) } coAnswers { withContext(NonCancellable) { delay(60_000) }; null }
		coEvery { content.availability() } coAnswers { withContext(NonCancellable) { delay(60_000) }; null }
		Curtain.raise(controller.get(), Curtain.Scene(Act.GROW, Card(id = film.compact(), name = "הסרט"), null, Comfort()) { "t" })
		val opened = put(fragment)
		idle(3_000)
		assertNull(Curtain.scene)
		away(opened)
		idle(500)
	}

	@Test
	fun `the picture before a film goes when the player does not come`() {
		// the slow zoom would run the test's own clock ahead
		every { content.comfort() } returns Comfort(lessMotion = true)
		page.picture(Card(id = film.compact(), name = "הסרט"))
		page.player(film)
		idle(300)
		assertEquals(Act.HOLD, Curtain.scene?.act)
		controller.pause().stop()
		idle(2_500)
		controller.start().resume()
		// nothing is drawn while the app is away: it fades on the way back, long before its own limit
		idle(500)
		assertNull(Curtain.scene)
	}

	/** The guard beside a player that never gets its picture. */
	private fun guarded(method: PlayMethod, millis: Long): PlaybackController {
		val stream = mockk<StreamInfo> { every { playMethod } returns method }
		val player = mockk<PlaybackController>(relaxed = true) {
			every { isStuck } returns true
			every { currentStreamInfo } returns stream
			every { loadedMillis } returns 0
			every { currentPosition } returns 7_000
			every { currentlyPlayingItem } returns null
		}
		every { container.playbackController } returns player
		every { content.comfort() } returns Comfort(lessMotion = true)
		every { screen.viewLifecycleOwner } returns page.viewLifecycleOwner
		every { screen.requireContext() } returns controller.get()
		guardLoading(screen)
		// the spinner turns for ever, so the time is taken in steps
		repeat((millis / 500).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500)) }
		return player
	}

	private val container = mockk<PlaybackControllerContainer>()
	private val screen = mockk<CustomPlaybackOverlayFragment>(relaxed = true)

	@Test
	fun `a file that does not start is tried three times, from the same place, and then left`() {
		val player = guarded(PlayMethod.DIRECT_PLAY, 24_000)
		verify(exactly = 2) { player.play(7_000) }
		verify(exactly = 0) { screen.closePlayer() }
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
		verify(exactly = 1) { screen.closePlayer() }
	}

	@Test
	fun `a film the server converts slowly is not stopped`() {
		val player = guarded(PlayMethod.TRANSCODE, 80_000)
		verify(exactly = 0) { player.stop() }
		verify(exactly = 0) { screen.closePlayer() }
	}

	private fun game(): GamePage {
		val two = (1..4).map { Card(id = "t$it", type = "movie", name = "סרט $it") }
		coEvery { extras.game(any(), any(), any(), any()) } returns GameTitles(two)
		every { content.poster(any()) } returns null
		every { content.backdrop(any(), any()) } returns null
		val game = GamePage()
		controller.get().supportFragmentManager.beginTransaction().replace(android.R.id.content, game).commitNow()
		idle(1_000)
		ok()
		idle(1_000)
		return game
	}

	@Test
	fun `a fast double press does not open the next player's turn`() {
		val game = game()
		assertEquals(0, (game.step as GameStep.Pick).round)
		ok()
		ok()
		assertEquals("one press, one round", 1, (game.step as GameStep.Pick).round)
		idle(600)
		ok()
		ok()
		ok()
		assertEquals(GameStep.Pass(0, 1), game.step)
		idle(600)
		ok()
		assertEquals(1, (game.step as GameStep.Pick).player)
		game.parentFragmentManager.beginTransaction().remove(game).commitNow()
	}

	@Test
	fun `Back while the next game is on its way does not bring it`() {
		val game = game()
		coEvery { extras.game(any(), any(), any(), any()) } coAnswers { awaitCancellation() }
		controller.get().onBackPressedDispatcher.onBackPressed()
		idle(500)
		assertEquals(null, game.step)
		game.parentFragmentManager.beginTransaction().remove(game).commitNow()
	}

	private val gone get() = Availability(available = false, unavailable = listOf(film.toString().replace("-", "")))

	@Test
	fun `a title of the extra library that is off shows the message and does not start`() {
		every { content.off } returns gone.unavailable.toSet()
		coEvery { content.availability() } returns gone
		page.player(film)
		idle(1_000)
		assertEquals("dialog/0", page.at.focused)
		verify(exactly = 0) { playback.retrieveAndPlay(any<UUID>(), any(), any()) }
		coVerify { content.tried(gone.unavailable.single()) }
	}

	@Test
	fun `an open page lights its grey titles when the library is back`() {
		var off = gone.unavailable.toSet()
		every { content.off } answers { off }
		coEvery { content.availability() } answers { off = emptySet(); Availability() }
		val before = page.loads
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(61))
		idle(100)
		assertEquals(before + 1, page.loads)
	}

	@Test
	fun `an old grey mark does not hold Play when the service hangs`() {
		every { content.off } returns gone.unavailable.toSet()
		coEvery { content.availability() } coAnswers { awaitCancellation() }
		page.player(film)
		page.player(film)
		idle(2_500)
		verify(exactly = 1) { playback.retrieveAndPlay(film, any(), any()) }
	}

	@Test
	fun `a film the player gave up on is said on the way back`() {
		every { content.takeFailed() } returns Failed("x1", "לופין") andThen null
		controller.pause()
		controller.resume()
		idle(500)
		assertEquals("לא הצלחנו לטעון את לופין. המקום שלך נשמר. נסו שוב בעוד כמה דקות", page.said)
	}

	@Test
	fun `after weeks away the window comes before the episode`() {
		coEvery { extras.where(any(), "s1") } returns Where(
			show = true, lines = listOf("קרה משהו"), previous = Previous("p1", 3000),
		)
		page.recap { played++ }
		idle(1_000)
		assertEquals("dialog/0", page.at.focused)
		assertEquals(0, played)
		ok()
		idle(500)
		assertEquals(1, played)
	}

	@Test
	fun `a second press on Play does not start telling how the season ended`() {
		coEvery { recaps.of(any(), any()) } returns listOf(SeasonRecap(4, season = 2, ask = true))
		page.season(BaseItemDto(id = film, type = BaseItemKind.EPISODE, seriesId = film, parentIndexNumber = 2, indexNumber = 1)) { played++ }
		idle(100)
		assertEquals("dialog/0", page.at.focused)
		ok()
		assertEquals("still the question", "dialog/0", page.at.focused)
		idle(800)
		ok()
		idle(500)
		assertEquals("dialog/skip", page.at.focused)
		assertEquals(0, played)
	}

	@Test
	fun `a shared profile is not asked what it likes`() {
		every { profiles.me(any()) } returns Me(shared = true)
		coEvery { content.home() } returns null
		every { content.keptHome() } returns null
		val home = put(HomePage())
		coVerify(exactly = 0) { content.tasteOffer() }
		every { profiles.me(any()) } returns Me()
		coEvery { content.tasteOffer() } returns null
		away(home)
		val next = put(HomePage())
		coVerify(exactly = 1) { content.tasteOffer() }
		away(next)
	}

	@Test
	fun `the home opens at its large title, also when it comes late, and a later answer does not move the focus`() {
		fun film(id: String) = Card(id = id, type = "movie", name = id)
		val rows = listOf(
			Row(Content.CONTINUE, "להמשיך לצפות", "wide", listOf(film("e1"))), Row("films", "סרטים חדשים", "poster", listOf(film("f1"))),
		)
		every { content.poster(any()) } returns null
		every { content.backdrop(any(), any()) } returns null
		every { content.keptHome() } returns null
		var home = Home(hero = film("h1"), rows = rows)
		coEvery { content.home() } coAnswers {
			delay(2_000)
			Loaded(home, Source.JELLYFIN)
		}
		coEvery { content.tasteOffer() } returns null
		every { profiles.welcomed } returns true
		val page = put(HomePage())
		idle(3_000)
		assertEquals("hero/play", page.at("memory").focused)
		controller.get().window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN))
		controller.get().window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_DOWN))
		idle(500)
		assertEquals("continue/e1", page.at("memory").focused)
		home = home.copy(rows = listOf(rows[0].copy(items = listOf(film("e0"), film("e1"))), rows[1]))
		controller.pause()
		controller.resume()
		idle(3_000)
		assertEquals("continue/e1", page.at("memory").focused)
		away(page)
	}

	@Test
	fun `a home that our service was too slow for is replaced by itself, and then not asked again`() {
		fun film(id: String) = Card(id = id, type = "movie", name = id)
		fun home(id: String) = Home(hero = film("h1"), rows = listOf(Row("films", "סרטים", "poster", listOf(film(id)))))
		every { content.poster(any()) } returns null
		every { content.backdrop(any(), any()) } returns null
		every { content.keptHome() } returns null
		coEvery { content.tasteOffer() } returns null
		every { profiles.welcomed } returns true
		coEvery { content.home() } returnsMany listOf(Loaded(home("old"), Source.KEPT), Loaded(home("new"), Source.SERVICE))
		val page = put(HomePage())
		idle(3_000)
		coVerify(exactly = 1) { content.home() }
		idle(32_000)
		val shown = HomePage::class.java.getDeclaredMethod("getHome").apply { isAccessible = true }.invoke(page) as Home
		assertEquals("new", shown.rows.single().items.single().id)
		idle(70_000)
		coVerify(exactly = 2) { content.home() }
		away(page)
	}

	@Test
	fun `after a film the frame is where it was, not on the name button`() {
		val page = put(TwoButtonPage())
		page.at.focus("here")
		idle(500)
		assertEquals("here", page.at.focused)
		val manager = page.parentFragmentManager
		manager.beginTransaction().detach(page).commitNow()
		idle(500)
		manager.beginTransaction().attach(page).commitNow()
		// what Android does with a page that comes back
		page.requireView().requestFocus()
		idle(1_000)
		assertEquals("here", page.at.focused)
		// the player goes away a moment later, and only then Android hands the focus back
		page.requireView().clearFocus()
		page.at.focused = "here"
		page.requireView().requestFocus()
		idle(500)
		assertEquals("here", page.at.focused)
		// and it does not hold the person there
		page.at.focus("user")
		idle(500)
		assertEquals("user", page.at.focused)
		away(page)
	}

	private fun IdanPage.at(name: String) = IdanPage::class.java.getDeclaredField(name).apply { isAccessible = true }.get(this) as ScreenMemory

	@Test
	fun `genres open with one of them, chosen by chance, and a press on another shows that one`() {
		val genres = (1..12).map { Genre("g$it", "ז'אנר $it") }
		val asked = mutableListOf<String>()
		coEvery { content.browse(any()) } returns Browse(genres = genres)
		coEvery { content.leaving() } returns null
		coEvery { content.genre(any(), capture(asked)) } answers { listOf(Row("r", "", items = listOf(Card("c${asked.last()}", "סרט")))) }
		val page = put(BrowsePage())
		idle(1_000)
		val memory = page.at("memory")
		memory.focus("section/GENRES")
		idle(500)
		ok()
		idle(1_000)
		assertEquals(1, asked.size)
		val first = asked.single()
		memory.focus("r/c$first")
		idle(500)
		assertEquals("the films of that genre are on screen", "r/c$first", memory.focused)
		// coming back to the part does not change what is shown
		memory.focus("section/ALL")
		idle(300)
		ok()
		memory.focus("section/GENRES")
		idle(300)
		ok()
		idle(500)
		assertEquals(1, asked.size)
		away(page)
	}

	@Test
	fun `a tab that was rested on opens with the focus on it, and Back does not open it again`() {
		coEvery { content.browse(any()) } returns Browse(all = listOf(Card("f1", "סרט")))
		coEvery { content.leaving() } returns null
		val navigation = GlobalContext.get().get<NavigationRepository>()
		val films = put(BrowsePage())
		idle(500)
		films.at("memory").focus("tab/SERIES")
		idle(1_000)
		verify(exactly = 1) { navigation.navigate(any(), true) }
		// what the app does with that: the page of films goes, the one of series comes
		val series = put(BrowsePage().apply { arguments = Bundle().apply { putBoolean("series", true) } })
		idle(1_000)
		assertEquals("tab/SERIES", series.at("memory").focused)
		verify(exactly = 1) { navigation.navigate(any(), true) }
		// left for another tab and came back to it
		series.at("memory").focus("tab/MOVIES")
		// well before a rest: on a busy computer 50 ms was already one
		idle(16)
		val manager = series.parentFragmentManager
		manager.beginTransaction().detach(series).commitNow()
		idle(500)
		manager.beginTransaction().attach(series).commitNow()
		// what Android does with a page that comes back: it marks the first item, the name button
		series.requireView().requestFocus()
		idle(1_000)
		assertEquals("section/ALL", series.at("memory").focused)
		verify(exactly = 1) { navigation.navigate(any(), true) }
		away(series)
	}

	@Test
	fun `a page passed again within minutes is not asked for again, one that something changed is`() {
		coEvery { content.browse(any()) } returns Browse(all = listOf(Card("f1", "סרט")))
		coEvery { content.leaving() } returns null
		fun next(from: IdanPage, to: String, series: Boolean): BrowsePage {
			from.at("memory").focus("tab/$to")
			idle(600)
			return put(BrowsePage().apply { arguments = Bundle().apply { putBoolean("series", series) } })
		}
		val films = put(BrowsePage())
		idle(500)
		val series = next(films, "SERIES", true)
		val again = next(series, "MOVIES", false)
		coVerify(exactly = 1) { content.browse(false) }
		coVerify(exactly = 1) { content.browse(true) }
		// left for something else than a tab
		away(again)
		val back = put(BrowsePage())
		idle(500)
		coVerify(exactly = 2) { content.browse(false) }
		away(back)
	}

	@Test
	fun `without a summary, or with a service that hangs, it just plays`() {
		coEvery { extras.where(any(), "s1") } returns null
		page.recap { played++ }
		idle(500)
		assertEquals(1, played)
		coEvery { extras.where(any(), "s1") } coAnswers { awaitCancellation() }
		page.recap { played++ }
		page.recap { played++ }
		idle(3_000)
		assertEquals(2, played)
	}

	@Test
	fun `one wallpaper stands still behind both pages, and a page that is not ready is outside the screen`() {
		val host = navigationHost()
		host.tab(Tab.HOME)
		frames(160)
		val wall = host.background
		assertTrue(wall is android.graphics.drawable.BitmapDrawable)
		val next = host.tab(Tab.MOVIES)
		assertTrue("waits outside", kotlin.math.abs(next.requireView().translationX) >= host.width)
		repeat(50) {
			frames(16)
			assertTrue("the same one, never moved", wall === host.background && host.translationX == 0f)
			assertNull("the pages have none of their own", next.requireView().background)
		}
		assertEquals(0f, next.requireView().translationX, 0f)
		every { content.comfort() } returns Comfort(highContrast = true)
		host.tab(Tab.HOME)
		assertFalse("high contrast is plain", host.background is android.graphics.drawable.BitmapDrawable)
	}

	@Test
	fun `less motion holds an opaque old page until the next is drawn without moving either`() {
		every { content.comfort() } returns Comfort(lessMotion = true)
		val host = navigationHost()
		val home = host.tab(Tab.HOME)
		frames(160)
		val next = host.tab(Tab.MOVIES)
		assertEquals(1f, home.requireView().alpha, 0f)
		assertEquals(0f, home.requireView().translationX, 0f)
		assertTrue("not drawn yet: outside the screen", kotlin.math.abs(next.requireView().translationX) >= host.width)
		frames(96)
		assertEquals(0f, next.requireView().translationX, 0f)
		assertFalse(next.movement.busy)
	}

	@Test
	fun `library title page additions and removals appear on returning to service home`() {
		var on = false
		val card = Card(id = film.compact(), name = "Here")
		coEvery { content.favourites() } answers { if (on) listOf(card) else emptyList() }
		coEvery { content.favorite(film.compact(), any()) } answers { on = secondArg(); true }
		val home = home(Home(hero = card))
		for (wanted in listOf(true, false)) {
			Titles.clear()
			val title = titled(film, "Here")
			coEvery { content.item(any()) } answers {
				BaseItemDto(id = film, type = BaseItemKind.MOVIE, name = "Here", mediaType = MediaType.VIDEO,
					userData = UserItemDataDto(playbackPositionTicks = 0, playCount = 0, isFavorite = on, played = false, key = "k", itemId = film, lastPlayedDate = null))
			}
			val manager = home.parentFragmentManager
			manager.beginTransaction().replace(android.R.id.content, title).addToBackStack(null).commit()
			manager.executePendingTransactions()
			idle(500)
			title.at("memory").focus("title/list")
			idle(500)
			ok()
			assertEquals(wanted, on)
			manager.popBackStackImmediate()
			idle(500)
			assertEquals(wanted, home.at("memory").here.containsKey("list/${card.id}"))
		}
		away(home)
	}

	@Test
	fun `library card menu changes refresh service home on return`() {
		var on = false
		val card = Card(id = film.compact(), name = "Here")
		coEvery { content.favourites() } answers { if (on) listOf(card) else emptyList() }
		coEvery { content.look(any()) } answers { Look(saved = on) }
		coEvery { content.favorite(film.compact(), any()) } answers { on = secondArg(); true }
		val home = home(Home(hero = card, rows = listOf(Row("films", "Films", items = listOf(card)))))
		for (wanted in listOf(true, false)) {
			val window = IdanPage::class.java.getDeclaredField("window").apply { isAccessible = true }.get(home) as org.jellyfin.androidtv.idanflix.ui.CardMenuState
			window.open(card, "films", "films/${card.id}")
			idle(500)
			home.at("memory").focus("menu/list")
			idle(500)
			ok()
			assertEquals(wanted, on)
			controller.pause().stop().start().resume()
			idle(500)
			assertEquals(wanted, home.at("memory").here.containsKey("list/${card.id}"))
		}
		away(home)
	}
}

