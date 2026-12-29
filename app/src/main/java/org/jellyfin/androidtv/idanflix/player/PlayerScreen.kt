package org.jellyfin.androidtv.idanflix.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import org.jellyfin.androidtv.idanflix.ui.LocalComfort
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import android.view.KeyEvent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.jellyfin.androidtv.idanflix.data.Language
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.idanflix.ui.ActionButton
import org.jellyfin.androidtv.idanflix.ui.appDirection
import org.jellyfin.androidtv.idanflix.ui.lineEnd
import org.jellyfin.androidtv.idanflix.ui.Art
import org.jellyfin.androidtv.idanflix.ui.Glyph
import org.jellyfin.androidtv.idanflix.ui.Glyphs
import org.jellyfin.androidtv.idanflix.ui.Label
import org.jellyfin.androidtv.idanflix.ui.LocalPalette
import org.jellyfin.androidtv.idanflix.ui.OptionRow
import org.jellyfin.androidtv.idanflix.ui.Pressable
import org.jellyfin.androidtv.idanflix.ui.ReportReasons
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.jellyfin.androidtv.idanflix.ui.Toggle
import org.jellyfin.androidtv.idanflix.ui.rounds
import org.jellyfin.androidtv.idanflix.ui.staysInside
import org.jellyfin.androidtv.idanflix.ui.trapFocus

private const val REFUSED_MILLIS = 400L

/** One side of the controls: the episode before or after. */
data class Neighbour(val line: String, val picture: String?)

/** What the screen says about the film. */
data class Playing(
	val title: String = "",
	/** "עונה 4, פרק 2", empty for a film. */
	val line: String = "",
	val previous: Neighbour? = null,
	val next: Neighbour? = null,
	val autoOff: Boolean = true,
	/** The chapters of the file; fewer than two are no choice. */
	val scenes: List<Scene> = emptyList(),
)

data class Scene(val at: Long, val name: String)

private val NO_NAME = Regex("(?i)(chapter|פרק)?[\\s\\d:.]*") // hebrew

/** The marks of a file, in order. "Chapter 07" and bare times are no names, and "פרק" would read as an episode. */
fun scenes(marks: List<Pair<Long, String?>>, duration: Long): List<Scene> =
	marks.filter { it.first in 0 until duration }.distinctBy { it.first }.sortedBy { it.first }
		.mapIndexed { index, (at, name) -> Scene(at, name?.trim()?.takeUnless(NO_NAME::matches) ?: say(
			"סצנה ${index + 1}", "Scene ${index + 1}",
		)) }
		.takeIf { it.size > 1 }.orEmpty()

/** The wall clock and when the film ends. */
data class WallClock(val now: String = "", val ends: String = "")

private val PANEL = Color(0xFF17191C)
private val SHADE = Color(0xFF101113)

/** The subtitle reasons of mockup 04, in the server's names; the general one has none. */
val SubtitleReasons get() = listOf(
	"timing" to say("לא מסונכרנות עם הדיבור", "Out of sync with the speech"),
	"wrong_text" to say("שגיאות כתיב או תרגום לא נכון", "Spelling or translation mistakes"),
	"gender" to say("פנייה בלשון לא נכונה, הוא או היא", "Wrong gender, he or she"),
	"missing" to say("אין תרגום, או שחסרות שורות", "No translation, or lines are missing"),
)

private val FilmReasons
	get() = ReportReasons.dropLast(1) +
		("intro_skip" to say("הדילוג על הפתיח קפץ רחוק מדי", "Skipping the intro jumped too far")) + ReportReasons.last()

private const val MORE = "more"
private const val MINUS = "M5 12h14"
private const val ARROW_UP = "M12 19V5M5 12l7-7 7 7"
private const val ARROW_DOWN = "M12 5v14M5 12l7 7 7-7"
private const val CHEVRON_LEFT = "M15 6l-6 6 6 6"
private const val CHEVRON_RIGHT = "M9 6l6 6-6 6"
private val OK_CODES = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
private val FONTS get() = listOf("Assistant", "Frank Ruhl Libre", say("של הטלוויזיה", "TV default"))
private val COLORS get() = listOf(say("לבן", "White"), say("צהוב", "Yellow"), say("אפור בהיר", "Light gray"))
private val BACKGROUNDS
	get() = listOf(say("בלי רקע", "None"), say("חצי שקוף", "Semi-transparent"), say("רקע מלא", "Solid"))

