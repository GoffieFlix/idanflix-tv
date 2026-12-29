package org.jellyfin.androidtv.idanflix.player

import org.jellyfin.androidtv.ui.playback.exo
import org.jellyfin.androidtv.idanflix.ui.Act
import org.jellyfin.androidtv.idanflix.app.Curtain
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.idanflix.app.Frame
import org.jellyfin.androidtv.idanflix.app.Overlay
import org.jellyfin.androidtv.idanflix.app.showAutoOff
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Reports
import org.jellyfin.androidtv.idanflix.data.Words
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.ui.playback.CustomPlaybackOverlayFragment
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.overlay.SkipOverlayView
import org.jellyfin.androidtv.util.PlaybackHelper
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.koin.android.ext.android.get
import java.util.Date

private const val TICK = 200L
private const val NO_PICTURE = 2_000L
private const val SENT_SHOWN = 4_000L
private const val TICKS_PER_MILLI = 10_000L
/** What would reach upstream's hidden controls, and start or move a film that is still loading. */
private val STEERING = setOf(
	KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_LEFT,
	KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU,
	KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
	KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_BUTTON_R1,
	KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L2,
)
private val OK = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)

/** The keys of the player, asked before any view gets them. */
object PlayerKeys {
	internal var layer: PlayerLayer? = null

	@JvmStatic
	fun key(event: KeyEvent): Boolean = layer?.key(event) == true

	/** Upstream's own panels stay away while our layer is over its film. */
	@JvmStatic
	fun owns(fragment: CustomPlaybackOverlayFragment) = layer?.let { it.fragment === fragment && !it.live } == true
}

/** Spec 5: our controls over upstream's player. Live television keeps upstream's. */
fun attachPlayer(fragment: CustomPlaybackOverlayFragment, root: View, controller: PlaybackController) {
	PlayerKeys.layer = PlayerLayer(fragment, root as ViewGroup, controller)
}

/** How long the rest of the film takes on the wall clock. */
internal fun leftMillis(rest: Long, speed: Float): Long = if (speed > 0) (rest / speed).toLong() else rest

