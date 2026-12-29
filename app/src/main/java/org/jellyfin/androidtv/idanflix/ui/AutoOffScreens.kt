package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.Language
import org.jellyfin.androidtv.idanflix.data.say

/** Keeps the focus on one of [keys], the first of them when it was nowhere. */
@Composable
internal fun Stay(memory: ScreenMemory, vararg keys: String) {
	LaunchedEffect(memory.focused, keys.size) {
		if (memory.focused !in keys) memory.focus(keys.firstOrNull())
	}
}

/** A message from the owner, over the home page. */
@Composable
fun BoxScope.MessageScreen(from: String, text: String, memory: ScreenMemory, onSeen: () -> Unit) {
	val palette = LocalPalette.current
	Stay(memory, "message/seen")
	Box(Modifier.fillMaxSize().background(palette.bg.copy(alpha = .55f)))
	Column(
		Modifier.align(Alignment.Center).width(940.dp).clip(RoundedCornerShape(22.dp)).background(palette.panel)
			.padding(horizontal = 56.dp, vertical = 56.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(32.dp),
	) {
		Label(say("הודעה מ$from", "Message from $from"), color = palette.t2, align = TextAlign.Center, lines = 1)
		Label(text, size = 72.sp, serif = true, weight = FontWeight.Medium, align = TextAlign.Center, lines = 4)
		ActionButton(say("ראיתי", "Got it"), onSeen, memory = memory, key = "message/seen")
	}
}

/** A word in the corner; it takes no press. */
@Composable
fun BoxScope.CornerNotice(text: String) {
	val palette = LocalPalette.current
	Label(
		text,
		Modifier.align(Alignment.TopEnd).padding(start = 96.dp, end = 96.dp, top = 54.dp)
			.clip(RoundedCornerShape(14.dp)).background(palette.panel).padding(horizontal = 32.dp, vertical = 20.dp),
		size = 30.sp, weight = FontWeight.SemiBold, lines = 2,
	)
}

/** The grown person's own timer is about to end: one press gives half an hour more. */
@Composable
fun BoxScope.ExtendNotice(memory: ScreenMemory, onExtend: () -> Unit) {
	val palette = LocalPalette.current
	Stay(memory, "off/extend")
	Column(
		Modifier.align(Alignment.TopEnd).padding(end = 96.dp, top = 54.dp)
			.clip(RoundedCornerShape(18.dp)).background(palette.panel).padding(28.dp),
		verticalArrangement = Arrangement.spacedBy(18.dp),
	) {
		Label(say("עוד 5 דקות והסרט ייעצר", "The movie stops in 5 minutes"), size = 30.sp, weight = FontWeight.SemiBold, lines = 1)
		ActionButton(say("להאריך ב-30 דקות", "Add 30 minutes"), onExtend, memory = memory, key = "off/extend")
	}
}

// ---- the panel at the side (mockup 47)

@Composable
fun BoxScope.SidePanel(title: String, subtitle: String, content: @Composable () -> Unit) {
	val palette = LocalPalette.current
	Column(
		Modifier.align(Alignment.TopEnd).width(860.dp).fillMaxHeight().background(palette.s1)
			.verticalScroll(rememberScrollState()).padding(horizontal = 72.dp, vertical = 72.dp).trapFocus(),
		verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		Label(title, size = 56.sp, serif = true, weight = FontWeight.Medium, lines = 2)
		Label(subtitle, size = 26.sp, color = palette.t2)
		Spacer(Modifier.height(18.dp))
		content()
		Spacer(Modifier.height(120.dp))
	}
}

/** Mockup 47. [times] is the list of clock times when "at a certain time" was chosen. */
@Composable
fun BoxScope.AutoOffPanel(
	episode: Boolean,
	times: List<String>?,
	memory: ScreenMemory,
	onEnd: () -> Unit,
	onMinutes: (Int) -> Unit,
	onCertain: () -> Unit,
	onTime: (String) -> Unit,
	onNone: () -> Unit,
) {
	val keys = times?.indices?.map { "off/time/$it" } ?: listOf("off/end", "off/30", "off/60", "off/90", "off/at", "off/none")
	Stay(memory, *keys.toTypedArray())
	SidePanel(
		say("כיבוי אוטומטי", "Auto-off"),
		say("הסרט ייעצר לבד, והמקום יישמר", "Playback stops by itself, and your place is saved"),
	) {
		if (times != null) times.forEachIndexed { i, time ->
			OptionRow(say("בשעה $time", "At $time"), { onTime(time) }, memory = memory, key = "off/time/$i")
		} else {
			OptionRow(
				if (episode) say("בסוף הפרק", "At the end of the episode") else say("בסוף הסרט", "At the end of the movie"),
				onEnd, memory = memory, key = "off/end",
			)
			OptionRow(say("בעוד 30 דקות", "In 30 minutes"), { onMinutes(30) }, memory = memory, key = "off/30")
			OptionRow(say("בעוד שעה", "In 1 hour"), { onMinutes(60) }, memory = memory, key = "off/60")
			OptionRow(say("בעוד שעה וחצי", "In 1.5 hours"), { onMinutes(90) }, memory = memory, key = "off/90")
			OptionRow(say("בשעה מסוימת", "At a set time"), onCertain, memory = memory, key = "off/at")
			OptionRow(say("בלי כיבוי", "No auto-off"), onNone, memory = memory, key = "off/none")
		}
		Label(
			say(
				"חמש דקות לפני הסוף תופיע הודעה קטנה, ואפשר להאריך בלחיצה.",
				"A small notice appears five minutes before the end, and one press adds more time.",
			),
			Modifier.padding(top = 14.dp), size = 26.sp, color = LocalPalette.current.t2,
		)
	}
}

/** A number with minus and plus: left and right change it, OK adds. */
@Composable
internal fun Stepper(text: String, value: String, memory: ScreenMemory, key: String, step: (up: Boolean) -> Unit) {
	val palette = LocalPalette.current
	Pressable(
		onClick = { step(true) },
		description = "$text, $value",
		modifier = Modifier.semantics { stateDescription = value }.onPreviewKeyEvent {
			val left = it.key == Key.DirectionLeft
			if (!left && it.key != Key.DirectionRight) return@onPreviewKeyEvent false
			if (it.type == KeyEventType.KeyDown) step(!left)
			true
		},
		memory = memory,
		key = key,
		frame = false,
	) { focused ->
		val ink = if (focused) palette.onLight else palette.t1
		Row(
			Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(12.dp))
				.background(if (focused) palette.t1 else palette.s2).padding(horizontal = 28.dp),
			horizontalArrangement = Arrangement.spacedBy(20.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Label(text, Modifier.weight(1f), size = 30.sp, color = ink, weight = FontWeight.SemiBold, lines = 1)
			val plus = @Composable { Sign("+", if (focused) Color(0xFF3A5BC0) else Color(0xFF454951), Color.White) }
			val minus = @Composable { Sign("−", if (focused) palette.onLight else Color(0xFF454951), Color.White) }
			// plus is on the right of the number in both directions, where the right key adds
			if (Language.english) minus() else plus()
			Label(value, Modifier.width(220.dp), size = 30.sp, color = ink, lines = 1, align = TextAlign.Center)
			if (Language.english) plus() else minus()
		}
	}
}

@Composable
private fun Sign(sign: String, back: Color, ink: Color) {
	Box(Modifier.size(72.dp, 56.dp).clip(RoundedCornerShape(10.dp)).background(back), contentAlignment = Alignment.Center) {
		Label(sign, size = 40.sp, color = ink, lines = 1, align = TextAlign.Center, weight = FontWeight.SemiBold)
	}
}
