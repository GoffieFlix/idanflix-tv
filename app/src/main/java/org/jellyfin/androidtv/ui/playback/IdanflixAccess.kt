package org.jellyfin.androidtv.ui.playback

import androidx.media3.exoplayer.ExoPlayer

/** IDANFLIX: the TV player under the controller, for the player screen's data and subtitles. */
val PlaybackController.exo: ExoPlayer?
	get() = mVideoManager?.mExoPlayer

/** IDANFLIX: it has its stream and is filling up, after a jump or on a slow line. */
val PlaybackController.loadsInPlace: Boolean
	get() = isStuck && !isBuffering