/** The player's own layer over the film (mockups 08 to 25). Everything here comes from [model]. */
@Composable
fun BoxScope.PlayerScreen(model: PlayerModel, film: Film, playing: Playing, clock: WallClock, memory: ScreenMemory) {
	val mode = model.mode
	// where the focus goes when a panel closes: the button that opened it
	var opener by remember { mutableStateOf("player/play") }
	// and inside the subtitles panel: the line that opened what is being closed
	var inSubtitles by remember { mutableStateOf("subtitle/first") }
	LaunchedEffect(mode) {
		when (mode) {
			Mode.SUBTITLES, Mode.SYNC, Mode.LOOK, Mode.MOVE, Mode.REPORT_SUBTITLES -> Unit
			else -> inSubtitles = "subtitle/first"
		}
		when (mode) {
			Mode.CONTROLS -> memory.focus(opener)
			Mode.SUBTITLES -> memory.focus(inSubtitles)
			Mode.SYNC -> inSubtitles = "subtitle/live"
			Mode.QUALITY -> memory.focus("quality/first")
			Mode.LOOK -> {
				inSubtitles = "subtitle/look"
				memory.focus("look/easy")
			}
			Mode.JUMP -> memory.focus("jump/go")
			Mode.SCENES -> memory.focus("scene/${playing.scenes.indexOfLast { it.at <= model.position }.coerceAtLeast(0)}")
			Mode.REPORT_SUBTITLES -> {
				inSubtitles = "subtitle/report"
				memory.focus("why/general")
			}
			Mode.REPORT_FILM -> memory.focus("why/${FilmReasons.first().first}")
			Mode.WATCHING -> opener = "player/play"
			else -> Unit
		}
	}
	val open = { key: String, next: Mode ->
		opener = key
		model.open(next)
	}

	// the dark layer follows the mode, so it cannot stay behind
	when (mode) {
		Mode.CONTROLS -> Box(
			Modifier.fillMaxSize().background(
				Brush.verticalGradient(
					0f to SHADE.copy(alpha = .94f), .14f to SHADE.copy(alpha = .7f), .34f to Color.Transparent,
					.42f to Color.Transparent, .7f to SHADE.copy(alpha = .72f), .92f to SHADE.copy(alpha = .96f),
				),
			),
		)
		Mode.SCRUB -> Box(Modifier.fillMaxSize().background(SHADE.copy(alpha = .74f)))
		Mode.SUBTITLES, Mode.QUALITY, Mode.JUMP, Mode.SCENES, Mode.REPORT_SUBTITLES, Mode.REPORT_FILM ->
			Box(Modifier.fillMaxSize().background(SHADE.copy(alpha = .45f)))
		Mode.LOOK -> Box(Modifier.fillMaxSize().background(SHADE.copy(alpha = .3f)))
		else -> Unit
	}

	when (mode) {
		Mode.WATCHING -> if (model.pending != null) QuickBar(model)
		Mode.CONTROLS -> Controls(model, film, playing, clock, memory, open)
		Mode.SCRUB -> Search(model, playing)
		Mode.SYNC -> LiveSync(model.shift)
		Mode.MOVE -> {
			// the film's own line shows it better, and both would stand on each other
			if (!remember(model.position) { film.subtitleShows() }) Box(
				Modifier.align(Alignment.BottomCenter).padding(bottom = (1080 * model.look.height / 100).dp)
					.clip(RoundedCornerShape(12.dp)).background(SHADE.copy(alpha = .5f)).padding(24.dp, 12.dp),
			) { Label(say(
				"כאן יופיעו הכתוביות", "Subtitles will appear here",
			), size = (46 * model.look.size / 100).sp, weight = FontWeight.SemiBold) }
			Hints(
				say("גודל ${model.look.size}%", "Size ${model.look.size}%") to "‹ ›", say("מיקום", "Position") to "▲▼",
				say("לשמור", "Save") to "OK", say("לבטל", "Cancel") to "Back", top = true,
			)
		}
		Mode.SUBTITLES -> SubtitlesPanel(model, film, memory)
		Mode.LOOK -> LookPanel(model, memory)
		Mode.QUALITY -> QualityPanel(model, film, memory)
		Mode.JUMP -> JumpPanel(model, memory)
		Mode.SCENES -> ScenesPanel(model, playing.scenes, memory)
		Mode.REPORT_SUBTITLES -> ReportPanel(model, playing, memory, subtitles = true)
		Mode.REPORT_FILM -> ReportPanel(model, playing, memory, subtitles = false)
	}

	if (model.statsOn && mode != Mode.SCRUB) Stats(film, model)
	Notice(model)
}

@Composable
private fun BoxScope.Head(title: String, line: String) {
	// Alignment.TopStart is the right side: the screen reads from right to left
	Column(Modifier.align(Alignment.TopStart).padding(top = 64.dp, start = 96.dp).width(1300.dp)) {
		Label(title, size = 56.sp, serif = true, lines = 1)
		if (line.isNotEmpty()) Label(line, color = LocalPalette.current.t2, lines = 1)
	}
}

/** The time bar runs from left to right, like the film. */
@Composable
private fun TimeBar(position: Long, duration: Long, modifier: Modifier = Modifier, focused: Boolean = false, from: Long? = null) {
	val palette = LocalPalette.current
	CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
		Box(modifier.width(1728.dp).height(32.dp), contentAlignment = Alignment.CenterStart) {
			val share = { at: Long -> if (duration > 0) (at.toFloat() / duration).coerceIn(0f, 1f) else 0f }
			val part = share(position)
			val height = if (focused) 14.dp else 8.dp
			Box(Modifier.fillMaxWidth().height(height).clip(CircleShape).background(palette.t1.copy(alpha = .28f)))
			// what was watched, and in white the way of the search, forward or back
			val near = minOf(part, from?.let(share) ?: part)
			val far = maxOf(part, from?.let(share) ?: part)
			Box(Modifier.offset(x = (1728 * near).dp).width((1728 * (far - near)).dp).height(height).background(palette.t1))
			Box(Modifier.width((1728 * near).dp).height(height).clip(CircleShape).background(palette.accent))
			Box(Modifier.offset(x = (1728 * part - 14).dp).size(28.dp).clip(CircleShape).background(palette.t1))
		}
	}
}

