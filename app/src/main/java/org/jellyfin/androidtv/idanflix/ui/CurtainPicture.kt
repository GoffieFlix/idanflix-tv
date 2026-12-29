package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.idanflix.data.Card
import kotlin.math.max

/** GROW: a card opens into its page. HOLD: the picture stays until the film's own is there. SHRINK: back into the card. */
enum class Act { GROW, HOLD, SHRINK }

internal const val GROW_MILLIS = 360
// the page below is built before the picture goes back
private const val BUILD_FRAMES = 3
private const val SHRINK_MILLIS = 280
private const val FADE_MILLIS = 220
private const val ZOOM_MILLIS = 12_000
private const val ZOOM = .06f
private const val NAME_FROM = .7f
private const val LATE_MILLIS = 3_000L

/** The part of the screen that the picture has now. */
private class Cut(private val at: Rect, private val corner: Float) : Shape {
	override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
		Outline.Rounded(RoundRect(at, CornerRadius(corner)))
}

/** Fills [into] and keeps its proportions, as ContentScale.Crop. */
private fun DrawScope.fill(painter: Painter?, into: Rect, alpha: Float) {
	if (painter == null || alpha <= 0f) return
	val own = painter.intrinsicSize
	// not known before it is loaded, and some load only when they are drawn
	val by = if (own.isSpecified && own.width > 0 && own.height > 0) max(into.width / own.width, into.height / own.height) else 0f
	val size = if (by > 0f) own * by else into.size
	translate(into.center.x - size.width / 2, into.center.y - size.height / 2) {
		with(painter) { draw(size, alpha) }
	}
}

/**
 * A title's picture over the whole screen, between two pages (no loading screens). Only drawing changes from
 * frame to frame; nothing is laid out again. [from]: the card it comes out of. When [leaving], it goes as soon as its own
 * movement is over, and [onGone] is called.
 */
@Composable
fun BoxScope.CurtainPicture(act: Act, card: Card, from: Rect?, leaving: Boolean, onGone: () -> Unit) {
	val palette = LocalPalette.current
	val art = LocalCardArt.current
	val still = LocalComfort.current.lessMotion
	val travels = from != null && !still && act != Act.HOLD
	val portrait = from != null && from.height > from.width
	val poster = LocalArtwork.current(if (travels && portrait) art.poster(card) else null)
	val small = LocalArtwork.current(art.backdrop(card, 640))
	val large = LocalArtwork.current(art.backdrop(card, 1920))
	val at = remember { Animatable(if (travels && act == Act.GROW) 0f else 1f) }
	val seen = remember { Animatable(if (travels) 1f else 0f) }
	val zoom = remember { Animatable(0f) }
	var arrived by remember { mutableStateOf(false) }
	var late by remember { mutableStateOf(false) }

	LaunchedEffect(Unit) {
		when (act) {
			Act.SHRINK -> {
				repeat(BUILD_FRAMES) { withFrameNanos { } }
				at.animateTo(0f, tween(SHRINK_MILLIS, easing = FastOutSlowInEasing))
				seen.animateTo(0f, tween(FADE_MILLIS))
				onGone()
			}
			else -> {
				launch {
					delay(LATE_MILLIS)
					late = true
				}
				if (travels) at.animateTo(1f, tween(GROW_MILLIS, easing = FastOutSlowInEasing))
				else seen.animateTo(1f, tween(if (act == Act.GROW) GROW_MILLIS else FADE_MILLIS))
				arrived = true
				if (act == Act.HOLD && !still) zoom.animateTo(1f, tween(ZOOM_MILLIS, easing = LinearEasing))
			}
		}
	}
	LaunchedEffect(arrived, leaving) {
		if (!arrived || !leaving) return@LaunchedEffect
		seen.animateTo(0f, tween(FADE_MILLIS))
		onGone()
	}

	val corner = 14.dp
	Box(
		Modifier.fillMaxSize().graphicsLayer {
			// no second screen in memory for a fade: a weak TV's picture chip cannot fill three
			compositingStrategy = CompositingStrategy.ModulateAlpha
			alpha = seen.value
			if (at.value < 1f && from != null) {
				shape = Cut(lerp(from, size.toRect(), at.value), corner.toPx() * (1 - at.value))
				clip = true
			} else clip = false
			scaleX = 1 + ZOOM * zoom.value
			scaleY = scaleX
		}.drawBehind {
			val into = if (from == null) size.toRect() else lerp(from, size.toRect(), at.value)
			drawRect(palette.s2)
			// the TV's graphics chip is what is slow (27 ms a frame with all of it): one small picture moves, the sharp one
			// and the shadows come at the end of the way
			fill(small, into, 1f)
			if (at.value == 1f || small?.intrinsicSize?.isSpecified != true) fill(large, into, 1f)
			// the poster stays until there is something to turn into
			val wide = small?.intrinsicSize?.isSpecified == true || large?.intrinsicSize?.isSpecified == true
			fill(poster, into, if (wide) (1 - at.value * 1.6f).coerceIn(0f, 1f) else 1f)
		},
	)
	// as the page itself has them, so nothing moves when it takes over
	if (act != Act.HOLD) Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha; alpha = seen.value * ((at.value - NAME_FROM) / (1 - NAME_FROM)).coerceIn(0f, 1f) }) {
		Shade()
		Column(Modifier.padding(start = 96.dp, top = 156.dp)) {
			Label(card.name, Modifier.width(1100.dp), size = 96.sp, serif = true, weight = FontWeight.Medium, lines = 2, lineHeight = 1.04f)
			if (late) {
				Spacer(Modifier.height(48.dp))
				Waiting(size = 40)
			}
		}
	} else if (late) Waiting(Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = 96.dp), size = 40)
}
