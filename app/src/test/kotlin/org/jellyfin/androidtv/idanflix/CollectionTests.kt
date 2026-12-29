package org.jellyfin.androidtv.idanflix

import android.content.Context
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.LikeThis
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.TimeoutException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.api.operations.ItemsApi
import org.jellyfin.sdk.api.operations.TvShowsApi
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.UUID

/**
 * Jellyfin folds the films of a collection into one card of the collection, also when asked for films only. On the
 * family's server that hid 187 of 240 films (25.12), and "play" on such a card played whatever came first in it.
 */
class CollectionTests : FunSpec({
	/** The TV refuses a call on the thread of the screen, and an emulator with a fast answer may not show it. */
	test("only Content and the sign-in talk to Jellyfin, so no screen does it on its own thread") {
		val sources = File("src/main/java/org/jellyfin/androidtv/idanflix").walk().filter { it.extension == "kt" }.toList()
		sources.shouldNotBeEmpty()
		sources.filter { it.name !in setOf("Content.kt", "StartFragment.kt") }
			.filter { Regex("""\b\w+Api\.\w+\(""").containsMatchIn(it.readText()) }.map { it.name }.shouldBeEmpty()
	}

	test("the row under a title comes without an id and is still shown") {
		ServiceClient { "" }.decode("""{"row":{"title":"אם אהבת את זה","items":[{"id":"a","name":"א"}]},"stale":false}""", LikeThis.serializer())
			?.row?.items?.size shouldBe 1
	}

	test("every list of titles asks for the titles, never for their collections") {
		val service = FakeService()
		service.answer = 404 to "Not Found"
		val asked = Collections.synchronizedList(mutableListOf<Map<String, Any?>>())
		val api = mockk<ApiClient> { every { deviceInfo.id } returns "tv" }
		coEvery { api.request(any(), any(), any(), any(), any()) } answers {
			if (arg<String>(1) == "/Items") asked += arg<Map<String, Any?>>(3)
			throw TimeoutException()
		}
		every { api.itemsApi } returns ItemsApi(api)
		every { api.tvShowsApi } returns TvShowsApi(api)
		val content = Content(
			mockk<Context> { every { filesDir } returns Files.createTempDirectory("content").toFile() },
			api,
			mockk<SessionRepository> {
				every { currentSession.value?.userId } returns UUID.randomUUID()
				every { currentSession.value?.accessToken } returns "t"
			},
			mockk(),
			ServiceClient { service.address },
			mockk<Profiles> {
				every { me(any()) } returns null
				every { comfort(any<UUID>()) } returns Comfort()
				every { stopped(any()) } returns emptyList()
			},
		)
		val lists: Map<String, suspend () -> Unit> = mapOf(
			"home" to { content.home() },
			"films" to { content.browse(series = false) },
			"series" to { content.browse(series = true) },
			"search" to { content.search("הנוקמים") },
			"first titles" to { content.tasteOffer() },
			"watched" to { content.watchedIds(series = false) },
			"with an actor" to { content.titlesWith(UUID.randomUUID().toString()) },
		)
		val wrong = mutableListOf<String>()
		for ((name, open) in lists) {
			asked.clear()
			open()
			asked.toList().shouldNotBeEmpty()
			if (asked.any { it["collapseBoxSetItems"] != false }) wrong += name
		}
		wrong.shouldBeEmpty()
		service.stop()
	}
})
