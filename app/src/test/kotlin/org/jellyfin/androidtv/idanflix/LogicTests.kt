package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.idanflix.app.takenBack
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Gate
import org.jellyfin.androidtv.idanflix.data.HebrewSubtitles
import org.jellyfin.androidtv.idanflix.data.Home
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Row
import org.jellyfin.androidtv.idanflix.data.withList
import org.jellyfin.androidtv.idanflix.data.Profile
import org.jellyfin.androidtv.idanflix.data.ServiceJson
import org.jellyfin.androidtv.idanflix.data.Words
import org.jellyfin.androidtv.idanflix.data.switchedOn
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.exception.TimeoutException
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.SubtitlePlaybackMode
import org.jellyfin.sdk.model.api.UserConfiguration
import java.util.UUID

class LogicTests : FunSpec({
	test("my list follows what to watch next, once, and nothing without an id is drawn") {
		val here = Card(id = "here")
		for (leading in listOf(emptyList(), listOf("continue"), listOf("upcoming"), listOf("continue", "upcoming"))) {
			val home = Home(rows = (leading + "films").map { Row(it, it, items = listOf(here)) })
			val merged = home.withList(listOf(here, here))
			merged.rows.map { it.id } shouldBe leading + listOf("list", "films")
			merged.rows[leading.size].items shouldBe listOf(here)
			home.withList(emptyList()) shouldBe home
		}
		Home(rows = listOf(Row("list", "My list", items = listOf(here)))).withList(emptyList()).rows shouldBe emptyList()
		val row = Row("x", "X", items = listOf(Card(type = "movie", name = "Far"), here))
		Home(rows = listOf(row, Row("y", "Y", items = row.items.take(1)))).drawable().rows shouldBe listOf(row.copy(items = listOf(here)))
	}

	test("a switch is what the server says, else open") {
		switchedOn(emptyMap(), "game") shouldBe true
		switchedOn(mapOf("game" to false), "game") shouldBe false
	}

	test("the home answer of the service is read, unknown fields and rows are skipped") {
		val home = ServiceJson.decodeFromString(
			Home.serializer(),
			"""
			{"profile":{"name":"א","shared":false},"stale":false,"new_field":1,
			 "hero":{"id":"a1","key":"movie:1","type":"movie","name":"הים השקט","year":2025,
			         "image":{"primary":"p","backdrop":null},"overview":"o","genres":["דרמה"],"hebrew":"ready"},
			 "rows":[
			  {"id":"continue","title":"להמשיך לצפות","style":"wide","items":[
			    {"id":"e1","key":"tv:2","type":"episode","name":"x","series_id":"s1","progress":0.5,"start":600000000}]},
			  {"id":"ask","title":"לבקש","style":"request","items":[{"id":null,"key":"movie:3","name":"y"}]},
			  {"id":"later","title":"שורה מגרסה עתידית","style":"carousel","items":[{"id":"z","key":"k","name":"n"}]},
			  {"id":"continue","title":"פעמיים","style":"wide","items":[{"id":"e2","key":"tv:3","name":"y"}]},
			  {"id":"empty","title":"ריקה","style":"poster","items":[]}
			 ],"banners":[],"switches":{}}
			""",
		).drawable()

		home.rows.map { it.id } shouldBe listOf("continue")
		home.rows[0].items[0].titleId shouldBe "s1"
		home.rows[0].items[0].start shouldBe 600000000L
		home.hero?.genres shouldBe listOf("דרמה")
	}

	test("who is watching is asked after four hours, and only when there is something to choose or to protect") {
		val hour = 60 * 60 * 1000L
		val now = 100 * hour
		Gate.askWhoIsWatching(2, false, now - 4 * hour, now) shouldBe true
		Gate.askWhoIsWatching(2, false, now - 3 * hour, now) shouldBe false
		Gate.askWhoIsWatching(1, false, 0, now) shouldBe false
		Gate.askWhoIsWatching(1, true, now - 5 * hour, now) shouldBe true
		// the clock of the TV went back
		Gate.askWhoIsWatching(2, false, now + hour, now) shouldBe true
	}

	test("a profile with a code opens by itself only for the one who was let in last") {
		val now = 1_000_000_000L
		val (adult, open) = listOf(true, false).map { Profile(UUID.randomUUID(), "x", false, it, emptyList()) }
		fun atStart(profiles: List<Profile>, last: Profile, viewer: Profile = last) =
			Gate.askAtStart(profiles, last.id, now, now, viewer.id.toString())
		atStart(listOf(adult, open), adult) shouldBe false
		atStart(listOf(adult), adult, viewer = open) shouldBe true
		atStart(listOf(adult, open), open, viewer = adult) shouldBe false
	}

	test("only a refusal by the server ends a sign-in, never a slow or broken one") {
		InvalidStatusException(401).takenBack() shouldBe true
		InvalidStatusException(403).takenBack() shouldBe false
		InvalidStatusException(502).takenBack() shouldBe false
		TimeoutException("slow").takenBack() shouldBe false
	}

	test("a film starts with Hebrew subtitles unless it speaks Hebrew or the person chose otherwise") {
		fun stream(at: Int, kind: MediaStreamType, lang: String, text: Boolean = true) = mockk<MediaStream> {
			every { index } returns at
			every { type } returns kind
			every { language } returns lang
			every { isForced } returns false
			every { isTextSubtitleStream } returns text
		}
		fun film(spoken: String) = mockk<MediaSourceInfo> {
			every { defaultAudioStreamIndex } returns 1
			every { defaultSubtitleStreamIndex } returns 2
			every { mediaStreams } returns listOf(
				stream(1, MediaStreamType.AUDIO, spoken), stream(2, MediaStreamType.SUBTITLE, "eng"),
				stream(3, MediaStreamType.SUBTITLE, "heb", text = false), stream(4, MediaStreamType.SUBTITLE, "heb"),
			)
		}
		fun person(lang: String?, mode: SubtitlePlaybackMode = SubtitlePlaybackMode.DEFAULT) = mockk<UserConfiguration> {
			every { subtitleLanguagePreference } returns lang
			every { subtitleMode } returns mode
		}
		HebrewSubtitles.choose(film("eng"), person("")) shouldBe 4
		HebrewSubtitles.choose(film("eng"), null) shouldBe 4
		HebrewSubtitles.choose(film("heb"), person(null)) shouldBe 2
		HebrewSubtitles.choose(film("eng"), person("rus")) shouldBe 2
		HebrewSubtitles.choose(film("eng"), person(null, SubtitlePlaybackMode.NONE)) shouldBe 2
		// the choice in our own settings
		HebrewSubtitles.choose(film("eng"), person("rus"), Comfort.SUBTITLES_ENGLISH) shouldBe 2
		HebrewSubtitles.choose(film("heb"), person(null), Comfort.SUBTITLES_NONE) shouldBe null
	}

	test("a Hebrew line is told by its letters, a prefix fits the name, and the tags of a page are not shown") {
		Words.isHebrew("OK מנגן מתחילת הסצנה") shouldBe true
		Words.isHebrew("Obi-Wan Kenobi, 1") shouldBe false
		Words.to("נועה") shouldBe "לנועה"
		Words.to("Noa") shouldBe "ל-Noa"
		Words.plain("a manga series.<br>The cave") shouldBe "a manga series. The cave"
		Words.plain("1 < 2") shouldBe "1 < 2"
	}

	test("Hebrew phrases with numbers and names") {
		Words.timeLeft(1) shouldBe "נשארה דקה"
		Words.timeLeft(21) shouldBe "נשארו 21 דקות"
		Words.episode(2, 4) shouldBe "עונה 2, פרק 4"
		Words.duration(172) shouldBe "שעתיים ו-52 דקות"
		Words.duration(61) shouldBe "שעה ודקה"
		Words.duration(46) shouldBe "46 דקות"
		Words.together(listOf("איתן", "נועה")) shouldBe "איתן ונועה"
		Words.together(listOf("איתן", "נועה", "דנה")) shouldBe "איתן, נועה ודנה"
		val people = listOf("Noa", "home", "דנה", "ורד")
		for (some in listOf(people.take(2), people.take(3), listOf("דנה", "ורד"))) {
			Words.shared(Words.together(some), people) shouldBe some.joinToString(" & ")
		}
		Words.shared("הורים וילדים", people) shouldBe "הורים וילדים"
		Words.shared("Noa", people) shouldBe "Noa"
	}

	test("focus stays on its card, else lands on the same place, and is left alone under a window") {
		val memory = ScreenMemory()
		val rows = listOf(listOf("a/1", "a/2", "a/3"), listOf("b/1"))

		memory.settleRows(emptyList(), rows, "a/1")
		memory.focused shouldBe "a/1"

		memory.focused = "a/3"
		memory.settleRows(emptyList(), rows, "a/1")
		memory.settleRows(emptyList(), listOf(listOf("a/1", "a/2"), listOf("b/1")), "a/1")
		memory.focused shouldBe "a/2"

		memory.focused = "menu/like"
		memory.settleRows(emptyList(), rows, "a/1") shouldBe false
		memory.focused shouldBe "menu/like"
	}
})
