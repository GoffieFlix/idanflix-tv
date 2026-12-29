@file:OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)

package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jellyfin.androidtv.idanflix.data.say

/**
 * What a screen remembers while the app runs: the focused item and the scroll places. Coming back returns to the same
 * card, and a reload never loses focus (spec 15.1).
 */
class ScreenMemory {
	val movement = Movement()
	var focused by mutableStateOf<String?>(null)

	/** Which band of a banded screen has the focus: 0 the top bar, 1 the header, then the rows. */
	var band by mutableIntStateOf(1)

	/** [again] raises it to put the focus back, e.g. after a menu closed. */
	var restore by mutableIntStateOf(0)
		private set

	/**
	 * The item a screen asked for. When a focused view leaves (a menu closes), Android hands the focus to the first
	 * item of the screen for a moment; this keeps the request alive until the asked item has really taken it.
	 */
	var wanted by mutableStateOf<String?>(null)
		internal set

	/** Moves the focus to [key], also when that item only appears later. */
	fun focus(key: String?) {
		focused = key
		wanted = key
		restore++
	}

	fun again() = focus(focused)

	/** The items on screen, by their key. */
	internal val here = HashMap<String, FocusRequester>()

	/**
	 * Gives the focus to [key] at once, for a row that is just being entered. False when it is not on screen. Only asking
	 * for it with [focus] lets the search for the next item go on, past the row, up to the tabs.
	 */
	fun take(key: String): Boolean = here[key]?.requestFocus() == true

	/** A key is about to be used: what was asked for has the focus now, and is not asked for again after the key. */
	fun arrived() {
		val key = wanted ?: return
		if (take(key)) wanted = null
	}

	private var starting = false

	/**
	 * The page is to start where it does when it is new. Android marks the first item of a page that comes back, the
	 * name button, and without this it would count as chosen.
	 */
	fun begin() {
		focus(null)
		starting = true
	}

	private fun started(at: String?): Boolean {
		if (!starting || at == null) return false
		starting = false
		focus(at)
		return true
	}

	/** Row and place in it of the last focused card, so a reload that dropped it lands beside it. */
	var place: Pair<Int, Int> = 0 to 0

	/** The last focused item of each band, by the band's name. */
	val inBand = HashMap<String, String>()

	/** How high each row was when it was last on screen, by its name. */
	val heights = HashMap<String, Int>()

	private val lists = HashMap<String, LazyListState>()
	val scroll = ScrollState(0)
	fun list(key: String) = lists.getOrPut(key) { LazyListState() }

	/** Keeps the focus when it is still there, else moves it to [fallback]. */
	fun settle(keys: Collection<String>, fallback: String?) {
		if (started(fallback)) return
		if (focused !in keys) focused = fallback
		// what was just asked for is still on its way: without it, closing a menu leaves the frame on the first item
		if (wanted !in keys) wanted = null
	}

	/** An open window (menu, dialog, quick switch) holds the focus; the screen under it must not take it. */
	val inWindow get() = focused?.let { key -> WINDOW_KEYS.any(key::startsWith) } == true

	/**
	 * Focus for a screen of rows: stay, else the same place in [rows], else [start]. Returns false while a window
	 * is open.
	 */
	fun settleRows(others: Collection<String>, rows: List<List<String>>, start: String?): Boolean {
		if (inWindow) return false
		if (started(start)) return true
		val now = focused
		rows.forEachIndexed { row, keys ->
			val at = keys.indexOf(now)
			if (at >= 0) {
				place = row to at
				return true
			}
		}
		if (now != null && now in others) return true
		wanted = null
		focused = when {
			now == null -> start
			rows.isEmpty() -> start
			else -> rows[place.first.coerceAtMost(rows.lastIndex)].let { it.getOrNull(place.second.coerceAtMost(it.lastIndex)) }
				?: start
		}
		return true
	}
}

/**
 * Resting on a tab, a part or a genre opens it, without OK. [reach] says what the focused key opens, or
 * null when it opens nothing or is open already. Going past it on the way to another one opens nothing, and so does
 * coming back to it from a menu or a message.
 */
