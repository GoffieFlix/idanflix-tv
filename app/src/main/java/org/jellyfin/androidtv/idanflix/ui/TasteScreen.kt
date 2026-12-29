package org.jellyfin.androidtv.idanflix.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.say

/** Mockup 50: the first home of a new person. */
@Composable
fun BoxScope.TasteScreen(
	cards: List<Card>,
	picked: Set<String>,
	memory: ScreenMemory,
	onPick: (String) -> Unit,
	onDone: () -> Unit,
	onSkip: () -> Unit,
) {
	val palette = LocalPalette.current
	val art = LocalCardArt.current
	val keys = cards.map { "taste/${it.id}" }
	LaunchedEffect(memory.focused) { memory.settle(keys + "taste/done" + "taste/skip", keys.firstOrNull() ?: "taste/skip") }
	BackHandler(onBack = onSkip)
	Label(
		"IDANFLIX", Modifier.align(Alignment.TopStart).padding(horizontal = 96.dp, vertical = 62.dp),
		size = 40.sp, serif = true, weight = FontWeight.Bold, lines = 1,
	)
	Column(
		Modifier.fillMaxWidth().padding(top = 188.dp), horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Label(
			say("מה כבר ראיתם ואהבתם?", "What have you already watched and liked?"),
			size = 72.sp, serif = true, weight = FontWeight.Medium, align = TextAlign.Center,
		)
		Spacer(Modifier.height(12.dp))
		Label(
			say("בוחרים שלושה, ומסך הבית יתמלא בהתאם", "Pick three, and your home screen will fill up to match"),
			size = 30.sp, color = palette.t2, align = TextAlign.Center,
		)
		Spacer(Modifier.height(48.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
			cards.forEach { card ->
				val on = card.id in picked
				Pressable(
					{ card.id?.let(onPick) }, card.name,
					Modifier.semantics {
						role = Role.Checkbox
						stateDescription = if (on) say("נבחר", "Selected") else say("לא נבחר", "Not selected")
					},
					memory = memory, key = "taste/${card.id}", radius = 14.dp,
				) {
					Art(art.poster(card), Modifier.size(252.dp, 378.dp).clip(RoundedCornerShape(14.dp)))
					if (on) Box(
						Modifier.align(Alignment.TopEnd).padding(14.dp).size(56.dp).clip(CircleShape).background(palette.t1),
						contentAlignment = Alignment.Center,
					) {
						Glyph(Glyphs.CHECK, palette.onLight)
					}
				}
			}
		}
		Spacer(Modifier.height(52.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
			ActionButton(say("סיימתי", "Done"), onDone, memory = memory, key = "taste/done")
			ActionButton(say("לדלג", "Skip"), onSkip, memory = memory, key = "taste/skip")
		}
	}
}
