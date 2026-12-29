package org.jellyfin.androidtv.idanflix.player

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import org.jellyfin.androidtv.idanflix.data.Language
import org.jellyfin.androidtv.idanflix.data.say

/** What the person can do with the film. The one real implementation drives upstream's player. */
@Suppress("TooManyFunctions")
interface Film {
	enum class Kind { SUBTITLE, AUDIO, QUALITY, SPEED, PICTURE }

	val position: Long
	val duration: Long
	val playing: Boolean
	/** It plays, or will as soon as it has loaded: what a pause and "go on" are about. */
	val going: Boolean get() = playing
	/** The subtitles are read and shown by the clock of the film itself. False: not known, so nothing is promised. */
	val onClock: Boolean
	val subtitles: Subtitles

	/** The person's own subtitle delay in milliseconds, negative is earlier. */
	var shift: Long
	val look: Look

	fun pause()
	fun resume()
	fun seek(to: Long)
	fun reloadSubtitles()
	fun savedShift(millis: Long)
	fun look(look: Look, save: Boolean)
	fun subtitleChoices(): List<Choice>
	fun audioChoices(): List<Choice>
	fun qualityChoices(): List<Choice>
	fun speedChoices(): List<Choice>
	fun pictureChoices(): List<Choice>
	fun choose(kind: Kind, id: String)
	fun stats(): List<Pair<String, String>>

	/** A subtitle is on the screen now. */
	fun subtitleShows(): Boolean = false
	fun report(reason: String?, subtitle: Boolean, at: Long)
	fun playOther(next: Boolean)
	fun autoOff()
}

data class Choice(val id: String, val name: String, val detail: String? = null, val chosen: Boolean = false)

/** What the showing subtitles allow (spec 5, subtitle types). */
enum class Subtitles {
	NONE,
	TEXT,
	/** Pictures: timing, size and place only. */
	IMAGE,
	/** Part of the picture: nothing. */
	BURNED,
}

/** Spec 5, subtitle look. [size] in percent, [height] in percent of the screen from the bottom. */
data class Look(
	val size: Int = 100,
	val height: Int = 8,
	val color: Int = 0,
	val background: Int = 0,
	val font: Int = 0,
	val easy: Boolean = false,
) {
	fun sized(up: Boolean) = copy(size = (size + if (up) 10 else -10).coerceIn(60, 200))
	fun raised(up: Boolean) = copy(height = (height + if (up) 2 else -2).coerceIn(0, 90))
}

enum class Mode { WATCHING, CONTROLS, SCRUB, SYNC, MOVE, SUBTITLES, LOOK, QUALITY, JUMP, SCENES, REPORT_SUBTITLES, REPORT_FILM }

private const val ADD_UP_MILLIS = 800L
private const val AUTO_PLAY_MILLIS = 6_000L
private const val HIDE_MILLIS = 6_000L
private const val CHECK_AFTER_MILLIS = 4_000L

/** The lines are read again in this time; long enough to see that something is being done. */
private const val READ_AGAIN_MILLIS = 1_800L
private const val BANNER_MILLIS = 3_000L
private const val SAID_MILLIS = 5_000L
private const val STEP = 10_000L
private const val FASTER_AFTER = 5
private const val FASTEST_AFTER = 15
private const val FASTER_STEP = 30_000L
private const val FASTEST_STEP = 60_000L
private const val SHIFT_STEP = 100L
private const val DIGITS = 6
private const val SECONDS = 60

private val LEFT = KeyEvent.KEYCODE_DPAD_LEFT
private val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT
private val OK = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
private val BACK = setOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B)
private val FORWARD = setOf(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R2)
private val REWIND = setOf(KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L2)

/**
 * Everything the player's own layer knows: what is open, what the keys do, and the waiting ones (6 seconds of search,
 * 4 seconds before the subtitle check). Time comes from [now] and [tick], so it is tested without a screen.
 *
 * The dark layer is drawn from [mode] alone, so it cannot stay behind (spec 5.1).
 */
@Suppress("TooManyFunctions")
class PlayerModel(private val film: Film, private val now: () -> Long) {
	var mode by mutableStateOf(Mode.WATCHING)
		private set
	var position by mutableLongStateOf(film.position)
		private set
	var duration by mutableLongStateOf(film.duration)
		private set
	var playing by mutableStateOf(film.playing)
		private set
	/** Where the search stands, and where the film was when it began. */
	var target by mutableLongStateOf(0L)
		private set
	var from by mutableLongStateOf(0L)
		private set
	/** Where the added up ±10 seconds lead, not loaded yet; null when none. */
	var pending by mutableStateOf<Long?>(null)
		private set
	var banner by mutableStateOf<String?>(null)
		private set
	/** The subtitles are being put on the clock right now. */
	var syncing by mutableStateOf(false)
		private set
	var shift by mutableLongStateOf(film.shift)
		private set
	var look by mutableStateOf(film.look)
		private set
	var statsOn by mutableStateOf(false)
	/** Raised when a list of choices changed, so an open panel reads it again. */
	var choices by mutableIntStateOf(0)
		private set
	private var digits by mutableStateOf("")
	var refusal by mutableStateOf<String?>(null)
		private set
	/** The moment a report is about. */
	var reportAt by mutableLongStateOf(0L)
		private set

