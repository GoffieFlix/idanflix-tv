@file:OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)

package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.jellyfin.androidtv.idanflix.data.LeavingList
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key as RemoteKey
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.Browse
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Genre
import org.jellyfin.androidtv.idanflix.data.Row as CardsRow
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.idanflix.data.Language
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

enum class Section {
	ALL, GENRES, COLLECTIONS, LEAVING;

	val title get() = when (this) {
		ALL -> say("הכול", "All")
		GENRES -> say("ז'אנרים", "Genres")
		COLLECTIONS -> say("אוספים", "Collections")
		LEAVING -> say("עוזב בקרוב", "Leaving soon")
	}
}

enum class SortBy {
	NAME, YEAR;

	val title get() = when (this) {
		NAME -> say("לפי שם", "By name")
		YEAR -> say("החדשים קודם", "Newest first")
	}
}

/** The whole library as the person asked for it. */
fun List<Card>.arranged(by: SortBy, watched: Set<String>?): List<Card> =
	filterNot { watched != null && it.id in watched }.let { if (by == SortBy.YEAR) it.sortedByDescending { card -> card.year ?: 0 } else it }

/** A row of a list screen: left and right stay in it, and coming back returns to the same item. */
fun Modifier.rowFocus(): Modifier = staysInside().focusRestorer().focusGroup()

/** Left and right end at the ends of the row. */
fun Modifier.staysInside(): Modifier = focusProperties {
	onExit = {
		if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) {
			cancelFocusChange()
		}
	}
}

/** A row whose items open by [Follow]: up and down come into it at the open one, or another would open by itself. */
fun Modifier.rowFocus(memory: ScreenMemory, open: () -> String): Modifier = focusProperties {
	onExit = {
		if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) {
			cancelFocusChange()
		}
	}
	onEnter = {
		if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
			val key = open()
			if (!memory.take(key)) {
				cancelFocusChange()
				memory.focus(key)
			}
		}
	}
}.focusGroup()

/** Brings item [index] of a long row on screen, so that it can take the focus. */
fun LazyListState.show(index: Int) {
	if (index >= 0 && layoutInfo.visibleItemsInfo.none { it.index == index }) requestScrollToItem(index)
}

private const val PER_ROW = 7
const val LEAVING_ROW = "leaving"
const val KEPT_ROW = "kept"

/** What lies under the parts of the page; the one that slides out keeps its own. */
private class Shown(
	val section: Section, val genre: String?, val genres: List<Genre>, val rows: List<CardsRow>, val browse: Browse?,
	val leaving: LeavingList?, val sort: SortBy, val watched: Set<String>?, val waiting: Boolean,
)

