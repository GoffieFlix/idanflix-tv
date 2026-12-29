package org.jellyfin.androidtv.idanflix

import android.app.Application
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.jellyfin.androidtv.idanflix.player.Around
import org.jellyfin.androidtv.idanflix.player.UpstreamFilm
import org.jellyfin.androidtv.idanflix.player.leftMillis
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.exo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlayMethod
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The playback data (spec 5): what exists is said, and nothing else. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PlayerDataTests {
	private val player = mockk<ExoPlayer>(relaxed = true)
	private val controller = mockk<PlaybackController>(relaxed = true)
	private val film = UpstreamFilm(
		controller, mockk(relaxed = true), mockk(relaxed = true), { "" },
		mockk<Around>(relaxed = true) { every { subtitleView() } returns null },
	)

	@Test
	fun `at twice the speed the film ends in half the time`() {
		leftMillis(3_600_000, 2f) shouldBe 1_800_000
		leftMillis(3_600_000, -1f) shouldBe 3_600_000
	}

	@Before
	fun open() {
		mockkStatic("org.jellyfin.androidtv.ui.playback.IdanflixAccessKt")
		every { controller.exo } returns player
		film.shift = 0
	}

	@After
	fun close() = unmockkStatic("org.jellyfin.androidtv.ui.playback.IdanflixAccessKt")

	private fun stream(kind: MediaStreamType, at: Int, name: String, rate: Int? = null) = mockk<MediaStream>(relaxed = true) {
		every { type } returns kind
		every { index } returns at
		every { codec } returns name
		every { bitRate } returns rate
	}

	@Test
	fun `a film played as it is`() {
		every { controller.currentStreamInfo!!.playMethod } returns PlayMethod.DIRECT_PLAY
		every { controller.isTranscoding } returns false
		every { controller.audioStreamIndex } returns 1
		every { controller.subtitleStreamIndex } returns 2
		every { controller.currentMediaSource!!.bitrate } returns 9_600_000
		every { controller.currentMediaSource!!.mediaStreams } returns listOf(
			stream(MediaStreamType.AUDIO, 1, "eac3", 640_000), stream(MediaStreamType.SUBTITLE, 2, "subrip"),
		)
		every { player.videoFormat } returns Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).setHeight(1080)
			.setFrameRate(23.976f).setColorInfo(ColorInfo.Builder().setColorTransfer(C.COLOR_TRANSFER_ST2084).build()).build()
		every { player.audioFormat } returns Format.Builder().setSampleMimeType(MimeTypes.AUDIO_E_AC3).setChannelCount(6).build()
		every { player.totalBufferedDuration } returns 42_000
		film.shift = -500
		film.stats().toMap().minus("פריימים שנפלו") shouldBe mapOf(
			"אופן ניגון" to "Direct Play", "קצב ממוצע" to "9.6 Mbps", "וידאו" to "HEVC 1080p 23.976", "HDR" to "HDR10",
			"קול" to "EAC3 5.1, 640 kbps", "נטען מראש" to "42 s", "כתוביות" to "SUBRIP, -0.5 s",
		)
	}

	@Test
	fun `a converted film says why, and what is not known has no line`() {
		every { controller.currentStreamInfo!!.playMethod } returns PlayMethod.TRANSCODE
		every { controller.currentStreamInfo!!.mediaUrl } returns "https://tv.example.org/videos/1/main.m3u8?TranscodeReasons=AudioCodecNotSupported"
		every { controller.isTranscoding } returns true
		every { controller.currentMediaSource } returns null
		every { player.videoFormat } returns Format.Builder().build()
		every { player.audioFormat } returns null
		every { player.videoDecoderCounters } returns null
		film.stats() shouldBe listOf("אופן ניגון" to "המרה בשרת, בגלל הקול", "נטען מראש" to "0 s")
	}

	@Test
	fun `the kind of file is written only where it tells two subtitles apart`() {
		fun subtitle(at: Int, spoken: String, name: String) = stream(MediaStreamType.SUBTITLE, at, name).also {
			every { it.language } returns spoken
			every { it.isForced } returns false
			every { it.isHearingImpaired } returns false
		}
		every { controller.currentMediaSource!!.mediaStreams } returns listOf(
			subtitle(1, "heb", "subrip"), subtitle(2, "eng", "subrip"), subtitle(3, "eng", "ass"),
		)
		film.subtitleChoices().map { it.detail } shouldBe listOf(null, "SUBRIP", "ASS", null)
		every { controller.currentMediaSource!!.mediaStreams } returns listOf(
			subtitle(1, "heb", "subrip"), subtitle(2, "eng", "subrip"), subtitle(3, "eng", "subrip"),
		)
		film.subtitleChoices().map { it.detail } shouldBe listOf(null, "1", "2", null)
	}
}
