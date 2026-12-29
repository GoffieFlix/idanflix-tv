package org.jellyfin.androidtv.idanflix.ui

import androidx.compose.runtime.SideEffect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jellyfin.androidtv.idanflix.data.Look
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.idanflix.data.Language

/** What can be done with a card. The suspending ones answer whether it worked. */
class CardActions(
	val play: (Card) -> Unit = {},
	val open: (Card) -> Unit = {},
	/** What was done already, so the menu offers the opposite. */
	val look: suspend (Card) -> Look = { Look() },
	val watched: suspend (Card, Boolean) -> Boolean = { _, _ -> true },
	val like: suspend (Card, Boolean?) -> Boolean = { _, _ -> true },
	/** Returns what to tell the person. */
	val report: suspend (Card, String) -> String = { _, _ -> "" },
	/** Returns what to tell the person, or null when it failed. */
	val hide: suspend (Card, Boolean) -> String? = { _, _ -> "" },
	/** "Not for me" on a title that is not here. */
	/** Something was changed on the server: read the screen again. */
	val changed: () -> Unit = {},
	/** The people of a shared profile. */
	val members: List<Pair<Int, String>> = emptyList(),
	/** One of them did not see what was watched together. */
	val notSeen: suspend (Card, Int) -> Boolean = { _, _ -> true },
	val list: suspend (Card, Boolean) -> Boolean = { _, _ -> true },
)

/** Spec 6: the film reasons, in the server's names. Subtitle faults are reported from the player. */
val ReportReasons get() = listOf(
	"no_start" to say("לא מתחיל להתנגן", "Doesn't start playing"),
	"freezes" to say("נתקע או נטען שוב ושוב", "Freezes or keeps loading"),
	"freezes_after_skip" to say("נתקע אחרי שמדלגים קדימה", "Freezes after skipping ahead"),
	"sound" to say("אין קול, או שהקול לא תואם לתמונה", "No sound, or sound out of sync"),
	"picture" to say("מסך שחור או צבעים מוזרים", "Black screen or strange colors"),
	"wrong_title" to say("זה לא הסרט או הפרק הנכון", "Wrong movie or episode"),
	"other" to say("משהו אחר", "Something else"),
)

/** The windows that can be open over a screen of cards: menu, report list, message, undo. */
class CardMenuState {
	var menu by mutableStateOf<Target?>(null)
	var reporting by mutableStateOf<Target?>(null)
	var message by mutableStateOf<String?>(null)
	/** Something that went through, said at the top (mockup 54). */
	var notice by mutableStateOf<String?>(null)
	var undo by mutableStateOf<Undo?>(null)

	/** "The whole series?", with what would be marked. */
	var whole by mutableStateOf<Pair<Target, Boolean>?>(null)

	/** "Who did not see it?" */
	var asleep by mutableStateOf<Target?>(null)

	/** What was chosen and is on its way. */
	internal var running by mutableIntStateOf(0)
	internal val order = Mutex()

	/** Where the focus goes when the undo leaves. */
	internal var after: String? = null

	/** Cards taken out of "continue watching" that the next answer may still hold. */
	var hidden by mutableStateOf(emptySet<String>())

	val bounds = CardBounds()

	/** Something just done, said at the bottom with "ביטול". */
	class Undo(val said: String, val undo: suspend () -> Unit)

	/** [from] is the focus key to return to; [next] the key to use when this card goes away. */
	class Target(
		val card: Card, val row: String, val from: String, val next: String? = null, val picture: String? = null,
	)

	fun open(card: Card, row: String, from: String, next: String? = null, picture: String? = null) {
		menu = Target(card, row, from, next, picture)
	}
}

private const val CONTINUE_ROW = "continue"

/** The menu opened from the title's own page (spec 13), and there for a title that was started. */
const val TITLE_ROW = "title"
const val TITLE_STARTED_ROW = "title-started"

/** The rows of episodes on the page of a series. */
const val SEASON_ROW = "season"
private val FAILED get() = say("לא הצלחנו. נסו שוב מאוחר יותר", "That didn't work. Try again later")
private const val BUSY_MILLIS = 400L
private const val UNDO_MILLIS = 10_000L
private const val MESSAGE_MILLIS = 6_000L