/** Films or series (mockup 13). */
@Composable
fun BoxScope.BrowseScreen(
	series: Boolean,
	browse: Browse?,
	section: Section,
	genre: String?,
	genreRows: List<CardsRow>?,
	chrome: Chrome,
	memory: ScreenMemory,
	state: CardMenuState,
	actions: CardActions,
	onSection: (Section) -> Unit = {},
	onGenre: (Genre) -> Unit = {},
	leaving: LeavingList? = null,
	onLeaving: (Card, row: String) -> Unit = { card, _ -> actions.open(card) },
	sort: SortBy = SortBy.NAME,
	onSort: (SortBy) -> Unit = {},
	/** What to leave out: null while everything is shown. */
	watched: Set<String>? = null,
	onUnwatched: () -> Unit = {},
) {
	val tab = if (series) Tab.SERIES else Tab.MOVIES
	val sections = Section.entries.filter {
		when (it) {
			Section.ALL -> true
			Section.GENRES -> !browse?.genres.isNullOrEmpty()
			Section.COLLECTIONS -> !browse?.collections.isNullOrEmpty()
			Section.LEAVING -> leaving?.isEmpty == false
		}
	}
	// the last title that was leaving can go while its part is open
	val gone = browse != null && section !in sections
	LaunchedEffect(gone) { if (gone && !memory.inWindow) memory.focus("section/${Section.ALL.name}") }
	val section = if (gone) Section.ALL else section
	// kept between presses: the whole library is here
	val arranged = sort != SortBy.NAME || watched != null
	val rows: List<CardsRow> = remember(browse, section, genreRows, leaving, sort, watched, Language.english) {
		when (section) {
			// arranged by the person: only the whole library, at once
			Section.ALL -> browse?.rows.orEmpty().takeUnless { arranged }.orEmpty() +
				browse?.all.orEmpty().arranged(sort, watched).chunked(PER_ROW).mapIndexed { i, cards ->
				CardsRow("all$i", if (i == 0 && !arranged) say("הכול", "All") else "", items = cards)
			}
			Section.GENRES -> genreRows.orEmpty()
			Section.COLLECTIONS -> browse?.collections.orEmpty().map { CardsRow(it.id, it.title, items = it.items) }
			Section.LEAVING -> listOf(
				CardsRow(LEAVING_ROW, "", items = leaving?.items.orEmpty()),
				CardsRow(KEPT_ROW, leaving?.keptTitle.orEmpty(), items = leaving?.kept.orEmpty()),
			)
		}.filter { it.items.isNotEmpty() }.distinctBy { it.id }
	}
	val genres = remember(browse) { browse?.genres.orEmpty().distinctBy { it.id } }
	// one chosen by chance may stand outside the screen
	LaunchedEffect(section, genre) {
		val at = genres.indexOfFirst { it.id == genre }
		if (section == Section.GENRES && at >= 0 && memory.focused?.startsWith("genre/") != true) memory.list("genres").scrollToItem(at)
	}

	val keys = remember(rows) { rows.map { row -> row.items.map { cardKey(row.id, it) } } }
	val others = Tab.entries.map { "tab/${it.name}" } + "user" +
		sections.map { "section/${it.name}" } + SortBy.entries.map { "sort/${it.name}" } + "sort/unwatched" + genres.map { "genre/${it.id}" }
	LaunchedEffect(keys, memory.focused) {
		if (browse == null) return@LaunchedEffect
		memory.settleRows(others, keys, "section/${section.name}")
		// where each row was left, for coming down into it again
		val at = memory.focused ?: return@LaunchedEffect
		rows.getOrNull(keys.indexOfFirst { at in it })?.let { memory.inBand[it.id] = at }
	}
	Follow(memory) { key ->
		val part = sections.firstOrNull { it != section && key == "section/${it.name}" }
		val other = genres.firstOrNull { section == Section.GENRES && it.id != genre && key == "genre/${it.id}" }
		if (part != null) ({ onSection(part) }) else other?.let { { onGenre(it) } }
	}
	// Down from the line right above the cards: left to the screen it takes the card that happens to be under
	val above = when {
		section == Section.GENRES -> "genre/"
		section == Section.ALL && !browse?.all.isNullOrEmpty() -> "sort/"
		else -> "section/"
	}
	val down = Modifier.onPreviewKeyEvent {
		val first = keys.firstOrNull()
		if (it.key != RemoteKey.DirectionDown || first == null || memory.focused?.startsWith(above) != true) {
			return@onPreviewKeyEvent false
		}
		if (it.type == KeyEventType.KeyDown) memory.focus(memory.inBand[rows.first().id]?.takeIf { at -> at in first } ?: first.first())
		true
	}

	val slide = rememberSlide(memory, "section/", "section/${section.name}")
	val genreSlide = rememberSlide(memory, "genre/", "genre/$genre")
	Column(Modifier.fillMaxSize().padding(top = 136.dp).then(down)) {
		Row(
			Modifier.fillMaxWidth().padding(horizontal = 96.dp).rowFocus(memory) { "section/${section.name}" },
			horizontalArrangement = Arrangement.spacedBy(40.dp),
		) {
			sections.forEach { item ->
				Part(item.title, { onSection(item) }, memory, "section/${item.name}", slide)
			}
		}
		val shown = Shown(section, genre, genres, rows, browse, leaving, sort, watched, browse == null || (section == Section.GENRES && genre != null && genreRows == null))
		ContentSlide(shown, { it.section }, { it.section.ordinal }, memory, Modifier.fillMaxSize()) { part ->
			val section = part.section
			val genre = part.genre
			val genres = part.genres
			Column(Modifier.fillMaxSize()) {
				if (section == Section.ALL && !part.browse?.all.isNullOrEmpty()) Row(
					Modifier.fillMaxWidth().padding(horizontal = 96.dp, vertical = 16.dp).rowFocus(), horizontalArrangement = Arrangement.spacedBy(16.dp),
				) {
					SortBy.entries.forEach { Chip(it.title, it == part.sort, { onSort(it) }, memory, "sort/${it.name}") }
					Chip(say("רק מה שלא ראיתי", "Unwatched only"), part.watched != null, onUnwatched, memory, "sort/unwatched")
				}
				if (section == Section.GENRES) LazyRow(
					state = memory.list("genres"),
					contentPadding = PaddingValues(horizontal = 96.dp, vertical = 16.dp),
					horizontalArrangement = Arrangement.spacedBy(16.dp),
					modifier = Modifier.fillMaxWidth().rowFocus(memory) {
						val open = genres.indexOfFirst { it.id == genre }.coerceAtLeast(0)
						memory.list("genres").show(open)
						"genre/${genres[open].id}"
					},
				) {
					items(genres, key = { it.id }) { item ->
						Chip(item.name, item.id == genre, { onGenre(item) }, memory, "genre/${item.id}", genreSlide)
					}
				}
				ContentSlide(part, { it.genre }, { at -> at.genres.indexOfFirst { it.id == at.genre } }, memory, Modifier.fillMaxSize()) { inner ->
					val genre = inner.genre
					val rows = inner.rows
					val leaving = inner.leaving
					LazyColumn(
						state = memory.list("browse/${section.name}/${genre.orEmpty()}"),
						contentPadding = PaddingValues(top = 16.dp, bottom = 400.dp),
						verticalArrangement = Arrangement.spacedBy(24.dp),
						modifier = Modifier.fillMaxSize(),
					) {
						if (section == Section.LEAVING) item(key = "leaving-why") {
							Label(
								if (leaving?.canKeep == true)
									say(
										"אלה יורדים מהספרייה בקרוב. רוצים שמשהו יישאר? לחיצה אחת שומרת אותו לעוד 30 ימים.",
										"These are leaving the library soon. Want to keep one? One press keeps it for 30 more days.",
									)
								else say("אלה יורדים מהספרייה בקרוב.", "These are leaving the library soon."),
								Modifier.fillMaxWidth().padding(horizontal = 96.dp), color = LocalPalette.current.t2,
							)
						}
						items(rows, key = { it.id }) { row ->
							val grid = row.id.startsWith("all")
							CardRow(row.title.ifEmpty { null }, row.items, row.id, memory, Modifier.rowFocus()) { card, key ->
								val soon = row.id == LEAVING_ROW
								PosterCard(
									card,
									{
										if (card.unavailable) actions.open(card)
										else if (soon || row.id == KEPT_ROW) onLeaving(card, row.id)
										else actions.open(card)
									},
									memory, key, bounds = state.bounds, width = if (grid) 222 else 228,
									onLongClick = card.id?.let { { state.open(card, row.id, key) } },
									wideOnFocus = soon,
									hint = say("\u200FOK כדי לשמור לעוד 30 ימים", "OK to keep for 30 more days")
										.takeIf { soon && leaving?.canKeep == true && !card.ownerDecides },
								)
							}
						}
					}

					if (inner.waiting) Shapes(top = 16)
					else if (rows.isEmpty()) {
						Label(
							when {
								section == Section.GENRES && genre == null -> say("בוחרים ז'אנר", "Choose a genre")
								inner.watched != null -> say("ראיתם כבר הכול", "You've watched it all")
								else -> say("עדיין אין כאן כלום", "Nothing here yet")
							},
							Modifier.align(Alignment.Center), color = LocalPalette.current.t2, lines = 1,
						)
					}
				}
			}
		}
	}

	TopBar(chrome, memory, tab)
	CardMenu(state, memory, actions)
	WhoMenu(chrome, memory)
}