@Composable
private fun Times(left: String, right: String, modifier: Modifier = Modifier) {
	CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
		Row(modifier.width(1728.dp), horizontalArrangement = Arrangement.SpaceBetween) {
			Label(left, size = 26.sp, color = LocalPalette.current.t2, align = TextAlign.Left)
			Label(right, size = 26.sp, color = LocalPalette.current.t2, align = TextAlign.Right)
		}
	}
}

/** While quick ±10 presses are being added up. */
@Composable
private fun BoxScope.QuickBar(model: PlayerModel) {
	Column(
		Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(SHADE.copy(alpha = .72f)).padding(96.dp, 32.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		TimeBar(model.position, model.duration)
		Times(clock(model.position), "-" + clock(model.duration - model.position))
	}
}

@Composable
private fun BoxScope.Controls(
	model: PlayerModel,
	film: Film,
	playing: Playing,
	clock: WallClock,
	memory: ScreenMemory,
	open: (String, Mode) -> Unit,
) {
	val palette = LocalPalette.current
	// the data stands in the same corner
	if (!(model.statsOn)) Head(playing.title, playing.line)
	Column(Modifier.align(Alignment.TopEnd).padding(top = 72.dp, end = 96.dp)) {
		Label(clock.now, color = palette.t2, align = lineEnd())
		if (clock.ends.isNotEmpty()) Label(say(
			"מסתיים ב-${clock.ends}", "Ends at ${clock.ends}",
		), color = palette.t2, align = lineEnd())
	}
	Column(
		Modifier.align(Alignment.BottomCenter).padding(bottom = 54.dp).width(1728.dp),
		verticalArrangement = Arrangement.spacedBy(20.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Pressable(
			onClick = model::playPause,
			description = say(
				"פס הזמן, ${clock(model.position)} מתוך ${clock(model.duration)}",
				"Time bar, ${clock(model.position)} of ${clock(model.duration)}",
			),
			modifier = Modifier.onFocusChanged { model.onBar = it.isFocused },
			memory = memory,
			key = "player/bar",
			frame = false,
		) { focused -> TimeBar(model.position, model.duration, focused = focused) }
		Times(clock(model.position), "-" + clock(model.duration - model.position))
		CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
			Row(Modifier.fillMaxWidth().height(176.dp).staysInside().focusGroup(), verticalAlignment = Alignment.CenterVertically) {
				Side(playing.previous, say("הפרק הקודם", "Previous episode"), memory, "player/previous", pictureFirst = true) { film.playOther(false) }
				Spacer(Modifier.weight(1f))
				Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
					Round("-10", say("עשר שניות אחורה", "Back 10 seconds"), memory, "player/back") { model.skip(-10_000) }
					Pressable(
						model::playPause, if (model.playing) say("להשהות", "Pause") else say("לנגן", "Play"),
						memory = memory, key = "player/play", radius = 56.dp,
					) { _ ->
						Box(
							Modifier.size(112.dp).clip(CircleShape).background(palette.t1),
							contentAlignment = Alignment.Center,
						) {
							if (model.playing) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
								repeat(2) { Box(Modifier.size(12.dp, 40.dp).background(palette.onLight)) }
							} else Glyph(Glyphs.PLAY, palette.onLight, size = 44.dp, filled = true)
						}
					}
					Round("+10", say("עשר שניות קדימה", "Forward 10 seconds"), memory, "player/forward") { model.skip(10_000) }
				}
				Spacer(Modifier.weight(1f))
				Side(playing.next, say("הפרק הבא", "Next episode"), memory, "player/next", pictureFirst = false) { film.playOther(true) }
			}
		}
		Row(Modifier.fillMaxWidth().staysInside().focusGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
			Setting(say("כתוביות", "Subtitles"), Glyphs.SUBTITLES, memory, "player/subtitles") { open("player/subtitles", Mode.SUBTITLES) }
			Setting(say("איכות וקול", "Quality and audio"), Glyphs.SETTINGS, memory, "player/quality") { open("player/quality", Mode.QUALITY) }
			Setting(say("לקפוץ לזמן", "Jump to time"), Glyphs.CLOCK, memory, "player/jump") { open("player/jump", Mode.JUMP) }
			if (playing.scenes.isNotEmpty()) Setting(say("סצנות", "Scenes"), Glyphs.FILM, memory, "player/scenes") { open("player/scenes", Mode.SCENES) }
			Setting(say("דיווח", "Report"), Glyphs.FLAG, memory, "player/report") { open("player/report", Mode.REPORT_FILM) }
			if (playing.autoOff) Setting(say("כיבוי אוטומטי", "Auto-off"), Glyphs.POWER, memory, "player/off", film::autoOff)
			Setting(say("נתונים", "Stats"), Glyphs.INFO, memory, "player/stats") { model.statsOn = !model.statsOn }
		}
	}
}

