package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.GameStep
import org.jellyfin.androidtv.idanflix.data.Language
import org.jellyfin.androidtv.idanflix.data.Words
import org.jellyfin.androidtv.idanflix.data.say

/** One answer to "film or series, and how long": [minutes] null is no limit. */
private class Length(val words: String, val minutes: Int?)

private val FILM_LENGTHS
	get() = listOf(
		Length(say("עד שעה וחצי", "Up to 1.5 hours"), 95), Length(say("עד שעתיים", "Up to 2 hours"), 125),
		Length(say("בלי הגבלה", "Any length"), null),
	)
private val SERIES_LENGTHS
	get() = listOf(
		Length(say("פרקים של עד חצי שעה", "Episodes up to 30 min"), 35),
		Length(say("פרקים של עד שעה", "Episodes up to 1 hour"), 65), Length(say("בלי הגבלה", "Any length"), null),
	)

private const val LONG_NAME = 20

/** The first question of the game (spec 4.12). [problem] says why there is no game yet. */
@Composable
fun BoxScope.GameChooser(problem: String?, memory: ScreenMemory, onChoose: (series: Boolean, minutes: Int?) -> Unit) {
	val palette = LocalPalette.current
	LaunchedEffect(Unit) { memory.focus("game/movies/0") }
	Brand(Modifier.align(Alignment.TopStart).padding(start = 96.dp, top = 62.dp))
	Column(
		Modifier.align(Alignment.Center),
		verticalArrangement = Arrangement.spacedBy(32.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Label(
			say("מה רואים, וכמה זמן יש?", "What should we watch, and how long do you have?"),
			size = 64.sp, serif = true, weight = FontWeight.Medium, lines = 1, align = TextAlign.Center,
		)
		listOf(false to FILM_LENGTHS, true to SERIES_LENGTHS).forEach { (series, lengths) ->
			Row(
				Modifier.rowFocus(),
				horizontalArrangement = Arrangement.spacedBy(20.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Label(if (series) say("סדרה", "Series") else say("סרט", "Movie"), Modifier.width(120.dp), color = palette.t2, lines = 1)
				lengths.forEachIndexed { i, length ->
					ActionButton(
						length.words, { onChoose(series, length.minutes) },
						memory = memory, key = "game/${if (series) "series" else "movies"}/$i",
						description = (if (series) say("סדרה, ", "Series, ") else say("סרט, ", "Movie, ")) + length.words,
					)
				}
			}
		}
		problem?.let { Label(it, color = palette.accent, lines = 2, align = TextAlign.Center) }
	}
}

/** Mockup 70. Left or right and OK picks, down picks neither, a long press plays the trailer. */
@Composable
fun BoxScope.GameTurn(
	name: String,
	turn: GameStep.Pick,
	memory: ScreenMemory,
	onPick: (Int?) -> Unit,
	onTrailer: (Card) -> Unit,
) {
	val palette = LocalPalette.current
	LaunchedEffect(turn) { memory.focus("game/0") }
	Brand(Modifier.align(Alignment.TopStart).padding(start = 96.dp, top = 62.dp))
	Column(
		Modifier.fillMaxSize().padding(top = 156.dp).onPreviewKeyEvent {
			if (it.key != Key.DirectionDown) return@onPreviewKeyEvent false
			// once per press: a held key must not answer the next round too
			if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) onPick(null)
			true
		},
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Label(
			say("$name, מה יותר מתאים להערב?", "$name, which is better for tonight?"),
			// the whole width: measured by its words alone, a line of two languages came out too short and was cut (TCL, 26.12)
			Modifier.fillMaxWidth().padding(horizontal = 96.dp),
			size = 64.sp, serif = true, weight = FontWeight.Medium, lines = 1, align = TextAlign.Center,
		)
		Spacer(Modifier.height(28.dp))
		Label(
			if (turn.last) {
				say("סיבוב אחרון, בין המועדפים. ימינה או שמאלה, ואז OK", "Last round, between the favorites. Left or right, then OK")
			} else say(
				"סיבוב ${turn.round + 1} מתוך ${turn.rounds}. ימינה או שמאלה, ואז OK",
				"Round ${turn.round + 1} of ${turn.rounds}. Left or right, then OK",
			),
			color = palette.t2, lines = 1, align = TextAlign.Center,
		)
		Spacer(Modifier.height(48.dp))
		Row(Modifier.rowFocus(), horizontalArrangement = Arrangement.spacedBy(140.dp)) {
			turn.pair.forEachIndexed { i, card -> Choice(card, memory, "game/$i", { onPick(i) }, { onTrailer(card) }) }
		}
		Spacer(Modifier.height(44.dp))
		Label(
			say("למטה: אף אחד מהם · לחיצה ארוכה: קדימון", "Down: neither · Long press: trailer"),
			color = palette.t2, lines = 1, align = TextAlign.Center,
		)
	}
}

@Composable
private fun Choice(card: Card, memory: ScreenMemory, key: String, onPick: () -> Unit, onTrailer: () -> Unit) {
	val palette = LocalPalette.current
	Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
		Pressable(onPick, card.name, onLongClick = onTrailer, memory = memory, key = key, radius = 14.dp) {
			Art(LocalCardArt.current.poster(card), Modifier.size(360.dp, 540.dp).clip(RoundedCornerShape(14.dp)))
		}
		Column(Modifier.width(380.dp).height(540.dp).padding(top = 16.dp, bottom = 12.dp)) {
			Label(card.name, size = 48.sp, serif = true, weight = FontWeight.Medium, lines = 3, lineHeight = 1.1f)
			Spacer(Modifier.height(20.dp))
			Label(
				listOfNotNull(
					if (card.isSeries) say("סדרה", "Series") else say("סרט", "Movie"), card.year?.toString(), card.genres.firstOrNull(),
				)
					.joinToString(" · "),
				color = palette.t2, lines = 1,
			)
			length(card)?.let { Label(it, color = palette.t2, lines = 1) }
			card.line?.let {
				Spacer(Modifier.height(24.dp))
				Label(it, lines = 6)
			}
			Spacer(Modifier.weight(1f))
			if (card.hebrew == "ready") Label(
				say("כתוביות בעברית", "Hebrew subtitles"),
				color = palette.accent, weight = FontWeight.SemiBold, lines = 1,
			)
		}
	}
}