/** One part of a page, in the line under the tabs. The line under it slides with the arrows. */
@Composable
fun Part(text: String, onClick: () -> Unit, memory: ScreenMemory, key: String, slide: Slide) {
	val palette = LocalPalette.current
	Pressable(onClick, text, Modifier.above(slide, key), memory = memory, key = key, frame = false) { focused ->
		val on = slide.at == key
		Column(
			Modifier.marked(slide, key, focused, palette.t1, 12.dp) {
				val line = Size(48.dp.toPx(), 4.dp.toPx())
				val side = 4.dp.toPx()
				val x = if (layoutDirection == LayoutDirection.Rtl) it.right - side - line.width else it.left + side
				drawRect(palette.t1, Offset(x, it.bottom - 8.dp.toPx() - line.height), line)
			}.padding(horizontal = 4.dp, vertical = 8.dp),
		) {
			Label(
				text, size = 34.sp, lines = 1, color = sliding(if (on || focused) palette.t1 else palette.t2),
				weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
			)
			// where the line lies
			Spacer(Modifier.height(4.dp))
		}
	}
}

/** With a [slide] the mark goes with the arrows; without one only OK chooses. */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, memory: ScreenMemory, key: String, slide: Slide? = null) {
	val palette = LocalPalette.current
	val spoken = if (selected) say("$text, נבחר", "$text, selected") else text
	Pressable(onClick, spoken, Modifier.above(slide, key), memory = memory, key = key, frame = slide == null) { focused ->
		val on = if (slide == null) selected else slide.at == key
		Box(
			Modifier.height(68.dp)
				.background(if (selected && slide == null) palette.t1 else palette.s1, RoundedCornerShape(12.dp))
				.then(if (slide == null) Modifier else Modifier.marked(slide, key, focused, palette.t1, 12.dp) { pill(it, palette.t1, 12.dp) })
				.padding(horizontal = 32.dp),
			contentAlignment = Alignment.Center,
		) {
			Label(
				text, lines = 1, align = TextAlign.Center,
				color = (if (on) palette.onLight else if (focused) palette.t1 else palette.t2).let { if (slide == null) it else sliding(it) },
				weight = if (on) FontWeight.SemiBold else FontWeight.Normal,
			)
		}
	}
}

