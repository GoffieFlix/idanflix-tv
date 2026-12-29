package org.jellyfin.androidtv.idanflix

import android.app.Application
import android.os.Looper
import androidx.lifecycle.MutableLiveData
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.data.compat.StreamInfo
import org.jellyfin.androidtv.data.compat.VideoOptions
import org.jellyfin.androidtv.idanflix.data.AutoOff
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.idanflix.data.SeriesTracks
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.RefreshRateSwitchingBehavior
import org.jellyfin.androidtv.preference.constant.ZoomMode
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.androidtv.ui.playback.CustomPlaybackOverlayFragment
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.PlaybackManager
import org.jellyfin.androidtv.ui.playback.VideoManager
import org.jellyfin.androidtv.ui.playback.VideoQueueManager
import org.jellyfin.androidtv.util.apiclient.ReportingHelper
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.Response
import org.jellyfin.sdk.api.client.extensions.displayPreferencesApi
import org.jellyfin.sdk.api.operations.DisplayPreferencesApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.DisplayPreferencesDto
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.ScrollDirection
import org.jellyfin.sdk.model.api.SortOrder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What was chosen in one episode stays for the series (Bleach, whose two tracks are both English). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SeriesTracksTests {
	private val series = UUID.randomUUID()
	private var user = UUID.randomUUID()
	private val profiles = Profiles(RuntimeEnvironment.getApplication())
	private val queue = VideoQueueManager()

	/** Jellyfin's side; null: it does not answer. */
	private var server: DisplayPreferencesDto? = DisplayPreferencesDto(
		id = null, sortBy = null, rememberIndexing = false, primaryImageHeight = 0, primaryImageWidth = 0,
		customPrefs = mapOf("homesection0" to "nextup"), scrollDirection = ScrollDirection.HORIZONTAL, showBackdrop = false,
		rememberSorting = false, sortOrder = SortOrder.ASCENDING, showSidebar = false, client = "idanflix",
	)

	private fun stream(at: Int, kind: MediaStreamType, lang: String?, name: String? = null, forced: Boolean = false, deaf: Boolean = false) =
		mockk<MediaStream>(relaxed = true) {
			every { index } returns at
			every { type } returns kind
			every { language } returns lang
			every { title } returns name
			every { isForced } returns forced
			every { isHearingImpaired } returns deaf
			every { isTextSubtitleStream } returns false
		}

	private val japanese = stream(1, MediaStreamType.AUDIO, "jpn")
	private val dub = stream(2, MediaStreamType.AUDIO, "eng")
	private val words = stream(3, MediaStreamType.SUBTITLE, "eng", "English")
	private val signs = stream(4, MediaStreamType.SUBTITLE, "eng", "Signs & Songs - English", forced = true)

	private fun source(vararg streams: MediaStream, byServer: Int? = 4) = mockk<MediaSourceInfo>(relaxed = true) {
		every { mediaStreams } returns streams.toList()
		every { defaultSubtitleStreamIndex } returns byServer
		every { defaultAudioStreamIndex } returns 1
	}

	private val bleach = source(japanese, dub, words, signs)

	@Before
	fun open() {
		stopKoin()
		val preferences = mockk<UserPreferences>(relaxed = true) {
			every { this@mockk[UserPreferences.refreshRateSwitchingBehavior] } returns RefreshRateSwitchingBehavior.DISABLED
			every { this@mockk[UserPreferences.playerZoomMode] } returns ZoomMode.FIT
			every { this@mockk[UserPreferences.liveTvDirectPlayEnabled] } returns false
		}
		val jellyfin = mockk<DisplayPreferencesApi> {
			coEvery { getDisplayPreferences(any(), any(), any()) } answers { Response(server ?: error("no answer"), 200, emptyMap()) }
			coEvery { updateDisplayPreferences(any(), any(), any(), any()) } answers {
				server = arg(3)
				Response(Unit, 204, emptyMap())
			}
		}
		val api = mockk<ApiClient>(relaxed = true) { every { displayPreferencesApi } returns jellyfin }
		startKoin {
			modules(module {
				single { preferences }
				single { profiles }
				single { api }
				single { queue }
				single { mockk<SessionRepository> { every { currentSession.value } answers { mockk { every { userId } returns user } } } }
				single { mockk<UserRepository>(relaxed = true) { every { currentUser } returns MutableStateFlow(null) } }
				single { mockk<Content>(relaxed = true) { every { comfort() } returns Comfort() } }
				single { mockk<PlaybackManager>(relaxed = true) }
				single { mockk<InteractionTrackerViewModel>(relaxed = true) }
				single { mockk<AutoOff>(relaxed = true) }
				single { mockk<ReportingHelper>(relaxed = true) }
			})
		}
	}

	@After
	fun close() = stopKoin()

	private fun settle() = repeat(20) {
		shadowOf(Looper.getMainLooper()).idle()
		Thread.sleep(10)
	}

	/** The subtitles an episode really starts with, in a player opened anew. */
	private fun starts(source: MediaSourceInfo): Int? {
		val fragment = mockk<CustomPlaybackOverlayFragment>(relaxed = true) {
			every { viewLifecycleOwnerLiveData } returns MutableLiveData(null)
		}
		val episode = BaseItemDto(id = UUID.randomUUID(), type = BaseItemKind.EPISODE, seriesId = series)
		val controller = PlaybackController(listOf(episode), fragment)
		controller.init(mockk<VideoManager>(relaxed = true) { every { isInitialized } returns true }, fragment)
		val options = VideoOptions()
		PlaybackController::class.java.getDeclaredField("mCurrentOptions").apply { isAccessible = true }.set(controller, options)
		val answer = mockk<StreamInfo>(relaxed = true) { every { mediaSource } returns source }
		PlaybackController::class.java
			.getDeclaredMethod("startItem", BaseItemDto::class.java, Long::class.javaPrimitiveType, StreamInfo::class.java)
			.apply { isAccessible = true }.invoke(controller, episode, 0L, answer)
		return options.subtitleStreamIndex
	}

	@Test
	fun `the whole English chosen in one episode is there in the next, not the signs`() {
		SeriesTracks.keepSubtitle(series, words)
		assertEquals(3, starts(bleach))
		// the numbers of the next episode are others, and the queue was emptied in between
		queue.clearVideoQueue()
		val next = source(
			japanese, stream(2, MediaStreamType.SUBTITLE, "eng", "Signs & Songs - English", forced = true),
			stream(5, MediaStreamType.SUBTITLE, "eng", "English"), stream(6, MediaStreamType.SUBTITLE, "heb"), byServer = 2,
		)
		assertEquals("also when there is Hebrew", 5, starts(next))
	}

	@Test
	fun `an episode with the signs only follows the usual rule and changes nothing`() {
		SeriesTracks.keepSubtitle(series, words)
		// the language of the last film must not bring the signs in either
		queue.setLastPlayedSubtitleLanguageIsoCode("eng")
		assertEquals(null, SeriesTracks.subtitle(series, source(japanese, signs), null))
		assertEquals(6, starts(source(japanese, signs, stream(6, MediaStreamType.SUBTITLE, "heb"))))
		assertEquals(3, starts(bleach))
	}

	@Test
	fun `signs are told by their name when the file does not mark them`() {
		SeriesTracks.keepSubtitle(series, words)
		val unmarked = stream(2, MediaStreamType.SUBTITLE, "en", "Signs & Songs")
		assertEquals(5, SeriesTracks.subtitle(series, source(unmarked, stream(5, MediaStreamType.SUBTITLE, "en", "Dialogue")), 2))
	}

	@Test
	fun `no subtitles is a choice`() {
		SeriesTracks.keepSubtitle(series, null)
		assertEquals(-1, starts(bleach))
		assertTrue(SeriesTracks.withoutHebrew(series))
	}

	@Test
	fun `a series where nothing was chosen, or another person, starts as before`() {
		SeriesTracks.keepSubtitle(UUID.randomUUID(), words)
		assertFalse(SeriesTracks.chosen(series))
		SeriesTracks.keepSubtitle(series, words)
		user = UUID.randomUUID()
		assertEquals(null, SeriesTracks.subtitle(series, bleach, null))
	}

	@Test
	fun `between two equal tracks the one asked for stays`() {
		SeriesTracks.keepSubtitle(series, words)
		assertEquals(7, SeriesTracks.subtitle(series, source(words, stream(7, MediaStreamType.SUBTITLE, "eng", "English")), 7))
	}

	@Test
	fun `the sound stays too, beside the subtitles`() {
		SeriesTracks.keepSubtitle(series, words)
		SeriesTracks.keepAudio(series, dub)
		assertEquals(2, SeriesTracks.audio(series, bleach))
		assertEquals(3, SeriesTracks.subtitle(series, bleach, null))
	}

	@Test
	fun `the choice reaches the server and another TV, and waits when the server is away`() {
		val there = server
		server = null
		SeriesTracks.keepSubtitle(series, words)
		settle()
		assertEquals("kept here meanwhile", 3, SeriesTracks.subtitle(series, bleach, null))
		server = there
		SeriesTracks.keepAudio(series, dub)
		settle()
		assertEquals("what was there stays", "nextup", server?.customPrefs?.get("homesection0"))
		// another TV of the same person knows nothing yet
		profiles.putTracks(user, emptyMap())
		SeriesTracks.keepSubtitle(UUID.randomUUID(), null)
		settle()
		assertEquals(3, SeriesTracks.subtitle(series, bleach, null))
		assertEquals(2, SeriesTracks.audio(series, bleach))
	}
}
