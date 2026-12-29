package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.HebrewSubtitles
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.data.TitleWords
import org.jellyfin.androidtv.idanflix.data.Translating
import org.jellyfin.androidtv.idanflix.data.badge
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType

class TranslatingTests : FunSpec({
	val service = FakeService()
	afterSpec { service.stop() }
	val translating = Translating(ServiceClient { service.address })

	test("the state of a series and both choices") {
		service.answer = 200 to """{"hebrew":"translating","ask":true,"play":"e2","episodes":{"e2":"translating"}}"""
		val state = translating.state("t", "s1")
		state?.translating shouldBe true
		state?.play shouldBe "e2"
		state?.episodes shouldBe mapOf("e2" to "translating")

		service.answer = 200 to """{"ok":true,"text":"נשלח"}"""
		translating.english("t", "e2")
		service.asked.last() shouldBe """POST /idanflix/api/app/hebrew/e2 {"choice":"english"}"""
		translating.tell("t", "e2").said shouldBe "נשלח"
		service.answer = 409 to """{"code":"whose"}"""
		translating.tell("t", "e2").whose shouldBe true
		service.answer = 404 to ""
		translating.state("t", "s1") shouldBe null
	}

	test("the words of the title page, and an answer that has only some of them") {
		service.answer = 200 to """{"hebrew":"ready","title":{"name":"אמילי בפריז","overview":"תשוקות חדשות","overview_dir":"rtl","genres":["קומדיה"]}}"""
		translating.state("t", "s1", "lang=he&names=he")?.title shouldBe TitleWords("אמילי בפריז", "תשוקות חדשות", listOf("קומדיה"))
		service.query shouldBe "lang=he&names=he"
		service.answer = 200 to """{"hebrew":"ready","title":{"genres":["דרמה"]}}"""
		translating.state("t", "s1")?.title shouldBe TitleWords(genres = listOf("דרמה"))
		service.answer = 200 to """{"hebrew":"ready"}"""
		translating.state("t", "s1")?.title shouldBe null
	}

	test("a poster says it is being translated before it says it is dubbed") {
		Card(label = "בתרגום", dubbed = true).badge() shouldBe "בתרגום"
		Card(dubbed = true).badge() shouldBe "מדובב"
	}

	test("a film without Hebrew yet starts with English subtitles") {
		fun stream(at: Int, kind: MediaStreamType, lang: String) = mockk<MediaStream> {
			every { index } returns at
			every { type } returns kind
			every { language } returns lang
			every { isForced } returns false
			every { isTextSubtitleStream } returns true
		}
		val source = mockk<MediaSourceInfo> {
			every { defaultSubtitleStreamIndex } returns null
			every { defaultAudioStreamIndex } returns 0
			every { mediaStreams } returns
				listOf(stream(0, MediaStreamType.AUDIO, "eng"), stream(1, MediaStreamType.SUBTITLE, "fre"), stream(2, MediaStreamType.SUBTITLE, "eng"))
		}
		HebrewSubtitles.choose(source, null) shouldBe 2
	}
})
