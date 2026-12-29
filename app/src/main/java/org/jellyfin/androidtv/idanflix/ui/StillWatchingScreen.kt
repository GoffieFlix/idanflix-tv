package org.jellyfin.androidtv.idanflix.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.say

/** "Is anyone still watching?", after a few episodes with no key pressed. */
@Composable
fun BoxScope.StillWatchingScreen(title: String?, memory: ScreenMemory, onYes: () -> Unit, onNo: () -> Unit) {
	LaunchedEffect(Unit) { memory.focus("still/yes") }
	BackHandler(onBack = onNo)
	Column(Modifier.align(Alignment.Center).width(1400.dp), horizontalAlignment = Alignment.CenterHorizontally) {
		Label(say("עוד צופים?", "Still watching?"), size = 72.sp, serif = true, weight = FontWeight.Medium, align = TextAlign.Center)
		title?.let {
			Spacer(Modifier.height(24.dp))
			Label(say("הבא בתור: $it", "Up next: $it"), color = LocalPalette.current.t2, lines = 2, align = TextAlign.Center)
		}
		Spacer(Modifier.height(48.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
			ActionButton(say("כן, להמשיך", "Yes, keep watching"), onYes, glyph = Glyphs.PLAY, filledGlyph = true, memory = memory, key = "still/yes")
			ActionButton(say("לעצור כאן", "Stop here"), onNo, memory = memory, key = "still/no")
		}
	}
}
