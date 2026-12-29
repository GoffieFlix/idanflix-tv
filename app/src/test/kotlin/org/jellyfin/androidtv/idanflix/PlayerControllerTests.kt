package org.jellyfin.androidtv.idanflix

import android.app.Application
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.util.UUID
import org.jellyfin.androidtv.data.compat.StreamInfo
import org.jellyfin.androidtv.idanflix.data.AutoOff
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.NextUpBehavior
import org.jellyfin.androidtv.preference.constant.RefreshRateSwitchingBehavior
import org.jellyfin.androidtv.preference.constant.StillWatchingBehavior
import org.jellyfin.androidtv.preference.constant.ZoomMode
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.androidtv.ui.playback.CustomPlaybackOverlayFragment
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.PlaybackManager
import org.jellyfin.androidtv.ui.playback.VideoManager
import org.jellyfin.androidtv.ui.playback.VideoQueueManager
import org.jellyfin.androidtv.util.apiclient.ReportingHelper
import org.jellyfin.androidtv.util.apiclient.Response
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from

/** What we changed inside upstream's player: the end of an episode, and jumps in a converted film. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PlayerControllerTests {
	private val next = UUID.randomUUID()
	private val fragment = mockk<CustomPlaybackOverlayFragment>(relaxed = true)
	private val streams = mockk<PlaybackManager>(relaxed = true)
	private val video = mockk<VideoManager>(relaxed = true) { every { isInitialized } returns true }
	private val preferences = mockk<UserPreferences>(relaxed = true) {
		every { this@mockk[UserPreferences.refreshRateSwitchingBehavior] } returns RefreshRateSwitchingBehavior.DISABLED
		every { this@mockk[UserPreferences.nextUpBehavior] } returns NextUpBehavior.DISABLED
		every { this@mockk[UserPreferences.stillWatchingBehavior] } returns StillWatchingBehavior.DEFAULT
		every { this@mockk[UserPreferences.playerZoomMode] } returns ZoomMode.FIT
		every { this@mockk[UserPreferences.liveTvDirectPlayEnabled] } returns false
		every { this@mockk[UserPreferences.subtitlesBurnDuringTranscode] } returns false
	}

	private fun episode(id: UUID) = mockk<BaseItemDto>(relaxed = true) {
		every { this@mockk.id } returns id
		every { type } returns BaseItemKind.EPISODE
	}

	@Before
	fun open() {
		stopKoin()
		startKoin {
			modules(module {
				single { preferences }
				single { streams }
				single { mockk<InteractionTrackerViewModel>(relaxed = true) }
				single { mockk<AutoOff>(relaxed = true) }
				single { mockk<ReportingHelper>(relaxed = true) }
				single { mockk<ApiClient>(relaxed = true) }
				single { VideoQueueManager() }
			})
		}
	}

	@After
	fun close() = stopKoin()

	private fun controller() = PlaybackController(listOf(episode(UUID.randomUUID()), episode(next)), fragment)
		.apply { init(video, fragment) }

	@Test
	fun `with the next episode turned off the end of an episode is a card, not a black screen`() {
		controller().onCompletion()
		verify(exactly = 1) { fragment.showNextUp(next) }
	}

	@Test
	fun `a speed the sound refused does not come back in another quality`() {
		val controller = controller()
		controller.setPlaybackSpeed(1.5f)
		controller.onPlaybackSpeedChange(1f)
		assertEquals(1f, PlaybackController::class.java.getDeclaredField("mRequestedPlaybackSpeed").apply { isAccessible = true }.get(controller))
	}

	@Test
	fun `a film without a rate of its own does not stay at the rate of the last one`() {
		// real modes on Robolectric's display: Android's own classes cannot be mocked
		val display = RuntimeEnvironment.getApplication().getSystemService(DisplayManager::class.java).getDisplay(0)
		fun mode(id: Int, rate: Float) = ReflectionHelpers.callConstructor(
			Display.Mode::class.java, from(Int::class.java, id), from(Int::class.java, 1920), from(Int::class.java, 1080), from(Float::class.java, rate),
		)
		ShadowDisplayManager.setSupportedModes(0, mode(display.mode.modeId, 60f), mode(7, 24f))
		every { preferences[UserPreferences.refreshRateSwitchingBehavior] } returns RefreshRateSwitchingBehavior.SCALE_ON_DEVICE
		val window = WindowManager.LayoutParams()
		val activity = mockk<FragmentActivity>(relaxed = true) {
			@Suppress("DEPRECATION")
			every { windowManager.defaultDisplay } returns display
			every { this@mockk.window.attributes } returns window
		}
		every { fragment.requireActivity() } returns activity
		val controller = controller()
		val set = PlaybackController::class.java.getDeclaredMethod("setRefreshRate", MediaStream::class.java).apply { isAccessible = true }
		fun film(rate: Float) = mockk<MediaStream>(relaxed = true) {
			every { realFrameRate } returns rate
			every { width } returns 1920
			every { height } returns 1080
		}
		set.invoke(controller, film(24f))
		assertEquals(7, window.preferredDisplayModeId)
		set.invoke(controller, film(50f))
		assertEquals(0, window.preferredDisplayModeId)
	}

	@Test
	fun `the late answer of an older jump does not move the film`() {
		every { video.isSeekable } returns false
		every { video.duration } returns 3_600_000L
		val answers = mutableListOf<Response<StreamInfo>>()
		val answer = slot<Response<StreamInfo>>()
		every { streams.changeVideoStream(any(), any(), any(), any(), capture(answer)) } answers {
			answers += answer.captured
			mockk(relaxed = true)
		}
		val controller = controller()
		PlaybackController::class.java.getDeclaredField("mCurrentStreamInfo").apply { isAccessible = true }
			.set(controller, mockk<StreamInfo>(relaxed = true))
		every { fragment.lifecycle.currentState } returns androidx.lifecycle.Lifecycle.State.RESUMED
		controller.newSeek(600_000)
		controller.newSeek(1_200_000)
		val old = mockk<StreamInfo>(relaxed = true)
		val new = mockk<StreamInfo>(relaxed = true)
		answers[1].onResponse(new)
		answers[0].onResponse(old)
		verify(exactly = 1) { video.setMediaStreamInfo(any(), new) }
		verify(exactly = 0) { video.setMediaStreamInfo(any(), old) }
	}
}
