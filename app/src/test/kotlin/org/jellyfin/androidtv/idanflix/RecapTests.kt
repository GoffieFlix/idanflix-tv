package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.idanflix.data.SeasonRecaps
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.data.startsSeason
import org.jellyfin.androidtv.idanflix.data.wrongRecap

class RecapTests : FunSpec({
	test("a server without recaps shows none") {
		val server = FakeService()
		server.answer = 404 to """{"detail":"Not Found"}"""
		SeasonRecaps(ServiceClient { server.address }).of("t", "abc") shouldBe emptyList()
		server.answer = 200 to "<html>oops</html>"
		SeasonRecaps(ServiceClient { server.address }).of("t", "abc") shouldBe emptyList()
		server.stop()
	}

	test("the recaps of a title, the question noted and a wrong one reported") {
		val server = FakeService()
		server.answer = 200 to """{"recaps":[{"id":4,"season":2,"label":{"he":"תקציר עונה 1","en":"Season 1 recap"},
			"duration_s":540,"ask":true,"more":1}]}"""
		val recaps = SeasonRecaps(ServiceClient { server.address })
		val found = recaps.of("t", "abc").single()
		found.season shouldBe 2
		found.label.he shouldBe "תקציר עונה 1"
		found.minutes shouldBe 9
		found.ask shouldBe true
		recaps.asked("t", 4)
		recaps.wrong("t", 4) shouldBe true
		server.asked.map { it.trim() } shouldBe
			listOf("GET /idanflix/api/app/recap/abc", "POST /idanflix/api/app/recap/4/asked", "POST /idanflix/api/app/recap/4/wrong")
		recaps.video(4) shouldBe "${server.address.trimEnd('/')}/idanflix/api/app/recap/4/video.mp4"
		recaps.subtitles(4, english = true) shouldBe "${server.address.trimEnd('/')}/idanflix/api/app/recap/4/en.srt"
		recaps.subtitles(4, english = false) shouldBe "${server.address.trimEnd('/')}/idanflix/api/app/recap/4/he.srt"
		server.stop()
	}

	test("only a new season that is just beginning gets the question") {
		startsSeason(season = 2, episode = 1, position = null, played = false) shouldBe true
		startsSeason(season = 1, episode = 1, position = null, played = false) shouldBe false
		startsSeason(season = 3, episode = 2, position = null, played = false) shouldBe false
		startsSeason(season = 2, episode = 1, position = 600, played = false) shouldBe false
		startsSeason(season = 2, episode = 1, position = 0, played = true) shouldBe false
		startsSeason(season = null, episode = null, position = null, played = null) shouldBe false
	}

	test("\"the recap does not fit\" is about the one just watched, else the coming season's") {
		val two = listOf(2, 3).map { org.jellyfin.androidtv.idanflix.data.SeasonRecap(id = it * 10L, season = it) }
		wrongRecap(two, watched = 30, season = 2) shouldBe 30L
		wrongRecap(two, watched = null, season = 2) shouldBe 20L
		wrongRecap(two, watched = null, season = 7) shouldBe 30L
		wrongRecap(emptyList(), watched = null, season = 2) shouldBe null
	}
})
