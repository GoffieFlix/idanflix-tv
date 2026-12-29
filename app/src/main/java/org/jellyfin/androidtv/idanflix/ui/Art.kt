package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import org.jellyfin.androidtv.idanflix.data.Card

/** How a picture address becomes a painter. The app loads it from the server; previews draw their own. */
val LocalArtwork = staticCompositionLocalOf<@Composable (String?) -> Painter?> { { null } }

/** The pictures of a card, given by whoever knows the server. */
class CardArt(
	val poster: (Card) -> String? = { null },
	val backdrop: (Card, Int) -> String? = { _, _ -> null },
)

val LocalCardArt = staticCompositionLocalOf { CardArt() }

private val Grey = ColorFilter.colorMatrix(
	ColorMatrix().apply {
		setToSaturation(0f)
		// spec 5.6: greyed and dimmed to 38 %
		for (row in 0..2) for (column in 0..4) this[row, column] = this[row, column] * .38f
	}
)

/** A picture on a plain tile: what is missing or still loading is a quiet surface, never a broken icon. */
@Composable
fun Art(
	url: String?,
	modifier: Modifier = Modifier,
	grey: Boolean = false,
	alignment: Alignment = Alignment.Center,
) {
	val painter = LocalArtwork.current(url)
	Box(modifier.background(LocalPalette.current.s2)) {
		if (painter != null) {
			Image(
				painter = painter,
				contentDescription = null,
				modifier = Modifier.matchParentSize(),
				contentScale = ContentScale.Crop,
				alignment = alignment,
				colorFilter = if (grey) Grey else null,
			)
		}
	}
}
