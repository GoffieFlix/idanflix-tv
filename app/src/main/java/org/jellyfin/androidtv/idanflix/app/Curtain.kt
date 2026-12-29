package org.jellyfin.androidtv.idanflix.app

import androidx.compose.runtime.snapshots.Snapshot
import org.jellyfin.androidtv.idanflix.ui.GROW_MILLIS
import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ComposeView
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.ui.Act
import org.jellyfin.androidtv.idanflix.ui.CurtainPicture

/**
 * The one picture that lies over the pages while one gives way to another, so nobody sees a page load. It takes no focus
 * and no keys: the page behind has them, and Back works all the time.
 */
object Curtain {
	class Scene(val act: Act, val card: Card, val from: Rect?, val comfort: Comfort, val token: () -> String?)

	var scene by mutableStateOf<Scene?>(null)
		private set
	private var leaving by mutableStateOf(false)
	private var view: ComposeView? = null

	/** The player is there, and it says when its picture is. */
	private var film = false
	private val handler = Handler(Looper.getMainLooper())
	private val limit = Runnable { leave() }
	private val nobody = Runnable { if (scene?.act == Act.HOLD && !film) leave() }

	/** Made before it is needed: the first one takes a weak TV a moment. */
	fun prepare(activity: Activity) {
		if (view?.context === activity) return
		val host = ComposeView(activity)
		host.isFocusable = false
		host.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
		host.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
		host.visibility = View.GONE
		host.setContent {
			scene?.let { now ->
				key(now) {
					Frame(now.comfort, now.token, clear = true) { CurtainPicture(now.act, now.card, now.from, leaving) { gone(now) } }
				}
			}
		}
		host.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
			override fun onViewAttachedToWindow(v: View) = Unit
			override fun onViewDetachedFromWindow(v: View) {
				if (view !== v) return
				view = null
				clear()
			}
		})
		view = host
		activity.addContentView(host, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
	}

	/** What waits for the picture to be over the whole screen: a new page is not built while it moves (0.5.8: 40% late frames). */
	private var then: Runnable? = null

	/** While it grows, the page under it takes no presses. */
	fun key(event: KeyEvent) = then != null && event.action == KeyEvent.ACTION_DOWN

	fun raise(activity: Activity, next: Scene, whenGrown: (() -> Unit)? = null) {
		then?.let(handler::removeCallbacks)
		then = null
		prepare(activity)
		handler.removeCallbacks(limit)
		handler.removeCallbacks(nobody)
		film = false
		leaving = false
		scene = next
		view?.visibility = View.VISIBLE
		// drawn in the very frame in which the page under it changes
		Snapshot.sendApplyNotifications()
		if (whenGrown != null) {
			val run = Runnable {
				then = null
				whenGrown()
			}
			then = run
			handler.postDelayed(run, if (next.from != null && !next.comfort.lessMotion) GROWN else 0)
		}
		// whatever goes wrong behind it, it never stays
		handler.postDelayed(limit, LIMIT)
	}

	/** Gone as soon as its own movement is over. With [which], only when that one is still up. */
	fun leave(which: Scene? = scene) {
		if (scene != null && scene === which) leaving = true
	}

	/** The player opened under it: it may take its time, the player's own guard watches over that. */
	fun filmOpened() {
		if (scene?.act != Act.HOLD) return
		film = true
		handler.removeCallbacks(limit)
	}

	/** The page behind closed: for the player, or because the person went elsewhere. */
	fun pageClosed() {
		// left in the middle of the growth, for another app
		if (then != null) return clear()
		handler.removeCallbacks(nobody)
		handler.postDelayed(nobody, PLAYER)
	}

	private fun gone(which: Scene) {
		if (scene === which) clear()
	}

	internal fun clear() {
		then?.let(handler::removeCallbacks)
		then = null
		handler.removeCallbacks(limit)
		handler.removeCallbacks(nobody)
		scene = null
		leaving = false
		film = false
		view?.visibility = View.GONE
	}

	private const val LIMIT = 10_000L
	private const val PLAYER = 1_000L
	private const val GROWN = GROW_MILLIS + 40L
}
