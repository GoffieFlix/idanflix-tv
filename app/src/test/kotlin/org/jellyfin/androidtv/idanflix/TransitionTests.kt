package org.jellyfin.androidtv.idanflix

import android.graphics.Color as AndroidColor
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jellyfin.androidtv.idanflix.app.Curtain
import org.jellyfin.androidtv.idanflix.app.profileRect
import org.jellyfin.androidtv.idanflix.data.Ahead
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.ui.Act
import org.jellyfin.androidtv.idanflix.ui.ContentSlide
import org.jellyfin.androidtv.idanflix.ui.CurtainPicture
import org.jellyfin.androidtv.idanflix.ui.LocalRest
import org.jellyfin.androidtv.idanflix.ui.Movement
import org.jellyfin.androidtv.idanflix.ui.PageBar
import org.jellyfin.androidtv.idanflix.ui.PosterCard
import org.jellyfin.androidtv.idanflix.ui.Shapes
import org.jellyfin.androidtv.idanflix.ui.Tab
import org.jellyfin.androidtv.idanflix.ui.pageSide
import android.graphics.Bitmap
import org.jellyfin.androidtv.idanflix.ui.Veil
import org.jellyfin.androidtv.idanflix.ui.shadeOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Eitan, 27.12: a title grows out of its card, and nobody sees a page load. */
class TransitionTests : ScreenBase("2026-12-27 — מעברים ללא מסכי טעינה") {
	private val film = card("f1", "הנסיכה הקסומה")
	private val from = Rect(300f, 500f, 528f, 842f)
	private fun LayoutCoordinates.uncut() = Rect(positionInRoot(), size.toSize())

	@Test
	fun `disposing the outgoing bar cannot hide the destination bar or change its mark`() {
		val bar = PageBar()
		val old = Any()
		val next = Any()
		bar.claim(old)
		bar.aim(old, "tab/HOME", true)
		bar.claim(next)
		bar.show(next)
		bar.aim(next, "tab/MOVIES", true)
		bar.release(old)
		bar.aim(old, "tab/HOME", true)
		assertTrue(bar.visible)
		assertEquals("tab/MOVIES", bar.slide.at)
		val withoutMenu = Any()
		bar.claim(withoutMenu)
		bar.arrived(withoutMenu)
		assertFalse(bar.visible)
	}

	@Test
	fun `settings begin and end at the exact button and screen bounds on either side`() {
		for (button in listOf(Rect(96f, 52f, 296f, 108f), Rect(1624f, 52f, 1824f, 108f))) {
			assertEquals(button, profileRect(button, 1920, 1080, 0f))
			assertEquals(Rect(0f, 0f, 1920f, 1080f), profileRect(button, 1920, 1080, 1f))
			assertEquals(button, profileRect(button, 1920, 1080, 1 - 1f))
		}
	}

	@Test
	fun `every pair of tabs enters from its physical side in both languages and on Back`() {
		for (english in listOf(false, true)) for (from in Tab.entries) for (to in Tab.entries) {
			if (from == to) continue
			val expected = (if (to.ordinal > from.ordinal) 1 else -1) * (if (english) 1 else -1)
			assertEquals(expected, pageSide(from.ordinal, to.ordinal, english))
			assertEquals(-expected, pageSide(to.ordinal, from.ordinal, english))
		}
	}

	@Test
	fun `an answer during a movement waits through an interruption and a stale completion does nothing`() = runBlocking {
		val movement = Movement()
		val first = Any()
		val second = Any()
		var applied = false
		var ended = 0
		movement.begin(first) { ended++ }
		val answer = launch(Dispatchers.Unconfined) { movement.await(); applied = true }
		assertFalse(applied)
		movement.begin(second) { ended++ }
		movement.finish(first)
		assertFalse(applied)
		assertTrue(movement.busy)
		movement.finish(second)
		answer.join()
		assertEquals(2, ended)
		assertTrue(applied)
		assertFalse(movement.busy)
	}

