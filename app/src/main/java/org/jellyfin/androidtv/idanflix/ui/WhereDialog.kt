package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import org.jellyfin.androidtv.idanflix.data.say

/** Mockup 73, with one more line: the summary can be reported as wrong. */
@Composable
fun BoxScope.WhereDialog(
	text: String,
	lines: List<String>,
	next: String,
	end: String,
	backdrop: String?,
	/** What came back from the report. */
	sent: String?,
	memory: ScreenMemory,
	onDismiss: () -> Unit,
	onNext: () -> Unit,
	onEnd: () -> Unit,
	onWrong: () -> Unit,
) {
	val palette = LocalPalette.current
	LaunchedEffect(Unit) { memory.focus("dialog/0") }
	if (backdrop != null) Art(backdrop, Modifier.fillMaxSize())
	Dialog(say("איפה היינו?", "Where were we?"), onDismiss, text = text) {
		Column(
			Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(palette.s2).padding(28.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			// three short ones by the spec; a long one is cut rather than push the choices off the screen
			lines.take(3).forEach { Label(it, lines = 3) }
		}
		Spacer(Modifier.height(28.dp))
		Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
			OptionRow(next, onNext, memory = memory, key = "dialog/0")
			OptionRow(end, onEnd, detail = say("3 דקות אחרונות", "Last 3 minutes"), memory = memory, key = "dialog/1")
			OptionRow(say("הסיכום לא נכון", "The summary is wrong"), onWrong, detail = sent, memory = memory, key = "dialog/2")
		}
	}
}
