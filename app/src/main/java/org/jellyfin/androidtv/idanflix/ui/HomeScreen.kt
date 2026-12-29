package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Home
import org.jellyfin.androidtv.idanflix.data.say

/** The person's home (mockups 01, 02, 12). [home] is null only while the first answer is on the way. */
@Composable
fun BoxScope.HomeScreen(
	home: Home?,
	chrome: Chrome,
	memory: ScreenMemory,
	state: CardMenuState,
	actions: CardActions,
	heroInList: Boolean = false,
	onList: (Card) -> Unit = {},
	/** "What shall we watch together", only in a shared profile (mockup 28). */
	onGame: (() -> Unit)? = null,
) {
	val rows = home?.rows.orEmpty()
		.map { row ->
			if (row.id != Content.CONTINUE) row
			else row.copy(items = row.items.filterNot { (it.titleId ?: it.key) in state.hidden })
		}
		.filter { it.items.isNotEmpty() }
	val hero = home?.hero
	val keys = rows.map { row -> row.items.map { cardKey(row.id, it) } }
	val heroKeys = if (hero == null) emptyList() else listOf("hero/play", "hero/info", "hero/list")
	val gameKeys = listOfNotNull("hero/game".takeIf { onGame != null })
	val banner = home?.banners?.firstOrNull()?.text
	val start = when {
		hero != null -> "hero/play"
		keys.isNotEmpty() -> keys[0][0]
		home != null -> "tab/${Tab.HOME.name}"
		else -> null
	}
	LaunchedEffect(keys, heroKeys, gameKeys, memory.focused) {
		if (home != null) memory.settleRows(heroKeys + gameKeys + Tab.entries.map { "tab/${it.name}" } + "user", keys, start)
	}

	val choose = { card: Card -> actions.open(card) }

	val shelves = rows.mapIndexed { index, row ->
		val wide = row.style == "wide"
		Shelf(row.id, if (wide) 10 else 48, keys[index]) {
			CardRow(row.title, row.items, row.id, memory) { card, key ->
				val next = keys[index].let { all ->
					val at = all.indexOf(key)
					all.getOrNull(at + 1) ?: all.getOrNull(at - 1) ?: "hero/play"
				}
				// a request on its way has nothing to offer yet
			val long = { state.open(card, row.id, key, next) }.takeIf { card.id != null }
				if (row.id == "upcoming") {
					// wide, so the date has room (mockup 68)
					WideCard(card, { choose(card) }, memory, key, onLongClick = long, bounds = state.bounds, lines = 2)
				} else if (wide) WideCard(card, { choose(card) }, memory, key, onLongClick = long, bounds = state.bounds)
				else PosterCard(
					card, { choose(card) }, memory, key, onLongClick = long, bounds = state.bounds,
					wideOnFocus = row.id == "picks",
				)
			}
		}
	}

	Shelves(
		memory, chrome, Tab.HOME, shelves,
		headerKeys = listOf(heroKeys, gameKeys).filter { it.isNotEmpty() },
		backdrop = hero?.let {
			{ Backdrop(LocalCardArt.current.backdrop(it, 1920)) }
		},
		header = if (hero == null && onGame == null && banner == null) null else if (hero == null) {
			{ NoHero(banner, memory, onGame) }
		} else hero.let {
			{ Hero(it, banner, memory, heroInList, onPlay = { actions.play(it) }, onInfo = { actions.open(it) }, onList = { onList(it) }, onGame = onGame) }
		},
	)

	if (home == null) {
		Shapes(top = 380)
	} else if (rows.isEmpty() && hero == null) {
		Label(say(
			"עדיין אין כאן סרטים", "No movies here yet",
		), Modifier.align(Alignment.Center), color = LocalPalette.current.t2, lines = 1)
	}

	CardMenu(state, memory, actions)
	WhoMenu(chrome, memory)
}

/** "2026 · קומדיה · כתוביות בעברית" */
fun facts(card: Card): String = listOfNotNull(
	card.year?.toString(),
	card.genres.firstOrNull(),
	when (card.hebrew) {
		"ready" -> say("כתוביות בעברית", "Hebrew subtitles")
		"translating" -> say("כתוביות באנגלית", "English subtitles")
		"none" -> say("כתוביות באנגלית", "English subtitles")
		else -> null
	},
	say("מדובב לעברית", "Dubbed in Hebrew").takeIf { card.dubbed },
).joinToString(" · ")

/** The owner's banner; it takes no press. */
@Composable
private fun Banner(text: String) {
	val palette = LocalPalette.current
	Label(
		text,
		Modifier.clip(RoundedCornerShape(14.dp)).background(palette.s2.copy(alpha = .9f)).padding(horizontal = 28.dp, vertical = 14.dp),
		size = 28.sp, lines = 2,
	)
}

/** A home without a large title still has what is not part of one. */
@Composable
private fun NoHero(banner: String?, memory: ScreenMemory, onGame: (() -> Unit)?) {
	Column(Modifier.padding(start = 96.dp, top = 160.dp, bottom = 24.dp).width(1100.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
		banner?.let { Banner(it) }
		onGame?.let { ActionButton(say(
			"מה נראה ביחד?", "What should we watch together?",
		), it, glyph = Glyphs.PEOPLE, memory = memory, key = "hero/game") }
	}
}

/** The large title of the home page. */
@Composable
private fun Hero(
	card: Card,
	banner: String?,
	memory: ScreenMemory,
	inList: Boolean,
	onPlay: () -> Unit,
	onInfo: () -> Unit,
	onList: () -> Unit,
	onGame: (() -> Unit)?,
) {
	val palette = LocalPalette.current
	Column(Modifier.padding(start = 96.dp, top = 160.dp, bottom = 24.dp).width(1100.dp)) {
		banner?.let {
			Banner(it)
			Spacer(Modifier.height(20.dp))
		}
		Label(card.name, Modifier.width(800.dp), size = 96.sp, serif = true, weight = FontWeight.Medium, lines = 2, lineHeight = 1.04f)
		Spacer(Modifier.height(16.dp))
		Label(facts(card), Modifier.width(800.dp), color = palette.t2, lines = 1)
		card.overview?.let {
			Spacer(Modifier.height(16.dp))
			Label(it, Modifier.width(720.dp), size = 30.sp, lines = 3)
		}
		Spacer(Modifier.height(32.dp))
		// the game button is as wide as the three above it together
		Column(Modifier.width(IntrinsicSize.Max), verticalArrangement = Arrangement.spacedBy(20.dp)) {
			Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
				ActionButton(say("נגן", "Play"), onPlay, glyph = Glyphs.PLAY, filledGlyph = true, memory = memory, key = "hero/play")
				ActionButton(say("פרטים", "Details"), onInfo, memory = memory, key = "hero/info")
				ActionButton(
					// only a shared profile has the game button, and its list is everyone's (mockup 28)
					when {
						inList && onGame != null -> say("ברשימה שלנו", "In our list")
						inList -> say("ברשימה שלי", "In my list")
						onGame != null -> say("לרשימה שלנו", "Add to our list")
						else -> say("לרשימה שלי", "Add to my list")
					},
					onList,
					glyph = if (inList) Glyphs.CHECK else Glyphs.PLUS,
					memory = memory, key = "hero/list",
				)
			}
			onGame?.let {
				ActionButton(
					say("מה נראה ביחד?", "What should we watch together?"), it, Modifier.fillMaxWidth(), glyph = Glyphs.PEOPLE,
					memory = memory, key = "hero/game", wide = true,
				)
			}
		}
	}
}
