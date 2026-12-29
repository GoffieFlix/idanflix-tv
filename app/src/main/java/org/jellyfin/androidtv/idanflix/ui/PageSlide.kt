package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key as contentKey
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred

const val PAGE_SLIDE_MILLIS = 480
const val PROFILE_GROW_MILLIS = 480

/** The physical side from which the next content enters. */
internal fun pageSide(from: Int, to: Int, english: Boolean): Int =
	(if (to > from) 1 else -1) * (if (english) 1 else -1)

/** Answers may finish while a layer moves, but are shown only once it stands still. */
class Movement {
	var busy by mutableStateOf(false)
		private set
	private var waiting: CompletableDeferred<Unit>? = null
	private var end: (() -> Unit)? = null
	private var owner: Any? = null

	fun begin(which: Any, complete: () -> Unit = {}) {
		val previous = waiting
		val done = end
		waiting = CompletableDeferred()
		owner = which
		busy = true
		end = complete
		done?.invoke()
		previous?.complete(Unit)
	}

	fun finish(which: Any? = owner) {
		if (which !== owner) return
		owner = null
		busy = false
		val done = end
		end = null
		val answer = waiting
		waiting = null
		done?.invoke()
		answer?.complete(Unit)
	}

	suspend fun await() {
		// A press can start another movement before a resumed reader gets its turn.
		while (true) (waiting ?: return).await()
	}
}

val LocalMovingPage = compositionLocalOf { false }

private class MovingContent<T>(val old: T, val side: Int) {
	val at = Animatable(0f)
	var placed by mutableStateOf(false)
	var complete by mutableStateOf(false)
}

/**
 * A bar stays in place; everything below it travels together. Retains the outgoing composition, including its pictures
 * and scroll place; only the two layers move. [content] draws from the value it is given and from nothing else that
 * changes: Compose updates a remembered lambda in place, so what it captured is already the new one in the leaving part.
 */
@Composable
fun <T> ContentSlide(
	value: T,
	key: (T) -> Any?,
	index: (T) -> Int,
	memory: ScreenMemory,
	modifier: Modifier = Modifier,
	content: @Composable BoxScope.(T) -> Unit,
) {
	val still = LocalComfort.current.lessMotion
	val english = LocalComfort.current.english
	var shown by remember { mutableStateOf(value) }
	var moving by remember { mutableStateOf<MovingContent<T>?>(null) }
	val latest = rememberUpdatedState(value)
	val lastMove = rememberUpdatedState(moving)
	SideEffect {
		if (key(value) != key(shown)) {
			val old = shown
			val next = MovingContent(old, pageSide(index(old), index(value), english))
			memory.movement.begin(next) { next.complete = true; moving = null; shown = latest.value }
			shown = value
			moving = next
		} else if (moving == null) shown = value
	}
	val now = moving
	LaunchedEffect(now, now?.placed) {
		if (now == null || !now.placed) return@LaunchedEffect
		// Placement alone is not drawing: let the first complete display list reach the TV first.
		withFrameNanos { }
		withFrameNanos { }
		if (!still) now.at.animateTo(1f, tween(PAGE_SLIDE_MILLIS, easing = LinearOutSlowInEasing))
		memory.movement.finish(now)
	}
	DisposableEffect(Unit) { onDispose { lastMove.value?.let(memory.movement::finish) } }
	CompositionLocalProvider(LocalMovingPage provides (LocalMovingPage.current || now != null)) {
		Box(modifier.clipToBounds().onPreviewKeyEvent {
			if (it.type == KeyEventType.KeyDown) memory.movement.finish()
			false
		}) {
			val parts = if (now == null) listOf(if (key(value) == key(shown)) value else shown) else listOf(now.old, shown)
			parts.forEachIndexed { i, part -> contentKey(key(part)) {
				val outgoing = now != null && i == 0
				val hidden = LocalCovered.current || outgoing
				Box(Modifier.fillMaxSize().onGloballyPositioned { if (!outgoing) now?.placed = true }
					.then(if (outgoing) Modifier.focusProperties { canFocus = false }.clearAndSetSemantics { } else Modifier)
					.graphicsLayer {
						// a layer of its own only while it moves: at rest it would cost every frame
						compositingStrategy = if (now == null) CompositingStrategy.Auto else CompositingStrategy.Offscreen
						val moved = if (now == null) 0 else (size.width * (if (now.complete) 1f else now.at.value)).roundToInt()
						translationX = if (now == null || still) 0f else
							now.side * (if (outgoing) -moved.toFloat() else size.width - moved)
					}) {
					CompositionLocalProvider(LocalCovered provides hidden) { content(part) }
				}
			} }
		}
	}
}
