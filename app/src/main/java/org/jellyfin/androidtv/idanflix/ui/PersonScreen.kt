package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.say

private const val IN_ROW = 7

/** What is here with one actor. [titles] null: still on the way. */
@Composable
fun BoxScope.PersonScreen(
	name: String, titles: List<Card>?, chrome: Chrome, memory: ScreenMemory, state: CardMenuState, actions: CardActions,
) {
	val rows = titles.orEmpty().distinctBy { it.id }.chunked(IN_ROW)
	val keys = rows.mapIndexed { i, cards -> cards.map { cardKey("with$i", it) } }
	LaunchedEffect(keys, memory.focused) { if (titles != null) memory.settleRows(listOf("user"), keys, keys.firstOrNull()?.firstOrNull() ?: "user") }
	Shelves(
		memory, chrome, selected = null, tabs = false, headerHeight = 260,
		shelves = rows.mapIndexed { i, cards ->
			Shelf("with$i", 24, keys[i]) {
				CardRow(null, cards, "with$i", memory) { card, key ->
					PosterCard(
						card, { actions.open(card) }, memory, key, bounds = state.bounds, width = 222,
						onLongClick = card.id?.let { { state.open(card, "with$i", key) } },
					)
				}
			}
		},
		header = { Label(name, Modifier.padding(start = 96.dp, top = 150.dp), size = 64.sp, serif = true, weight = FontWeight.Medium, lines = 1) },
		headerKeys = listOf(emptyList()),
	)
	if (titles == null) Shapes(top = 280)
	else if (titles.isEmpty()) Label(
		say("אין כרגע עוד משהו", "Nothing else right now"), Modifier.align(Alignment.Center), color = LocalPalette.current.t2, lines = 1,
	)
	CardMenu(state, memory, actions)
	WhoMenu(chrome, memory)
}
