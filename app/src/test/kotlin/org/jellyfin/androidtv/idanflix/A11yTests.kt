package org.jellyfin.androidtv.idanflix

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.idanflix.data.DescribedAudio
import org.jellyfin.androidtv.idanflix.ui.Palette
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType

private fun contrast(a: Color, b: Color): Float {
	val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
	return (light + .05f) / (dark + .05f)
}

private fun track(index: Int, title: String?, type: MediaStreamType = MediaStreamType.AUDIO) = MediaStream(
	type = type, index = index, title = title,
	isInterlaced = false, isDefault = false, isForced = false, isHearingImpaired = false, isExternal = false,
	isTextSubtitleStream = false, supportsExternalStream = false,
	videoRange = org.jellyfin.sdk.model.api.VideoRange.UNKNOWN,
	videoRangeType = org.jellyfin.sdk.model.api.VideoRangeType.UNKNOWN,
	audioSpatialFormat = org.jellyfin.sdk.model.api.AudioSpatialFormat.NONE,
)

class A11yTests : FunSpec({
	test("every text colour is at least 4.5 to 1 on what it stands on") {
		val palette = Palette()
		val grounds = listOf(palette.bg, palette.s1, palette.s2, palette.panel)
		for (ground in grounds) for (ink in listOf(palette.t1, palette.t2, palette.accent, palette.ready)) {
			contrast(ink, ground) shouldBeGreaterThanOrEqual 4.5f
		}
		// the quiet third colour stands on the page and on a box, not on a button
		for (ground in listOf(palette.bg, palette.s1, palette.panel)) contrast(palette.t3, ground) shouldBeGreaterThanOrEqual 4.5f
		for (ink in listOf(palette.onLight, palette.onLightSoft)) contrast(ink, palette.t1) shouldBeGreaterThanOrEqual 4.5f
	}

	test("the described sound track is found by its name, and only a sound track") {
		DescribedAudio.track(listOf(track(1, "English"), track(2, "English - Audio Description"))) shouldBe 2
		DescribedAudio.track(listOf(track(1, "English AD"))) shouldBe 1
		DescribedAudio.track(listOf(track(1, "תיאור קולי"))) shouldBe 1
		DescribedAudio.track(listOf(track(1, "Adventure mix"), track(2, "Commentary"), track(3, null))) shouldBe null
		DescribedAudio.track(listOf(track(4, "Descriptive", MediaStreamType.SUBTITLE))) shouldBe null
	}
})
