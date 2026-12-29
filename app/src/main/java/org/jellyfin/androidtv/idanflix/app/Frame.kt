package org.jellyfin.androidtv.idanflix.app

import coil3.request.crossfade
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.compose.rememberAsyncImagePainter
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.transformations
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.ui.CardArt
import org.jellyfin.androidtv.idanflix.ui.IdanTheme
import org.jellyfin.androidtv.idanflix.ui.LocalArtwork
import org.jellyfin.androidtv.idanflix.ui.LocalCardArt
import org.jellyfin.androidtv.idanflix.ui.LocalCovered
import org.jellyfin.androidtv.idanflix.ui.LocalVeiled
import org.jellyfin.androidtv.idanflix.ui.Veil
import org.koin.compose.koinInject

private const val PICTURE_FADE = 160

/** The theme with the app's own picture loading. [token] is for pictures that only a signed-in person may read. */
@Composable
fun Frame(comfort: Comfort, token: () -> String?, clear: Boolean = false, content: @Composable BoxScope.() -> Unit) {
	val loader = koinInject<ImageLoader>()
	val data = koinInject<Content>()
	val service = koinInject<ServiceClient>()
	val context = LocalContext.current
	val still = comfort.lessMotion
	val load: @Composable (String?, Boolean) -> Painter? = { url, veiled ->
		if (url == null) null else {
			val secret = if (service.own(url) == url) token() else null
			val request = remember(url, secret, still, veiled, comfort.english) {
				ImageRequest.Builder(context).data(url).apply {
					// not when it is in memory already
					if (!still) crossfade(PICTURE_FADE)
					if (veiled) transformations(Veil(comfort.english))
					if (secret != null) httpHeaders(
						NetworkHeaders.Builder().set("Authorization", ServiceClient.authorization(secret)).build(),
					)
				}.build()
			}
			rememberAsyncImagePainter(request, loader)
		}
	}
	val artwork: @Composable (String?) -> Painter? = { load(it, false) }
	val backdrop: @Composable (String?) -> Painter? = { load(it, true) }
	val cardArt = remember(data) { CardArt(data::poster, data::backdrop) }
	CompositionLocalProvider(LocalArtwork provides artwork, LocalVeiled provides backdrop, LocalCardArt provides cardArt, LocalCovered provides Opening.playing) {
		IdanTheme(comfort, clear, content)
	}
}