/** The whole episode card is one button; an empty side keeps its place. */
@Composable
private fun Side(
	episode: Neighbour?,
	title: String,
	memory: ScreenMemory,
	key: String,
	pictureFirst: Boolean,
	play: () -> Unit,
) {
	if (episode == null) return Spacer(Modifier.width(460.dp))
	val palette = LocalPalette.current
	Pressable(play, "$title, ${episode.line}", Modifier.width(460.dp), memory = memory, key = key, radius = 14.dp) {
		Row(
			Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(palette.panel.copy(alpha = .94f)).padding(16.dp),
			horizontalArrangement = Arrangement.spacedBy(20.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			val picture = @Composable { Art(episode.picture, Modifier.size(200.dp, 132.dp).clip(RoundedCornerShape(8.dp))) }
			if (pictureFirst) picture()
			CompositionLocalProvider(LocalLayoutDirection provides appDirection()) {
				Column(Modifier.weight(1f)) {
					Label(title, size = 26.sp, color = palette.t2, lines = 1)
					Label(episode.line, weight = FontWeight.SemiBold, lines = 2)
				}
			}
			if (!pictureFirst) picture()
		}
	}
}

@Composable
private fun Round(text: String, description: String, memory: ScreenMemory, key: String, onClick: () -> Unit) {
	val palette = LocalPalette.current
	Pressable(onClick, description, memory = memory, key = key, radius = 44.dp) { focused ->
		Box(
			Modifier.size(88.dp).clip(CircleShape).background(if (focused) palette.t1 else palette.s2.copy(alpha = .88f)),
			contentAlignment = Alignment.Center,
		) {
			Label(
				text, size = 26.sp, color = if (focused) palette.onLight else palette.t1,
				weight = FontWeight.SemiBold, align = TextAlign.Center,
			)
		}
	}
}

@Composable
private fun Setting(text: String, glyph: String, memory: ScreenMemory, key: String, onClick: () -> Unit) {
	val palette = LocalPalette.current
	CompositionLocalProvider(LocalLayoutDirection provides appDirection()) {
		Pressable(onClick, text, memory = memory, key = key) { focused ->
			val ink = if (focused) palette.onLight else palette.t1
			Row(
				Modifier.height(76.dp).clip(RoundedCornerShape(12.dp))
					.background(if (focused) palette.t1 else Color.Transparent).padding(horizontal = 16.dp),
				horizontalArrangement = Arrangement.spacedBy(12.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Glyph(glyph, ink, size = 34.dp)
				Label(text, size = 26.sp, color = ink, lines = 1)
			}
		}
	}
}

/** Spec 5.1: nothing is loaded while the time moves. */
@Composable
private fun BoxScope.Search(model: PlayerModel, playing: Playing) {
	val palette = LocalPalette.current
	val paused = if (playing.line.isEmpty()) say("הסרט בהפסקה", "Paused") else say("${playing.line}, בהפסקה", "${playing.line}, paused")
	Head(playing.title, paused)
	Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
		Label(delta(model.target - model.from), size = 34.sp, color = palette.accent, align = TextAlign.Center)
		Label(clock(model.target), size = 150.sp, serif = true, align = TextAlign.Center)
	}
	Column(
		Modifier.align(Alignment.BottomCenter).padding(bottom = 236.dp),
		verticalArrangement = Arrangement.spacedBy(16.dp),
	) {
		// from left to right also for the places of the words, or they land outside the screen
		CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
			Box {
				TimeBar(model.target, model.duration, Modifier.padding(top = 48.dp), from = model.from)
				Pin(say("עצרת ב-${clock(model.from)}", "Stopped at ${clock(model.from)}"), model.from, model.duration, palette.t2)
				// hidden when it would sit on the other words
				if (kotlin.math.abs(model.target - model.from) > model.duration / 8) {
					Pin(say("לכאן", "To here"), model.target, model.duration, palette.t1)
				}
			}
		}
		Times("0:00", clock(model.duration))
	}
	Hints(
		say("לנגן מכאן", "Play from here") to "OK", say("להמשיך לזוז", "Keep moving") to "‹ ›",
		say("לחזור ל-${clock(model.from)}", "Return to ${clock(model.from)}") to "Back",
	)
}

/** Words over a point of the time bar; the bar runs from left to right. */
@Composable
private fun Pin(text: String, at: Long, duration: Long, color: Color) {
	val part = if (duration > 0) (at.toFloat() / duration).coerceIn(0f, 1f) else 0f
	Label(
		text, Modifier.offset(x = (1728 * part - 150).coerceIn(0f, 1428f).dp).width(300.dp),
		size = 26.sp, color = color, lines = 1, align = TextAlign.Center,
	)
}