	/** Which control has the remote, told by the screen: on the time bar left and right search. */
	var onBar = false

	val typed: String
		get() = digits.padStart(DIGITS, '0').chunked(2).joinToString(":")

	private var lastKey = now()
	private var lastTick = now()
	private var pendingSince = 0L
	private var bannerUntil = 0L
	private var played: Long? = null
	private var readAgain: Long? = null
	private var held = 0
	private var heldArrow = 0
	private var before: Any? = null
	private var resumeAfter = false

	fun say(text: String, millis: Long = SAID_MILLIS) {
		banner = text
		bannerUntil = now() + millis
	}

	/** While a film loads its length is unknown for a moment: the last one known counts, never a zero. */
	private fun within(to: Long): Long {
		if (film.duration > 0) duration = film.duration
		return if (duration > 0) to.coerceIn(0, duration) else to.coerceAtLeast(0)
	}

	/** Every jump comes through here, or is told to [jumped] by the player. A film in a pause stays in it. */
	fun jump(to: Long, stay: Boolean = !film.going) {
		pending = null
		val place = within(to)
		film.seek(place)
		if (stay) film.pause()
		position = place
		jumped()
	}

	/** A jump that did not come from [jump]: skipping the opening, a change of quality. */
	fun jumped() {
		played = 0
		readAgain = null
		syncing = false
	}

	fun tick() {
		val time = now()
		val passed = time - lastTick
		lastTick = time
		playing = film.going
		if (film.duration > 0) duration = film.duration
		if (mode != Mode.SCRUB && pending == null) position = film.position
		if (banner != null && time >= bannerUntil) banner = null
		pending?.let { if (time - pendingSince >= ADD_UP_MILLIS) jump(it) }
		if (mode == Mode.SCRUB && time - lastKey >= AUTO_PLAY_MILLIS) play()
		if (mode == Mode.CONTROLS && playing && time - lastKey >= HIDE_MILLIS) mode = Mode.WATCHING
		check(passed)
	}

	/** Spec 5.4: four seconds of playback without another jump, then the subtitles are put on the clock again. */
	private fun check(passed: Long) {
		readAgain?.let {
			if (now() - it < READ_AGAIN_MILLIS) return
			readAgain = null
			syncing = false
			if (film.onClock) say(say("כתוביות סונכרנו", "Subtitles synced"), BANNER_MILLIS)
		}
		val since = played ?: return
		if (!film.playing) return
		if (since + passed < CHECK_AFTER_MILLIS) {
			played = since + passed
			return
		}
		played = null
		if (film.subtitles == Subtitles.NONE || film.subtitles == Subtitles.BURNED) return
		// a converted film gets no "synced" in the end, so nothing is announced either
		syncing = film.onClock
		film.reloadSubtitles()
		readAgain = now()
	}

	fun open(next: Mode) {
		if (next == Mode.SYNC) {
			before = film.shift
			// the controls paused the film, and lines are only fitted to speech that is heard
			if (!film.going) film.resume()
			playing = true
		}
		if (next == Mode.MOVE) before = look
		if (next == Mode.JUMP) {
			digits = ""
			refusal = null
		}
		if (next == Mode.REPORT_FILM || next == Mode.REPORT_SUBTITLES) {
			reportAt = film.position
			pending?.let { jump(it) }
			resumeAfter = film.going
			film.pause()
		}
		lastKey = now()
		onBar = false
		mode = next
	}

	fun close() {
		val leaving = mode
		mode = when (leaving) {
			Mode.LOOK, Mode.MOVE -> if (leaving == Mode.MOVE) Mode.LOOK else Mode.SUBTITLES
			Mode.REPORT_SUBTITLES, Mode.SYNC -> Mode.SUBTITLES
			Mode.CONTROLS, Mode.SCRUB, Mode.WATCHING -> Mode.WATCHING
			else -> Mode.CONTROLS
		}
		if (leaving == Mode.REPORT_FILM || leaving == Mode.REPORT_SUBTITLES) goOn()
		lastKey = now()
	}

	private fun goOn() {
		if (resumeAfter) film.resume()
		resumeAfter = false
	}

