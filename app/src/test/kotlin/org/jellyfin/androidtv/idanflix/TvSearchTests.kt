package org.jellyfin.androidtv.idanflix

import android.app.Application
import androidx.core.net.toUri
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.integration.MediaContentProvider
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.TimeoutException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.operations.ItemsApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The search of the TV itself, outside the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TvSearchTests {
	@After
	fun close() = stopKoin()

	@Test
	fun `it finds the films, not the collections they belong to`() {
		var asked: Map<String, Any?> = emptyMap()
		val api = mockk<ApiClient>()
		coEvery { api.request(any(), any(), any(), any(), any()) } answers {
			asked = arg(3)
			throw TimeoutException()
		}
		every { api.itemsApi } returns ItemsApi(api)
		startKoin {
			modules(module {
				single { api }
				single { mockk<SessionRepository> { every { currentSession.value } returns null } }
				single { mockk<Profiles>(relaxed = true) }
			})
		}
		MediaContentProvider().query("content://${BuildConfig.APPLICATION_ID}.content/suggestions/search_suggest_query/matrix".toUri(), null, null, null, null)
		assertEquals("matrix", asked["searchTerm"])
		assertEquals(false, asked["collapseBoxSetItems"])
	}
}