@Composable
fun Follow(memory: ScreenMemory, reach: (key: String) -> (() -> Unit)?) {
	val now by rememberUpdatedState(reach)
	val rested = remember { arrayOfNulls<String>(1) }
	val at = memory.focused
	LaunchedEffect(at) {
		if (at == null || memory.inWindow || at == rested[0]) return@LaunchedEffect
		delay(REST_MILLIS)
		// an arrow in this very frame: the focus is past it already
		if (memory.focused != at) return@LaunchedEffect
		rested[0] = at
		now(at)?.invoke()
	}
}

private const val REST_MILLIS = 300L

/** The opening video lies over the screen: the focus, and the keyboard with it, wait until it is gone. */
val LocalCovered = compositionLocalOf { false }

@Composable
fun Modifier.remembered(memory: ScreenMemory, key: String): Modifier {
	val requester = remember { FocusRequester() }
	DisposableEffect(memory, key) {
		memory.here[key] = requester
		onDispose { if (memory.here[key] === requester) memory.here.remove(key) }
	}
	var has by remember { mutableStateOf(false) }
	val target = (memory.wanted ?: memory.focused) == key
	val covered = LocalCovered.current
	LaunchedEffect(target, memory.restore, covered) {
		if (!target || covered) return@LaunchedEffect
		// a slow TV may not have laid the item out yet; a request then is lost, and the next key starts from anywhere
		var tries = 0
		while (!has && tries++ < FOCUS_TRIES) {
			withFrameNanos { }
			// a key has moved on meanwhile: asking again would undo that press
			if ((memory.wanted ?: memory.focused) != key) break
			requester.requestFocus()
		}
		if (memory.wanted == key) memory.wanted = null
	}
	return focusRequester(requester).onFocusChanged {
		has = it.isFocused
		if (it.isFocused) memory.focused = key
	}
}

/**
 * When the player or a menu of Android goes away, the focus comes back into the page from outside, at a moment of its
 * own: also after the page already put it where it was. It always goes to the first item, the name button.
 */
fun Modifier.entersWhereItWas(memory: () -> ScreenMemory): Modifier = focusProperties {
	onEnter = { memory().run { (wanted ?: focused)?.let(::take) } }
}.focusGroup()

private const val FOCUS_TRIES = 30
private val WINDOW_KEYS = listOf("menu/", "report/", "undo", "message", "dialog/", WHO_MENU)

/** The 5 px frame, 6 px out, of the mockups. */
fun Modifier.focusFrame(focused: Boolean, color: Color, radius: Dp): Modifier = drawWithContent {
	drawContent()
	if (focused) {
		val width = 5.dp.toPx()
		val out = 6.dp.toPx() + width / 2
		drawRoundRect(
			color = color,
			topLeft = Offset(-out, -out),
			size = Size(size.width + out * 2, size.height + out * 2),
			cornerRadius = CornerRadius(radius.toPx() + out),
			style = Stroke(width),
		)
	}
}

private val OK_KEYS = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar)

/** Anything that can be chosen with OK. Holding OK (or the menu key) opens [onLongClick]. */
@Composable
fun Pressable(
	onClick: () -> Unit,
	description: String,
	modifier: Modifier = Modifier,
	onLongClick: (() -> Unit)? = null,
	memory: ScreenMemory? = null,
	key: String = description,
	radius: Dp = 12.dp,
	frame: Boolean = true,
	content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
	val source = remember { MutableInteractionSource() }
	// from the focus itself: the source only sends news, and what came before its listener (a screen with one button) was lost
	var focused by remember { mutableStateOf(false) }
	val color = LocalPalette.current.t1
	// a held OK keeps sending presses: after its menu opened they would choose the menu's first line
	var pressed by remember { mutableStateOf(false) }
	Box(
		modifier = modifier
			.then(if (memory != null) Modifier.remembered(memory, key) else Modifier)
			.onFocusChanged {
				focused = it.isFocused
				if (!it.isFocused) pressed = false
			}
			.onPreviewKeyEvent {
				if (it.key !in OK_KEYS) return@onPreviewKeyEvent false
				val mine = pressed
				if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) {
					pressed = true
					return@onPreviewKeyEvent false
				}
				if (it.type == KeyEventType.KeyUp) pressed = false
				!mine
			}
			.onKeyEvent {
				val menu = onLongClick != null && it.key == Key.Menu && it.type == KeyEventType.KeyUp
				if (menu) onLongClick.invoke()
				menu
			}
			.combinedClickable(
				interactionSource = source,
				indication = null,
				role = Role.Button,
				onClick = onClick,
				onLongClick = onLongClick,
			)
			.semantics(mergeDescendants = true) { contentDescription = description }
			.focusFrame(focused && frame, color, radius),
	) {
		content(focused)
	}
}