/** Mockup 17: the delay in the middle, each arrow on the side of its key. */
@Composable
private fun BoxScope.LiveSync(shift: Long) {
	val palette = LocalPalette.current
	val english = Language.english
	Row(
		Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp).clip(RoundedCornerShape(18.dp))
			.background(PANEL.copy(alpha = .95f)).padding(44.dp, 28.dp),
		horizontalArrangement = Arrangement.spacedBy(28.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Glyph(if (english) CHEVRON_LEFT else CHEVRON_RIGHT, palette.t1)
		Label(say("להקדים", "Earlier"), weight = FontWeight.SemiBold, lines = 1)
		Column(Modifier.width(420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
			Label(shiftText(shift), size = 48.sp, serif = true, lines = 1, align = TextAlign.Center)
			// the mark in front keeps the line Hebrew although it begins with "OK"
			Label(say(
				"\u200FOK שומר וממשיך, Back מבטל", "OK to save, Back to cancel",
			), size = 26.sp, color = palette.t2, lines = 1, align = TextAlign.Center)
		}
		Label(say("לעכב", "Later"), weight = FontWeight.SemiBold, lines = 1)
		Glyph(if (english) CHEVRON_RIGHT else CHEVRON_LEFT, palette.t1)
	}
}

/** The bottom box of key hints: words and the key that does it. */
@Composable
private fun BoxScope.Hints(vararg hints: Pair<String, String?>, top: Boolean = false) {
	val palette = LocalPalette.current
	Row(
		Modifier.align(if (top) Alignment.TopCenter else Alignment.BottomCenter).padding(vertical = 64.dp)
			.clip(RoundedCornerShape(18.dp)).background(PANEL.copy(alpha = .95f)).padding(44.dp, 28.dp),
		horizontalArrangement = Arrangement.spacedBy(56.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		hints.forEach { (words, key) ->
			Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
				key?.let {
					Box(
						Modifier.height(60.dp).clip(RoundedCornerShape(10.dp)).background(palette.s2).padding(horizontal = 18.dp),
						contentAlignment = Alignment.Center,
					) {
						// Hebrew turns ‹ and › around, and then they name the wrong arrow: this part reads from the left
						Label("\u2066$it\u2069", weight = FontWeight.SemiBold, lines = 1)
					}
				}
				Label(words, size = 29.sp, color = if (key == null) palette.accent else palette.t1, lines = 1)
			}
		}
	}
}

/** The side panel of the mockups: on the left, the film stays visible beside it. */
@Composable
private fun BoxScope.Panel(title: String, line: String, content: @Composable ColumnScope.() -> Unit) {
	Column(
		// Alignment.CenterEnd is the left side
		Modifier.align(Alignment.CenterEnd).width(860.dp).fillMaxHeight().background(PANEL).trapFocus()
			.padding(horizontal = 72.dp).verticalScroll(rememberScrollState()).padding(vertical = 64.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		Label(title, size = 60.sp, serif = true, lines = 2)
		Label(line, Modifier.padding(bottom = 24.dp), color = LocalPalette.current.t2, lines = 2)
		content()
	}
}

@Composable
private fun Heading(text: String) =
	Label(text, Modifier.padding(top = 16.dp, bottom = 4.dp), size = 27.sp, color = LocalPalette.current.t2)

@Composable
private fun ChoiceRow(
	choice: Choice,
	memory: ScreenMemory,
	key: String,
	modifier: Modifier = Modifier.fillMaxWidth(),
	pick: () -> Unit,
) = OptionRow(
	choice.name, pick, modifier, memory = memory, key = key,
	detail = choice.detail, mark = say("נבחר", "Selected").takeIf { choice.chosen },
)

@Composable
private fun BoxScope.SubtitlesPanel(model: PlayerModel, film: Film, memory: ScreenMemory) {
	var more by remember { mutableStateOf(false) }
	val all = remember(model.choices, Language.english) { film.subtitleChoices() }
	val kind = film.subtitles
	Panel(say("כתוביות", "Subtitles"), say("השינויים נראים מיד על המסך", "Changes show on screen right away")) {
		// Hebrew, English and "without" first; the other languages behind one button
		val first = listOf(say("עברית", "Hebrew"), say("אנגלית", "English"))
		val main = all.filter { choice -> choice.chosen || choice.id == "-1" || first.any { choice.name.startsWith(it) } }
		val cells = (if (more) all else main) +
			listOfNotNull(Choice(MORE, say("שפות נוספות", "More languages")).takeIf { !more && all.size > main.size })
		cells.chunked(2).forEachIndexed { row, pair ->
			Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
				pair.forEachIndexed { at, choice ->
					val key = if (row == 0 && at == 0) "subtitle/first" else "subtitle/${choice.id}"
					ChoiceRow(choice, memory, key, Modifier.weight(1f)) {
						if (choice.id == MORE) more = true else model.choose(Film.Kind.SUBTITLE, choice.id)
					}
				}
				if (pair.size == 1) Spacer(Modifier.weight(1f))
			}
		}
		if (kind == Subtitles.BURNED) Heading(
			say(
				"הכתוביות האלה הן חלק מהתמונה: אי אפשר לתזמן או לעצב אותן",
				"These subtitles are part of the picture, so their timing and style can't be changed",
			),
		)
		if (kind == Subtitles.TEXT || kind == Subtitles.IMAGE) {
			Heading(say("סנכרון", "Sync"))
			Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
				ActionButton(say("להקדים 0.1", "0.1 s earlier"), { model.step(true) }, memory = memory, key = "subtitle/earlier")
				Label(shiftText(model.shift), Modifier.weight(1f), size = 36.sp, serif = true, align = TextAlign.Center)
				ActionButton(say("לעכב 0.1", "0.1 s later"), { model.step(false) }, memory = memory, key = "subtitle/later")
			}
			OptionRow(
				say("לסנכרן תוך כדי צפייה", "Sync while watching"), { model.open(Mode.SYNC) }, Modifier.fillMaxWidth(),
				memory = memory, key = "subtitle/live",
			)
		}
		if (kind == Subtitles.TEXT) {
			Heading(say("מראה", "Appearance"))
			OptionRow(
				say(
					"גופן, גודל, צבע, רקע ומיקום", "Font, size, color, background and position",
				), { model.open(Mode.LOOK) }, Modifier.fillMaxWidth(),
				detail = if (model.look == Look()) say("רגיל", "Default") else say("שלך", "Custom"), memory = memory, key = "subtitle/look",
			)
		}
		OptionRow(
			say(
				"לדווח על בעיה בכתוביות", "Report a subtitle problem",
			), { model.open(Mode.REPORT_SUBTITLES) }, Modifier.fillMaxWidth().padding(top = 16.dp),
			glyph = Glyphs.FLAG, memory = memory, key = "subtitle/report",
		)
	}
}

