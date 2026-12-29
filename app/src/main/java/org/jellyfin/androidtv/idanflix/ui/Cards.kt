@file:OptIn(ExperimentalFoundationApi::class)

package org.jellyfin.androidtv.idanflix.ui

import android.os.SystemClock
import kotlinx.coroutines.delay
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import org.jellyfin.androidtv.idanflix.data.TRANSLATING
import org.jellyfin.androidtv.idanflix.data.badge
import org.jellyfin.androidtv.idanflix.data.under
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.say

/** Where the focused card is on screen, so the long-press menu can lift it (mockup 12). */
class CardBounds {
	var last: Rect = Rect.Zero

	/** The card that was just pressed: its picture grows out of it into the page. */
	private var pressed: Rect? = null
	private var since = 0L

	fun press(at: Rect) {
		pressed = at
		since = SystemClock.uptimeMillis()
	}

	/** Only of this very press: the next page that opens may come from a button. */
	fun take(): Rect? = pressed?.takeIf { it.width > 0 && it.height > 0 && SystemClock.uptimeMillis() - since < SAME_PRESS }.also { pressed = null }

	private companion object {
		const val SAME_PRESS = 300L
	}
}

/** The focus rests on a card: its page may be asked for before it is opened. */
val LocalRest = staticCompositionLocalOf<(Card) -> Unit> { {} }

private const val REST = 500L

@Composable
private fun Rest(card: Card, focused: Boolean) {
	val rest = LocalRest.current
	if (focused) LaunchedEffect(card.id, card.key) {
		delay(REST)
		rest(card)
	}
}

// a title that is not here may come with no key at all
fun cardKey(row: String, card: Card) = "$row/${card.id ?: card.key}"

@Composable
fun ProgressBar(progress: Float, modifier: Modifier = Modifier) {
	val palette = LocalPalette.current
	Box(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(palette.t1.copy(alpha = .3f))) {
		Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(palette.accent))
	}
}

private fun spoken(card: Card) = listOfNotNull(card.name, card.line, card.note).joinToString(", ")

/** A wide card: 360 x 204 picture, name and line under it. */
@Composable
fun WideCard(
	card: Card,
	onClick: () -> Unit,
	memory: ScreenMemory,
	key: String,
	modifier: Modifier = Modifier,
	onLongClick: (() -> Unit)? = null,
	bounds: CardBounds? = null,
	picture: String? = LocalCardArt.current.backdrop(card, 640),
	/** Lines under the name; larger text takes two by itself. */
	lines: Int = 1,
) {
	val palette = LocalPalette.current
	val focusedBounds = remember { CardBounds() }
	Pressable(
		{
			bounds?.press(focusedBounds.last)
			onClick()
		},
		spoken(card), modifier.width(360.dp),
		onLongClick = onLongClick?.let {
			{
				bounds?.last = focusedBounds.last
				it()
			}
		},
		memory = memory, key = key, frame = false,
	) { focused ->
		Rest(card, focused)
		Column {
			Box(
				Modifier
					.fillMaxWidth()
					.height(204.dp)
					.onGloballyPositioned { focusedBounds.last = it.boundsInRoot() }
					.focusFrame(focused, palette.t1, 14.dp)
					.clip(RoundedCornerShape(14.dp)),
			) {
				Art(picture, Modifier.fillMaxSize(), grey = card.unavailable)
				card.progress?.let {
					ProgressBar(it, Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
				}
				card.badge()?.let { Badge(it, Modifier.align(Alignment.TopStart)) }
			}
			Spacer(Modifier.height(12.dp))
			Label(
				card.name, Modifier.fillMaxWidth(), lines = 1, weight = FontWeight.SemiBold, lineHeight = 1.2f,
				color = if (card.unavailable) palette.t2 else palette.t1,
			)
			// larger text takes a second line rather than losing "how much is left"
			// a title being translated says so under its name
			val words = TRANSLATING.takeIf { card.label != null && !card.isEpisode } ?: card.under.orEmpty()
			val room = if (LocalTextScale.current > 1f) 2 else lines
			Label(words, Modifier.fillMaxWidth(), lines = room, size = 26.sp, color = palette.t2)
		}
	}
}

/** A poster, 228 x 342. In a [wideOnFocus] row the focused one opens into a card with its facts (mockup 02). */
@Composable
fun PosterCard(
	card: Card,
	onClick: () -> Unit,
	memory: ScreenMemory,
	key: String,
	modifier: Modifier = Modifier,
	onLongClick: (() -> Unit)? = null,
	bounds: CardBounds? = null,
	wideOnFocus: Boolean = false,
	width: Int = 228,
	/** What OK does, said on the opened card; without it the card shows its note. */
	hint: String? = null,
) {
	val palette = LocalPalette.current
	val art = LocalCardArt.current
	val focusedBounds = remember { CardBounds() }
	Pressable(
		{
			bounds?.press(focusedBounds.last)
			onClick()
		},
		spoken(card), modifier,
		onLongClick = onLongClick?.let {
			{
				bounds?.last = focusedBounds.last
				it()
			}
		},
		memory = memory, key = key, frame = false,
	) { focused ->
		Rest(card, focused)
		val height = width * 3 / 2
		val shape = Modifier
			.onGloballyPositioned { focusedBounds.last = it.boundsInRoot() }
			.focusFrame(focused, palette.t1, 14.dp)
			.clip(RoundedCornerShape(14.dp))
		if (focused && wideOnFocus) {
			Row(shape.size(820.dp, height.dp).background(palette.s1)) {
				Art(art.backdrop(card, 640), Modifier.width(380.dp).fillMaxHeight(), grey = card.unavailable)
				Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 28.dp)) {
					Label(card.name, size = 48.sp, serif = true, weight = FontWeight.Medium, lines = 2)
					Spacer(Modifier.height(8.dp))
					Label(
						listOfNotNull(
							if (card.isSeries) say("סדרה", "Series") else say("סרט", "Movie"),
							card.year?.toString(),
							card.line?.takeIf { card.days != null },
							say("מדובב לעברית", "Dubbed in Hebrew").takeIf { card.dubbed },
						).joinToString(" · "),
						color = palette.t2, lines = 1,
					)
					(card.note ?: card.line.takeIf { card.days == null } ?: card.overview?.ifEmpty { null } ?: card.question)?.let {
						// as many lines as leave room for the last one
						Label(it, Modifier.weight(1f).padding(top = 20.dp, bottom = 8.dp), size = 32.sp, serif = card.note != null, lines = 3)
					} ?: Spacer(Modifier.weight(1f))
					val last = hint
						?: TRANSLATING.takeIf { card.label != null }
						?: say("המומלצים שלנו", "Our pick").takeIf { card.note != null }
					last?.let { Label(it, size = 26.sp, color = palette.accent, weight = FontWeight.SemiBold) }
				}
			}
		} else {
			Box(shape.size(width.dp, height.dp)) {
				Art(art.poster(card), Modifier.fillMaxSize(), grey = card.unavailable)
				// without a picture the name is all there is
				if (card.image.primary == null && card.poster == null) {
					Box(
						Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to palette.bg.copy(alpha = .8f)))
							.border(2.dp, palette.t3.copy(alpha = .5f), RoundedCornerShape(14.dp)),
					)
					Glyph(Glyphs.FILM, palette.t2, Modifier.align(Alignment.TopStart).padding(20.dp), size = 40.dp)
					Label(
						card.name, Modifier.align(Alignment.BottomStart).padding(20.dp),
						size = 32.sp, serif = true, weight = FontWeight.Medium, lines = 5,
					)
				}
				card.badge()?.let { Badge(it, Modifier.align(Alignment.TopStart)) }
			}
		}
	}
}

