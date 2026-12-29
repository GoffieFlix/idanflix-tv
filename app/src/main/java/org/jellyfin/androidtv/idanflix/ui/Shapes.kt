package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import org.jellyfin.androidtv.idanflix.data.say

private const val APPEAR = 250
private const val BREATH = 1_100

/** The quiet places of the cards, where they are going to be, while they are on their way. */
@Composable
fun Shapes(modifier: Modifier = Modifier, top: Int = 300, rows: Int = 2) {
	val palette = LocalPalette.current
	val moving = LocalMovingPage.current
	val there = remember { Animatable(if (moving) 1f else 0f) }
	// a page that is there at once does not flash them
	LaunchedEffect(Unit) { there.animateTo(1f, tween(APPEAR, delayMillis = APPEAR)) }
	val breath = if (moving) .5f else rounds(BREATH, back = true).value
	val words = say("טוענים", "Loading")
	Column(
		modifier.fillMaxSize().clipToBounds().padding(start = 96.dp, top = top.dp)
			.graphicsLayer { alpha = there.value * (.55f + .3f * breath) }
			.clearAndSetSemantics { contentDescription = words },
	) {
		repeat(rows) {
			Box(Modifier.size(260.dp, 30.dp).background(palette.s2, RoundedCornerShape(8.dp)))
			Spacer(Modifier.height(24.dp))
			Row(
				Modifier.wrapContentWidth(Alignment.Start, unbounded = true),
				horizontalArrangement = Arrangement.spacedBy(28.dp),
			) {
				repeat(CARDS) { Box(Modifier.size(228.dp, 342.dp).background(palette.s2, RoundedCornerShape(14.dp))) }
			}
			Spacer(Modifier.height(48.dp))
		}
	}
}

private const val CARDS = 8