@Composable
fun BoxScope.CardMenu(state: CardMenuState, memory: ScreenMemory, actions: CardActions) {
	val scope = rememberCoroutineScope()
	val back = { key: String ->
		memory.focus(key)
	}
	// one after the other, and the person sees that something is on its way
	val act = { work: suspend () -> Unit ->
		state.running++
		scope.launch {
			try {
				state.order.withLock { work() }
			} finally {
				state.running--
			}
		}
		Unit
	}
	val mark = { target: CardMenuState.Target, on: Boolean ->
		act {
			val card = target.card
			val seen = if (on) say("סומן שראיתם", "Marked as watched") else say("סומן שלא ראיתם", "Marked as unwatched")
			when {
				!actions.watched(card, on) -> state.message = FAILED
				// the undo would also take away episodes that were watched before
				card.isSeries -> state.message = seen
				else -> state.undo = CardMenuState.Undo(seen) {
					if (!actions.watched(card, !on)) state.message = FAILED
				}
			}
			actions.changed()
		}
	}

	state.menu?.let { target ->
		val card = target.card
		val close = {
			state.menu = null
			back(target.from)
		}
		BackHandler(onBack = close)
		LaunchedEffect(target) { memory.focus("menu/play") }
		LiftedMenu(state.bounds, card, target.picture) {
			if (card.id != null) {
				var look by remember(target) { mutableStateOf(Look()) }
				LaunchedEffect(target) { look = actions.look(card) }
				val episode = target.row.startsWith(SEASON_ROW)
				val started = (card.progress ?: 0f) in 0.001f..0.999f || look.place
				OptionRow(
					if (started) say("להמשיך לצפות", "Continue watching") else say("להתחיל לצפות", "Start watching"),
					{ close(); actions.play(card) },
					glyph = Glyphs.PLAY, plain = true, memory = memory, key = "menu/play",
				)
				// a film or one episode; a series has no one beginning to go back to
				if (!card.isSeries && started) OptionRow(
					say("להתחיל מההתחלה", "Start from the beginning"), { close(); actions.play(card.copy(start = 0)) },
					plain = true, memory = memory, key = "menu/start",
				)
				// an episode on its series' own page is there already
				val here = target.row == TITLE_ROW || target.row == TITLE_STARTED_ROW
				if (!episode && !here) OptionRow(
					if (card.isSeries || card.isEpisode) say("לדף הסדרה", "Series page") else say("לדף הסרט", "Movie page"),
					{ close(); actions.open(card) },
					plain = true, memory = memory, key = "menu/open",
				)
				val on = look.watched != true
				OptionRow(
					when {
						card.isEpisode ->
							if (on) say("לסמן שראיתי את הפרק", "Mark episode as watched")
							else say("לסמן שלא ראיתי את הפרק", "Mark episode as unwatched")
						card.isSeries ->
							if (on) say("לסמן שראיתי את כל הסדרה", "Mark whole series as watched")
							else say("לסמן שלא ראיתי את כל הסדרה", "Mark whole series as unwatched")
						else -> if (on) say("לסמן שראיתי", "Mark as watched") else say("לסמן שלא ראיתי", "Mark as unwatched")
					},
					{
						if (card.isSeries) {
							state.menu = null
							state.whole = target to on
						} else {
							close()
							mark(target, on)
						}
					},
					plain = true, memory = memory, key = "menu/watched",
				)
				if (!on && !card.isSeries && actions.members.isNotEmpty()) OptionRow(
					say("מישהו מאיתנו לא ראה", "One of us didn't see it"),
					{
						state.menu = null
						state.asleep = target
						memory.focus("dialog/0")
					},
					plain = true, memory = memory, key = "menu/asleep",
				)
				if (!episode) look.saved?.let { saved ->
					OptionRow(
						when {
							saved -> say("להסיר מהרשימה", "Remove from the list")
							actions.members.isNotEmpty() -> say("לרשימה שלנו", "Add to our list")
							else -> say("לרשימה שלי", "Add to my list")
						},
						{
							close()
							act {
								if (actions.list(card, !saved)) actions.changed() else state.message = FAILED
							}
						},
						glyph = if (saved) Glyphs.CHECK else Glyphs.PLUS, plain = true, memory = memory, key = "menu/list",
					)
				}
				if (!episode) for (likes in listOf(true, false)) {
					val now = look.liked == likes
					val words = if (likes) say("אהבתי", "I liked it") else say("לא בשבילי", "Not for me")
					OptionRow(
						if (now) say("לבטל \"$words\"", "Undo \"$words\"") else words,
						{
							close()
							act {
								val done = actions.like(card, likes.takeUnless { now })
								state.message = when {
									!done -> FAILED
									now -> say("בוטל", "Undone")
									likes -> say("נשמר. נציע לכם עוד כאלה", "Saved. We'll suggest more like this")
									else -> say("נשמר. נציע פחות כאלה", "Saved. We'll suggest fewer like this")
								}
							}
						},
						glyph = if (likes) Glyphs.LIKE else Glyphs.DISLIKE, plain = true, memory = memory,
						key = if (likes) "menu/like" else "menu/dislike",
					)
				}
				OptionRow(
					say("דיווח על בעיה", "Report a problem"),
					{
						state.menu = null
						state.reporting = target
					},
					glyph = Glyphs.FLAG, plain = true, memory = memory, key = "menu/report",
				)
				if (target.row == CONTINUE_ROW || target.row == TITLE_STARTED_ROW) {
					Spacer(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(LocalPalette.current.t1.copy(alpha = .1f)))
					OptionRow(
						if (card.isSeries || card.isEpisode) say("להפסיק לעקוב אחרי הסדרה", "Stop following the series")
						else say("להסיר מהמשך צפייה", "Remove from Continue watching"),
						{
							close()
							act {
								val key = card.titleId ?: card.key
								val said = actions.hide(card, true)
								if (said == null) state.message = say(
									"אי אפשר להסיר כרגע. נסו שוב מאוחר יותר", "Can't remove it right now. Try again later",
								)
								else {
									state.hidden = state.hidden + key
									if (memory.focused == target.from) target.next?.let(back)
									state.undo = CardMenuState.Undo(said) {
										if (actions.hide(card, false) != null) state.hidden = state.hidden - key
										else state.message = FAILED
									}
								}
							}
						},
						plain = true, memory = memory, key = "menu/hide",
					)
				}
			}
		}
	}

	state.whole?.let { (target, on) ->
		val close = {
			state.whole = null
			back(target.from)
		}
		ChoiceDialog(
			target.card.name,
			listOf(
				(if (on) say("כן, ראיתי הכול", "Yes, I watched it all") else say("כן, לסמן שלא ראיתי", "Yes, mark as unwatched")) to {
					close()
					mark(target, on)
				},
				say("לא", "No") to close,
			),
			memory, close,
			text = if (on) say(
				"כל הפרקים יסומנו כאילו ראית אותם.", "All episodes will be marked as watched.",
			) else say(
				"הסימון יימחק מכל הפרקים, גם מאלה שראית.",
				"The mark will be removed from all episodes, including ones you watched.",
			),
		)
	}

	state.asleep?.let { target ->
		val close = {
			state.asleep = null
			back(target.from)
		}
		ChoiceDialog(
			say("מי לא ראה את זה?", "Who didn't see it?"),
			actions.members.map { (id, name) ->
				name to {
					close()
					act {
						state.message = if (actions.notSeen(target.card, id)) say(
							"הסימון הוסר אצל $name", "Mark removed for $name",
						) else FAILED
						actions.changed()
					}
				}
			},
			memory, close,
			text = say(
				"הסימון יוסר רק מהפרופיל האישי של מי שתבחרו.",
				"The mark is removed only from the personal profile of whoever you choose.",
			),
		)
	}

	state.reporting?.let { target ->
		val close = {
			state.reporting = null
			back(target.from)
		}
		LaunchedEffect(target) { memory.focus("report/${ReportReasons.first().first}") }
		Dialog(say("מה לא עובד?", "What's not working?"), close, text = target.card.name) {
			Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
				ReportReasons.forEach { (reason, words) ->
					OptionRow(
						words,
						{
							close()
							scope.launch { state.message = actions.report(target.card, reason) }
						},
						plain = true, memory = memory, key = "report/$reason",
					)
				}
			}
		}
	}

	state.undo?.let { done ->
		// one undo can take the place of another: the focus still goes back to the screen
		val after = remember(done) {
			(memory.wanted ?: memory.focused).let { if (it == "undo") state.after else it }.also { state.after = it }
		}
		var going by remember(done) { mutableStateOf(false) }
		val close = {
			// Back can close it while the answer is on its way
			if (state.undo === done) {
				state.undo = null
				after?.let(back)
				actions.changed()
			}
		}
		LaunchedEffect(done) {
			memory.focus("undo")
			delay(UNDO_MILLIS)
			if (!going) close()
		}
		// the page closed: on the way back its time is over
		DisposableEffect(done) {
			onDispose {
				if (state.undo === done) {
					state.undo = null
					after?.let(back)
				}
			}
		}
		BackHandler(onBack = { close() })
		Bar(done.said) {
			ActionButton(
				say("ביטול", "Undo"),
				{
					if (!going) {
						going = true
						scope.launch {
							done.undo()
							close()
						}
					}
				},
				memory = memory, key = "undo",
			)
		}
	}

	Notice(state)
	Message(state, memory)
	if (state.running > 0 && state.message == null && state.undo == null) Busy()
}

