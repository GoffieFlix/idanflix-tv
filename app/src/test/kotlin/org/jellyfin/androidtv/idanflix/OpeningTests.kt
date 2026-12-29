package org.jellyfin.androidtv.idanflix

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.widget.EditText
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.ComposeView
import org.jellyfin.androidtv.idanflix.ui.Field
import org.jellyfin.androidtv.idanflix.ui.IdanTheme
import org.jellyfin.androidtv.idanflix.ui.LocalCovered
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import android.graphics.SurfaceTexture
import android.view.KeyEvent
import android.view.TextureView
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.fragment.app.FragmentActivity
import org.jellyfin.androidtv.ui.startup.fragment.SplashFragment
import org.jellyfin.androidtv.idanflix.app.Opening
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaPlayer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [25, 28, 31, 35], application = Application::class)
class OpeningTests {
	private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
	private val covers get() = activity.findViewById<ViewGroup>(android.R.id.content).childCount

	@After
	fun reset() {
		Opening.reset()
		// Compose hears of it on the main thread; left waiting there, it would miss the changes of the next tests
		shadowOf(Looper.getMainLooper()).idle()
	}

	private fun down(key: Int) = Opening.key(KeyEvent(KeyEvent.ACTION_DOWN, key))
	private fun up(key: Int) = Opening.key(KeyEvent(KeyEvent.ACTION_UP, key))

