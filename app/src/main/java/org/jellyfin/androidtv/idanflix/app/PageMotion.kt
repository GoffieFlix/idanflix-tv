package org.jellyfin.androidtv.idanflix.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.core.graphics.drawable.toDrawable
import java.util.ArrayDeque
import kotlin.math.max
import kotlin.math.roundToInt
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.ui.PAGE_SLIDE_MILLIS
import org.jellyfin.androidtv.idanflix.ui.PROFILE_GROW_MILLIS
import org.jellyfin.androidtv.idanflix.ui.PageBar
import org.jellyfin.androidtv.idanflix.ui.Palette
import org.jellyfin.androidtv.idanflix.ui.Wallpaper
import org.jellyfin.androidtv.idanflix.ui.pageSide

internal const val PROFILE_ORIGIN = "idanflix/profile-origin"
private const val READY_LIMIT_MILLIS = 1_000L
private const val OUTSIDE = 2f

internal fun profileOrigin(page: IdanPage?): Rect? = page?.arguments?.getFloatArray(PROFILE_ORIGIN)?.let {
	Rect(it[0], it[1], it[2], it[3])
}

internal fun profileRect(from: Rect, width: Int, height: Int, at: Float) =
	lerp(from, Rect(0f, 0f, width.toFloat(), height.toFloat()), at)