@Composable
fun Glyph(path: String, color: Color, modifier: Modifier = Modifier, size: Dp = 32.dp, filled: Boolean = false) {
	val shape = remember(path) { PathParser().parsePathString(path).toPath() }
	Canvas(modifier.size(size)) {
		scale(this.size.width / 24f, pivot = Offset.Zero) {
			drawPath(
				path = shape,
				color = color,
				style = if (filled) Fill else Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
			)
		}
	}
}

/** The icons of the mockups (24 x 24). */
object Glyphs {
	const val PLAY = "M6 4l14 8-14 8z"
	const val PLUS = "M12 5v14M5 12h14"
	const val PENCIL = "M4 20l1-4L16 5l3 3L8 19zM14 7l3 3"
	const val FILM = "M5 5h14a2 2 0 012 2v10a2 2 0 01-2 2H5a2 2 0 01-2-2V7a2 2 0 012-2zM10 9l5 3-5 3z"
	const val SUBTITLES = "M5 5h14a2 2 0 012 2v10a2 2 0 01-2 2H5a2 2 0 01-2-2V7a2 2 0 012-2zM7 14h4M14 14h3"
	const val CHECK = "M5 13l5 5 9-11"
	const val LIKE = "M7 11v10H3V11zM7 11l4-8c2 0 3 1 3 3v4h6l-2 11H7"
	const val DISLIKE = "M7 13V3H3v10zM7 13l4 8c2 0 3-1 3-3v-4h6L18 3H7"
	const val FLAG = "M5 22V3h13l-3 5 3 5H5"
	const val SETTINGS = "M4 7h10M18 7h2M4 17h2M10 17h10M18 7a2 2 0 11-4 0a2 2 0 114 0M10 17a2 2 0 11-4 0a2 2 0 114 0"
	const val INFO = "M21 12a9 9 0 11-18 0a9 9 0 1118 0M12 11v5M12 8v.01"
	const val MESSAGE = "M4 5h16v11H9l-5 4z"
	const val MORE = "M5 12v.01M12 12v.01M19 12v.01"
	const val POWER = "M12 3v9M6.6 6.6a8 8 0 1010.8 0"
	const val CLOCK = "M21 12a9 9 0 11-18 0a9 9 0 1118 0M12 7v5l3 2"
	const val PEOPLE = "M9 11a4 4 0 100-8a4 4 0 000 8M2 21a7 7 0 0114 0M16 3.5a4 4 0 010 7.5M18 14a7 7 0 014 7"
}

/** A button of the mockups: 76 high, filled light when it is the main one or focused. */
@Composable
fun ActionButton(
	text: String,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	glyph: String? = null,
	filledGlyph: Boolean = false,
	primary: Boolean = false,
	memory: ScreenMemory? = null,
	key: String = text,
	description: String = text,
	/** As wide as it is given, with the words in the middle. */
	wide: Boolean = false,
) {
	Pressable(onClick, description, modifier, memory = memory, key = key) { focused ->
		ButtonFace(text, primary || focused, glyph = glyph, filledGlyph = filledGlyph, wide = wide)
	}
}

/** The pencil beside a person's name: their picture, their name, signing out. */
@Composable
fun EditPencil(name: String, memory: ScreenMemory, key: String, onClick: () -> Unit, size: Dp = 56.dp) {
	val palette = LocalPalette.current
	Pressable(onClick, say("לערוך את $name", "Edit $name"), memory = memory, key = key, frame = false) { focused ->
		Box(
			Modifier.size(size).clip(CircleShape).background(if (focused) palette.t1 else palette.s2),
			contentAlignment = Alignment.Center,
		) { Glyph(Glyphs.PENCIL, if (focused) palette.onLight else palette.t1, size = 28.dp) }
	}
}