	fun playPause() {
		if (film.going) film.pause() else film.resume()
		playing = film.going
		lastKey = now()
	}

	/** True: the key was ours. In the controls and the panels the arrows and OK belong to the screen's own focus. */
	fun key(code: Int, down: Boolean, repeat: Int): Boolean {
		if (down) lastKey = now()
		if (media(code, down, repeat)) return true
		return when (mode) {
			Mode.WATCHING -> watching(code, down, repeat)
			Mode.SCRUB -> scrub(code, down, repeat)
			Mode.SYNC -> sync(code, down)
			Mode.MOVE -> move(code, down)
			else -> window(code, down, repeat)
		}
	}

	private fun media(code: Int, down: Boolean, repeat: Int): Boolean {
		when (code) {
			KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (down && repeat == 0) if (mode == Mode.SCRUB) play() else playPause()
			KeyEvent.KEYCODE_MEDIA_PLAY -> if (down && !film.going) if (mode == Mode.SCRUB) play() else playPause()
			KeyEvent.KEYCODE_MEDIA_PAUSE -> if (down && film.going) playPause()
			in FORWARD -> if (down) if (mode == Mode.SCRUB) search(true, repeat) else skip(STEP)
			in REWIND -> if (down) if (mode == Mode.SCRUB) search(false, repeat) else skip(-STEP)
			else -> return false
		}
		return true
	}

	fun skip(by: Long) {
		val wanted = within((pending ?: film.position) + by)
		pending = wanted
		position = wanted
		pendingSince = now()
	}

	private fun watching(code: Int, down: Boolean, repeat: Int): Boolean {
		if (code == LEFT || code == RIGHT) {
			if (down) {
				heldArrow = code
				if (repeat > 0) {
					startSearch()
					search(code == RIGHT, repeat)
				}
			} else if (heldArrow == code) {
				heldArrow = 0
				skip(if (code == RIGHT) STEP else -STEP)
			}
			return true
		}
		val digit = code - KeyEvent.KEYCODE_0
		return when {
			code in OK -> {
				if (down && repeat == 0) {
					film.pause()
					playing = false
					open(Mode.CONTROLS)
				}
				true
			}
			code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_MENU -> {
				if (down) open(Mode.CONTROLS)
				true
			}
			digit in 0..9 -> {
				if (down) {
					open(Mode.JUMP)
					digit(digit)
				}
				true
			}
			else -> false
		}
	}

	private fun startSearch() {
		film.pause()
		playing = false
		from = film.position
		target = pending ?: from
		pending = null
		mode = Mode.SCRUB
	}

	private fun search(forward: Boolean, repeat: Int) {
		held = repeat
		val step = when {
			held >= FASTEST_AFTER -> FASTEST_STEP
			held >= FASTER_AFTER -> FASTER_STEP
			else -> STEP
		}
		target = within(target + if (forward) step else -step)
		position = target
	}

	/** OK, or six quiet seconds: from the chosen point. */
	fun play() {
		heldArrow = 0
		mode = Mode.WATCHING
		jump(target, stay = false)
		film.resume()
		playing = true
	}

	private fun scrub(code: Int, down: Boolean, repeat: Int): Boolean {
		when {
			code == LEFT || code == RIGHT -> {
				if (down) {
					heldArrow = code
					search(code == RIGHT, repeat)
				} else heldArrow = 0
			}
			code in OK -> if (down && repeat == 0) play()
			// back to where the film stopped: nothing was loaded
			code in BACK -> if (!down) {
				heldArrow = 0
				mode = Mode.WATCHING
				position = from
				film.resume()
				playing = true
			}
		}
		return true
	}

	private fun nudge(by: Long) {
		film.shift += by
		shift = film.shift
	}

	private fun sync(code: Int, down: Boolean): Boolean {
		when {
			// right is earlier in Hebrew, left in English: towards the start of a line
			code == RIGHT -> if (down) nudge(if (Language.english) SHIFT_STEP else -SHIFT_STEP)
			code == LEFT -> if (down) nudge(if (Language.english) -SHIFT_STEP else SHIFT_STEP)
			code in OK -> if (down) keepShift()
			code in BACK -> if (!down) {
				film.shift = before as Long
				shift = film.shift
				close()
			}
		}
		return true
	}

	private fun keepShift() {
		if (film.shift != before) film.savedShift(film.shift)
		mode = Mode.WATCHING
	}

	/** The panel's own step buttons: kept at once. */
	fun step(earlier: Boolean) {
		nudge(if (earlier) -SHIFT_STEP else SHIFT_STEP)
		film.savedShift(film.shift)
	}

	fun change(next: Look, save: Boolean = true) {
		look = next
		film.look(next, save)
	}

