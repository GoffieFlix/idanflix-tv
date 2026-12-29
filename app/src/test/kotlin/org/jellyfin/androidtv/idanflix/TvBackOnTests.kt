package org.jellyfin.androidtv.idanflix

import android.app.Application
import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.Fragment
import androidx.work.WorkManager
import coil3.ImageLoader
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.jellyfin.androidtv.auth.repository.Session
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.data.service.BackgroundService
import org.jellyfin.androidtv.idanflix.app.EXTRA_SWITCH_TO
import org.jellyfin.androidtv.idanflix.app.Opening
import org.jellyfin.androidtv.idanflix.app.Overlay
import org.jellyfin.androidtv.idanflix.app.Watching
import org.jellyfin.androidtv.idanflix.data.AutoOff
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Household
import org.jellyfin.androidtv.idanflix.data.Profile
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.ui.ActionButton
import org.jellyfin.androidtv.idanflix.ui.IdanTheme
import org.jellyfin.androidtv.idanflix.ui.LocalCovered
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.androidtv.ui.browsing.MainActivity
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.navigation.NavigationRepositoryImpl
import org.jellyfin.androidtv.ui.navigation.fragmentDestination
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.jellyfin.androidtv.ui.settings.compat.SettingsViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowMediaPlayer
import java.time.Duration
import java.util.UUID

/** Two buttons of ours, as a page of the app. */
class TestPage : Fragment() {
	val memory = ScreenMemory().apply { focus("one") }

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) =
		ComposeView(requireContext()).apply {
			setContent {
				CompositionLocalProvider(LocalCovered provides Opening.playing) {
					IdanTheme(Comfort()) {
						Row {
							for (key in listOf("one", "two")) ActionButton(key, {}, memory = memory, key = key)
						}
					}
				}
			}
		}
}

/** As the player does: it ends when it leaves the screen, and the page before it comes back. */
class TestFilm : Fragment() {
	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?) = View(requireContext())

	override fun onStop() {
		super.onStop()
		org.koin.core.context.GlobalContext.get().get<NavigationRepository>().goBack()
	}
}

/** The TV is turned off and on with the app itself on the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class TvBackOnTests {
	private val mother = Profile(UUID.randomUUID(), "אמא", false, false, emptyList())
	private val father = Profile(UUID.randomUUID(), "אבא", false, true, emptyList())
	private var lastUsed = System.currentTimeMillis()
	private val navigation = NavigationRepositoryImpl(fragmentDestination<TestPage>())
	private val controller by lazy {
		ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo(4200, 50) }
		startKoin {
			modules(module {
				single<NavigationRepository> { navigation }
				single {
					mockk<SessionRepository>(relaxed = true) {
						every { currentSession } returns MutableStateFlow(Session(mother.id, UUID.randomUUID(), "t"))
					}
				}
				single { mockk<UserRepository>(relaxed = true) { every { currentUser } returns MutableStateFlow(mockk(relaxed = true)) } }
				single { UserPreferences(RuntimeEnvironment.getApplication()) }
				single { PlaybackControllerContainer() }
				single { InteractionTrackerViewModel(get(), get()) }
				single { SettingsViewModel() }
				single { mockk<WorkManager>(relaxed = true) }
				single {
					mockk<BackgroundService>(relaxed = true) {
						every { currentBackground } returns MutableStateFlow(null)
						every { blurBackground } returns MutableStateFlow(false)
						every { enabled } returns MutableStateFlow(false)
					}
				}
				single { mockk<Household>(relaxed = true) { every { list() } returns listOf(mother, father) } }
				single {
					mockk<Profiles>(relaxed = true) {
						every { comfort(any<UUID>()) } returns Comfort()
						every { comfort(any<String>()) } returns Comfort()
						every { lastUsed } answers { this@TvBackOnTests.lastUsed }
						every { me(any()) } returns null
					}
				}
				single { mockk<Content>(relaxed = true) { every { userId } returns null } }
				single { AutoOff() }
				single { Watching() }
				single { mockk<ImageLoader>(relaxed = true) }
				single { mockk<ServiceClient>(relaxed = true) }
			})
		}
		Robolectric.buildActivity(MainActivity::class.java)
	}
	private val activity get() = controller.get()
	private val page get() = activity.supportFragmentManager.fragments.filterIsInstance<TestPage>().single { it.isVisible }

	/** The opening of this start is over, and the page is on the screen. */
	private fun home() {
		navigation.reset(clearHistory = true)
		controller.setup()
		Opening.start(activity, true)
		idle(7_000)
		assertFalse(Opening.playing)
	}

	private fun idle(millis: Long = 600) = repeat((millis / 20).toInt()) {
		Thread.sleep(if (millis > 1_000) 1 else 5)
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
	}

	private fun off() {
		controller.pause().stop()
		activity.application.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
		idle(200)
	}

	private fun on() {
		controller.restart().start().resume()
		activity.application.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
		idle()
	}

	@After
	fun close() {
		activity.setContentView(View(activity))
		idle()
		controller.pause().stop().destroy()
		Opening.reset()
		idle()
		stopKoin()
	}

	@Test
	fun `the video plays over the page, and the focus comes back to where it was`() {
		home()
		page.memory.focus("two")
		idle()
		assertTrue(page.requireView().hasFocus())
		off()
		on()
		assertTrue(Opening.playing)
		assertFalse(page.requireView().hasFocus())
		idle(7_000)
		assertFalse(Opening.playing)
		assertTrue(page.requireView().hasFocus())
		assertEquals("two", page.memory.focused)
	}

	@Test
	fun `in the middle of a film it plays, and then the film's page is there`() {
		home()
		navigation.navigate(fragmentDestination<TestFilm>())
		idle()
		assertTrue(activity.supportFragmentManager.fragments.any { it is TestFilm })
		off()
		on()
		assertTrue(Opening.playing)
		assertFalse(activity.supportFragmentManager.fragments.any { it is TestFilm })
		assertFalse(page.requireView().hasFocus())
		idle(7_000)
		assertTrue(page.requireView().hasFocus())
	}

	@Test
	fun `after more than four hours the video goes on over who is watching`() {
		home()
		off()
		lastUsed -= 5 * 60 * 60_000L
		on()
		val next = shadowOf(activity).nextStartedActivity
		assertEquals("", next.getStringExtra(EXTRA_SWITCH_TO))
		assertTrue(activity.isFinishing)
		assertTrue("one video for both screens", Opening.playing)
	}

	@Test
	fun `a window of a film that ended does not lie over the video`() {
		home()
		Overlay(activity, Comfort()) {}
		idle()
		val dialog: Dialog = ShadowDialog.getLatestDialog()
		assertTrue(dialog.isShowing)
		off()
		on()
		assertFalse(dialog.isShowing)
	}
}