/** What a button looks like. The player's skip offer wears it too, without taking the focus. */
@Composable
fun ButtonFace(
	text: String,
	light: Boolean,
	modifier: Modifier = Modifier,
	glyph: String? = null,
	filledGlyph: Boolean = false,
	wide: Boolean = false,
) {
	val palette = LocalPalette.current
	val ink = if (light) palette.onLight else palette.t1
	Row(
		modifier = modifier
			.then(if (wide) Modifier.fillMaxWidth() else Modifier)
			.height(76.dp)
			.clip(RoundedCornerShape(12.dp))
			.background(if (light) palette.t1 else palette.s2.copy(alpha = .88f))
			.padding(horizontal = if (text.isEmpty()) 22.dp else 36.dp),
		horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
		verticalAlignment = Alignment.CenterVertically,
	) {
		glyph?.let { Glyph(it, ink, filled = filledGlyph) }
		if (text.isNotEmpty()) Label(text, size = 30.sp, color = ink, weight = FontWeight.SemiBold, lines = 1)
	}
}

/**
 * One horizontal band of a screen. Up and down are answered by [onVertical] (true: up); left and right never leave it.
 */
fun Modifier.band(onVertical: (up: Boolean) -> Unit, onFocused: () -> Unit): Modifier = this
	.onFocusChanged { if (it.hasFocus) onFocused() }
	.onPreviewKeyEvent {
		val up = it.key == Key.DirectionUp
		if (!up && it.key != Key.DirectionDown) return@onPreviewKeyEvent false
		if (it.type == KeyEventType.KeyDown) onVertical(up)
		true
	}
	.focusProperties {
		onExit = {
			if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) {
				cancelFocusChange()
			}
		}
	}
	.focusGroup()

/** A window over a screen: the focus cannot leave it until it closes. */
fun Modifier.trapFocus(): Modifier = focusProperties { onExit = { cancelFocusChange() } }.focusGroup()

/** A line of a menu, a dialog or the settings. */
@Composable
fun OptionRow(
	text: String,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	glyph: String? = null,
	detail: String? = null,
	plain: Boolean = false,
	memory: ScreenMemory? = null,
	key: String = text,
	/** A word after [detail] that is never cut: the detail gives way to it and to the name. */
	mark: String? = null,
	trailing: (@Composable () -> Unit)? = null,
) {
	val palette = LocalPalette.current
	Pressable(
		onClick = onClick,
		description = listOfNotNull(text, detail, mark).joinToString(", "),
		modifier = modifier,
		memory = memory,
		key = key,
		frame = false,
	) { focused ->
		val ink = if (focused) palette.onLight else palette.t1
		val soft = if (focused) palette.onLightSoft else palette.t2
		val name = @Composable { at: Modifier ->
			Label(
				text, at, size = 30.sp, color = ink, lines = 1,
				weight = if (plain && !focused) FontWeight.Medium else FontWeight.SemiBold,
			)
		}
		Row(
			modifier = Modifier
				.height(if (plain) 72.dp else 80.dp)
				.clip(RoundedCornerShape(12.dp))
				.background(if (focused) palette.t1 else if (plain) Color.Transparent else palette.s2)
				.padding(horizontal = 28.dp),
			horizontalArrangement = Arrangement.spacedBy(20.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			glyph?.let { Glyph(it, ink, filled = it == Glyphs.PLAY) }
			if (mark == null) {
				name(Modifier.weight(1f))
				detail?.let { Label(it, size = 26.sp, color = soft, lines = 1, align = lineEnd()) }
			} else {
				// the mark is measured first, then the name; the technical words get what is left
				Row(
					Modifier.weight(1f),
					horizontalArrangement = Arrangement.spacedBy(20.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					name(Modifier)
					detail?.let { Label(it, Modifier.weight(1f), size = 26.sp, color = soft, lines = 1, align = lineEnd()) }
				}
				Label(mark, size = 26.sp, color = soft, lines = 1)
			}
			trailing?.invoke()
		}
	}
}