/** A dark label in the corner of a picture (mockups 68, 69, 74). */
@Composable
fun Badge(text: String, modifier: Modifier = Modifier) {
	val palette = LocalPalette.current
	Box(
		modifier.padding(12.dp).clip(RoundedCornerShape(8.dp)).background(palette.bg.copy(alpha = .86f))
			.padding(horizontal = 16.dp, vertical = 6.dp),
	) { Label(text, size = 26.sp, weight = FontWeight.SemiBold, lines = 1) }
}

/** A row's title and its cards, starting where the language starts. The focused card moves to the start of the row. */
@Composable
fun CardRow(
	title: String?,
	cards: List<Card>,
	rowId: String,
	memory: ScreenMemory,
	modifier: Modifier = Modifier,
	card: @Composable (Card, String) -> Unit,
) {
	val state = memory.list(rowId)
	val names = remember(cards) {
		val seen = HashMap<String, Int>()
		cards.map { card ->
			val name = card.id ?: card.key
			"$name#${seen.merge(name, 1, Int::plus)}"
		}
	}
	var index by remember { mutableIntStateOf(-1) }
	val still = LocalComfort.current.lessMotion
	LaunchedEffect(index) {
		if (index >= 0) if (still) state.scrollToItem(index) else state.animateScrollToItem(index)
	}
	// a new title that comes first pushes the row aside: until somebody has been in it, the row shows its start
	val first = names.firstOrNull()
	var shown by remember { mutableStateOf(first) }
	LaunchedEffect(first) {
		if (shown != first && index < 0) state.scrollToItem(0)
		shown = first
	}
	Column(modifier.fillMaxWidth()) {
		if (title != null) {
			Label(
				title, Modifier.padding(horizontal = 96.dp).fillMaxWidth(), size = 34.sp,
				weight = FontWeight.SemiBold, lines = 1, lineHeight = 1.2f,
			)
			Spacer(Modifier.height(12.dp))
		}
		CompositionLocalProvider(LocalBringIntoViewSpec provides NoAutoScroll) {
			LazyRow(
				state = state,
				contentPadding = PaddingValues(horizontal = 96.dp, vertical = 12.dp),
				horizontalArrangement = Arrangement.spacedBy(28.dp),
				modifier = Modifier.fillMaxWidth(),
			) {
				// by title, not by place: a card that a later answer moves keeps its focus
				itemsIndexed(cards, key = { i, _ -> names[i] }) { i, item ->
					val key = cardKey(rowId, item)
					if (memory.focused == key && index != i) index = i
					card(item, key)
				}
			}
		}
	}
}