	private fun move(code: Int, down: Boolean): Boolean {
		when {
			code == KeyEvent.KEYCODE_DPAD_UP -> if (down) change(look.raised(true), save = false)
			code == KeyEvent.KEYCODE_DPAD_DOWN -> if (down) change(look.raised(false), save = false)
			code == RIGHT -> if (down) change(look.sized(true), save = false)
			code == LEFT -> if (down) change(look.sized(false), save = false)
			code in OK -> if (down) {
				change(look)
				mode = Mode.WATCHING
			}
			code in BACK -> if (!down) {
				change(before as Look, save = false)
				close()
			}
		}
		return true
	}

	private fun window(code: Int, down: Boolean, repeat: Int): Boolean {
		if (code in BACK) {
			if (!down) close()
			return true
		}
		if (mode == Mode.JUMP) {
			val digit = code - KeyEvent.KEYCODE_0
			if (digit in 0..9) {
				if (down) digit(digit)
				return true
			}
			if (code == KeyEvent.KEYCODE_DEL) {
				if (down) erase()
				return true
			}
		}
		if (mode == Mode.CONTROLS && onBar && (code == LEFT || code == RIGHT)) {
			if (down) {
				startSearch()
				heldArrow = code
				search(code == RIGHT, repeat)
			}
			return true
		}
		return false
	}

	fun digit(digit: Int) {
		refusal = null
		if (digits.length < DIGITS && !(digits.isEmpty() && digit == 0)) digits += digit
	}

	fun erase() {
		refusal = null
		digits = digits.dropLast(1)
	}

	/** Spec 5.2: the film loads at once; a time past the end is refused with the length. */
	fun enter() {
		// the remote stands on this button when the panel opens: one press too many must not throw the film to its start
		if (digits.isEmpty()) {
			refusal = say("קודם מקישים זמן", "Enter a time first")
			return
		}
		val (hours, minutes, seconds) = typed.split(":").map { it.toLong() }
		val wanted = ((hours * SECONDS + minutes) * SECONDS + seconds) * 1000
		if (wanted >= duration) {
			refusal = say("אורך הסרט ${clock(duration)}", "The video is ${clock(duration)} long")
			return
		}
		playFrom(wanted)
	}

	/** A typed time or a chosen scene. */
	fun playFrom(place: Long) {
		mode = Mode.WATCHING
		jump(place, stay = false)
		film.resume()
		playing = true
	}

	fun choose(kind: Film.Kind, id: String) {
		film.choose(kind, id)
		choices++
		// another quality or another sound may load the film again
		if (kind == Film.Kind.AUDIO || kind == Film.Kind.QUALITY) jumped()
	}

	/** One press: sent, the panel closes, and the film goes on from the same point. */
	fun report(reason: String?) {
		if (mode != Mode.REPORT_FILM && mode != Mode.REPORT_SUBTITLES) return
		film.report(reason, mode == Mode.REPORT_SUBTITLES, reportAt)
		mode = Mode.WATCHING
		goOn()
	}

	/** The film is over or another one is loading: nothing of it stays open, and no jump of it reaches the next. */
	fun leave() {
		mode = Mode.WATCHING
		pending = null
		played = null
		readAgain = null
		heldArrow = 0
		resumeAfter = false
	}

	fun started() {
		leave()
		duration = film.duration
		shift = film.shift
		look = film.look
		choices++
	}
}

/** "14:32", "1:14:20". */
fun clock(millis: Long): String {
	val all = (millis / 1000).coerceAtLeast(0)
	val hours = all / 3600
	val minutes = all / SECONDS % SECONDS
	val seconds = all % SECONDS
	return if (hours > 0) "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds)
	else "%d:%02d".format(Locale.ROOT, minutes, seconds)
}

/** How far the search is from where the film stopped. */
fun delta(millis: Long): String {
	val way = if (millis < 0) say("אחורה", "back") else say("קדימה", "forward")
	val seconds = kotlin.math.abs(millis) / 1000
	val minutes = seconds / SECONDS
	return when {
		seconds == 1L -> say("שנייה $way", "1 second $way")
		seconds < SECONDS -> say("$seconds שניות $way", "$seconds seconds $way")
		minutes == 1L -> say("דקה $way", "1 minute $way")
		else -> say("$minutes דקות $way", "$minutes minutes $way")
	}
}

fun shiftText(millis: Long): String {
	if (millis == 0L) return say("בלי שינוי", "No change")
	val tenths = kotlin.math.abs(millis) / SHIFT_STEP
	val amount = "${tenths / 10}.${tenths % 10}"
	return if (millis < 0) say("מוקדם ב-$amount שנ'", "$amount s earlier") else say("מאוחר ב-$amount שנ'", "$amount s later")
}
