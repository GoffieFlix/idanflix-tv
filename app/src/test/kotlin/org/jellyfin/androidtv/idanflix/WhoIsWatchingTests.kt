package org.jellyfin.androidtv.idanflix

import android.app.Application
import androidx.activity.ComponentActivity
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.idanflix.app.EXTRA_SWITCH_TO
import org.jellyfin.androidtv.idanflix.app.askWhoIsWatching
import org.jellyfin.androidtv.idanflix.data.Household
import org.jellyfin.androidtv.idanflix.data.Profile
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WhoIsWatchingTests {
	@After
	fun close() = stopKoin()

	/** Leaving the main screen counts as use: without the request in the intent the start screen lets the last one in. */
	@Test
	fun `after four hours the start screen is told to ask`() {
		val profile = Profile(UUID.randomUUID(), "x", false, true, emptyList())
		startKoin {
			modules(module {
				single { mockk<Household> { every { list() } returns listOf(profile) } }
				single { mockk<SessionRepository> { every { currentSession.value?.userId } returns profile.id } }
				single { mockk<Profiles> { every { lastUsed } returns 0L } }
			})
		}
		val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
		assertTrue(activity.askWhoIsWatching())
		assertEquals("", shadowOf(activity).nextStartedActivity.getStringExtra(EXTRA_SWITCH_TO))
	}
}