/** Only what takes a while is said to be on its way. */
@Composable
private fun BoxScope.Busy() {
	var late by remember { mutableStateOf(false) }
	LaunchedEffect(Unit) {
		delay(BUSY_MILLIS)
		late = true
	}
	if (late) Bar(say("מעדכנים", "Updating"))
}

@Composable
private fun BoxScope.Notice(state: CardMenuState) {
	val text = state.notice ?: return
	// this person asked for messages to stay: then it is one that stays
	if (LocalComfort.current.messagesStay) {
		SideEffect {
			state.message = text
			state.notice = null
		}
		return
	}
	LaunchedEffect(text) {
		delay(MESSAGE_MILLIS)
		state.notice = null
	}
	Row(
		Modifier
			.align(Alignment.TopEnd)
			.padding(end = 96.dp, top = 56.dp)
			.clip(RoundedCornerShape(14.dp))
			.background(LocalPalette.current.panel)
			.padding(horizontal = 32.dp, vertical = 24.dp),
		horizontalArrangement = Arrangement.spacedBy(20.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Glyph(Glyphs.CHECK, LocalPalette.current.ready)
		Label(text, size = 30.sp, weight = FontWeight.SemiBold, lines = 2)
	}
}

/** A short line at the bottom. It leaves by itself unless this person asked for messages to stay. */
@Composable
private fun BoxScope.Message(state: CardMenuState, memory: ScreenMemory) {
	val text = state.message ?: return
	if (LocalComfort.current.messagesStay) {
		val before = remember(text) { memory.focused }
		val close = {
			state.message = null
			before?.let { memory.focus(it) }
		}
		LaunchedEffect(text) { memory.focus("message") }
		BackHandler(onBack = { close() })
		Bar(text) { ActionButton(say("סגור", "Close"), { close() }, memory = memory, key = "message") }
	} else {
		LaunchedEffect(text) {
			delay(MESSAGE_MILLIS)
			state.message = null
		}
		Bar(text)
	}
}

@Composable
private fun BoxScope.Bar(text: String, action: (@Composable () -> Unit)? = null) {
	Row(
		Modifier
			.align(Alignment.BottomCenter)
			.padding(bottom = 54.dp)
			.clip(RoundedCornerShape(18.dp))
			.background(LocalPalette.current.panel)
			.padding(horizontal = 36.dp, vertical = 20.dp),
		horizontalArrangement = Arrangement.spacedBy(36.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Label(text, size = 30.sp, lines = 2)
		action?.invoke()
	}
}

/** Mockup 12: the screen dims, the card stays lit and larger, the menu opens beside it. */
@Composable
private fun BoxScope.LiftedMenu(bounds: CardBounds, card: Card, picture: String?, content: @Composable () -> Unit) {
	val palette = LocalPalette.current
	val art = LocalCardArt.current
	Box(Modifier.fillMaxSize().background(palette.bg.copy(alpha = .72f)))
	val density = LocalDensity.current
	val (x, y) = with(density) { bounds.last.center.x.toDp().value to bounds.last.center.y.toDp().value }
	val cardLeft = (x - LIFT_WIDTH / 2).coerceIn(SIDE, SCREEN_WIDTH - SIDE - LIFT_WIDTH)
	val cardTop = (y - LIFT_HEIGHT / 2).coerceIn(TOP, SCREEN_HEIGHT - TOP - LIFT_HEIGHT)
	// on the side where reading goes on, else on the other one
	val onLeft = cardLeft - GAP - MENU_WIDTH
	val onRight = cardLeft + LIFT_WIDTH + GAP
	val menuLeft = if (Language.english) {
		if (onRight + MENU_WIDTH <= SCREEN_WIDTH - SIDE) onRight else onLeft
	} else if (onLeft >= SIDE) onLeft else onRight
	Box(
		Modifier
			.align(AbsoluteAlignment.TopLeft)
			.absoluteOffset(cardLeft.dp, cardTop.dp)
			.size(LIFT_WIDTH.dp, LIFT_HEIGHT.dp)
			.focusFrame(true, palette.t1, 14.dp)
			.clip(RoundedCornerShape(14.dp)),
	) {
		Art(picture ?: art.backdrop(card, 640) ?: art.poster(card), Modifier.fillMaxSize())
	}
	Column(
		Modifier
			.align(AbsoluteAlignment.TopLeft)
			// its bottom is the card's; beside a card high on the screen it goes lower, so its first lines stay visible
			.layout { measurable, constraints ->
				val menu = measurable.measure(constraints.copy(minHeight = 0))
				val top = ((cardTop + LIFT_HEIGHT).dp.roundToPx() - menu.height).coerceAtLeast(TOP.dp.roundToPx())
				layout(menu.width, menu.height) { menu.place(0, top) }
			}
			.absoluteOffset(menuLeft.dp)
			.width(MENU_WIDTH.dp)
			.clip(RoundedCornerShape(18.dp))
			.background(palette.panel)
			.padding(16.dp)
			.trapFocus(),
	) {
		Label(
			card.name, Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp),
			size = 38.sp, serif = true, weight = FontWeight.Medium, lines = 1,
		)
		content()
	}
}

private const val LIFT_WIDTH = 396f
private const val LIFT_HEIGHT = 224f
private const val MENU_WIDTH = 560f
private const val GAP = 42f
private const val SIDE = 96f
private const val TOP = 54f
private const val SCREEN_WIDTH = 1920f
private const val SCREEN_HEIGHT = 1080f
