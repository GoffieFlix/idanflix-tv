package org.jellyfin.androidtv.idanflix

import android.content.Context
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.coEvery
import io.mockk.coVerify
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Me
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.Response
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.operations.ItemsApi
import org.jellyfin.sdk.api.client.exception.TimeoutException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.androidtv.idanflix.data.compact
import java.nio.file.Files
import java.util.UUID

class FavouritesTests : FunSpec({
	test("favourites use Jellyfin's existing film and series query and failures say nothing") {
		val id = UUID.randomUUID()
		val items = mockk<ItemsApi>()
		val content = Content(
			mockk<Context> { every { filesDir } returns Files.createTempDirectory("content").toFile() },
			mockk<ApiClient> { every { itemsApi } returns items },
			mockk<SessionRepository> { every { currentSession.value?.userId } returns id },
			mockk(), ServiceClient { null },
			mockk<Profiles> { every { me(id) } returns Me() },
		)
		coEvery { items.getItems(recursive = true, collapseBoxSetItems = false, filters = any(), includeItemTypes = any(), limit = any()) } returns
			Response(BaseItemDtoQueryResult(items = listOf(BaseItemDto(id = id, type = BaseItemKind.MOVIE, name = "Here")), totalRecordCount = 1, startIndex = 0), 200, emptyMap())
		content.favourites()?.map { it.id } shouldBe listOf(id.compact())
		coVerify { items.getItems(recursive = true, collapseBoxSetItems = false, filters = listOf(ItemFilter.IS_FAVORITE), includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES), limit = 20) }
		coEvery { items.getItems(recursive = true, collapseBoxSetItems = false, filters = any(), includeItemTypes = any(), limit = any()) } throws TimeoutException()
		content.favourites() shouldBe null
	}
})
