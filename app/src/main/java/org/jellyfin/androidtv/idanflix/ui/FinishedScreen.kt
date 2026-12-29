package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Row as CardsRow
import org.jellyfin.androidtv.idanflix.data.say

/** Mockup 36. [season] null or 0: nothing with a number was finished. */
@Composable
fun BoxScope.FinishedScreen(
	series: Card,
	season: Int?,
	similar: CardsRow?,
	chrome: Chrome,
	memory: ScreenMemory,
	state: CardMenuState,
	cards: CardActions,
	onLike: (Boolean) -> Unit,
	onSeries: () -> Unit,
) {
	val items = similar?.items.orEmpty()
	val buttons = listOf("done/like", "done/dislike", "done/series")
	val keys = if (items.isEmpty()) emptyList() else listOf(items.map { cardKey("similar", it) })
	LaunchedEffect(keys, memory.focused) { memory.settleRows(buttons + "user", keys, "done/like") }
	Shelves(
		memory, chrome, selected = null, tabs = false, headerHeight = 640,
		shelves = if (items.isEmpty()) emptyList() else listOf(
			Shelf("similar", 48, keys[0]) {
				CardRow(say("אולי יעניין גם", "You might also like"), items, "similar", memory) { card, key ->
					PosterCard(
						card, { cards.open(card) }, memory, key, bounds = state.bounds,
						onLongClick = card.id?.let { { state.open(card, "similar", key) } },
					)
				}
			},
		),
		backdrop = { Backdrop(LocalCardArt.current.backdrop(series, 1920)) },
		header = {
			Column(Modifier.padding(start = 96.dp, top = 172.dp, bottom = 24.dp).width(1300.dp)) {
				val done = if ((season ?: 0) > 0) say("סיימת את העונה", "You finished the season") else say("סיימת", "You finished")
				Label(done, size = 96.sp, serif = true, weight = FontWeight.Medium, lines = 1)
				Spacer(Modifier.height(16.dp))
				val asked =
					if ((season ?: 0) > 0) say("${series.name}, עונה $season. איך היה?", "${series.name}, season $season. How was it?")
					else say("${series.name}. איך היה?", "${series.name}. How was it?")
				Label(asked, size = 30.sp, lines = 2)
				Spacer(Modifier.height(28.dp))
				Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
					ActionButton(say("אהבתי", "Liked it"), { onLike(true) }, glyph = Glyphs.LIKE, memory = memory, key = "done/like")
					ActionButton(say("לא בשבילי", "Not for me"), { onLike(false) }, glyph = Glyphs.DISLIKE, memory = memory, key = "done/dislike")
					ActionButton(say("לדף הסדרה", "Go to series"), onSeries, memory = memory, key = "done/series")
				}
			}
		},
		headerKeys = listOf(buttons),
	)
	CardMenu(state, memory, cards)
	WhoMenu(chrome, memory)
}
