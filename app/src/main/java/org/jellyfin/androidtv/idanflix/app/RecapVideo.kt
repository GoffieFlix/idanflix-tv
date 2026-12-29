package org.jellyfin.androidtv.idanflix.app

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import org.jellyfin.androidtv.idanflix.data.ServiceClient

private const val START_MILLIS = 15_000L

/**
 * The recap itself, from our own server: it is no Jellyfin item, so it never counts as watched. Whatever goes wrong
 * calls [onEnd]: a recap never delays the episode.
 */
@OptIn(UnstableApi::class)
@Composable
fun RecapVideo(url: String, subtitles: String?, language: String, token: String, onEnd: () -> Unit) {
	val context = LocalContext.current
	val end by rememberUpdatedState(onEnd)
	val player = remember(url) {
		// a redirect would carry the token elsewhere
		val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
		val source = OkHttpDataSource.Factory(client)
			.setDefaultRequestProperties(mapOf("Authorization" to ServiceClient.authorization(token)))
		val item = MediaItem.Builder().setUri(url)
		if (subtitles != null) item.setSubtitleConfigurations(
			listOf(
				MediaItem.SubtitleConfiguration.Builder(subtitles.toUri()).setMimeType(MimeTypes.APPLICATION_SUBRIP)
					.setLanguage(language).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()
			)
		)
		ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(source)).build().apply {
			addListener(object : Player.Listener {
				override fun onPlaybackStateChanged(playbackState: Int) {
					if (playbackState == Player.STATE_ENDED) end()
				}

				override fun onPlayerError(error: PlaybackException) = end()
			})
			setMediaItem(item.build())
			prepare()
		}
	}
	// it waits while something is over it (the opening, a parent's message, the time is up)
	val inFront = LocalWindowInfo.current.isWindowFocused && !Opening.playing
	LaunchedEffect(player, inFront) { player.playWhenReady = inFront }
	LaunchedEffect(player) {
		delay(START_MILLIS)
		if (player.playbackState != Player.STATE_READY && player.currentPosition == 0L) end()
	}
	val lifecycle = LocalLifecycleOwner.current.lifecycle
	DisposableEffect(player) {
		// nothing keeps playing after Home
		val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) player.pause() }
		lifecycle.addObserver(observer)
		onDispose {
			lifecycle.removeObserver(observer)
			player.release()
		}
	}
	AndroidView(
		factory = {
			PlayerView(it).apply {
				useController = false
				keepScreenOn = true
				isFocusable = false
				descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
			}
		},
		modifier = Modifier.fillMaxSize(),
		update = { it.player = player },
	)
}
