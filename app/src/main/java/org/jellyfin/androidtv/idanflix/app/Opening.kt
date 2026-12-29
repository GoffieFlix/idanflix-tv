package org.jellyfin.androidtv.idanflix.app

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.idanflix.data.Comfort
import timber.log.Timber

/**
 * The opening of spec 4.15. It lies over the screens, which load behind it, and moves with them from the start
 * activity to the main one. It plays to its end: keys do nothing and reach nothing, and until it is gone
 * the screens behind have no focus and no keyboard. Anything that goes wrong just removes it.
 */
object Opening {
	/** A video that does not end, or never starts, must not keep the screen. */
	private const val LIMIT = 6_500L

	/** At its end the last picture stays this long at most while the page behind still loads. */
	private const val HOLD = 1_000L

	/** A new screen that is not drawn by then takes the video anyway. */
	private const val MOVE = 500L
	private const val LATE = 3_000L
	const val BACKDROP = 0xFF101113.toInt()
	private val VOLUME = setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE)

	private var started = false

	/** Android keeps the app alive while the TV is off: the next time it is opened is a first one again. */
	private var tvWasOff = false

	/**
	 * Off or on: for an app in the background Android 14 may keep only the last of the two, and may hand it over just
	 * after the app was opened. An opening that was skipped a moment ago then still plays.
	 */
	private val tvOff = object : BroadcastReceiver() {
		override fun onReceive(context: Context, intent: Intent) {
			val on = context.getSystemService(PowerManager::class.java).isInteractive
			// news of the time it was off, for which the video plays already, or which a link ended
			if (on && (playing || linked)) return
			tvWasOff = true
			val sound = skipped ?: return
			val activity = screen ?: return
			if (on) start(activity, sound)
		}
	}

	/** The sound of a start that did not play, for [LATE] after it, and the activity now on the screen. */
	private var skipped: Boolean? = null
	private var screen: Activity? = null

	/** For [LATE] after a link: what it opened stays uncovered, also when the home that was kept comes back behind it. */
	private var linked = false
	private val forget = Runnable {
		skipped = null
		linked = false
	}
	private var listening: Context? = null
	private var player: MediaPlayer? = null
	private var cover: FrameLayout? = null

	/** The cover of the screen that is going: it stays, so what loads there never shows. */
	private var before: FrameLayout? = null

	/** The video came to its end; the page behind has what it needs. */
	private var over = false
	private var loaded = false

	/** It is on the screen: what lies behind waits with its focus, and windows of our own do not open. */
	var playing by mutableStateOf(false)
		private set

	private var ready = false

	/** The picture being drawn. It moves between the activities: a player whose picture is destroyed stops for good. */
	private var picture: SurfaceTexture? = null
	private var surface: Surface? = null

	/** Keys still held from the time of the video: their release must not reach the screen behind either. */
	private val held = mutableSetOf<Int>()
	private val handler = Handler(Looper.getMainLooper())
	private val timeout = Runnable { end() }

	/** With sound, without (false), or not at all (null). */
	fun sound(comfort: Comfort): Boolean? = when {
		comfort.lessMotion || comfort.opening == Comfort.OPENING_OFF -> null
		else -> comfort.opening == Comfort.OPENING_SOUND
	}

	/**
	 * Called by every start of the start activity; the first one of the app can play, and the first after the TV was off.
	 * [sound] null: this start is not one to interrupt (off, a link from the TV's home screen, a restore).
	 */
	fun start(activity: Activity, sound: Boolean?) {
		if (listening == null) listening = activity.applicationContext.also {
			// only Android itself can send these two, so no "exported" flag, which costs a permission before Android 13
			it.registerReceiver(tvOff, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) })
		}
		val play = (!started || tvWasOff) && sound != null && !Safety.safe
		started = true
		tvWasOff = false
		follow(activity)
		handler.removeCallbacks(forget)
		skipped = sound.takeUnless { play || player != null }
		if (sound == null) linked = true
		handler.postDelayed(forget, LATE)
		if (sound == null || !play || player != null) return

		val next = MediaPlayer()
		player = next
		over = false
		loaded = false
		playing = true
		runCatching {
			activity.resources.openRawResourceFd(R.raw.idanflix_opening).use {
				next.setDataSource(it.fileDescriptor, it.startOffset, it.length)
			}
			if (!sound) next.setVolume(0f, 0f)
			next.setOnPreparedListener {
				ready = true
				play()
			}
			next.setOnCompletionListener {
				over = true
				handler.removeCallbacks(timeout)
				if (loaded) end() else handler.postDelayed(timeout, HOLD)
			}
			next.setOnErrorListener { _, what, extra ->
				Timber.w("Opening video failed: $what/$extra")
				end()
				true
			}
			next.prepareAsync()
			handler.postDelayed(timeout, LIMIT)
			follow(activity)
		}.onFailure {
			Timber.w(it, "Opening video failed")
			end()
		}
	}

	/** The page behind is ready to be seen. */
	fun loaded() {
		loaded = true
		if (over && player != null) end()
	}

	/** [activity] now is the one on screen: a running video moves to it. */
	fun follow(activity: Activity) {
		screen = activity
		if (player == null || cover?.context === activity) return
		uncover(before)
		before = cover
		val frame = FrameLayout(activity)
		frame.setBackgroundColor(BACKDROP)
		// also a remote that points like a mouse
		frame.setOnTouchListener { _, _ -> true }
		activity.addContentView(frame, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
		(frame.parent as ViewGroup).run {
			frame.tag = descendantFocusability
			descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
		}
		activity.window.decorView.findFocus()?.clearFocus()
		cover = frame
		if (before == null) return show(frame)
		// the old screen plays on until the new one is drawn
		val move = Runnable { if (cover === frame && frame.childCount == 0) show(frame) }
		frame.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
			override fun onPreDraw(): Boolean {
				frame.viewTreeObserver.removeOnPreDrawListener(this)
				handler.post(move)
				return true
			}
		})
		handler.postDelayed(move, MOVE)
	}

	private fun show(frame: FrameLayout) {
		before?.removeAllViews()
		val video = TextureView(frame.context)
		picture?.let(video::setSurfaceTexture)
		video.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
			override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
				// after a move the player is already drawing on it
				if (texture === picture) return
				picture = texture
				surface?.release()
				surface = Surface(texture)
				player?.setSurface(surface)
				play()
			}

			override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
			override fun onSurfaceTextureDestroyed(texture: SurfaceTexture) = texture !== picture
			override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
		}
		frame.addView(video, MATCH_PARENT, MATCH_PARENT)
	}

	/** The activity left the screen: no sound over the TV's home screen. */
	fun leave(activity: Activity) {
		if (screen === activity) screen = null
		if (cover?.context === activity) end()
	}

	/** True when the key belonged to the opening. */
	fun key(event: KeyEvent): Boolean {
		if (event.keyCode in VOLUME) return false
		val down = event.action == KeyEvent.ACTION_DOWN
		if (player != null) {
			if (down) held += event.keyCode else held -= event.keyCode
			return true
		}
		// the person uses the screen: late news of the TV must not cover it, or the film it starts
		if (down) skipped = null
		if (event.keyCode !in held) return false
		// a new press: the release that was waited for went to another screen
		val fresh = down && event.repeatCount == 0
		if (fresh || !down) held -= event.keyCode
		return !fresh
	}

	private fun play() {
		val now = player ?: return
		if (ready && !now.isPlaying) now.start()
	}

	private fun uncover(frame: FrameLayout?) {
		(frame?.parent as? ViewGroup)?.run {
			removeView(frame)
			descendantFocusability = frame.tag as Int
		}
	}

	private fun end() {
		handler.removeCallbacks(timeout)
		uncover(cover)
		uncover(before)
		cover = null
		before = null
		player?.release()
		player = null
		surface?.release()
		surface = null
		picture?.release()
		picture = null
		ready = false
		playing = false
	}

	/** For tests: as if the app had not started yet. */
	internal fun reset() {
		end()
		started = false
		tvWasOff = false
		forget.run()
		screen = null
		handler.removeCallbacks(forget)
		listening?.unregisterReceiver(tvOff)
		listening = null
		held.clear()
	}
}
