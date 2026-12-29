package org.jellyfin.androidtv.idanflix.app

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.idanflix.data.AutoOff
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.compact
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.idanflix.ui.AutoOffPanel
import org.jellyfin.androidtv.idanflix.ui.CornerNotice
import org.jellyfin.androidtv.idanflix.ui.ExtendNotice
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.koin.android.ext.android.get
import org.koin.core.context.GlobalContext
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val TICK_MILLIS = 500L
private const val NOTICE_MILLIS = 8_000L
private const val EXTEND_MILLIS = 20_000L
private const val TIMES = 12
private const val HALF_HOUR = 30

/** What outlives a screen: something to say, and whose timer runs. */
class Watching {
	var say: String? = null
	var user: UUID? = null
}

/** For upstream's player: a film or episode ended. True: it was to be the last one tonight. */
fun stopsHere(): Boolean = GlobalContext.get().get<AutoOff>().ended()

/** Over every screen of the app and its player: a person's own auto-off, and what it has to say. */
fun watchOver(activity: FragmentActivity) {
	activity.lifecycleScope.launch {
		activity.repeatOnLifecycle(Lifecycle.State.RESUMED) { Watch(activity).run() }
	}
}

private class Watch(private val activity: FragmentActivity) {
	private val data = activity.application.get<Content>()
	private val autoOff = activity.application.get<AutoOff>()
	private val watching = activity.application.get<Watching>()
	private val players = activity.application.get<PlaybackControllerContainer>()

	private var notice: Overlay? = null
	private var noticeUntil = 0L
	private var dark: Overlay? = null

	private fun player(): PlaybackController? = players.playbackController?.takeIf { it.hasFragment() }

	suspend fun run() {
		autoOff.back(SystemClock.elapsedRealtime())
		try {
			while (true) {
				tick(SystemClock.elapsedRealtime())
				delay(TICK_MILLIS)
			}
		} finally {
			notice?.close()
			dark?.close()
		}
	}

	private fun tick(now: Long) {
		// nothing opens over the opening video
		if (Opening.playing) return
		val user = data.userId ?: return
		if (watching.user != user) {
			// another person: the last one's timer and news are not theirs
			watching.user = user
			autoOff.off()
			watching.say = null
		}
		val item = player()?.currentlyPlayingItem
		val id = item?.id?.compact()

		when (autoOff.tick(now, id)) {
			AutoOff.Tick.NONE -> Unit
			AutoOff.Tick.WARN -> extendOffer(now)
			AutoOff.Tick.STOP -> {
				notice = notice?.close()
				player()?.fragment?.closePlayer()
				dark = dark?.close()
				// the screen stays dark until somebody presses; the TV's own sleep takes over
				dark = Overlay(activity, data.comfort(), anyKey = true) {
					Box(Modifier.fillMaxSize().background(Color.Black))
				}
			}
		}
		watching.say?.let {
			watching.say = null
			announce(it, now)
		}
		if (notice != null && now >= noticeUntil) notice = notice?.close()
	}

	private fun announce(text: String, now: Long) {
		notice?.close()
		notice = Overlay(activity, data.comfort(), takesKeys = false, clear = true) { CornerNotice(text) }
		noticeUntil = now + NOTICE_MILLIS
	}

	private fun extendOffer(now: Long) {
		notice?.close()
		notice = Overlay(activity, data.comfort(), onBack = { notice = notice?.close() }, clear = true) { memory ->
			ExtendNotice(memory) {
				autoOff.extend(SystemClock.elapsedRealtime())
				notice = notice?.close()
			}
		}
		noticeUntil = now + EXTEND_MILLIS
	}
}

/** The next half hours, "22:00" first. */
internal fun nextHalfHours(now: Date): List<Pair<String, Int>> {
	val time = Calendar.getInstance().apply { this.time = now }
	val minute = time.get(Calendar.HOUR_OF_DAY) * 60 + time.get(Calendar.MINUTE)
	val first = (minute / HALF_HOUR + 1) * HALF_HOUR
	return List(TIMES) { i ->
		val at = first + i * HALF_HOUR
		"%02d:%02d".format(Locale.ROOT, at / 60 % 24, at % 60) to at - minute
	}
}

/** Mockup 47, from the player's controls. */
fun showAutoOff(context: Context, playing: PlaybackController) {
	val activity = context.activity() ?: return
	val data = activity.application.get<Content>()
	val autoOff = activity.application.get<AutoOff>()
	val watching = activity.application.get<Watching>()
	val item = playing.currentlyPlayingItem ?: return
	var window: Overlay? = null
	var times by mutableStateOf<List<Pair<String, Int>>?>(null)
	val done = { words: String? ->
		watching.say = words
		window = window?.close()
	}
	window = Overlay(activity, data.comfort(), onBack = { if (times != null) times = null else done(null) }) { memory ->
		AutoOffPanel(
			episode = item.seriesName != null,
			times = times?.map { it.first },
			memory = memory,
			onEnd = {
				autoOff.endOf(item.id.compact())
				done(
					if (item.seriesName != null) say("כיבוי אוטומטי בסוף הפרק", "Auto-off at the end of this episode")
					else say("כיבוי אוטומטי בסוף הסרט", "Auto-off at the end of this movie"),
				)
			},
			onMinutes = {
				autoOff.inMinutes(SystemClock.elapsedRealtime(), it)
				done(say("כיבוי אוטומטי בעוד $it דקות", if (it == 1) "Auto-off in 1 minute" else "Auto-off in $it minutes"))
			},
			onCertain = { times = nextHalfHours(Date()) },
			onTime = { chosen ->
				times?.firstOrNull { it.first == chosen }?.let { autoOff.inMinutes(SystemClock.elapsedRealtime(), it.second) }
				done(say("כיבוי אוטומטי בשעה $chosen", "Auto-off at $chosen"))
			},
			onNone = {
				autoOff.off()
				done(say("בלי כיבוי אוטומטי", "Auto-off canceled"))
			},
		)
	}
}

private tailrec fun Context.activity(): Activity? = when (this) {
	is Activity -> this
	is android.content.ContextWrapper -> baseContext.activity()
	else -> null
}