@Composable
private fun BoxScope.LookPanel(model: PlayerModel, memory: ScreenMemory) {
	val look = model.look
	Panel(say("מראה הכתוביות", "Subtitle appearance"), say("השינויים נראים מיד על המסך", "Changes show on screen right away")) {
		Toggle(
			say("קריאה קלה", "Easy reading"), look.easy, memory, "look/easy",
			detail = say("צהוב על רקע שחור, גדול", "Large yellow text on black"),
		) {
			model.change(if (look.easy) Look() else Look(size = 130, color = 1, background = 2, easy = true))
		}
		Heading(say("או לבחור לבד", "Or choose your own"))
		StepRow(
			say("גודל", "Size"), "${look.size}%", memory,
			Step(Glyphs.PLUS, say("להגדיל", "Larger"), "look/bigger") { model.change(model.look.sized(true)) },
			Step(MINUS, say("להקטין", "Smaller"), "look/smaller") { model.change(model.look.sized(false)) },
		)
		StepRow(
			say("מיקום", "Position"), say("גובה ${look.height}%", "Height ${look.height}%"), memory,
			Step(ARROW_UP, say("להרים", "Move up"), "look/higher") { model.change(model.look.raised(true)) },
			Step(ARROW_DOWN, say("להוריד", "Move down"), "look/lower") { model.change(model.look.raised(false)) },
		)
		OptionRow(
			say("להזיז ולהגדיל על הסרט", "Move and resize on the video"), { model.open(Mode.MOVE) }, Modifier.fillMaxWidth(),
			memory = memory, key = "look/move",
		)
		Cycle(say("גופן", "Font"), FONTS[look.font], memory, "look/font") { model.change(look.copy(font = (look.font + 1) % FONTS.size)) }
		Cycle(say("צבע", "Color"), COLORS[look.color], memory, "look/color") { model.change(look.copy(color = (look.color + 1) % COLORS.size)) }
		Cycle(say("רקע", "Background"), BACKGROUNDS[look.background], memory, "look/back") {
			model.change(look.copy(background = (look.background + 1) % BACKGROUNDS.size))
		}
		OptionRow(
			say("לחזור למראה הרגיל", "Restore default appearance"), { model.change(Look()) }, Modifier.fillMaxWidth(),
			memory = memory, key = "look/reset",
		)
	}
}

private class Step(val glyph: String, val words: String, val key: String, val go: () -> Unit)

/** A value with its two buttons side by side, more on the right. Holding OK goes on by itself. */
@Composable
private fun StepRow(title: String, value: String, memory: ScreenMemory, more: Step, less: Step) {
	val palette = LocalPalette.current
	val button = @Composable { step: Step ->
		Pressable(
			step.go, "$title, ${step.words}",
			Modifier.onPreviewKeyEvent {
				val held = it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount > 0 && it.nativeKeyEvent.keyCode in OK_CODES
				if (held) step.go()
				held
			},
			memory = memory, key = step.key,
		) { focused ->
			Box(
				Modifier.size(72.dp, 56.dp).clip(RoundedCornerShape(10.dp))
					.background(if (focused) palette.t1 else palette.t1.copy(alpha = .16f)),
				contentAlignment = Alignment.Center,
			) { Glyph(step.glyph, if (focused) palette.onLight else palette.t1) }
		}
	}
	Row(
		Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(12.dp)).background(palette.s2).padding(horizontal = 28.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Label(title, Modifier.weight(1f), size = 30.sp, weight = FontWeight.SemiBold, lines = 1)
		val (first, last) = if (Language.english) less to more else more to less
		button(first)
		Label(value, Modifier.width(190.dp), size = 28.sp, lines = 1, align = TextAlign.Center)
		button(last)
	}
}

