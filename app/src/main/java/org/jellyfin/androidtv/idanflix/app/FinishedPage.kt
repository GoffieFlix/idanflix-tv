package org.jellyfin.androidtv.idanflix.app

import org.jellyfin.androidtv.idanflix.ui.Shapes
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Row
import org.jellyfin.androidtv.idanflix.data.compact
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.idanflix.ui.FinishedScreen
import org.jellyfin.androidtv.ui.navigation.Destination
import org.jellyfin.androidtv.ui.navigation.fragmentDestination
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import java.util.UUID

private const val ARG_EPISODE = "episode"

fun finishedDestination(episode: UUID): Destination.Fragment =
	fragmentDestination<FinishedPage> { putString(ARG_EPISODE, episode.toString()) }

/** After the last episode there is (mockup 36). */
class FinishedPage : IdanPage() {
	private var series by mutableStateOf<Card?>(null)
	private var season by mutableStateOf<Int?>(null)
	private var similar by mutableStateOf<Row?>(null)

	override fun forget() {
		super.forget()
		series = null
		season = null
		similar = null
	}

	override suspend fun load() {
		if (series != null) return
		val episode = arguments?.getString(ARG_EPISODE)?.toUUIDOrNull()?.let { data.item(it.compact()) }
		val found = episode?.seriesId?.let { data.item(it.compact()) }
		if (found == null) {
			// nothing to say without the series: back to where the watching began, as before
			if (!navigation.goBack()) navigation.reset(org.jellyfin.androidtv.ui.navigation.Destinations.home, true)
			return
		}
		// a series that still airs has more of this season to come: "you finished", without "the season"
		season = episode.parentIndexNumber.takeIf { found.status != "Continuing" }
		series = data.card(found)
		similar = data.similar(found.id.compact())
	}

	private fun like(likes: Boolean) {
		val id = series?.id ?: return
		viewLifecycleOwner.lifecycleScope.launch {
			window.message = when {
				!data.like(id, likes) -> say("לא הצלחנו. נסו שוב מאוחר יותר", "That didn't work. Try again later")
				likes -> say("נשמר. נציע לכם עוד כאלה", "Saved. We'll suggest more like this")
				else -> say("נשמר. נציע פחות כאלה", "Saved. We'll suggest fewer like this")
			}
		}
	}

	@Composable
	override fun BoxScope.Screen() {
		val shown = series ?: return Shapes(top = 380)
		FinishedScreen(
			shown, season, similar, chrome(), memory, window, cardActions(),
			onLike = ::like, onSeries = { openTitle(shown) },
		)
	}
}