/** Search (mockup 32). */
@Composable
fun BoxScope.SearchScreen(
	query: String,
	results: List<Card>?,
	keys: Keyboard,
	chrome: Chrome,
	memory: ScreenMemory,
	state: CardMenuState,
	actions: CardActions,
	onQuery: (String) -> Unit,
	onKeyboard: (Keyboard) -> Unit,
	/** "לדבר": the television's own speech recognizer. */
	onSpeak: (() -> Unit)? = null,
) {
	val palette = LocalPalette.current
	val rows = results.orEmpty().chunked(RESULTS_PER_ROW)
	LaunchedEffect(results, memory.focused) {
		val found = rows.map { row -> row.map { cardKey("search", it) } }
		val typing = memory.focused?.startsWith("key/") == true || memory.focused?.startsWith("tab/") == true
		if (!typing && memory.focused != "user") memory.settleRows(emptyList(), found, "key/${keys.letters.first()}")
	}

	Row(
		Modifier.padding(horizontal = 96.dp).padding(top = 168.dp).fillMaxWidth().height(96.dp)
			.clip(RoundedCornerShape(14.dp)).background(palette.s1).padding(horizontal = 36.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Label(
			query.ifEmpty { say("מה מחפשים?", "What are you looking for?") }, size = 40.sp, lines = 1,
			color = if (query.isEmpty()) palette.t3 else palette.t1, weight = FontWeight.SemiBold,
		)
	}

	Column(
		Modifier.padding(start = 96.dp, top = 288.dp).width(760.dp).focusProperties {
			// down from the tabs comes to the first letter, not to the one that happens to lie under the tab
			onEnter = { if (requestedFocusDirection == FocusDirection.Down) memory.take("key/${keys.letters.first()}") }
		}.focusGroup(),
		verticalArrangement = Arrangement.spacedBy(10.dp),
	) {
		// the Hebrew letters run from the right, also in an English app
		val direction = if (keys == Keyboard.HEBREW) LayoutDirection.Rtl else LocalLayoutDirection.current
		CompositionLocalProvider(LocalLayoutDirection provides direction) {
			Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
				(keys.letters.map { Key(it, 1) { onQuery(query + it) } } + Key(say("מחק", "Delete"), 1) { onQuery(query.dropLast(1)) })
					.chunked(COLUMNS)
					.forEach { KeyRow(it, memory) }
				KeyRow(
					listOf(
						Key(say("רווח", "Space"), 3) { if (query.isNotEmpty()) onQuery("$query ") },
						Key(keys.other.label, if (onSpeak == null) 1 else 2) { onKeyboard(keys.other) },
						Key(if (keys == Keyboard.DIGITS) Keyboard.HEBREW.label else Keyboard.DIGITS.label, if (onSpeak == null) 1 else 2) {
							onKeyboard(if (keys == Keyboard.DIGITS) Keyboard.HEBREW else Keyboard.DIGITS)
						},
					) + if (onSpeak == null) listOf(Key(say("לנקות", "Clear"), 2) { onQuery("") }) else emptyList(),
					memory,
				)
				if (onSpeak != null) KeyRow(listOf(Key(say(
					"לדבר", "Speak",
				), 3, onSpeak), Key(say("לנקות", "Clear"), 4) { onQuery("") }), memory)
			}
		}
	}

	Column(Modifier.align(Alignment.TopEnd).padding(end = 84.dp, top = 288.dp).width(896.dp)) {
		val status = when {
			query.length < 2 -> say("כותבים לפחות שתי אותיות", "Type at least two letters")
			results == null -> say("מחפשים", "Searching")
			results.isEmpty() -> say("לא מצאנו את זה בספרייה", "We didn't find it in the library")
			else -> say("נמצאו בספרייה", "Found in the library")
		}
		Label(status, Modifier.fillMaxWidth().padding(horizontal = 12.dp), size = 34.sp, weight = FontWeight.SemiBold, lines = 1)
		LazyColumn(
			state = memory.list("search"),
			contentPadding = PaddingValues(12.dp, 24.dp, 12.dp, 300.dp),
			verticalArrangement = Arrangement.spacedBy(28.dp),
		) {
			items(rows) { row ->
				Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
					row.forEach { card ->
						val key = cardKey("search", card)
						PosterCard(
							card, { actions.open(card) }, memory, key, bounds = state.bounds, width = 196,
							onLongClick = card.id?.let { { state.open(card, "search", key) } },
						)
					}
				}
			}
		}
	}

	TopBar(chrome, memory, Tab.SEARCH)
	CardMenu(state, memory, actions)
	WhoMenu(chrome, memory)
}