/** A fragment's exit animator keeps its live view and composition until both page layers have arrived. */
class PageMotion(private val host: ViewGroup) {
	val bar = PageBar()
	private val menu = ComposeView(host.context)
	private var animation: ValueAnimator? = null
	private var current: Change? = null
	private var target: IdanPage? = null
	private val keys = ArrayDeque<KeyEvent>()
	private val path = Path()
	private var cut: Rect? = null
	private var corner = 0f
	private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		style = Paint.Style.STROKE
		strokeWidth = 3f
		color = Color.argb(70, 255, 255, 255)
	}

	private class Change(
		val from: IdanPage,
		val to: IdanPage,
		val back: Boolean,
		val origin: Rect?,
		val fromBar: Boolean,
		val retire: () -> Unit,
	) {
		val old = from.view
		var hold: ValueAnimator? = null
		var limit: Runnable? = null
		var waiting = true
		var drawn = false
		var reset: () -> Unit = {}
	}

	init {
		menu.isFocusable = false
		menu.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
		host.addView(menu, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
		menu.setContent {
			val layer = rememberGraphicsLayer()
			val scope = rememberCoroutineScope()
			SideEffect { bar.layer = layer; bar.scope = scope }
			Box(Modifier.fillMaxSize().drawWithContent {
				if (bar.visible && bar.apart) drawLayer(layer)
			})
		}
	}

	companion object {
		/** Our wallpaper fills the screen: what upstream paints behind it would only cost every frame. */
		var covers by mutableStateOf(false)
			private set

		private var live: PageMotion? = null

		/** Every key of the window, before Android looks for who has the focus. */
		fun takes(event: KeyEvent): Boolean {
			val motion = live ?: return false
			if (motion.key(event)) return true
			if (event.action == KeyEvent.ACTION_DOWN) motion.target?.takeIf { it.isResumed }?.beforeKey()
			return false
		}
	}

	private var ground: Drawable? = null

	/** The canvas behind the pages. Null: a page that is not ours, a film for one, which has its own. */
	fun ground(comfort: Comfort?) {
		val wall = comfort?.let { Wallpaper.of(host.context, it) }
		val now = when {
			comfort == null -> null
			wall != null -> (ground as? BitmapDrawable)?.takeIf { it.bitmap === wall } ?: wall.toDrawable(host.resources)
			else -> (if (comfort.highContrast) Color.BLACK else Palette().bg.toArgb()).toDrawable()
		}
		if (now === ground && now != null) return
		ground = now
		covers = now != null
		host.background = now
	}

	internal fun owns(page: IdanPage) = target === page

	/** Even a page that never draws must release its readers and keys. Called before commit. */
	fun prepare(from: IdanPage?, to: IdanPage?, back: Boolean, origin: Rect?, retire: () -> Unit): Boolean {
		settle()
		target = to
		live = this
		ground(to?.groundWanted())
		val covered = Curtain.scene != null || back && (from as? TitlePageFragment)?.shrinksBack == true
		val fromBar = from?.sharesBar == true && bar.visible
		val shared = if (to?.sharesBar == true) to else from?.takeIf { !covered && it.sharesBar }
		// A departing bar can still be displayed, but only the destination may record or change it.
		bar.claim(to?.barOwner)
		menu.visibility = if (shared != null) View.VISIBLE else View.GONE
		cut = if (back && origin != null) Rect(0f, 0f, host.width.toFloat(), host.height.toFloat()) else null
		if (covered || from == null || to == null || from.view == null) return false
		val change = Change(from, to, back, origin, fromBar, retire)
		current = change
		bar.apart = true
		if (origin == null && !from.sharesBar) menu.visibility = View.GONE
		from.leaving()
		from.movement.begin(change)
		to.movement.begin(change)
		val limit = Runnable { if (current === change && change.waiting) settle() }
		change.limit = limit
		host.postDelayed(limit, READY_LIMIT_MILLIS)
		return true
	}

	internal fun animator(page: IdanPage, enter: Boolean): Animator? {
		val change = current ?: return null
		if (enter && page === change.to) {
			change.old?.bringToFront()
			// The pages have no colour of their own: until it moves, the new one waits outside the screen. Settings that
			// shrink have what is behind them already.
			if (change.origin == null || !change.back) page.view?.translationX = OUTSIDE * host.width
			else change.old?.background = ground?.constantState?.newDrawable(host.resources)
			return null
		}
		if (enter || page !== change.from) return null
		return ValueAnimator.ofFloat(0f, 1f).apply {
			// FragmentManager ends this effect too when the next transaction interrupts it.
			duration = READY_LIMIT_MILLIS + PAGE_SLIDE_MILLIS
			addListener(object : AnimatorListenerAdapter() {
				override fun onAnimationStart(animation: Animator) {
					change.old?.bringToFront()
				}
				override fun onAnimationEnd(animation: Animator) {
					if (current === change) settle()
				}
			})
			change.hold = this
		}
	}

	/** The destination calls this after drawing its composed content, outside the screen. */
	internal fun drawn(page: IdanPage) {
		val change = current
		if (change == null) {
			if (target === page) {
				bar.arrived(page.barOwner)
				menu.visibility = if (page.sharesBar && bar.visible) View.VISIBLE else View.GONE
			}
			return
		}
		if (change.to !== page || change.drawn) return
		val view = page.view ?: return
		change.drawn = true
		view.postOnAnimation {
			if (current !== change) return@postOnAnimation
			change.waiting = false
			change.limit?.let(host::removeCallbacks)
			change.to.restoreFocus()
			if (keys.isNotEmpty() || change.to.lessMotion) return@postOnAnimation settle()
			move(change, view)
		}
	}

	private fun move(change: Change, view: View) {
		val old = change.old ?: return settle()
		val toBar = change.to.sharesBar && bar.hasBar(change.to.barOwner)
		val growing = if (change.back) old else view
		val outline = growing.outlineProvider
		val clipped = growing.clipToOutline
		val pivots = listOf(old, view).map { it.pivotX to it.pivotY }
		for (page in listOf(old, view)) {
			page.setLayerType(View.LAYER_TYPE_HARDWARE, null)
			page.buildLayer()
		}
		change.reset = {
			for ((i, page) in listOf(old, view).withIndex()) {
				page.translationX = 0f
				page.translationY = 0f
				page.scaleX = 1f
				page.scaleY = 1f
				page.pivotX = pivots[i].first
				page.pivotY = pivots[i].second
				page.setLayerType(View.LAYER_TYPE_NONE, null)
			}
			growing.outlineProvider = outline
			growing.clipToOutline = clipped
		}
		val origin = change.origin
		if (origin != null) {
			growing.bringToFront()
			// it lies over the other page, so it brings the wallpaper with it, at the end exactly over the still one
			if (growing.background == null) growing.background = ground?.constantState?.newDrawable(host.resources)
			growing.clipToOutline = true
			growing.outlineProvider = object : ViewOutlineProvider() {
				override fun getOutline(v: View, outline: Outline) {
					val rect = cut ?: return
					outline.setRoundRect(0, 0, (rect.width / v.scaleX).roundToInt(), (rect.height / v.scaleY).roundToInt(), corner / v.scaleX)
				}
			}
		}
		val side = if (change.from.pageTab != null && change.to.pageTab != null)
			pageSide(change.from.pageTab!!.ordinal, change.to.pageTab!!.ordinal, change.to.inEnglish)
		else pageSide(if (change.back) 1 else 0, if (change.back) 0 else 1, change.to.inEnglish)
		val apply: (Float) -> Unit = { at ->
			if (origin == null) {
				val moved = (host.width * at).roundToInt()
				view.translationX = (side * (host.width - moved)).toFloat()
				old.translationX = (-side * moved).toFloat()
				menu.translationX = when {
					!change.fromBar -> view.translationX
					!toBar -> old.translationX
					else -> 0f
				}
			} else {
				val progress = if (change.back) 1 - at else at
				val rect = profileRect(origin, host.width, host.height, progress)
				growing.pivotX = 0f
				growing.pivotY = 0f
				// Uniform scaling keeps the button's corners round; the outline crops the remaining height.
				val scale = max(rect.width / host.width, rect.height / host.height)
				growing.scaleX = scale
				growing.scaleY = scale
				growing.translationX = rect.left
				growing.translationY = rect.top
				cut = rect
				corner = origin.height / 2 * (1 - progress)
				growing.invalidateOutline()
				host.invalidate()
			}
		}
		apply(0f)
		menu.visibility = if (change.fromBar || toBar) View.VISIBLE else View.GONE
		animation = ValueAnimator.ofFloat(0f, 1f).apply {
			duration = (if (origin == null) PAGE_SLIDE_MILLIS else PROFILE_GROW_MILLIS).toLong()
			// growing begins gently: its first moments are what shows that it comes out of the button
			val easing = if (origin == null) LinearOutSlowInEasing else FastOutSlowInEasing
			interpolator = TimeInterpolator { easing.transform(it) }
			addUpdateListener { apply(it.animatedValue as Float) }
			addListener(object : AnimatorListenerAdapter() {
				override fun onAnimationEnd(animation: Animator) { if (current === change) settle() }
			})
			start()
		}
	}

	/** The external menu lies between the waiting page and settings, including during their growth. */
	fun draw(canvas: Canvas, child: View, draw: () -> Boolean): Boolean {
		val rect = cut
		if (child !== menu || rect == null) return draw()
		val save = canvas.save()
		path.rewind()
		path.addRoundRect(RectF(rect.left, rect.top, rect.right, rect.bottom), corner, corner, Path.Direction.CW)
		@Suppress("DEPRECATION")
		canvas.clipPath(path, Region.Op.DIFFERENCE)
		return try { draw() } finally { canvas.restoreToCount(save) }
	}

	/** The edge of what grows: both sides of it show the same wallpaper. */
	fun drawEdge(canvas: Canvas) {
		val rect = cut ?: return
		canvas.drawRoundRect(rect.left, rect.top, rect.right, rect.bottom, corner, corner, edge)
	}

	fun stopped(page: IdanPage) {
		if (target === page) stop()
	}

	fun stop() {
		if (!host.isAttachedToWindow && live === this) live = null
		keys.clear()
		settle()
	}

	fun settle() {
		val change = current ?: return
		current = null
		bar.apart = false
		change.limit?.let(host::removeCallbacks)
		animation?.removeAllListeners()
		animation?.cancel()
		animation = null
		// gone before it goes back to its place: until the next frame it still lies above the page that came
		change.old?.visibility = View.GONE
		change.reset()
		change.to.view?.translationX = 0f
		listOf(change.old, change.to.view).forEach { it?.background = null }
		cut = null
		menu.translationX = 0f
		bar.arrived(change.to.barOwner)
		menu.visibility = if (change.to.sharesBar && bar.visible) View.VISIBLE else View.GONE
		change.hold?.end()
		change.from.movement.finish(change)
		change.to.movement.finish(change)
		change.to.restoreFocus()
		// Hide's final state is applied by FragmentManager's animator listener before this detach.
		host.post { change.retire() }
		host.invalidate()
		if (keys.isNotEmpty()) host.post {
			while (keys.isNotEmpty() && current?.waiting != true) {
				val event = keys.removeFirst()
				if (!Curtain.key(event)) host.dispatchKeyEvent(event)
			}
		}
	}

	fun key(event: KeyEvent): Boolean {
		if (current?.waiting == true) {
			keys.addLast(KeyEvent(event))
			return true
		}
		if (event.action == KeyEvent.ACTION_DOWN) settle()
		return false
	}
}
