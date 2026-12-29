package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.idanflix.data.compact
import org.jellyfin.androidtv.idanflix.player.beforeNext
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import java.util.UUID

class NextEpisodeRuleTests : FunSpec({
	test("the next episode says why the person should decide") {
		fun episode(number: Int, vararg languages: String) = BaseItemDto(
			id = UUID.randomUUID(), type = BaseItemKind.EPISODE, parentIndexNumber = 4, indexNumber = number,
			mediaStreams = languages.map { mockk<MediaStream> { every { type } returns MediaStreamType.SUBTITLE; every { language } returns it } },
		)
		beforeNext(episode(2, "heb"), episode(3, "heb", "eng")) shouldBe null
		beforeNext(episode(2, "heb"), episode(3, "eng")) shouldBe "לפרק הזה אין עדיין כתוביות בעברית"
		beforeNext(episode(2, "heb"), episode(4, "heb")) shouldBe "פרק 3 חסר, הבא הוא פרק 4"
		beforeNext(episode(2, "eng"), episode(3, "eng"), english = true) shouldBe null
		val away = episode(3, "heb")
		beforeNext(episode(2, "heb"), away, off = setOf(away.id.compact())) shouldBe "הפרק הבא לא זמין כרגע"
	}
})
