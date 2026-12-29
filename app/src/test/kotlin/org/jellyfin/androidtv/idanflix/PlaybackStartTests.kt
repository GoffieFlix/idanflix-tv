package org.jellyfin.androidtv.idanflix

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.jellyfin.androidtv.ui.playback.PlaybackLauncher
import org.jellyfin.androidtv.ui.playback.stillwatching.StillWatchingViewModel
import org.jellyfin.androidtv.util.sdk.SdkPlaybackHelper
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.androidtv.ui.playback.VideoQueueManager
import org.jellyfin.sdk.api.client.Response
import org.jellyfin.sdk.api.client.exception.TimeoutException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.UserItemDataDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.time.Duration
import java.util.UUID

/** The server goes away between the press on "play" and the player. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PlaybackStartTests {
	private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
	private val launcher = mockk<PlaybackLauncher>(relaxed = true)
	private val preferences = mockk<UserPreferences>(relaxed = true) {
		every { this@mockk[UserPreferences.resumeSubtractDuration] } returns "0"
		every { this@mockk[UserPreferences.cinemaModeEnabled] } returns false
	}
	private val helper = SdkPlaybackHelper(
		// answers nothing: every call throws
		api = mockk<ApiClient>(),
		userPreferences = preferences,
		playbackLauncher = launcher,
		playbackControllerContainer = PlaybackControllerContainer(),
	)

	@Test
	fun `still watching is asked also when the server went away`() {
		val api = mockk<ApiClient>()
		every { api.userLibraryApi } returns mockk { coEvery { getItem(any(), any()) } throws TimeoutException("gone") }
		val asks = StillWatchingViewModel(activity, api, preferences, mockk(relaxed = true))
		val reading = asks.setItemId(UUID.randomUUID())
		settle()
		assertEquals(true, reading.isCompleted)
		assertEquals(false, reading.isCancelled)
		assertNull(asks.item.value)
	}

	private fun saysSo(start: () -> Unit) {
		ShadowToast.reset()
		start()
		settle()
		assertEquals(1, ShadowToast.shownToastCount())
		verify(exactly = 0) { launcher.launch(any(), any(), any(), any(), any(), any()) }
	}

	@Test
	fun `a new film forgets the subtitles chosen in the last one`() {
		val queue = VideoQueueManager()
		queue.setLastPlayedSubtitleLanguageIsoCode("")
		val film = mockk<BaseItemDto> {
			every { mediaType } returns MediaType.VIDEO
			every { type } returns BaseItemKind.MOVIE
		}
		val preferences = mockk<UserPreferences> {
			every { this@mockk[UserPreferences.useExternalPlayer] } returns false
			every { this@mockk[UserPreferences.playbackRewriteVideoEnabled] } returns false
		}
		PlaybackLauncher(mockk(relaxed = true), queue, mockk(relaxed = true), preferences).launch(activity, listOf(film))
		assertNull(queue.getLastPlayedSubtitleLanguageIsoCode())
		assertEquals(listOf(film), queue.getCurrentVideoQueue())
	}

	private fun <T> answer(content: T) = Response(content, 200, emptyMap())

	private fun settle() = repeat(20) {
		Thread.sleep(20)
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
	}

	@Test
	fun `an episode from its start is followed by the next one`() {
		val series = UUID.randomUUID()
		val episodes = List(2) { BaseItemDto(id = UUID.randomUUID(), type = BaseItemKind.EPISODE, seriesId = series) }
		val api = mockk<ApiClient> {
			every { itemsApi } returns mockk {
				coEvery { getItems(ids = listOf(episodes[0].id), fields = any()) } returns answer(BaseItemDtoQueryResult(listOf(episodes[0]), 1, 0))
			}
			every { tvShowsApi } returns mockk {
				coEvery { getEpisodes(seriesId = series, startItemId = episodes[0].id, isMissing = false, limit = any(), fields = any()) } returns
					answer(BaseItemDtoQueryResult(episodes, 2, 0))
			}
		}
		SdkPlaybackHelper(api, preferences, launcher, PlaybackControllerContainer()).retrieveAndPlay(listOf(episodes[0].id), false, 0, 0, activity)
		settle()
		verify(exactly = 1) { launcher.launch(any(), episodes, 0, any(), 0, any()) }
	}

	@Test
	fun `another version of a film keeps its place on the film`() {
		val film = BaseItemDto(id = UUID.randomUUID(), type = BaseItemKind.MOVIE, mediaSources = listOf("a", "b").map { name ->
			mockk<MediaSourceInfo> {
				every { id } returns name
				every { mediaStreams } returns emptyList()
			}
		})
		val api = mockk<ApiClient> { every { userLibraryApi } returns mockk { coEvery { getItem(film.id) } returns answer(film) } }
		SdkPlaybackHelper(api, preferences, launcher, PlaybackControllerContainer()).playVersion(film.id, "b", activity)
		settle()
		// looked at after the check: a mock cannot be asked inside it
		val played = slot<List<BaseItemDto>>()
		verify(exactly = 1) { launcher.launch(any(), capture(played), 0, any(), 0, any()) }
		assertEquals(film.id, played.captured.single().id)
		assertEquals(listOf("b"), played.captured.single().mediaSources?.map { it.id })
	}

	@Test
	fun `a film goes on five seconds earlier, and never before its start`() {
		assertEquals("5", UserPreferences.resumeSubtractDuration.defaultValue)
		every { preferences[UserPreferences.resumeSubtractDuration] } returns UserPreferences.resumeSubtractDuration.defaultValue
		for ((left, starts) in listOf(630_271L to 625_271, 3_000L to 0, 0L to 0)) {
			val film = BaseItemDto(
				id = UUID.randomUUID(), type = BaseItemKind.MOVIE,
				userData = mockk<UserItemDataDto> { every { playbackPositionTicks } returns left * 10_000 },
			)
			val api = mockk<ApiClient> {
				every { userLibraryApi } returns mockk { coEvery { getItem(film.id) } returns answer(film) }
				every { itemsApi } returns mockk {
					coEvery { getItems(ids = listOf(film.id), fields = any()) } returns answer(BaseItemDtoQueryResult(listOf(film), 1, 0))
				}
			}
			val start = mockk<PlaybackLauncher>(relaxed = true)
			val helper = SdkPlaybackHelper(api, preferences, start, PlaybackControllerContainer())
			helper.retrieveAndPlay(film.id, false, activity)
			settle()
			helper.retrieveAndPlay(listOf(film.id), false, null, 0, activity)
			settle()
			verify(exactly = 2) { start.launch(any(), any(), starts, any(), 0, any()) }
		}
	}

	@Test
	fun `play without a server is a message, not a crash`() = saysSo { helper.retrieveAndPlay(UUID.randomUUID(), false, activity) }

	@Test
	fun `play from a place without a server is a message, not a crash`() =
		saysSo { helper.retrieveAndPlay(listOf(UUID.randomUUID()), false, 0, 0, activity) }
}
