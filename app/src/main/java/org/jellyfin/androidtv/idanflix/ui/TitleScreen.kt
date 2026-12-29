package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import org.jellyfin.androidtv.idanflix.data.Actor
import org.jellyfin.androidtv.idanflix.data.Words
import org.jellyfin.androidtv.idanflix.data.SeasonRecap
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Row as CardsRow
import org.jellyfin.androidtv.idanflix.data.say

class Episode(val card: Card, val picture: String?)

/** [coming]: its episodes that did not air yet. */
class Season(val title: String, val episodes: List<Episode>, val number: Int = -1, val coming: List<Episode> = emptyList())

/** The report reason that is about the recap, not the title. */
const val RECAP_WRONG = "recap_wrong"

/** Everything the page of one film or series shows. */
class TitlePage(
	val card: Card,
	val facts: String,
	val overview: String,
	val playLabel: String,
	val seasons: List<Season> = emptyList(),
	val similar: CardsRow? = null,
	val liked: Boolean? = null,
	val inList: Boolean = false,
	/** The page of two people: "our list". */
	val shared: Boolean = false,
	val hasTrailer: Boolean = false,
	/** The Hebrew of what Play starts is still being made. */
	val translating: Boolean = false,
	/** When the next episode airs. */
	val airs: String? = null,
	/** Over, or more to come. */
	val standing: String? = null,
	/** Some of it was watched: then it can be taken out of "continue watching" here too. */
	val started: Boolean = false,
	val cast: List<Actor> = emptyList(),
	/** The names of the versions, when there is something to choose. */
	val versions: List<String> = emptyList(),
)

class TitleActions(
	val play: () -> Unit = {},
	val playEpisode: (Card) -> Unit = {},
	/** OK on an episode that did not air yet. */
	val notYet: (Card) -> Unit = {},
	val trailer: () -> Unit = {},
	val list: (Boolean) -> Unit = {},
	val like: (Boolean?) -> Unit = {},
	val report: suspend (String) -> String = { "" },
	val recap: (SeasonRecap) -> Unit = {},
	val actor: (Actor) -> Unit = {},
	val versions: () -> Unit = {},
)

/** Mockup 03. [page] is null while it loads. */
@Composable
fun BoxScope.TitleScreen(
	page: TitlePage?,
	chrome: Chrome,
	memory: ScreenMemory,
	state: CardMenuState,
	actions: TitleActions,
	cards: CardActions,
	recaps: List<SeasonRecap> = emptyList(),
) {
	if (page == null) {
		Waiting(Modifier.align(Alignment.Center))
		return
	}
	val seasons = page.seasons.mapIndexed { index, season -> index to season }
	// spec 4.4c: a season's recap stands before its first episode
	val rows = seasons.map { (_, season) ->
		val recap = recaps.firstOrNull { season.number >= 2 && it.season == season.number }
		recap to listOfNotNull(recap?.let(::recapCard)) + (season.episodes + season.coming).map { it.card }
	}
	val sequel = recaps.firstOrNull { it.season == 0 }
	val castKeys = page.cast.map { "cast/${it.id}" }
	val keys = seasons.map { (index, _) -> rows[index].second.map { cardKey("season$index", it) } } +
		listOfNotNull(page.similar?.items?.map { cardKey("similar", it) }, castKeys.ifEmpty { null })
	val buttons = listOf("play", "trailer", "recap", "list", "version", "report", "like", "dislike", "more").map { "title/$it" }
	LaunchedEffect(keys, memory.focused) {
		memory.settleRows(buttons + "user", keys, "title/play")
	}

	val shelves = seasons.map { (index, season) ->
		val (recap, row) = rows[index]
		Shelf("season$index", 10, row.map { cardKey("season$index", it) }) {
			CardRow(season.title, row, "season$index", memory) { card, key ->
				val isRecap = recap != null && card.type == RECAP_CARD
				val picture = if (isRecap) LocalCardArt.current.backdrop(page.card, 640)
				else (season.episodes + season.coming).firstOrNull { it.card.id == card.id }?.picture
				val waits = season.coming.any { it.card.id == card.id }
				WideCard(
					card, { if (isRecap) actions.recap(recap) else if (waits) actions.notYet(card) else actions.playEpisode(card) }, memory, key,
					picture = picture, bounds = state.bounds,
					onLongClick = { state.open(card, "$SEASON_ROW$index", key, picture = picture) }.takeUnless { isRecap || waits },
				)
			}
		}
	} + listOfNotNull(page.similar?.let { row ->
		Shelf("similar", 48, row.items.map { cardKey("similar", it) }) {
			CardRow(row.title, row.items, "similar", memory) { card, key ->
				PosterCard(
					card, { cards.open(card) }, memory, key, bounds = state.bounds,
					onLongClick = card.id?.let { { state.open(card, "similar", key) } },
				)
			}
		}
	}, if (page.cast.isEmpty()) null else Shelf("cast", 48, castKeys) { CastRow(page.cast, memory, actions.actor) })

	Shelves(
		memory, chrome, selected = null, shelves = shelves, tabs = false, headerHeight = 672,
		backdrop = { Backdrop(LocalCardArt.current.backdrop(page.card, 1920)) },
		header = { TitleHeader(page, memory, state, actions, sequel) },
		// the two rows of buttons
		headerKeys = listOf(
			buttons.take(4).filterNot {
				it == "title/trailer" && !page.hasTrailer || it == "title/recap" && sequel == null
			},
			buttons.drop(4).filterNot {
					it == "title/version" && page.versions.size < 2
			},
		),
	)

	CardMenu(state, memory, cards)
	TitleReport(page, memory, state, actions, recaps.isNotEmpty())
	WhoMenu(chrome, memory)
}

