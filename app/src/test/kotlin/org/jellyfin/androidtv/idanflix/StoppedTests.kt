package org.jellyfin.androidtv.idanflix

import android.content.Context
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.data.Stopped
import org.jellyfin.androidtv.idanflix.data.compact
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.Response
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.playStateApi
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.api.operations.ItemsApi
import org.jellyfin.sdk.api.operations.PlayStateApi
import org.jellyfin.sdk.api.operations.TvShowsApi
import org.jellyfin.sdk.api.operations.UserLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.UserItemDataDto
import java.nio.file.Files
import java.time.LocalDateTime
import java.util.UUID

/** "להפסיק לעקוב" and "להסיר מהמשך צפייה" while our service is off (404), as on the server today. */
class StoppedTests : FunSpec({
	val service = FakeService()
	val series = UUID.randomUUID()
	val five = UUID.randomUUID()
	val six = UUID.randomUUID()
	val film = UUID.randomUUID()
	val day = LocalDateTime.of(2026, 12, 20, 20, 0)
	var stopped = emptyList<Stopped>()
	val items = mockk<ItemsApi>()
	val library = mockk<UserLibraryApi>()
	val shows = mockk<TvShowsApi>()
	val play = mockk<PlayStateApi>()
	fun <T> answer(value: T) = Response(value, 200, emptyMap())
	fun list(vararg all: BaseItemDto) = answer(BaseItemDtoQueryResult(items = all.toList(), totalRecordCount = all.size, startIndex = 0))
	fun data(id: UUID, played: LocalDateTime?, ticks: Long = 0) =
		UserItemDataDto(playbackPositionTicks = ticks, playCount = 0, isFavorite = false, played = false, key = "k", itemId = id, lastPlayedDate = played)
	fun episode(id: UUID, played: LocalDateTime?, ticks: Long = 0) =
		BaseItemDto(id = id, type = BaseItemKind.EPISODE, seriesId = series, seriesName = "לופין", runTimeTicks = 100, userData = data(id, played, ticks))
	val movie = BaseItemDto(id = film, type = BaseItemKind.MOVIE, name = "דיונה", runTimeTicks = 100, userData = data(film, day, 40))
	var resume = listOf<BaseItemDto>()
	var next = listOf<BaseItemDto>()
	val content = Content(
		mockk<Context> { every { filesDir } returns Files.createTempDirectory("content").toFile() },
		mockk<ApiClient> {
			every { deviceInfo.id } returns "tv"
			every { itemsApi } returns items
			every { userLibraryApi } returns library
			every { tvShowsApi } returns shows
			every { playStateApi } returns play
		},
		mockk<SessionRepository> {
			every { currentSession.value?.userId } returns film
			every { currentSession.value?.accessToken } returns "t"
		},
		mockk(),
		ServiceClient { service.address },
		mockk<Profiles> {
			every { me(any()) } returns null
			every { comfort(any<UUID>()) } returns Comfort()
			every { stopped(any()) } answers { stopped }
			every { putStopped(any(), any()) } answers { stopped = secondArg() }
		},
	)
	suspend fun row() = content.home()?.home?.rows?.firstOrNull { it.id == Content.CONTINUE }?.items.orEmpty().map { it.id }

	beforeTest {
		service.answer = 404 to "Not Found"
		service.asked.clear()
		stopped = emptyList()
		resume = listOf(movie, episode(five, day, 30))
		next = emptyList()
		coEvery { items.getResumeItems(limit = any(), includeItemTypes = any()) } answers { list(*resume.toTypedArray()) }
		coEvery { shows.getNextUp(limit = any()) } answers { list(*next.toTypedArray()) }
		coEvery { items.getItems(recursive = true, collapseBoxSetItems = false, includeItemTypes = any(), sortBy = any(), sortOrder = any(), fields = any(), limit = any()) } returns list(movie)
		coEvery { items.getItems(recursive = true, collapseBoxSetItems = false, filters = any(), includeItemTypes = any(), limit = any()) } returns list()
		coEvery { library.getItem(any(), any()) } answers {
			val id = args.first { it is UUID } as UUID
			answer((resume + next).first { it.id == id })
		}
	}
	afterSpec { service.stop() }

	test("a series leaves the row without our service, keeps its place, and the undo brings it back") {
		row() shouldBe listOf(film.compact(), five.compact())
		val card = Card(id = five.compact(), type = "episode", seriesId = series.compact())
		content.hide(card, true)!! shouldContain "בטלוויזיה הזאת"
		row() shouldBe listOf(film.compact())
		content.hide(card, false) shouldContain "חזר"
		row() shouldBe listOf(film.compact(), five.compact())
	}

	test("watching it again brings it back, also the next episode after one that was only waiting") {
		content.hide(Card(id = five.compact(), type = "episode", seriesId = series.compact()), true)
		resume = listOf(episode(five, day.plusDays(1), 60))
		row() shouldBe listOf(five.compact())

		resume = emptyList()
		next = listOf(episode(five, null))
		stopped = emptyList()
		content.hide(Card(id = five.compact(), type = "episode", seriesId = series.compact()), true)
		row() shouldBe emptyList()
		next = listOf(episode(six, null))
		row() shouldBe listOf(six.compact())
	}

	test("a server that does not answer about it removes nothing and says so") {
		coEvery { library.getItem(any(), any()) } throws org.jellyfin.sdk.api.client.exception.TimeoutException()
		content.hide(Card(id = film.compact()), true) shouldBe null
		row() shouldBe listOf(film.compact(), five.compact())
	}

	test("the service hears it once it is there, but not of what was watched again") {
		content.hide(Card(id = film.compact()), true)
		content.hide(Card(id = five.compact(), type = "episode", seriesId = series.compact()), true)
		resume = listOf(movie, episode(five, day.plusDays(1), 60))
		service.answer = 200 to "{}"
		service.asked.clear()
		content.sendStopped()
		service.asked shouldBe listOf("POST /idanflix/api/app/hide/${film.compact()} ")
		stopped shouldBe emptyList()
	}

	test("marked as watched by mistake: the undo also puts the place back") {
		coEvery { play.markPlayedItem(itemId = film) } returns answer(data(film, day))
		coEvery { play.markUnplayedItem(itemId = film) } returns answer(data(film, day))
		coEvery { items.updateItemUserData(itemId = film, data = any()) } returns answer(data(film, day))
		content.watched(film.compact(), true) shouldBe true
		content.watched(film.compact(), false) shouldBe true
		coVerify { items.updateItemUserData(itemId = film, data = match { it.playbackPositionTicks == 40L && it.played == null }) }
	}
})
