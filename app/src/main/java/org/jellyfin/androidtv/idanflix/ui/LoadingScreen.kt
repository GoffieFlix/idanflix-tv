package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.say

/** Mockup 55, over the player: what is loading, which try this is, and the way out. */
@Composable
fun BoxScope.LoadingScreen(name: String, attempt: Int, backdrop: String?, memory: ScreenMemory, onCancel: () -> Unit) {
	val palette = LocalPalette.current
	LaunchedEffect(Unit) { memory.focus("loading/cancel") }
	if (backdrop != null) Art(backdrop, Modifier.fillMaxSize())
	// the picture stays behind, dimmed
	Box(Modifier.fillMaxSize().background(palette.bg.copy(alpha = .8f)))
	Column(
		Modifier.align(Alignment.Center),
		verticalArrangement = Arrangement.spacedBy(32.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Spinner()
		Label(say("טוענים את $name", "Loading $name"), size = 60.sp, serif = true, weight = FontWeight.Medium, lines = 2, align = TextAlign.Center)
		val slow =
			if (attempt > 1) say("לוקח יותר מהרגיל. ניסיון $attempt מתוך 3", "Taking longer than usual. Attempt $attempt of 3")
			else say("לוקח יותר מהרגיל", "Taking longer than usual")
		Label(slow, color = palette.t2, lines = 1, align = TextAlign.Center)
		ActionButton(say("לבטל", "Cancel"), onCancel, Modifier.padding(top = 8.dp), memory = memory, key = "loading/cancel")
	}
}

@Composable
private fun Spinner() {
	val palette = LocalPalette.current
	// less motion asked for: the ring stands still, the words say what happens
	val round by rounds(1_200)
	Canvas(Modifier.size(88.dp)) {
		val line = Stroke(8.dp.toPx())
		drawCircle(palette.t1.copy(alpha = .22f), style = line)
		drawArc(palette.t1, -135f + round * 360f, 90f, useCenter = false, style = line)
	}
}

/** Mockup 56. Nobody is told whose computer it is (spec 5.6). */
@Composable
fun BoxScope.AwayDialog(name: String, reported: Boolean, memory: ScreenMemory, onClose: () -> Unit, onTell: () -> Unit) {
	val what = name.ifEmpty { say("זה", "This title") }
	ChoiceDialog(
		say("מאגר התכנים הנוסף לא זמין כרגע", "The extra library isn't available right now"),
		listOf(say("לבחור משהו אחר", "Choose something else") to onClose, say("לעדכן אותי כשיחזור", "Tell me when it's back") to onTell),
		memory, onClose,
		// "sent" is said only once the server took it
		text = if (reported) say(
			"$what נמצא שם, ולכן אי אפשר לנגן אותו עכשיו. המקום שלך נשמר, וכבר שלחנו דיווח.",
			"$what is stored there, so it can't be played right now. Your place is saved, and we've already sent a report.",
		) else say(
			"$what נמצא שם, ולכן אי אפשר לנגן אותו עכשיו. המקום שלך נשמר.",
			"$what is stored there, so it can't be played right now. Your place is saved.",
		),
		details = listOf(null, say("הודעה בוואטסאפ", "A WhatsApp message")),
	)
}