	@Test
	fun `it plays to its end, whatever is pressed, and a key held at the end stays its own`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		Opening.start(activity, true)
		assertEquals(1, covers)
		assertFalse(down(KeyEvent.KEYCODE_VOLUME_UP))
		for (key in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_DOWN)) {
			assertTrue(down(key))
			assertTrue(up(key))
		}
		assertTrue(down(KeyEvent.KEYCODE_DPAD_CENTER))
		assertEquals(1, covers)

		finish()
		assertEquals(0, covers)
		assertTrue(Opening.key(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 3)))
		assertTrue(up(KeyEvent.KEYCODE_DPAD_CENTER))
		assertFalse(down(KeyEvent.KEYCODE_DPAD_CENTER))
		assertFalse(up(KeyEvent.KEYCODE_DPAD_CENTER))

		// only the first start of the app plays it
		Opening.start(activity, true)
		assertEquals(0, covers)
	}

	@Test
	fun `a line behind it gets the focus, and the keyboard, only when it is gone`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		val line = EditText(activity)
		activity.setContentView(FrameLayout(activity).apply { addView(line) })
		Opening.start(activity, true)
		assertTrue(Opening.playing)
		line.requestFocus()
		assertFalse(line.isFocused)
		finish()
		assertFalse(Opening.playing)
		assertTrue(line.requestFocus())
	}

	@Test
	fun `our own first line waits for it and then takes the focus`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		val memory = ScreenMemory()
		var has = false
		activity.setContentView(ComposeView(activity).apply {
			setContent {
				CompositionLocalProvider(LocalCovered provides Opening.playing) {
					IdanTheme(Comfort()) {
						Box(Modifier.onFocusChanged { has = it.hasFocus }) {
							Field("כתובת", "", memory, "form/address", {})
						}
					}
				}
			}
		})
		Opening.start(activity, true)
		memory.focus("form/address")
		frames(20)
		assertFalse(has)
		finish()
		frames(20)
		assertTrue(has)
	}

	private fun frames(count: Int) = repeat(count) {
		Thread.sleep(5)
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
	}

	/** The video is over, or stuck: its limit has passed. */
	private fun finish() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(7))

	@Test
	fun `a release that never came does not eat the next press`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		Opening.start(activity, true)
		assertTrue(down(KeyEvent.KEYCODE_BACK))
		finish()
		// the release went to the TV's home screen
		assertFalse(down(KeyEvent.KEYCODE_BACK))
		assertFalse(up(KeyEvent.KEYCODE_BACK))
	}

	@Test
	fun `the picture moves with the video to the next screen`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		fun video(of: ComponentActivity) =
			(of.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).getChildAt(0) as TextureView

		Opening.start(activity, true)
		val texture = SurfaceTexture(1)
		val first = video(activity).surfaceTextureListener!!
		first.onSurfaceTextureAvailable(texture, 1920, 1080)

		val next = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
		Opening.follow(next)
		// the old screen keeps it until the new one is drawn
		fun shown(on: ComponentActivity) = (on.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).childCount
		assertEquals(1 to 0, shown(activity) to shown(next))
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
		assertFalse("the view must leave the picture alone", first.onSurfaceTextureDestroyed(texture))
		assertEquals(0 to 1, shown(activity) to shown(next))
		assertSame(texture, video(next).surfaceTexture)
	}

	/** Eitan, 26.12: the time of the video is for loading, and one second more when it helps. */
	@Test
	fun `at its end it waits up to a second for the page behind it`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		val main = shadowOf(Looper.getMainLooper())
		val play = {
			Opening.start(activity, true)
			(activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).let { it.getChildAt(0) as TextureView }
				.surfaceTextureListener!!.onSurfaceTextureAvailable(SurfaceTexture(1), 1920, 1080)
			main.idleFor(Duration.ofMillis(4400))
		}
		play()
		assertTrue("the page is not ready", Opening.playing)
		Opening.loaded()
		assertFalse(Opening.playing)

		Opening.reset()
		play()
		main.idleFor(Duration.ofMillis(1100))
		assertFalse("never longer than a second", Opening.playing)

		Opening.reset()
		Opening.start(activity, true)
		Opening.loaded()
		assertTrue("a page that is early does not cut it", Opening.playing)
	}

	private fun turnTvOffAndOn() {
		// well after the app was opened
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
		activity.application.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
		activity.application.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
		shadowOf(Looper.getMainLooper()).idle()
	}

	/** Android keeps the app alive while the TV is off. */
	@Test
	fun `it plays again when the TV was off, also over a home that was kept, and not after another app`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		val home = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
		val over = { home.findViewById<ViewGroup>(android.R.id.content).childCount }
		Opening.start(activity, true)
		finish()
		// hours in another app, the TV stays on
		Opening.follow(home)
		Opening.leave(home)
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofHours(3))
		Opening.start(activity, true)
		assertFalse(Opening.playing)

		turnTvOffAndOn()
		assertFalse("not by itself, only when the app is opened", Opening.playing)
		// a link from the TV's home screen is not interrupted
		Opening.start(activity, null)
		assertFalse(Opening.playing)

		turnTvOffAndOn()
		Opening.start(activity, true)
		assertTrue(Opening.playing)
		assertEquals(1, covers)
		Opening.follow(home)
		assertEquals("what loads on the screen that goes never shows", 1, covers)
		assertEquals(1, over())
		Opening.leave(activity)
		assertTrue("the start screen going away does not stop it", Opening.playing)
		finish()
		assertEquals(0, over())
		assertEquals(0, covers)

		Opening.start(activity, true)
		assertFalse("once per time the TV was off", Opening.playing)
	}

	/** Android 14 holds the news back for an app in the background, and drops "off" once "on" follows. */
	@Test
	fun `news of the TV that comes just after the app was opened still plays it, later news waits`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		val main = shadowOf(Looper.getMainLooper())
		val on = { activity.application.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON)); main.idle() }
		val home = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
		Opening.start(activity, true)
		finish()
		Opening.leave(activity)

		Opening.start(activity, true)
		Opening.follow(home)
		Opening.leave(activity)
		on()
		assertTrue(Opening.playing)
		assertEquals("over the screen that came meanwhile", 0, covers)
		finish()

		// the person has been in the app for a while: nothing jumps over it
		Opening.start(activity, true)
		main.idleFor(Duration.ofSeconds(4))
		on()
		assertFalse(Opening.playing)
		Opening.start(activity, true)
		assertTrue(Opening.playing)
	}

	/** Choosing a person or a film takes less than three seconds. */
	@Test
	fun `late news of the TV does not jump over a person who already pressed a key`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		val main = shadowOf(Looper.getMainLooper())
		Opening.start(activity, true)
		finish()

		Opening.start(activity, true)
		assertFalse("the key is for the screen", down(KeyEvent.KEYCODE_DPAD_CENTER))
		activity.application.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
		main.idle()
		assertFalse(Opening.playing)
		assertEquals(0, covers)
	}

	/** The TV comes back on with the app on the screen: "off" came in time, "on" only after the video had started. */
	@Test
	fun `the TV coming on is one time, also when its news arrives during the video`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		val news = { what: String -> activity.application.sendBroadcast(Intent(what)); shadowOf(Looper.getMainLooper()).idle() }
		Opening.start(activity, true)
		finish()
		Opening.leave(activity)
		news(Intent.ACTION_SCREEN_OFF)
		Opening.start(activity, true)
		assertTrue(Opening.playing)
		news(Intent.ACTION_SCREEN_ON)
		finish()

		Opening.leave(activity)
		Opening.start(activity, true)
		assertFalse("back from the TV's home screen", Opening.playing)
	}

	@Test
	fun `off and on twice in a moment is one video, and off during the video plays it once more`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		val news = { what: String -> activity.application.sendBroadcast(Intent(what)); shadowOf(Looper.getMainLooper()).idle() }
		Opening.start(activity, true)
		finish()
		// the second "off" comes while the video of the first "on" runs: leaving the screen ends it
		repeat(2) {
			Opening.leave(activity)
			assertFalse(Opening.playing)
			news(Intent.ACTION_SCREEN_OFF)
			Opening.start(activity, true)
			assertTrue(Opening.playing)
			assertEquals(1, covers)
			news(Intent.ACTION_SCREEN_ON)
		}
		finish()
		assertEquals(0, covers)
		Opening.start(activity, true)
		assertFalse(Opening.playing)
	}

	/** A busy TV may hand both over only now: the screen is on, so "off" is old news too. */
	@Test
	fun `off and on that both arrive during the video are the time it already plays for`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		Opening.start(activity, true)
		for (what in listOf(Intent.ACTION_SCREEN_OFF, Intent.ACTION_SCREEN_ON)) activity.application.sendBroadcast(Intent(what))
		shadowOf(Looper.getMainLooper()).idle()
		assertTrue(Opening.playing)
		finish()
		Opening.start(activity, true)
		assertFalse("back from the TV's home screen", Opening.playing)
	}

	/** The home that was kept comes back under the film's page a moment after the link, by its own start. */
	@Test
	fun `late news does not cover what a link from the TV's home screen opened`() {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		val home = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
		Opening.start(activity, true)
		finish()
		Opening.start(activity, null)
		activity.application.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
		shadowOf(Looper.getMainLooper()).idle()
		Opening.start(home, true)
		assertFalse(Opening.playing)
		activity.application.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
		shadowOf(Looper.getMainLooper()).idle()
		assertFalse(Opening.playing)
	}

	/** Without any of upstream's services: it asks the server for nothing. */
	@Test
	fun `the first screen draws itself without Jellyfin's picture`() {
		val screen = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
		screen.supportFragmentManager.beginTransaction().replace(android.R.id.content, SplashFragment()).commitNow()
		frames(5)
		assertTrue(screen.findViewById<ViewGroup>(android.R.id.content).childCount == 1)
	}

	@Test
	fun `a video that cannot play leaves nothing behind`() {
		ShadowMediaPlayer.setMediaInfoProvider { null }
		Opening.start(activity, true)
		assertEquals(0, covers)
		assertFalse(down(KeyEvent.KEYCODE_DPAD_CENTER))
	}

	@Test
	fun `less motion and the setting turn it off`() {
		assertEquals(true, Opening.sound(Comfort()))
		assertEquals(false, Opening.sound(Comfort(opening = Comfort.OPENING_SILENT)))
		assertNull(Opening.sound(Comfort(opening = Comfort.OPENING_OFF)))
		assertNull(Opening.sound(Comfort(lessMotion = true)))
	}
}
