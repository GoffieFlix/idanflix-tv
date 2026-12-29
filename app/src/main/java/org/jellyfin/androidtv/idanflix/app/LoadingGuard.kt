package org.jellyfin.androidtv.idanflix.app

import android.os.SystemClock
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Failed
import org.jellyfin.androidtv.idanflix.data.Tries
import org.jellyfin.androidtv.idanflix.data.compact
import org.jellyfin.androidtv.idanflix.ui.LoadingScreen
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.jellyfin.androidtv.ui.playback.CustomPlaybackOverlayFragment
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.jellyfin.sdk.model.api.PlayMethod
import org.koin.android.ext.android.inject

private const val TICK_MILLIS = 500L

/**
 * Spec 5.6, beside upstream's player: when the picture does not move, two more tries with a window that can be
 * cancelled, and then back to where the person came from. Never a spinner without an end. Upstream's own retries
 * after an error, its questions and a film the server still converts are left to run.
 */
fun guardLoading(fragment: CustomPlaybackOverlayFragment) {
	val players: PlaybackControllerContainer by fragment.inject()
	val data: Content by fragment.inject()
	val owner = fragment.viewLifecycleOwner
	owner.lifecycleScope.launch {
		owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
			val tries = Tries()
			var window: LoadingWindow? = null
			var lost = false
			try {
				while (true) {
					delay(TICK_MILLIS)
					val player = players.playbackController ?: continue
					val waiting = player.isStuck
					val stream = player.currentStreamInfo
					// no answer yet, or a conversion: asking again would only begin the server's work anew
					val patient = stream == null || stream.playMethod == PlayMethod.TRANSCODE
					val step = tries.tick(SystemClock.elapsedRealtime(), waiting, patient, stream to player.loadedMillis)
					if (step == Tries.Step.FINE) {
						window = window?.close()
						lost = false
						continue
					}
					if (window == null) window = LoadingWindow(fragment, data, player)
					window.attempt = tries.current
					when (if (lost) Tries.Step.GIVE_UP else step) {
						Tries.Step.FINE, Tries.Step.SLOW -> Unit
						Tries.Step.ASK -> player.currentlyPlayingItem?.id?.compact()?.let { id ->
							launch { lost = data.availability()?.let { !it.available && id in it.unavailable } == true }
						}
						Tries.Step.RETRY -> again(player)
						Tries.Step.GIVE_UP -> {
							player.currentlyPlayingItem?.let { data.gaveUp(Failed(it.id.compact(), it.seriesName ?: it.name.orEmpty())) }
							window = window?.close()
							fragment.closePlayer()
							break
						}
					}
				}
			} finally {
				window?.close()
			}
		}
	}
}

/** The same place again, as upstream does for a changed stream. */
private fun again(player: PlaybackController) {
	val position = player.currentPosition
	player.stop()
	player.play(position)
}

/** A window of its own, so the remote belongs to "cancel" and the player's keys stay as they are. */
private class LoadingWindow(fragment: CustomPlaybackOverlayFragment, data: Content, player: PlaybackController) {
	var attempt by mutableIntStateOf(1)
	private val dialog = ComponentDialog(fragment.requireContext(), android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)

	init {
		val item = player.currentlyPlayingItem
		val name = item?.seriesName ?: item?.name.orEmpty()
		val backdrop = item?.let { data.backdrop(data.card(it), 1920) }
		val memory = ScreenMemory()
		val comfort = data.comfort()
		// Back and "cancel" are the same: out of the player
		dialog.onBackPressedDispatcher.addCallback { cancel(fragment) }
		dialog.setContentView(ComposeView(dialog.context).apply {
			setContent {
				Frame(comfort, token = { null }) { LoadingScreen(name, attempt, backdrop, memory) { cancel(fragment) } }
			}
		}, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
		dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
		dialog.show()
	}

	private fun cancel(fragment: CustomPlaybackOverlayFragment) {
		close()
		fragment.closePlayer()
	}

	fun close(): LoadingWindow? {
		if (dialog.isShowing) dialog.dismiss()
		return null
	}
}