private fun length(card: Card): String? {
	if (!card.isSeries) return card.minutes?.let { Words.duration(it.toLong()) }?.ifEmpty { null }
	val seasons = when (val count = card.seasons ?: 0) {
		0 -> null
		1 -> say("עונה אחת", "1 season")
		2 -> say("2 עונות", "2 seasons")
		else -> say("$count עונות", "$count seasons")
	}
	val episodes = card.episodes?.let { say("$it פרקים", if (it == 1) "1 episode" else "$it episodes") }
	return listOfNotNull(seasons, episodes).joinToString(", ").ifEmpty { null }
}

/** Mockup 71. */
@Composable
fun BoxScope.GamePass(to: String, from: String, pictures: List<String?>, memory: ScreenMemory, onReady: () -> Unit) {
	val palette = LocalPalette.current
	LaunchedEffect(to) { memory.focus("game/ready") }
	Brand(Modifier.align(Alignment.TopStart).padding(start = 96.dp, top = 62.dp))
	Column(
		Modifier.fillMaxWidth().padding(top = 240.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		// nobody chose a picture yet: no empty square
		if (pictures.any { it != null }) {
			Faces(pictures, 260, 260, 24)
			Spacer(Modifier.height(48.dp))
		}
		Label(
			say("השלט עובר ${Words.to(to)}", "Pass the remote to $to"),
			Modifier.fillMaxWidth().padding(horizontal = 96.dp),
			size = 72.sp, serif = true, weight = FontWeight.Medium, lines = 1, align = TextAlign.Center,
		)
		Spacer(Modifier.height(40.dp))
		// no gender is known, so the words have none
		Label(
			say("הבחירות של $from נשמרו. הן בסוד עד הסוף.", "$from's picks are saved. They stay secret until the end."),
			size = 30.sp, color = palette.t2, lines = 1, align = TextAlign.Center,
		)
		Spacer(Modifier.height(48.dp))
		ActionButton(say("מוכנים", "Ready"), onReady, memory = memory, key = "game/ready")
	}
}

/** Mockup 72. */
@Composable
fun BoxScope.GameResult(
	end: GameStep.End,
	players: Int,
	memory: ScreenMemory,
	onPlay: (Card) -> Unit = {},
	onAgain: () -> Unit = {},
	onOpen: (Card) -> Unit = {},
) {
	val palette = LocalPalette.current
	val card = end.card
	LaunchedEffect(end) { memory.focus(if (card == null) "game/again" else "game/play") }
	card?.let { Art(LocalCardArt.current.backdrop(it, 1920), Modifier.fillMaxSize()) }
	// darker where the words are (the start side) and at the bottom
	val light = palette.bg.copy(alpha = .1f)
	val (left, right) = if (Language.english) palette.bg to light else light to palette.bg
	Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to left, 1f to right)))
	Box(Modifier.fillMaxSize().background(Brush.verticalGradient(.45f to Color.Transparent, 1f to palette.bg)))
	Brand(Modifier.align(Alignment.TopStart).padding(start = 96.dp, top = 62.dp))
	Column(Modifier.align(Alignment.TopStart).padding(start = 96.dp, top = 168.dp).width(900.dp)) {
		Label(
			when (end.how) {
				GameStep.How.ALL -> if (players == 2) say("שניכם בחרתם בזה", "You both picked this")
				else say("כולכם בחרתם בזה", "You all picked this")
				GameStep.How.SOME -> say("זה הכי קרוב שהגענו", "This is the closest you got")
				GameStep.How.DRAWN -> say("לא הייתה התאמה, אז הגרלנו", "No match, so we drew one")
				GameStep.How.NONE -> say("הפעם לא יצא לנו", "No luck this time")
			},
			size = 30.sp, color = palette.t2, lines = 1,
		)
		card?.let {
			Spacer(Modifier.height(20.dp))
			Label(it.name, size = 80.sp, serif = true, weight = FontWeight.Medium, lines = 2, lineHeight = 1.04f)
			Spacer(Modifier.height(20.dp))
			Label(
				listOfNotNull(
					if (it.isSeries) say("סדרה", "Series") else say("סרט", "Movie"), it.genres.firstOrNull(),
					say("כתוביות בעברית", "Hebrew subtitles").takeIf { _ -> it.hebrew == "ready" },
				).joinToString(" · "),
				color = palette.t2, lines = 1,
			)
			it.line?.let { line ->
				Spacer(Modifier.height(16.dp))
				// ponytail: by letters, not measured; a name of two lines leaves room for one, or the row below is covered
				Label(line, size = 30.sp, lines = if (it.name.length > LONG_NAME) 1 else 2)
			}
		}
		Spacer(Modifier.height(32.dp))
		Row(Modifier.rowFocus(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
			card?.let {
				ActionButton(
					say("לצפות ביחד", "Watch together"),
					{ onPlay(it) }, glyph = Glyphs.PLAY, filledGlyph = true, memory = memory, key = "game/play",
				)
			}
			ActionButton(say("עוד סיבוב", "Another round"), onAgain, memory = memory, key = "game/again")
		}
	}
	if (end.near.isNotEmpty()) {
		Column(Modifier.align(Alignment.BottomStart).padding(start = 96.dp, bottom = 16.dp)) {
			Label(say("היו קרובים", "Close calls"), size = 34.sp, weight = FontWeight.SemiBold, lines = 1)
			Spacer(Modifier.height(16.dp))
			Row(Modifier.rowFocus(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
				end.near.forEach { other ->
					Pressable({ onOpen(other) }, other.name, memory = memory, key = "near/${other.id}") {
						Art(LocalCardArt.current.poster(other), Modifier.size(228.dp, 342.dp).clip(RoundedCornerShape(12.dp)))
					}
				}
			}
		}
	}
}