	@Test
	fun `the outgoing and incoming contents stay opaque and meet edge to edge`() {
		var page by mutableStateOf(0)
		val places = mutableMapOf<Int, LayoutCoordinates>()
		val made = mutableListOf<Int>()
		timedShow {
			ContentSlide(page, { it }, { it }, memory, Modifier.fillMaxSize()) { part ->
				DisposableEffect(Unit) { made += part; onDispose { } }
				Box(Modifier.fillMaxSize().background(if (part == 0) Color.Red else Color.Blue)
					.onGloballyPositioned { places[part] = it })
			}
		}
		page = 1
		tick(224)
		val old = places.getValue(0).uncut()
		val next = places.getValue(1).uncut()
		assertTrue(next.left < 0f && next.right > 0f)
		assertEquals("no gap at the seam", next.right, old.left, .01f)
		val image = pixels()
		val colors = (0 until image.width).map { image.getPixel(it, image.height / 2) }.toSet()
		assertEquals(setOf(AndroidColor.RED, AndroidColor.BLUE), colors)
		assertEquals("the outgoing content was retained", listOf(0, 1), made)
		tick(600)
		assertFalse(memory.movement.busy)
		assertEquals(0f, places.getValue(1).uncut().left, .01f)
	}

	@Test
	fun `ten quick changes keep one final composition and less motion has no translation`() {
		var page by mutableStateOf(0)
		val active = mutableSetOf<Int>()
		val places = mutableMapOf<Int, LayoutCoordinates>()
		timedShow(Comfort(lessMotion = true, english = true)) {
			ContentSlide(page, { it }, { it }, memory, Modifier.fillMaxSize()) { part ->
				DisposableEffect(Unit) { active += part; onDispose { active -= part } }
				Box(Modifier.fillMaxSize().onGloballyPositioned { places[part] = it }.background(Color.Blue))
			}
		}
		repeat(10) {
			memory.movement.finish()
			page = if (it % 2 == 0) 1 else 2
			tick(64)
			assertEquals(0f, places.getValue(page).uncut().left, .01f)
		}
		tick(160)
		assertEquals(setOf(2), active)
		assertFalse(memory.movement.busy)
	}

	@Test
	fun `an answer on its way is waited for, a new one serves a moment, none is asked again`() = runBlocking {
		var time = 0L
		var asked = 0
		val ahead = Ahead<String>(CoroutineScope(Dispatchers.Unconfined)) { time }
		val slow = CompletableDeferred<String?>()
		val read = suspend { asked++; slow.await() }
		val first = ahead.want("a", read)
		val second = ahead.want("a", read)
		assertEquals("asked once while it is on its way", 1, asked)
		slow.complete("תשובה")
		assertEquals("תשובה", first.await())
		assertEquals("תשובה", second.await())
		time = 19_000
		ahead.want("a", read)
		assertEquals(1, asked)
		time = 21_000
		ahead.want("a", read)
		assertEquals("too old", 2, asked)
		ahead.clear()
		ahead.want("a", read)
		assertEquals("something changed", 3, asked)
		var tries = 0
		ahead.want("b") { tries++; null }
		ahead.want("b") { tries++; null }
		ahead.want("b") { tries++; error("no network") }
		assertNull(ahead.want("b") { tries++; null }.await())
		assertEquals("no answer is not kept", 4, tries)
	}

	@Test
	fun `the picture grows out of the card, stays until the page is there, and goes`() {
		var gone = 0
		var leaving by mutableStateOf(false)
		show { CurtainPicture(Act.GROW, film, from, leaving) { gone++ } }
		save("1 גדלה מתוך הכרטיס")
		idle(1_500)
		assertEquals("the page is not there yet", 0, gone)
		idle(2_500)
		save("2 הדף מתעכב")
		leaving = true
		idle()
		assertEquals(1, gone)
	}

	@Test
	fun `a page that is ready at once does not cut the movement, and back returns into the card`() {
		var gone = 0
		show { CurtainPicture(Act.GROW, film, from, true) { gone++ } }
		idle(400)
		assertEquals(1, gone)
		show { CurtainPicture(Act.SHRINK, film, from, false) { gone++ } }
		idle(400)
		assertEquals(2, gone)
	}

	@Test
	fun `less motion and a title without a card only fade`() {
		var gone = 0
		show(Comfort(lessMotion = true)) { CurtainPicture(Act.GROW, film, from, true) { gone++ } }
		idle(400)
		assertEquals(1, gone)
		show { CurtainPicture(Act.HOLD, film, null, true) { gone++ } }
		idle(300)
		assertEquals(2, gone)
	}

