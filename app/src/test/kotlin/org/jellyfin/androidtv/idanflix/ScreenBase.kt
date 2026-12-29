package org.jellyfin.androidtv.idanflix

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BrushPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.ComposeView
import org.jellyfin.androidtv.idanflix.data.Art
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.ui.CardArt
import org.jellyfin.androidtv.idanflix.ui.CardMenuState
import org.jellyfin.androidtv.idanflix.ui.Chrome
import org.jellyfin.androidtv.idanflix.ui.IdanTheme
import org.jellyfin.androidtv.idanflix.ui.LocalArtwork
import org.jellyfin.androidtv.idanflix.ui.LocalCardArt
import org.jellyfin.androidtv.idanflix.ui.ProfileEntry
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** A screen at 1920 x 1080 in Hebrew, driven by remote keys and saved as a picture in תוצרים/[folder]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "iw-rIL-w960dp-h540dp-land-xhdpi")
abstract class ScreenBase(folder: String) {
	private val output = File("../תוצרים/$folder")
	private lateinit var controller: ActivityController<ComponentActivity>
	protected val activity get() = controller.get()
	protected val memory = ScreenMemory()
	protected val window = CardMenuState()
	private var timedScope: CoroutineScope? = null
	private var timedClock: BroadcastFrameClock? = null
	private var frameNanos = 0L

	@Before
	fun open() {
		controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
	}

	/** Compose keeps one dispatcher for the whole run: let its last frame happen, or the next test gets none. */
	@After
	fun close() {
		timedScope?.cancel()
		activity.setContentView(View(activity))
		idle()
		controller.pause().stop().destroy()
		idle()
	}

	/** Time passes on both clocks: the screen's (frames) and the real one (the timers of long press and undo). */
	protected fun idle(millis: Long = 600) {
		repeat((millis / FRAME).toInt()) {
			Thread.sleep(FRAME)
			shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME))
		}
		// a TV draws every frame; without a draw the items that appeared later are not placed, and keys cannot find them
		if (::controller.isInitialized) activity.window.decorView.draw(Canvas(scrap))
	}

	private val scrap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

	/** Page movement tests advance Compose frames and Android timers explicitly, without wall-clock sleeps. */
	protected fun timedShow(comfort: Comfort = Comfort(), content: @Composable BoxScope.() -> Unit) {
		val clock = BroadcastFrameClock()
		timedClock = clock
		val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + clock)
		timedScope = scope
		val recomposer = Recomposer(scope.coroutineContext)
		scope.launch { recomposer.runRecomposeAndApplyChanges() }
		val view = ComposeView(activity)
		view.setParentCompositionContext(recomposer)
		view.setContent {
			CompositionLocalProvider(LocalArtwork provides { it?.let(::fake) }, LocalCardArt provides art) {
				IdanTheme(comfort, content = content)
			}
		}
		activity.setContentView(view)
		tick(80)
	}

	protected fun tick(millis: Long = 16) {
		repeat(((millis + 15) / 16).toInt()) {
			shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
			frameNanos += 16_000_000L
			timedClock?.sendFrame(frameNanos)
			shadowOf(Looper.getMainLooper()).idle()
			activity.window.decorView.draw(Canvas(scrap))
		}
	}

	protected fun pixels(): Bitmap = activity.window.decorView.let { view ->
		Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
	}

	protected fun show(
		comfort: Comfort = Comfort(),
		artwork: @Composable (String?) -> Painter? = { url -> url?.let(::fake) },
		content: @Composable BoxScope.() -> Unit,
	) {
		val view = ComposeView(activity)
		view.setContent {
			CompositionLocalProvider(LocalArtwork provides artwork, LocalCardArt provides art) {
				IdanTheme(comfort, content = content)
			}
		}
		activity.setContentView(view)
		idle()
	}

	protected fun save(name: String) {
		val view = activity.window.decorView
		val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
		view.draw(Canvas(bitmap))
		output.mkdirs()
		File(output, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
	}

	private fun send(action: Int, key: Int) {
		activity.window.decorView.dispatchKeyEvent(KeyEvent(action, key))
	}

	protected fun press(key: Int, hold: Long = 50) {
		send(KeyEvent.ACTION_DOWN, key)
		idle(hold)
		send(KeyEvent.ACTION_UP, key)
		idle(400)
	}

	/** What a real remote sends while OK is held: a press, then the same press again and again. */
	protected fun hold(key: Int) {
		val since = SystemClock.uptimeMillis()
		repeat(30) {
			activity.window.decorView.dispatchKeyEvent(KeyEvent(since, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, key, it))
			idle(50)
		}
		send(KeyEvent.ACTION_UP, key)
		idle(400)
	}

	protected val art = CardArt(
		poster = { "art://poster-${it.titleId}" },
		backdrop = { card, _ -> "art://wide-${card.titleId}" },
	)

	/** A dusk sky in a colour of its own for each address. */
	protected fun fake(url: String): Painter {
		val hue = (url.hashCode() and 0x7fffffff) % 360
		return BrushPainter(
			Brush.linearGradient(
				listOf(Color.hsv(hue.toFloat(), .55f, .62f), Color.hsv((hue + 40f) % 360, .65f, .22f)),
				start = Offset.Zero,
				end = Offset.Infinite,
			),
		)
	}

	protected fun card(id: String, name: String, line: String? = null, progress: Float? = null, series: Boolean = false) = Card(
		id = id, key = id, type = if (series) "series" else "movie", name = name, year = 2025,
		image = Art(primary = "p", backdrop = "b"), line = line, progress = progress,
	)

	protected val people = listOf(
		ProfileEntry("1", "איתן", listOf("art://eitan"), current = true),
		ProfileEntry("2", "נועה", listOf("art://noa")),
		ProfileEntry("3", "איתן ונועה", listOf("art://eitan", "art://noa"), shared = true),
	)

	protected val chrome = Chrome(name = "איתן", profiles = people, clock = "20:47")

	private companion object {
		const val FRAME = 16L
	}
}
