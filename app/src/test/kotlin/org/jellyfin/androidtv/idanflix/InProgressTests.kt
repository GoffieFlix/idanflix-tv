package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.idanflix.data.inProgress
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.UserItemDataDto
import java.time.LocalDateTime
import java.util.UUID

class InProgressTests : FunSpec({
	fun episode(number: Int, minute: Int? = null, ticks: Long = 0) = BaseItemDto(
		id = UUID.randomUUID(), type = BaseItemKind.EPISODE, parentIndexNumber = 6, indexNumber = number,
		userData = mockk<UserItemDataDto> {
			every { lastPlayedDate } returns minute?.let { LocalDateTime.of(2026, 12, 26, 19, it) }
			every { playbackPositionTicks } returns ticks
		},
	)

	// seen on the TCL, 26.12: episode 3 had four minutes left and the button said "to start, episode 1"
	test("the episode that was stopped in the middle goes on, also when nothing before it was finished") {
		inProgress(listOf(episode(1), episode(2), episode(3, 20, 5), episode(4)))?.indexNumber shouldBe 3
	}

	test("the last one touched decides: after a finished episode Jellyfin says what is next") {
		inProgress(listOf(episode(1, 10, 5), episode(2, 30), episode(3))) shouldBe null
		inProgress(listOf(episode(1), episode(2))) shouldBe null
	}
})
