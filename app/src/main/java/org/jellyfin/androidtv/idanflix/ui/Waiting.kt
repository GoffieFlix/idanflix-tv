package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.jellyfin.androidtv.idanflix.data.say
import kotlin.math.abs

private const val NAME = "IDANFLIX"
private const val ROUND_MILLIS = 1_800
private const val APPEAR_MILLIS = 300
private const val BREATH_MILLIS = 250L
private const val DIM = .28f

/** How many letters the light is wide, to each side. */
private const val REACH = 2.5f

/**
 * Something is on its way (an animation, not the word "one moment"): the name of the app with a light that
 * passes softly over its letters. It comes up gently, so a page that is there at once does not flash it.
 */
@Composable
fun Waiting(modifier: Modifier = Modifier, size: Int = 72) {
	val still = LocalComfort.current.lessMotion
	val there = remember { Animatable(0f) }
	LaunchedEffect(Unit) { there.animateTo(1f, tween(APPEAR_MILLIS, delayMillis = APPEAR_MILLIS)) }
	val round by rounds(ROUND_MILLIS, breath = BREATH_MILLIS)
	val words = say("טוענים", "Loading")
	CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
		Row(modifier.graphicsLayer { alpha = there.value }.clearAndSetSemantics { contentDescription = words }) {
			NAME.forEachIndexed { i, letter ->
				Label(
					letter.toString(),
					// read while drawing: nothing is composed or laid out again for a frame
					Modifier.graphicsLayer {
						val light = round * (NAME.length - 1 + 2 * REACH) - REACH
						alpha = if (still) 1f else DIM + (1 - DIM) * (1 - abs(light - i) / REACH).coerceAtLeast(0f)
					},
					size = size.sp, serif = true, weight = FontWeight.Medium, lines = 1,
				)
			}
		}
	}
}

/**
 * From 0 to 1 again and again, or there and back with [back]; 0 when less motion is asked for. Every round ends: an
 * animation without an end runs without a pause on a TV with animations off, and holds a test for good.
 */
@Composable
fun rounds(millis: Int, easing: Easing = LinearEasing, back: Boolean = false, breath: Long = 1): State<Float> {
	val still = LocalComfort.current.lessMotion
	val at = remember { Animatable(0f) }
	LaunchedEffect(still) {
		at.snapTo(0f)
		while (!still) {
			at.animateTo(1f, tween(millis, easing = easing))
			if (back) at.animateTo(0f, tween(millis, easing = easing))
			delay(breath)
			if (!back) at.snapTo(0f)
		}
	}
	return at.asState()
}