	@Test
	fun `a rest on a card asks for its page, passing over it does not`() {
		var rested = 0
		show {
			androidx.compose.runtime.CompositionLocalProvider(LocalRest provides { rested++ }) {
				PosterCard(film, {}, memory, "row/f1")
			}
		}
		memory.focus("row/f1")
		idle(250)
		assertEquals(0, rested)
		idle(700)
		assertEquals(1, rested)
	}

	@Test
	fun `only the press itself says where the page comes from`() {
		window.bounds.press(from)
		assertEquals(from, window.bounds.take())
		assertNull("once", window.bounds.take())
		window.bounds.press(from)
		idle(500)
		assertNull("a button pressed later is no card", window.bounds.take())
	}

	@Test
	fun `the shadow is dark under the text and at the bottom, and clear over the picture`() {
		val bg = Color(0xFF101113)
		val hebrew = shadeOf(bg, false).toPixelMap()
		val english = shadeOf(bg, true).toPixelMap()
		val right = hebrew.width - 1
		assertEquals("over the picture", 0f, hebrew[0, 0].alpha, .01f)
		assertEquals("where Hebrew begins", .9f, hebrew[right, 0].alpha, .02f)
		assertEquals("where English begins", .9f, english[0, 0].alpha, .02f)
		assertEquals(0f, english[right, 0].alpha, .01f)
		assertEquals("solid at the bottom", 1f, hebrew[0, hebrew.height - 1].alpha, .01f)
	}

	@Test
	fun `a title's picture fades out by itself where the words are, so the wallpaper shows through`() {
		val picture = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
		val hebrew = runBlocking { Veil(false).transform(picture, coil3.size.Size.ORIGINAL) }
		val english = runBlocking { Veil(true).transform(picture, coil3.size.Size.ORIGINAL) }
		assertEquals("as wide as the screen is", 400 to 225, hebrew.width to hebrew.height)
		fun alpha(of: Bitmap, x: Int, y: Int) = android.graphics.Color.alpha(of.getPixel(x, y)) / 255f
		assertEquals(1f, alpha(hebrew, 2, 2), .02f)
		assertEquals(.1f, alpha(hebrew, 397, 2), .03f)
		assertEquals(.1f, alpha(english, 2, 2), .03f)
		assertEquals("nothing left at the bottom", 0f, alpha(hebrew, 2, 224), .02f)
	}

	@Test
	fun `quiet shapes stand where the cards will be`() {
		show { Shapes() }
		save("3 צורות שקטות במקום מסך טעינה")
	}

	@Test
	fun `the page is opened when the picture covers the screen, and no press counts before that`() {
		var opened = 0
		val ok = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
		Curtain.raise(activity, Curtain.Scene(Act.GROW, film, from, Comfort()) { null }) { opened++ }
		idle(200)
		assertEquals("still growing", 0, opened)
		assertTrue(Curtain.key(ok))
		assertFalse("a key let go is let go", Curtain.key(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)))
		idle(400)
		assertEquals(1, opened)
		assertFalse(Curtain.key(ok))
		Curtain.clear()
	}

	@Test
	fun `leaving the app while the picture grows opens nothing`() {
		var opened = 0
		Curtain.raise(activity, Curtain.Scene(Act.GROW, film, from, Comfort()) { null }) { opened++ }
		idle(100)
		Curtain.pageClosed()
		assertNull(Curtain.scene)
		idle(600)
		assertEquals(0, opened)
	}

	@Test
	fun `with less motion the page opens at once`() {
		var opened = 0
		Curtain.raise(activity, Curtain.Scene(Act.GROW, film, from, Comfort(lessMotion = true)) { null }) { opened++ }
		idle(50)
		assertEquals(1, opened)
		Curtain.clear()
	}

	@Test
	fun `the picture before a film goes when no player opens`() {
		var token = 0
		// without the app's own services around it: only its life is looked at here
		val scene = Curtain.Scene(Act.HOLD, film, null, Comfort()) { token++; null }
		runCatching { Curtain.raise(activity, scene) }
		assertNotNull(Curtain.scene)
		Curtain.leave(Curtain.Scene(Act.GROW, film, null, Comfort()) { null })
		assertEquals("another page's word does not count", scene, Curtain.scene)
		Curtain.clear()
		assertNull(Curtain.scene)
	}
}
