package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex

/**
 * What marks the open item of a bar that opens by [Follow]. It goes with the arrows at once, fill and frame together
 *; the page follows when the focus rests. The item it goes to draws it, so a row that scrolls takes it along.
 */
class Slide(at: String?) {
	/** The item that is marked. */
	var at by mutableStateOf(at)
		private set

	/** From the item to where the mark still is, on each side; as much of it as [left] says. */
	private var gap by mutableStateOf(Rect.Zero)
	private val left = Animatable(0f)
	private val places = HashMap<String, LayoutCoordinates>()

	internal fun first(at: String?) {
		this.at = at
	}

	private fun place(key: String?): Rect? =
		places[key]?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), it.size.toSize()) }

	/** The mark, as the item with this [size] sees it. */
	internal fun over(size: Size): Rect = left.value.let {
		Rect(gap.left * it, gap.top * it, size.width + gap.right * it, size.height + gap.bottom * it)
	}

	internal fun placed(key: String, where: LayoutCoordinates) {
		places[key] = where
	}

	internal suspend fun go(to: String?, still: Boolean) {
		if (to == at) return
		val old = place(at)
		val new = place(to)
		val now = old?.let { over(it.size).translate(it.topLeft) }
		at = to
		gap = if (now == null || new == null || still) Rect.Zero
		else Rect(now.left - new.left, now.top - new.top, now.right - new.right, now.bottom - new.bottom)
		left.snapTo(1f)
		left.animateTo(0f, tween(SLIDE_MILLIS, easing = FastOutSlowInEasing))
	}
}

/** [open] is the open item of the [bar], by its key; null: the bar has none, and nothing is marked before a press. */
@Composable
fun rememberSlide(memory: ScreenMemory, bar: String, open: String?): Slide {
	val still = LocalComfort.current.lessMotion
	val aim = open?.let { memory.focused?.takeIf { it.startsWith(bar) } ?: it }
	val shared = LocalPageBar.current?.takeIf { bar == "tab/" }
	val owner = LocalPageOwner.current
	val owns = shared?.owns(owner) == true
	if (shared != null) {
		SideEffect { if (owns) shared.aim(owner, aim, still) }
		return shared.slide
	}
	val slide = remember { Slide(aim) }
	LaunchedEffect(aim) { slide.go(aim, still) }
	return slide
}

/** Over its neighbours, for the time the mark comes from one of them. */
fun Modifier.above(slide: Slide?, key: String): Modifier = zIndex(if (slide?.at == key) 1f else 0f)

/** Draws the mark behind the item, with [fill], and the frame of the mockups around it while the item has the focus. */
fun Modifier.marked(
	slide: Slide, key: String, focused: Boolean, frame: Color, radius: Dp, fill: DrawScope.(Rect) -> Unit,
): Modifier = onPlaced { slide.placed(key, it) }.drawBehind {
	val here = slide.at == key
	val mark = if (here) slide.over(size) else Rect(0f, 0f, size.width, size.height)
	if (here) fill(mark)
	// on its way the frame is with the mark; a bar without an open item has only the frame
	if (focused && (here || slide.at == null)) {
		val width = 5.dp.toPx()
		val around = mark.inflate(6.dp.toPx() + width / 2)
		drawRoundRect(frame, around.topLeft, around.size, CornerRadius(radius.toPx() + 6.dp.toPx() + width / 2), Stroke(width))
	}
}

fun DrawScope.pill(mark: Rect, color: Color, radius: Dp) =
	drawRoundRect(color, mark.topLeft, mark.size, CornerRadius(radius.toPx()))

/** A colour that changes as long as the mark is on its way. */
@Composable
fun sliding(color: Color): Color {
	val now by animateColorAsState(color, tween(if (LocalComfort.current.lessMotion) 0 else SLIDE_MILLIS), label = "slide")
	return now
}

/** Shorter than the rest that opens a page: the mark has arrived before the page changes. */
const val SLIDE_MILLIS = 180
