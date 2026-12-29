package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.PlaybackController.PlaybackState
import org.jellyfin.androidtv.ui.playback.VideoManager

/** When the player waits for its picture, and when it only stands still. */
class LoadingGuardTests : FunSpec({
	val video = mockk<VideoManager> { every { isInitialized } returns true }
	val player = mockk<PlaybackController> {
		every { isStuck } answers { callOriginal() }
		every { isPlaying } answers { callOriginal() }
		every { hasInitializedVideoManager() } returns true
	}
	fun put(name: String, value: Any) = PlaybackController::class.java.getDeclaredField(name).run {
		isAccessible = true
		set(player, value)
	}
	put("mVideoManager", video)
	fun stuck(state: PlaybackState, playing: Boolean = false, wants: Boolean = true): Boolean {
		put("mPlaybackState", state)
		every { video.isPlaying } returns playing
		every { video.wantsToPlay() } returns wants
		return player.isStuck
	}

	test("loading and a picture that stopped in the middle") {
		stuck(PlaybackState.BUFFERING) shouldBe true
		stuck(PlaybackState.PLAYING) shouldBe true
		stuck(PlaybackState.PLAYING, playing = true) shouldBe false
	}

	test("the player's own question, its end, its error and a pause are left alone") {
		stuck(PlaybackState.IDLE) shouldBe false
		stuck(PlaybackState.ERROR) shouldBe false
		stuck(PlaybackState.PAUSED) shouldBe false
		// headphones pulled out: the player paused by itself
		stuck(PlaybackState.PLAYING, wants = false) shouldBe false
	}
})