private const val RECAP_CARD = "recap"

@Composable
private fun CastRow(cast: List<Actor>, memory: ScreenMemory, onActor: (Actor) -> Unit) {
	val palette = LocalPalette.current
	Column {
		Label(say("שחקנים", "Cast"), Modifier.padding(horizontal = 96.dp), size = 34.sp, weight = FontWeight.SemiBold, lines = 1)
		LazyRow(
			state = memory.list("cast"),
			contentPadding = PaddingValues(horizontal = 96.dp, vertical = 20.dp),
			horizontalArrangement = Arrangement.spacedBy(28.dp),
		) {
			items(cast, key = { it.id }) { actor ->
				Pressable({ onActor(actor) }, actor.name + ", " + actor.part, Modifier.width(200.dp), memory = memory, key = "cast/${actor.id}", frame = false) { focused ->
					Column(horizontalAlignment = Alignment.CenterHorizontally) {
						Box(
							Modifier.size(180.dp).focusFrame(focused, palette.t1, 90.dp).clip(CircleShape).background(palette.s2),
							contentAlignment = Alignment.Center,
						) {
							if (actor.picture == null) Label(actor.name.take(1), size = 64.sp, serif = true, color = palette.t2, lines = 1)
							else Art(actor.picture, Modifier.fillMaxSize())
						}
						Spacer(Modifier.height(16.dp))
						Label(actor.name, Modifier.fillMaxWidth(), size = 26.sp, align = TextAlign.Center, lines = 2)
						if (actor.part.isNotEmpty()) Label(actor.part, Modifier.fillMaxWidth(), size = 26.sp, color = palette.t2, align = TextAlign.Center, lines = 1)
					}
				}
			}
		}
	}
}

private fun recapCard(recap: SeasonRecap) = Card(
	key = "recap-${recap.id}", type = RECAP_CARD, name = say(recap.label.he, recap.label.en),
	line = say("${Words.duration(recap.minutes.toLong())} · כתוביות בעברית", "${Words.duration(recap.minutes.toLong())} · Hebrew subtitles"),
)