enum class Keyboard(val label: String, val letters: List<String>) {
	HEBREW("אבג", "אבגדהוזחטיכלמנסעפצקרשתךםןףץ".map { it.toString() }), // hebrew
	ENGLISH("ABC", "abcdefghijklmnopqrstuvwxyz'".map { it.toString() }),
	DIGITS("123", "1234567890-:&.!?".map { it.toString() });

	val other get() = if (this == ENGLISH) HEBREW else ENGLISH
}

private class Key(val text: String, val span: Int, val press: () -> Unit)

private const val COLUMNS = 7
private const val RESULTS_PER_ROW = 4
private const val KEY_WIDTH = 100

@Composable
private fun KeyRow(keys: List<Key>, memory: ScreenMemory) {
	val palette = LocalPalette.current
	Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
		keys.forEach { key ->
			Pressable(key.press, key.text, memory = memory, key = "key/${key.text}", frame = false) { focused ->
				Box(
					Modifier.width((KEY_WIDTH * key.span + 10 * (key.span - 1)).dp).height(84.dp)
						.clip(RoundedCornerShape(12.dp))
						.background(if (focused) palette.t1 else palette.s2),
					contentAlignment = Alignment.Center,
				) {
					Label(
						key.text, size = if (key.text.length > 1) 28.sp else 36.sp, lines = 1, align = TextAlign.Center,
						color = if (focused) palette.onLight else palette.t1, weight = FontWeight.SemiBold,
					)
				}
			}
		}
	}
}