@Suppress("TooManyFunctions")
internal class PlayerLayer(
	val fragment: CustomPlaybackOverlayFragment,
	private val root: ViewGroup,
	private val controller: PlaybackController,
) : Around {
	private val context = root.context
	private val application = fragment.requireActivity().application
	private val data = application.get<Content>()
	private val reports = application.get<Reports>()
	private val helper = application.get<PlaybackHelper>()
	private val store = PlayerStore(context)
	private val user get() = data.userId?.toString().orEmpty()
	private val film = UpstreamFilm(controller, application.get<UserPreferences>(), store, { user }, this)
	private val model = PlayerModel(film, SystemClock::elapsedRealtime)
	private val memory = ScreenMemory()
	private val view = ComposeView(context)
	private var playing by mutableStateOf(Playing())
	private var clock by mutableStateOf(WallClock())
	private var item: BaseItemDto? = null
	private var previous: BaseItemDto? = null
	private var next: BaseItemDto? = null
	private var lifted = false
	/** The film whose delay was changed now and not told yet, and the minute of the change. */
	private var unsent: Pair<String, Long>? = null
	private val activity = fragment.requireActivity()

	/** The picture that lies over this player from its start. */
	private val held = Curtain.scene

	val live get() = controller.isLiveTv

	init {
		Curtain.filmOpened()
		val comfort = data.comfort()
		view.setContent { Frame(comfort, token = { null }, clear = true) { PlayerScreen(model, film, playing, clock, memory) } }
		model.statsOn = comfort.stats
		view.visibility = View.GONE
		root.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
		view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
			override fun onViewAttachedToWindow(v: View) = Unit
			override fun onViewDetachedFromWindow(v: View) = left()
		})
		fragment.viewLifecycleOwner.lifecycleScope.launch {
			fragment.viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
				while (true) {
					tick()
					delay(TICK)
				}
			}
		}
	}

	/** One film has ended or been left, and the next is not on yet. */
	private val between get() = controller.currentlyPlayingItem?.id != item?.id

	private var movingSince = 0L

	/** The title's picture goes when the film's own is on the screen. Sound without a picture, or a film we cannot ask: a moment later. */
	private fun uncover() {
		if (Curtain.scene?.act != Act.HOLD) return
		if (!live && !controller.isPlaying) {
			movingSince = 0
			return
		}
		val now = SystemClock.elapsedRealtime()
		if (movingSince == 0L) movingSince = now
		val drawn = (controller.exo?.videoDecoderCounters?.renderedOutputBufferCount ?: 0) > 0
		if (live || drawn || now - movingSince > NO_PICTURE) Curtain.leave()
	}

	private fun tick() {
		uncover()
		view.visibility = if (live) View.GONE else View.VISIBLE
		root.findViewById<View>(R.id.leanback_fragment)?.visibility = if (live) View.VISIBLE else View.GONE
		if (live) return
		val now = controller.currentlyPlayingItem
		if (now != null && now.id != item?.id && controller.duration > 0 && controller.isPlaying) changed(now)
		if (between) return model.leave()
		model.tick()
		// the sync bar is at the bottom too, and there the lines must be seen
		val lift = model.mode == Mode.CONTROLS || model.mode == Mode.SYNC
		if (lift != lifted) {
			lifted = lift
			film.apply(model.look, lift)
		}
		if (model.mode == Mode.CONTROLS) {
			val format = DateFormat.getTimeFormat(context)
			val time = System.currentTimeMillis()
			clock = WallClock(format.format(Date(time)), format.format(Date(time + leftMillis(controller.duration - controller.currentPosition, controller.playbackSpeed))))
		}
	}

	private fun changed(now: BaseItemDto) {
		tellShift()
		item = now
		previous = null
		next = null
		lifted = false
		film.started(lifted)
		model.started()
		// a film resumed in the middle is a jump too: its subtitles are checked
		if (controller.currentPosition > TICK * 5) model.jumped()
		val episode = now.type == BaseItemKind.EPISODE
		playing = Playing(
			title = (if (episode) now.seriesName else now.name).orEmpty(),
			line = if (episode) Words.episode(now.parentIndexNumber, now.indexNumber) else "",
			autoOff = org.jellyfin.androidtv.idanflix.app.AutoOffAction.offered(),
			scenes = scenes(now.chapters.orEmpty().map { it.startPositionTicks / TICKS_PER_MILLI to it.name }, controller.duration),
		)
		if (episode) neighbours(now)
	}

	/** The episodes beside this one, whatever the play queue holds. */
	private fun neighbours(now: BaseItemDto) = fragment.viewLifecycleOwner.lifecycleScope.launch {
		val series = now.seriesId ?: return@launch
		// not read: no cards, and the film does not notice
		val around = data.beside(series, now.id) ?: return@launch
		if (item?.id != now.id) return@launch
		val at = around.indexOfFirst { it.id == now.id }
		if (at < 0) return@launch
		previous = around.getOrNull(at - 1)
		next = around.getOrNull(at + 1)
		playing = playing.copy(previous = previous?.let(::neighbour), next = next?.let(::neighbour))
	}

	private fun neighbour(episode: BaseItemDto) = Neighbour(
		Words.episode(episode.parentIndexNumber, episode.indexNumber),
		data.image(episode.id.toString(), "Primary", episode.imageTags?.values?.firstOrNull(), 400),
	)

	fun key(event: KeyEvent): Boolean {
		if (!fragment.isResumed || live) return false
		if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return false
		val down = event.action == KeyEvent.ACTION_DOWN
		val code = event.keyCode
		if (code == KeyEvent.KEYCODE_MEDIA_STOP) {
			if (down) fragment.closePlayer()
			return true
		}
		if (item == null || between) return code in STEERING
		val skip = root.findViewById<SkipOverlayView>(R.id.skip_overlay)
		if (model.mode == Mode.WATCHING && skip?.visible == true) {
			// upstream's "skip the opening" offer: OK takes it, Back sends it away
			val target = skip.targetPositionMs
			if (code in OK && target != null) {
				if (down && event.repeatCount == 0) {
					fragment.clearSkipOverlay()
					model.jump(target)
				}
				return true
			}
			if (code == KeyEvent.KEYCODE_BACK) {
				if (!down) fragment.clearSkipOverlay()
				return true
			}
		}
		return model.key(code, down, event.repeatCount)
	}

	override fun subtitleView(): SubtitleView? = root.findViewById<PlayerView>(R.id.exoPlayerView)?.subtitleView

	override fun send(reason: String?, subtitle: Boolean, said: Map<String, String>, position: Long) {
		val id = item?.id?.toString() ?: return
		fragment.viewLifecycleOwner.lifecycleScope.launch {
			// the film goes on meanwhile; the answer is said in a corner
			model.say(reports.report(data.userId, id, reason.orEmpty(), subtitle, position, said))
		}
	}

	override fun switchTo(next: Boolean) {
		val wanted = (if (next) this.next else previous) ?: return
		model.started()
		if (next && controller.nextItem?.id == wanted.id) controller.next()
		else helper.retrieveAndPlay(wanted.id, false, context)
	}

	override fun autoOff() = showAutoOff(context, controller)

	override fun shiftSaved(millis: Long) {
		val id = item?.id?.toString() ?: return
		unsent = if (millis == 0L) null else id to controller.currentPosition
	}

	/** Spec 5.4: a delay that was kept is told to the server when the film is left, and said for four seconds. */
	private fun tellShift() {
		val (id, position) = unsent ?: return
		val user = data.userId ?: return
		unsent = null
		activity.lifecycleScope.launch {
			val answer = reports.report(user, id, "timing", true, position)
			if (answer == Reports.FAILED || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
			val shown = Overlay(activity, data.comfort(), takesKeys = false, clear = true) {
				SentNotice(if (answer == Reports.SENT) say("נשלח דיווח על סנכרון הכתוביות", "Subtitle sync report sent") else answer)
			}
			try {
				delay(SENT_SHOWN)
			} finally {
				shown.close()
			}
		}
	}

	private fun left() {
		held?.let(Curtain::leave)
		tellShift()
		SubtitleShift.millis = 0
		if (PlayerKeys.layer === this) PlayerKeys.layer = null
	}
}