/** OK goes to the next of a few values. */
@Composable
private fun Cycle(text: String, value: String, memory: ScreenMemory, key: String, next: () -> Unit) =
	OptionRow(text, next, Modifier.fillMaxWidth(), detail = value, memory = memory, key = key)

@Composable
private fun BoxScope.ScenesPanel(model: PlayerModel, scenes: List<Scene>, memory: ScreenMemory) {
	val now = scenes.indexOfLast { it.at <= model.position }
	Panel(say("סצנות", "Scenes"), say("OK מנגן מתחילת הסצנה", "OK plays from the start of the scene")) {
		scenes.forEachIndexed { index, scene ->
			OptionRow(
				scene.name, { model.playFrom(scene.at) }, Modifier.fillMaxWidth(),
				detail = clock(scene.at) + if (index == now) say(", עכשיו", ", now") else "", memory = memory, key = "scene/$index",
			)
		}
	}
}

@Composable
private fun BoxScope.QualityPanel(model: PlayerModel, film: Film, memory: ScreenMemory) {
	val quality = remember(model.choices, Language.english) { film.qualityChoices() }
	val audio = remember(model.choices, Language.english) { film.audioChoices() }
	Panel(
		say("איכות וקול", "Quality and audio"),
		say("איכות נמוכה יותר טוענת מחדש פעם אחת", "Lower quality reloads the video once"),
	) {
		quality.forEachIndexed { index, choice ->
			ChoiceRow(choice, memory, if (index == 0) "quality/first" else "quality/${choice.id}") {
				model.choose(Film.Kind.QUALITY, choice.id)
			}
		}
		Heading(say("קול", "Audio"))
		audio.forEach { choice -> ChoiceRow(choice, memory, "audio/${choice.id}") { model.choose(Film.Kind.AUDIO, choice.id) } }
		var wished by remember { mutableStateOf<String?>(null) }
		// OK goes to the next one, and it is seen at once behind the panel
		val next = @Composable { title: String, all: List<Choice>, kind: Film.Kind ->
			val at = all.indexOfFirst { it.chosen }
			if (all.isNotEmpty()) Cycle(title, all.getOrNull(at)?.name.orEmpty(), memory, "quality/${kind.name.lowercase()}") {
				val id = all[(at + 1) % all.size].id
				if (kind == Film.Kind.SPEED) wished = id
				model.choose(kind, id)
			}
		}
		Heading(say("לסרט הזה", "For this video"))
		// the player refuses a moment later: sound that is passed on as it is has one speed
		var speeds by remember { mutableStateOf(film.speedChoices()) }
		LaunchedEffect(model.choices, Language.english) {
			speeds = film.speedChoices()
			delay(REFUSED_MILLIS)
			speeds = film.speedChoices()
			if (wished != null && speeds.none { it.chosen && it.id == wished }) model.say(say(
				"הקול של הסרט הזה לא מאפשר מהירות אחרת", "The audio of this video doesn't allow another speed",
			))
			wished = null
		}
		next(say("מהירות", "Speed"), speeds, Film.Kind.SPEED)
		next(say("גודל התמונה", "Picture size"), remember(model.choices, Language.english) { film.pictureChoices() }, Film.Kind.PICTURE)
		Heading(say("למתקדמים", "Advanced"))
		Toggle(say(
			"להציג נתוני ניגון", "Show playback stats",
		), model.statsOn, memory, "quality/stats") { model.statsOn = !model.statsOn }
	}
}

@Composable
private fun BoxScope.Stats(film: Film, model: PlayerModel) {
	val palette = LocalPalette.current
	// read again each time the position moves: a few times a second at most
	val lines = remember(model.position / 1000, model.choices, model.shift, Language.english) { film.stats() }
	Column(
		// right side when a panel holds the left one
		Modifier.align(Alignment.TopStart).padding(64.dp).width(680.dp)
			.clip(RoundedCornerShape(14.dp)).background(SHADE.copy(alpha = .9f)).padding(36.dp, 32.dp),
		verticalArrangement = Arrangement.spacedBy(8.dp),
	) {
		Label(say("נתוני ניגון", "Playback stats"), weight = FontWeight.SemiBold)
		lines.forEach { (name, value) ->
			Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
				Label(name, size = 26.sp, color = palette.t2, lines = 1)
				Label(value, size = 26.sp, weight = FontWeight.SemiBold, lines = 1, align = lineEnd())
			}
		}
	}
}

@Composable
private fun BoxScope.JumpPanel(model: PlayerModel, memory: ScreenMemory) {
	val palette = LocalPalette.current
	Panel(say("לקפוץ לזמן", "Jump to time"), say("אורך הסרט ${clock(model.duration)}", "Video length ${clock(model.duration)}")) {
		CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
			val typed = model.typed
			// the leading zeros nobody typed are grey
			val grey = typed.indexOfFirst { it != '0' && it != ':' }.let { if (it < 0) typed.length else it }
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
				Label(typed.take(grey), size = 110.sp, color = palette.t3, serif = true)
				Label(typed.drop(grey), size = 110.sp, serif = true)
			}
			model.refusal?.let {
				Label(it, Modifier.fillMaxWidth(), color = palette.accent, align = TextAlign.Center)
			}
			listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("erase", "0", "go"))
				.forEach { keys ->
					Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
						keys.forEach { key ->
							val (text, press) = when (key) {
								"go" -> say("לקפוץ", "Jump") to model::enter
								"erase" -> say("למחוק", "Delete") to model::erase
								else -> key to { model.digit(key.toInt()) }
							}
							Pad(text, memory, "jump/$key", press)
						}
					}
				}
		}
		Label(
			say("אפשר גם להקיש את המספרים בשלט, אם יש בו מקשי ספרות.", "If your remote has number keys, you can also type the time on it."),
			size = 26.sp, color = palette.t2, lines = 2)
	}
}

