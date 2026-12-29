package org.jellyfin.androidtv.idanflix.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.jellyfin.androidtv.idanflix.ui.StillWatchingScreen
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.stillwatching.StillWatchingState
import org.jellyfin.androidtv.ui.playback.stillwatching.StillWatchingViewModel
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import java.util.UUID

private const val NOBODY_MILLIS = 60_000L

/** Upstream's question and upstream's answers, on our screen. With no answer the watching ends. */
@Composable
fun IdanStillWatching(itemId: UUID) {
	val navigation = koinInject<NavigationRepository>()
	val data = koinInject<Content>()
	val viewModel = koinViewModel<StillWatchingViewModel>()
	val state by viewModel.state.collectAsState()
	val item by viewModel.item.collectAsState()
	val memory = remember { ScreenMemory() }

	LaunchedEffect(itemId) { viewModel.setItemId(itemId) }
	LaunchedEffect(state) {
		when (state) {
			StillWatchingState.STILL_WATCHING -> navigation.navigate(Destinations.videoPlayer(0), true)
			StillWatchingState.CLOSE -> navigation.goBack()
			else -> Unit
		}
	}
	LaunchedEffect(Unit) {
		delay(NOBODY_MILLIS)
		viewModel.close()
	}
	Frame(remember { data.comfort() }, token = { null }) {
		StillWatchingScreen(item?.title, memory, onYes = { viewModel.stillWatching() }, onNo = { viewModel.close() })
	}
}