@Composable
private fun TitleHeader(
	page: TitlePage, memory: ScreenMemory, state: CardMenuState, actions: TitleActions, sequel: SeasonRecap?,
) {
	val palette = LocalPalette.current
	val art = LocalCardArt.current.backdrop(page.card, 640)
	Column(Modifier.padding(start = 96.dp, top = 156.dp, bottom = 16.dp).width(1728.dp)) {
		Label(page.card.name, Modifier.width(1100.dp), size = 96.sp, serif = true, weight = FontWeight.Medium, lines = 2, lineHeight = 1.04f)
		Spacer(Modifier.height(12.dp))
		Label(page.facts, Modifier.width(1100.dp), color = palette.t2, lines = 1)
		if (page.standing != null || page.airs != null) {
			Spacer(Modifier.height(8.dp))
			Row(
				Modifier.width(1100.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				page.standing?.let {
					Box(Modifier.clip(RoundedCornerShape(10.dp)).background(palette.s2.copy(alpha = .9f)).padding(horizontal = 16.dp, vertical = 4.dp)) {
						Label(it, size = 26.sp, weight = FontWeight.SemiBold, lines = 1)
					}
				}
				page.airs?.let { Label(it, Modifier.weight(1f), color = palette.t2, lines = 1) }
			}
		}
		if (page.overview.isNotEmpty()) {
			Spacer(Modifier.height(16.dp))
			Label(page.overview, Modifier.width(720.dp), size = 30.sp, lines = if (page.translating) 2 else 3)
		}
		if (page.translating) {
			Spacer(Modifier.height(20.dp))
			// not a button (spec 4.4b)
			Row(
				Modifier.clip(RoundedCornerShape(14.dp)).background(palette.s2.copy(alpha = .9f))
					.padding(horizontal = 28.dp, vertical = 16.dp),
				horizontalArrangement = Arrangement.spacedBy(20.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Glyph(Glyphs.SUBTITLES, palette.accent)
				Column {
					Label(say("מתרגם כעת את התוכן", "Translating this now"), size = 30.sp, weight = FontWeight.SemiBold, lines = 1)
					Label(say(
						"כתוביות בעברית יהיו זמינות בזמן הקרוב", "Hebrew subtitles will be ready soon",
					), size = 26.sp, color = palette.t2, lines = 1)
				}
			}
		}
		Spacer(Modifier.height(28.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
			ActionButton(page.playLabel, actions.play, glyph = Glyphs.PLAY, filledGlyph = true, memory = memory, key = "title/play")
			if (page.hasTrailer) ActionButton(say(
				"קדימון", "Trailer",
			), actions.trailer, glyph = Glyphs.FILM, memory = memory, key = "title/trailer")
			sequel?.let { ActionButton(say(
				it.label.he, it.label.en,
			), { actions.recap(it) }, glyph = Glyphs.FILM, memory = memory, key = "title/recap") }
			ActionButton(
				when {
						page.inList && page.shared -> say("ברשימה שלנו", "In our list")
						page.inList -> say("ברשימה שלי", "In my list")
						page.shared -> say("לרשימה שלנו", "Add to our list")
						else -> say("לרשימה שלי", "Add to my list")
					},
				{ actions.list(!page.inList) },
				glyph = if (page.inList) Glyphs.CHECK else Glyphs.PLUS,
				memory = memory, key = "title/list",
			)
		}
		Spacer(Modifier.height(20.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
			if (page.versions.size > 1) ActionButton(say("גרסאות", "Versions"), actions.versions, memory = memory, key = "title/version")
			ActionButton(
				say("דיווח על בעיה", "Report a problem"), { memory.focus("report/${ReportReasons.first().first}") },
				glyph = Glyphs.FLAG, memory = memory, key = "title/report",
			)
			ActionButton(
				"", { actions.like(if (page.liked == true) null else true) },
				glyph = Glyphs.LIKE, primary = page.liked == true, memory = memory, key = "title/like",
				description = if (page.liked == true) say("אהבתי, מסומן", "I liked it, selected") else say("אהבתי", "I liked it"),
			)
			ActionButton(
				"", { actions.like(if (page.liked == false) null else false) },
				glyph = Glyphs.DISLIKE, primary = page.liked == false, memory = memory, key = "title/dislike",
				description = if (page.liked == false) say("לא בשבילי, מסומן", "Not for me, selected") else say("לא בשבילי", "Not for me"),
			)
			ActionButton(
				"",
				{ state.open(page.card, if (page.started) TITLE_STARTED_ROW else TITLE_ROW, "title/more", picture = art) },
				glyph = Glyphs.MORE, memory = memory, key = "title/more", description = say("עוד אפשרויות", "More options"),
			)
		}
	}
}

/** The report list opened from the button of the title page. */
@Composable
private fun BoxScope.TitleReport(
	page: TitlePage, memory: ScreenMemory, state: CardMenuState, actions: TitleActions, recap: Boolean,
) {
	val scope = rememberCoroutineScope()
	if (memory.focused?.startsWith("report/") != true || state.reporting != null) return
	val close = {
		memory.focus("title/report")
	}
	BackHandler(onBack = close)
	Dialog(say("מה לא עובד?", "What's not working?"), close, text = page.card.name) {
		Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
			val reasons = if (recap) ReportReasons + (RECAP_WRONG to say("התקציר לא מתאים", "The recap is wrong")) else ReportReasons
			reasons.forEach { (reason, words) ->
				OptionRow(
					words,
					{
						close()
						scope.launch {
							state.message = actions.report(reason)
						}
					},
					plain = true, memory = memory, key = "report/$reason",
				)
			}
		}
	}
}
