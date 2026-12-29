package org.jellyfin.androidtv.idanflix.app

import android.content.Context
import android.view.View
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.overlay.CustomPlaybackTransportControlGlue
import org.jellyfin.androidtv.ui.playback.overlay.VideoPlayerAdapter
import org.jellyfin.androidtv.ui.playback.overlay.action.CustomAction
import org.koin.core.context.GlobalContext

/** "כיבוי אוטומטי" among the player's buttons (spec 4.1b). */
class AutoOffAction(
	context: Context,
	glue: CustomPlaybackTransportControlGlue,
) : CustomAction(context, glue) {
	init {
		initializeWithIcon(R.drawable.ic_time)
		setLabels(arrayOf(say("כיבוי אוטומטי", "Auto-off")))
	}

	override fun handleClickAction(
		playbackController: PlaybackController,
		videoPlayerAdapter: VideoPlayerAdapter,
		context: Context,
		view: View,
	) = showAutoOff(view.context, playbackController)

	companion object {
		@JvmStatic
		fun offered(): Boolean = GlobalContext.get().get<Content>().userId != null
	}
}
