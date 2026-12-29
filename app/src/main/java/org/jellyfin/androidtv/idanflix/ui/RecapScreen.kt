package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Mockup 67: the recap over the whole screen, its name, and one button that leads on. */
@Composable
fun BoxScope.RecapScreen(label: String, skip: String, memory: ScreenMemory, onSkip: () -> Unit, video: @Composable () -> Unit) {
	val palette = LocalPalette.current
	// a "dialog/" key: the page underneath leaves the focus here
	LaunchedEffect(Unit) { memory.focus("dialog/skip") }
	Box(Modifier.matchParentSize().background(Color.Black).trapFocus()) {
		video()
		Label(
			label,
			Modifier.align(Alignment.TopStart).padding(horizontal = 96.dp, vertical = 64.dp)
				.clip(RoundedCornerShape(12.dp)).background(palette.s1).padding(horizontal = 28.dp, vertical = 16.dp),
			lines = 1,
		)
		ActionButton(
			skip, onSkip, Modifier.align(Alignment.BottomEnd).padding(end = 96.dp, bottom = 195.dp),
			glyph = Glyphs.PLAY, filledGlyph = true, memory = memory, key = "dialog/skip",
		)
	}
}
