package org.jellyfin.androidtv.idanflix.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.jellyfin.androidtv.idanflix.data.say

private const val SECONDS = 4
private const val TICK_MILLIS = 50L

/**
 * Before a title that is being translated (mockup 61): English is chosen by itself after 4 seconds. Moving to the other
 * choice stops that for good; with "messages stay" there is no countdown, with "less motion" only the number changes.
 */
@Composable
fun BoxScope.EnglishOrWait(
	name: String,
	memory: ScreenMemory,
	onEnglish: () -> Unit,
	onTell: () -> Unit,
	onClose: () -> Unit,
) {
	val comfort = LocalComfort.current
	var counting by remember { mutableStateOf(!comfort.messagesStay) }
	var passed by remember { mutableLongStateOf(0L) }
	val left = SECONDS - (passed / 1_000).toInt()
	LaunchedEffect(Unit) { memory.focus("dialog/0") }
	LaunchedEffect(memory.focused) { if (memory.focused == "dialog/1") counting = false }
	// the number and the fill follow one clock, not an animation: a TV with animations off would fill it at once
	LaunchedEffect(counting) {
		if (!counting) return@LaunchedEffect
		val start = SystemClock.uptimeMillis()
		while (passed < SECONDS * 1_000) {
			delay(TICK_MILLIS)
			passed = SystemClock.uptimeMillis() - start
		}
		onEnglish()
	}

	Dialog(
		say("הכתוביות בעברית עוד בדרך", "Hebrew subtitles are still on the way"), onClose,
		text = say(
			"אנחנו מתרגמים עכשיו את $name. אפשר לחכות, או לצפות כבר עכשיו עם כתוביות באנגלית.",
			"We're translating $name now. You can wait, or watch right away with English subtitles.",
		),
	) {
		val palette = LocalPalette.current
		Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
			Pressable(onEnglish, say(
				"לצפות עם כתוביות באנגלית", "Watch with English subtitles",
			), memory = memory, key = "dialog/0", frame = false) { focused ->
				val ink = if (focused) palette.onLight else palette.t1
				Box(
					Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(12.dp))
						.background(if (focused) palette.t1 else palette.s2),
				) {
					// fills from where the language starts
					if (counting && !comfort.lessMotion) Box(
						Modifier.fillMaxHeight().fillMaxWidth((passed / (SECONDS * 1_000f)).coerceAtMost(1f)).background(palette.accent),
					)
					Row(
						Modifier.align(Alignment.Center).padding(horizontal = 28.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						Label(
							say("לצפות עם כתוביות באנגלית", "Watch with English subtitles"), Modifier.weight(1f), size = 30.sp, color = ink,
							weight = FontWeight.SemiBold, lines = 1,
						)
						if (counting) Label(
							say(
								"מתחיל בעוד $left", "Starts in $left",
							), size = 26.sp, color = if (focused) palette.onLightSoft else palette.t2,
							lines = 1, align = lineEnd(),
						)
					}
				}
			}
			OptionRow(
				say(
					"לעדכן אותי כשהעברית מוכנה", "Tell me when the Hebrew is ready",
				), onTell, detail = say("הודעה בוואטסאפ", "WhatsApp message"), memory = memory, key = "dialog/1",
			)
		}
	}
}