@Composable
private fun Pad(text: String, memory: ScreenMemory, key: String, press: () -> Unit) {
	val palette = LocalPalette.current
	Pressable(press, text, memory = memory, key = key, frame = false) { focused ->
		Box(
			Modifier.size(230.dp, 84.dp).clip(RoundedCornerShape(12.dp)).background(if (focused) palette.t1 else palette.s2),
			contentAlignment = Alignment.Center,
		) {
			Label(
				text, size = if (text.length > 1) 28.sp else 36.sp, color = if (focused) palette.onLight else palette.t1,
				weight = FontWeight.SemiBold, align = TextAlign.Center,
			)
		}
	}
}

/** Mockups 04 and 05: one press sends. */
@Composable
private fun BoxScope.ReportPanel(model: PlayerModel, playing: Playing, memory: ScreenMemory, subtitles: Boolean) {
	val minute = say("דקה ${clock(model.reportAt)}", "At ${clock(model.reportAt)}")
	val where = listOf(playing.title, playing.line, minute).filter { it.isNotEmpty() }
	val question =
		if (subtitles) say("מה הבעיה בכתוביות?", "What's wrong with the subtitles?") else say("מה לא עובד?", "What's not working?")
	Panel(question, where.joinToString(", ")) {
		if (subtitles) {
			OptionRow(
				say("בעיה כללית", "General problem"), { model.report(null) }, Modifier.fillMaxWidth(),
				detail = say("נבדוק את הכול", "We'll check everything"),
				memory = memory, key = "why/general",
			)
			Heading(say("או לבחור בדיוק מה", "Or choose exactly what"))
		}
		(if (subtitles) SubtitleReasons else FilmReasons).forEach { (reason, words) ->
			OptionRow(words, { model.report(reason) }, Modifier.fillMaxWidth(), memory = memory, key = "why/$reason")
		}
		Label(
			say("הצפייה ממשיכה מאותו מקום.", "Playback continues from the same spot."), Modifier.padding(top = 20.dp),
			size = 26.sp, color = LocalPalette.current.t2,
		)
	}
}

/** Top left, over the film, without taking the remote (mockups 18 and 22). */
@Composable
private fun BoxScope.Notice(model: PlayerModel) {
	val now = model.banner?.let { it to false }
		?: if (model.syncing) say("מסנכרן כתוביות", "Syncing subtitles") to true else null
	AnimatedContent(
		now, Modifier.align(Alignment.TopEnd).padding(top = 56.dp, end = 96.dp),
		transitionSpec = { fadeIn(tween(SOFT_MILLIS)) togetherWith fadeOut(tween(SOFT_MILLIS)) using SizeTransform(clip = false) },
		contentAlignment = Alignment.TopEnd, label = "notice",
	) { shown -> if (shown != null) Banner(shown.first, working = shown.second) }
}

private const val SOFT_MILLIS = 300

/** Two lines of a subtitle, the lower one gliding into its place. */
@Composable
private fun SyncingGlyph() {
	val color = LocalPalette.current.t1
	val still = LocalComfort.current.lessMotion
	val round by rounds(GLIDE_MILLIS, FastOutSlowInEasing, back = true)
	val away = if (still) 0f else 1 - round
	Canvas(Modifier.size(36.dp, 24.dp)) {
		val line = 5.dp.toPx()
		val room = size.width - line
		drawLine(color, Offset(line / 2, size.height * .25f), Offset(line / 2 + room, size.height * .25f), line, StrokeCap.Round)
		val start = line / 2 + room * .3f * away
		drawLine(
			color.copy(alpha = .75f), Offset(start, size.height * .75f), Offset(start + room * .7f, size.height * .75f), line, StrokeCap.Round,
		)
	}
}

private const val GLIDE_MILLIS = 700

@Composable
private fun Banner(text: String, modifier: Modifier = Modifier, working: Boolean = false) {
	Row(
		modifier
			.clip(RoundedCornerShape(14.dp)).background(SHADE.copy(alpha = .7f)).padding(24.dp, 14.dp),
		horizontalArrangement = Arrangement.spacedBy(14.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		if (working) SyncingGlyph() else Glyph(Glyphs.CHECK, LocalPalette.current.ready)
		Label(text, size = 26.sp, weight = FontWeight.Medium, lines = 2)
	}
}

/** Mockup 18, after the film was left. */
@Composable
fun BoxScope.SentNotice(text: String) =
	Banner(text, Modifier.align(Alignment.TopEnd).padding(top = 56.dp, end = 96.dp))
