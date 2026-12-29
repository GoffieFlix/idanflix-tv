package org.jellyfin.androidtv.idanflix.ui

import org.jellyfin.androidtv.idanflix.data.CodeTask
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.HistoryRequest
import org.jellyfin.androidtv.idanflix.data.say

class SettingsValues(
	val autoNext: Boolean = true,
	val skipIntro: Boolean = false,
	val stillWatching: Boolean = false,
	val subtitleSize: Int = 0,
	val comfort: Comfort = Comfort(),
	/** Upstream's night mode: quiet voices are raised over loud music. */
	val clearSpeech: Boolean = false,
	val skipRecap: Boolean = false,
	val skipCredits: Boolean = false,
	/** Sound for two speakers, also when the film has more. */
	val stereo: Boolean = false,
)

class SettingsActions(
	val change: (SettingsValues) -> Unit = {},
	val accessibility: () -> Unit = {},
	val picture: () -> Unit = {},
	val signOut: () -> Unit = {},
	val licences: () -> Unit = {},
	val code: () -> Unit = {},
	val privacy: () -> Unit = {},
)

val SubtitleSizes get() = listOf(say("גודל רגיל", "Regular size"), say("גדולות", "Large"), say("גדולות מאוד", "Extra large"))
private val SubtitleLanguages
	get() = listOf(say("עברית", "Hebrew"), say("אנגלית", "English"), say("בלי כתוביות", "No subtitles"))
private val Openings get() = listOf(say("עם צליל", "With sound"), say("בלי צליל", "Without sound"), say("כבוי", "Off"))
private val TextSizes
	get() = listOf(1f to say("רגיל", "Regular"), 1.15f to say("גדול", "Large"), 1.3f to say("גדול מאוד", "Extra large"))

private fun SettingsValues.with(
	autoNext: Boolean = this.autoNext,
	skipIntro: Boolean = this.skipIntro,
	stillWatching: Boolean = this.stillWatching,
	subtitleSize: Int = this.subtitleSize,
	comfort: Comfort = this.comfort,
	clearSpeech: Boolean = this.clearSpeech,
	skipRecap: Boolean = this.skipRecap,
	skipCredits: Boolean = this.skipCredits,
	stereo: Boolean = this.stereo,
) = SettingsValues(autoNext, skipIntro, stillWatching, subtitleSize, comfort, clearSpeech, skipRecap, skipCredits, stereo)

/** The frame of the settings pages (mockup 14). */
@Composable
internal fun BoxScope.SettingsPage(
	title: String,
	chrome: Chrome,
	memory: ScreenMemory,
	rows: List<String>,
	width: Dp = 1120.dp,
	tabs: Boolean = false,
	content: @Composable () -> Unit,
) {
	LaunchedEffect(rows, memory.focused) {
		val now = memory.focused
		val above = now == "user" || tabs && now?.startsWith("tab/") == true
		if (!memory.inWindow && now !in rows && !above) memory.focus(rows.firstOrNull())
	}
	Column(
		Modifier.padding(start = 96.dp, top = 136.dp).width(width)
			.verticalScroll(rememberScrollState()).padding(12.dp),
		verticalArrangement = Arrangement.spacedBy(10.dp),
	) {
		Label(title, size = 72.sp, serif = true, weight = FontWeight.Medium, lines = 2)
		content()
		Spacer(Modifier.height(200.dp))
	}
	TopBar(chrome, memory, selected = null, tabs = tabs)
	WhoMenu(chrome, memory)
}

@Composable
internal fun SectionName(text: String) {
	Label(text, Modifier.padding(top = 14.dp), size = 28.sp, color = LocalPalette.current.t2, lines = 1)
}

@Composable
internal fun Toggle(text: String, on: Boolean, memory: ScreenMemory, key: String, detail: String? = null, flip: () -> Unit) {
	val word = if (on) say("פועל", "On") else say("כבוי", "Off")
	OptionRow(
		text, flip, Modifier.semantics { stateDescription = word; role = Role.Switch },
		detail = detail, memory = memory, key = key,
	) {
		val palette = LocalPalette.current
		val chosen = memory.focused == key
		Label(word, size = 26.sp, color = if (chosen) palette.onLight else palette.t1, lines = 1)
		Box(
			Modifier.size(84.dp, 46.dp).clip(RoundedCornerShape(23.dp)).background(
				when {
					on && chosen -> Color(0xFF3A5BC0)
					on -> palette.accent
					chosen -> Color(0xFF5D626A)
					else -> Color(0xFF50545B)
				},
			).padding(5.dp),
			contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
		) {
			Box(Modifier.size(36.dp).clip(CircleShape).background(if (on && !chosen) palette.onLight else Color.White))
		}
	}
}

@Composable
fun BoxScope.SettingsScreen(
	values: SettingsValues,
	chrome: Chrome,
	memory: ScreenMemory,
	actions: SettingsActions,
	/** Whether this person has a code; null hides the line (a shared profile, our service off). */
	code: Boolean? = null,
	/** Our service is there: the names and the picture come from it. */
	service: Boolean = true,
) {
	val rows = listOfNotNull(
		"set/next", "set/intro", "set/recap", "set/credits", "set/still", "set/lang", "set/subs", "set/stereo", "set/stats", "set/opening", "set/wallpaper", "set/language", "set/about".takeIf { service }, "set/names".takeIf { service }, "set/access",
		"set/picture".takeIf { service },
		"set/code".takeIf { code != null }, "set/out",
	)
	SettingsPage(say("ההגדרות של ${chrome.name}", "${chrome.name}'s settings"), chrome, memory, rows) {
		SectionName(say("ניגון", "Playback"))
		Toggle(say("להתחיל את הפרק הבא לבד", "Play the next episode automatically"), values.autoNext, memory, "set/next") {
			actions.change(values.with(autoNext = !values.autoNext))
		}
		Toggle(say("לדלג לבד על הפתיח", "Skip intros automatically"), values.skipIntro, memory, "set/intro") {
			actions.change(values.with(skipIntro = !values.skipIntro))
		}
		Toggle(say("לדלג לבד על התקציר", "Skip recaps automatically"), values.skipRecap, memory, "set/recap") {
			actions.change(values.with(skipRecap = !values.skipRecap))
		}
		Toggle(say("לדלג לבד על כותרות הסיום", "Skip end credits automatically"), values.skipCredits, memory, "set/credits") {
			actions.change(values.with(skipCredits = !values.skipCredits))
		}
		OptionRow(
			say(
				"לשאול אם עוד צופים", "Ask if you're still watching",
			), { actions.change(values.with(stillWatching = !values.stillWatching)) },
			detail = if (values.stillWatching) say("אחרי 3 פרקים", "After 3 episodes") else say("כבוי", "Off"), memory = memory, key = "set/still",
		)
		val language = values.comfort.subtitles.coerceIn(0, SubtitleLanguages.lastIndex)
		OptionRow(
			say("שפת הכתוביות", "Subtitle language"),
			{ actions.change(values.with(comfort = values.comfort.copy(subtitles = (language + 1) % SubtitleLanguages.size))) },
			detail = SubtitleLanguages[language], memory = memory, key = "set/lang",
		)
		OptionRow(
			say("גודל הכתוביות", "Subtitle size"), { actions.change(values.with(subtitleSize = (values.subtitleSize + 1) % SubtitleSizes.size)) },
			detail = SubtitleSizes[values.subtitleSize.coerceIn(0, SubtitleSizes.lastIndex)], memory = memory, key = "set/subs",
		)
		Toggle(
			say("לאלץ אודיו בסטריאו", "Force stereo audio"), values.stereo, memory, "set/stereo",
			detail = say("אם הקול חלש או חסר", "If the sound is quiet or missing"),
		) {
			actions.change(values.with(stereo = !values.stereo))
		}
		Toggle(say("להציג תמיד נתוני ניגון", "Always show playback stats"), values.comfort.stats, memory, "set/stats") {
			actions.change(values.with(comfort = values.comfort.copy(stats = !values.comfort.stats)))
		}
		val opening = values.comfort.opening.coerceIn(0, Openings.lastIndex)
		OptionRow(
			say("סרטון פתיחה", "Opening video"),
			{ actions.change(values.with(comfort = values.comfort.copy(opening = (opening + 1) % Openings.size))) },
			detail = Openings[opening], memory = memory, key = "set/opening",
		)
		// it changes behind this page at once, so every press shows it
		val wallpaper = values.comfort.wallpaper.coerceIn(0, Wallpaper.names.lastIndex)
		OptionRow(
			say("רקע האפליקציה", "App background"),
			{ actions.change(values.with(comfort = values.comfort.copy(wallpaper = (wallpaper + 1) % Wallpaper.names.size))) },
			detail = Wallpaper.names[wallpaper], memory = memory, key = "set/wallpaper",
		)
		SectionName(say("שפה ונגישות", "Language and accessibility"))
		OptionRow(
			say("שפת האפליקציה", "App language"), { actions.change(values.with(comfort = values.comfort.inEnglish(!values.comfort.english))) },
			detail = languageName(values.comfort.english), memory = memory, key = "set/language",
		)
		if (service) OptionRow(
			say("תיאורים ופרטים", "Descriptions and details"),
			{ actions.change(values.with(comfort = values.comfort.copy(englishAbout = !values.comfort.englishAbout))) },
			detail = languageName(values.comfort.englishAbout), memory = memory, key = "set/about",
		)
		if (service) OptionRow(
			say("שמות הסרטים והסדרות", "Movie and series titles"),
			{ actions.change(values.with(comfort = values.comfort.copy(englishNames = !values.comfort.englishNames))) },
			detail = languageName(values.comfort.englishNames), memory = memory, key = "set/names",
		)
		OptionRow(
			say("נגישות", "Accessibility"), actions.accessibility,
			detail = say("גודל טקסט, ניגודיות, תנועה", "Text size, contrast, motion"), memory = memory, key = "set/access",
		)
		SectionName(say("החשבון", "Account"))
		if (service) OptionRow(say("תמונת הפרופיל", "Profile picture"), actions.picture, memory = memory, key = "set/picture")
		if (code != null) OptionRow(
			say("קוד אישי", "PIN"), actions.code, detail = if (code) say("מוגדר", "Set") else say("לא מוגדר", "Not set"), memory = memory, key = "set/code",
		)
		OptionRow(say("להתנתק מהטלוויזיה הזאת", "Sign out of this TV"), actions.signOut, memory = memory, key = "set/out")
	}
}

/** Each language by its own name, so it can be found from the other one. */
private fun languageName(english: Boolean) = if (english) "English" else "עברית" // hebrew

/** A person who has a code changes it or takes it away. */
@Composable
fun BoxScope.CodeQuestion(memory: ScreenMemory, onTask: (CodeTask) -> Unit, onClose: () -> Unit) {
	ChoiceDialog(
		say("קוד אישי", "PIN"),
		listOf(
			say("לשנות את הקוד", "Change PIN") to { onTask(CodeTask.CHANGE) },
			say("להסיר את הקוד", "Remove PIN") to { onTask(CodeTask.REMOVE) },
		),
		memory, onClose,
	)
}

/** Mockup 49. */
@Composable
fun BoxScope.AccessibilityScreen(values: SettingsValues, chrome: Chrome, memory: ScreenMemory, actions: SettingsActions) {
	val comfort = values.comfort
	val change = { next: Comfort -> actions.change(values.with(comfort = next)) }
	val size = TextSizes.indexOfFirst { it.first == comfort.textScale }.coerceAtLeast(0)
	val rows = listOf("size", "contrast", "subs", "described", "speech", "motion", "press", "stay").map { "a11y/$it" }
	SettingsPage(say("נגישות", "Accessibility"), chrome, memory, rows) {
		SectionName(say("קריאה ושמיעה", "Reading and listening"))
		Stepper(say("גודל הטקסט באפליקציה", "App text size"), TextSizes[size].second, memory, "a11y/size") { up ->
			val next = (size + if (up) 1 else -1).coerceIn(0, TextSizes.lastIndex)
			if (next != size) change(comfort.copy(textScale = TextSizes[next].first))
		}
		Toggle(say("ניגודיות גבוהה", "High contrast"), comfort.highContrast, memory, "a11y/contrast") {
			change(comfort.copy(highContrast = !comfort.highContrast))
		}
		OptionRow(
			say("כתוביות", "Subtitles"), { actions.change(values.with(subtitleSize = (values.subtitleSize + 1) % SubtitleSizes.size)) },
			detail = SubtitleSizes[values.subtitleSize.coerceIn(0, SubtitleSizes.lastIndex)], memory = memory, key = "a11y/subs",
		)
		Toggle(say("תיאור קולי, כשיש בסרט", "Audio description, when available"), comfort.audioDescription, memory, "a11y/described") {
			change(comfort.copy(audioDescription = !comfort.audioDescription))
		}
		Toggle(say("דיבור ברור יותר", "Clearer speech"), values.clearSpeech, memory, "a11y/speech") {
			actions.change(values.with(clearSpeech = !values.clearSpeech))
		}
		SectionName(say("תנועה ולחיצות", "Motion and button presses"))
		Toggle(say("פחות תנועה על המסך", "Less motion on screen"), comfort.lessMotion, memory, "a11y/motion") {
			change(comfort.copy(lessMotion = !comfort.lessMotion))
		}
		OptionRow(
			say("משך לחיצה ארוכה", "Long press duration"), { change(comfort.copy(longLongPress = !comfort.longLongPress)) },
			detail = if (comfort.longLongPress) say("ארוך יותר", "Longer") else say("רגיל", "Regular"), memory = memory, key = "a11y/press",
		)
		Toggle(say("הודעות נשארות עד שלוחצים", "Messages stay until you press a button"), comfort.messagesStay, memory, "a11y/stay") {
			change(comfort.copy(messagesStay = !comfort.messagesStay))
		}
	}
}

/** Mockup 48. */
@Composable
fun BoxScope.AboutScreen(version: String, chrome: Chrome, memory: ScreenMemory, actions: SettingsActions) {
	val palette = LocalPalette.current
	SettingsPage(say("אודות IDANFLIX", "About IDANFLIX"), chrome, memory, listOf("about/licences", "about/privacy")) {
		Label(say("אפליקציית צפייה לטלוויזיה, שמתחברת לשרת Jellyfin.", "A TV app for watching from a Jellyfin server."), size = 34.sp)
		Spacer(Modifier.height(24.dp))
		Label(say("גרסה $version", "Version $version"), color = palette.t2, lines = 1)
		Label(say("פרטי הסרטים והתמונות מגיעים מ-TMDB.", "Movie details and pictures come from TMDB."), color = palette.t2)
		Label(
			"This product uses the TMDB API but is not endorsed or certified by TMDB.",
			color = palette.t2, direction = TextDirection.Ltr,
		)
		Spacer(Modifier.height(32.dp))
		OptionRow(say(
			"רישיונות וקוד המקור", "Licenses and source code",
		), actions.licences, Modifier.width(520.dp), memory = memory, key = "about/licences")
		OptionRow(say("פרטיות", "Privacy"), actions.privacy, Modifier.width(520.dp), memory = memory, key = "about/privacy")
	}
}

/** Where the source code of every version is. */
const val SOURCE = "github.com/GoffieFlix/idanflix-tv"

/** The page with the privacy statement, the deletion request and the only way to get in touch. */
const val CONTACT = "goffieflix.github.io/idanflix-tv"

/** The address inside a Hebrew sentence: left to right, and the punctuation around it stays in place. */
private const val CONTACT_IN_HEBREW = "\u2066$CONTACT\u2069"

val SourceOffer get() = say(
	"האפליקציה מבוססת על Jellyfin for Android TV, גרסה 0.20.3, ושונתה בשביל IDANFLIX. " +
		"היא תוכנה חופשית וניתנת ללא אחריות.\n\n" +
		"במשך שלוש שנים לפחות מיום קבלת הגרסה, כל אדם יכול לקבל את קוד המקור המלא שלה, ללא תשלום. " +
		"הקוד נמצא כאן: \u2066$SOURCE\u2069. אפשר גם לבקש אותו בעמוד: $CONTACT_IN_HEBREW.",
	"This app is based on Jellyfin for Android TV, version 0.20.3, and was changed for IDANFLIX. " +
		"It is free software and comes with no warranty.",
)

val SourceOfferEnglish = "For at least three years from the date you received this version, anyone may obtain " +
	"its complete corresponding source code, free of charge. It is here: $SOURCE. You can also ask for it at: $CONTACT."

private val Privacy get() = say(
	"""
IDANFLIX היא אפליקציה שמתחברת לשרת פרטי. מי שמפעיל את השרת הוא מנהל השירות.

מה נשמר
• שם הפרופיל, התמונה וההגדרות.
• מה נצפה, מתי ועד איפה, מה סומן באהבתי ומה נוסף לרשימה.
• דיווחים על תקלות, דגם הטלוויזיה, גרסת האפליקציה ופרטי קריסה.
• מספר הטלפון של מי שמקבל הודעות בוואטסאפ.

למה
• כדי להמשיך כל סרט מהמקום שבו הוא נעצר ולהציע תכנים שמתאימים לכל אחד.
• כדי להבין אילו תכנים מבוקשים, ולהכין למנהל השירות סטטיסטיקה ודוחות, גם על מה שכל בית מעדיף לראות.
• כדי לתקן תקלות ולשפר את הביצועים.
• כדי לשלוח הודעות שביקשתם.

הסכמה
• הגרסה הזאת מיועדת למבוגרים בלבד, ואין בה פרופילי ילדים.
• נתוני צפייה נאספים רק אחרי שכל אדם אישר בעצמו, לפני הצפייה הראשונה.
• אפשר לבטל את ההסכמה בכל זמן, בעמוד הזה או בבקשה ממנהל השירות. אחרי הביטול הפרופיל נסגר עד לאישור חדש, ומה שכבר נשמר נשאר עד שמבקשים למחוק אותו.

מי רואה
• מנהל השירות יכול לראות מה צופים בכל בית ובכל פרופיל, ואת הדיווחים.
• המידע לא נמכר ולא משמש לפרסום.
• הודעות בוואטסאפ עוברות דרך וואטסאפ, וטריילרים נפתחים ביוטיוב. על שניהם חלים כללי הפרטיות שלהם.

איפה וכמה זמן
• המידע נשמר בשרת של השירות ובגיבויים שלו. עותק מוצפן של הגיבויים נשמר ב-Google Drive.
• אין הגבלת זמן קבועה: היסטוריית הצפייה נשארת בשרת גם אחרי שפרופיל נסגר. אפשר לבקש למחוק אותה.
• אחרי מחיקה נשארת סטטיסטיקה כללית שכבר כוללת את הצפיות, בלי שם. מידע ישן על צפייה יכול להישאר גם ביומן הפעילות של השרת, בקובצי יומן ישנים ובגיבויים.

שאלות ובקשות
• אפשר לפנות בכל זמן דרך העמוד $CONTACT_IN_HEBREW, גם כדי לדעת מה נשמר עליכם, לתקן אותו או לבקש למחוק את היסטוריית הצפייה.
""",
	"""
IDANFLIX is an app that connects to a private server. Whoever runs that server runs the service.

What is kept
• The profile name, picture and settings.
• What was watched, when and how far, what was marked as liked and what was added to the list.
• Problem reports, the TV model, the app version and crash details.
• The phone number of anyone who gets WhatsApp messages.

Why
• To continue every movie from where it stopped and to suggest things that suit each person.
• To understand which titles are in demand, and to prepare statistics and reports for whoever runs the service, including what each household prefers to watch.
• To fix problems and improve performance.
• To send the messages you asked for.

Consent
• This version is for adults only and has no children's profiles.
• Viewing data is collected only after each person has agreed themselves, before the first viewing.
• You can take back your consent at any time, on this page or by asking whoever runs the service. The profile then closes until you agree again, and what was already kept stays until you ask to delete it.

Who sees it
• Whoever runs the service can see what is watched in every household and every profile, and the problem reports.
• The information is not sold and is not used for advertising.
• WhatsApp messages go through WhatsApp, and trailers open on YouTube. The privacy rules of each apply to them.

Where and for how long
• The information is kept on the service's server and in its backups. An encrypted copy of the backups is kept on Google Drive.
• There is no fixed time limit: the viewing history stays on the server even after a profile is closed. You can ask to delete it.
• After deletion, general statistics that already include the viewing remain, without names. Old information about viewing can also stay in the server's activity log, in old log files and in the backups.

Questions and requests
• You can get in touch at any time through the page $CONTACT, also to find out what is kept about you, to correct it or to ask to delete your viewing history.
""",
).trim()

/** A page of words, scrolled with up and down. [below] stays under them; Down reaches it from the end of the words. */
@Composable
private fun ReadingPage(
	key: String,
	title: String,
	memory: ScreenMemory,
	below: (@Composable () -> Unit)? = null,
	words: @Composable () -> Unit,
) {
	val scroll = rememberScrollState()
	val scope = rememberCoroutineScope()
	LaunchedEffect(Unit) { memory.focus(key) }
	Column(
		Modifier.fillMaxSize().padding(horizontal = 96.dp, vertical = 54.dp),
		verticalArrangement = Arrangement.spacedBy(24.dp),
	) {
		Column(
			Modifier.fillMaxWidth().weight(1f)
				.remembered(memory, key)
				.onKeyEvent {
					if (below != null && it.key == Key.DirectionDown && !scroll.canScrollForward) return@onKeyEvent false
					val step = when (it.key) {
						Key.DirectionDown -> SCROLL_STEP
						Key.DirectionUp -> -SCROLL_STEP
						else -> return@onKeyEvent false
					}
					if (it.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollTo(scroll.value + step) }
					true
				}
				.focusable()
				.verticalScroll(scroll),
			verticalArrangement = Arrangement.spacedBy(16.dp),
		) {
			Label(title, size = 72.sp, serif = true, weight = FontWeight.Medium)
			words()
		}
		below?.invoke()
	}
}

/** The offer of our source code, the source credit and the licences. [licence] is the text of the GPL and the rest. */
@Composable
fun LicencesScreen(licence: String, memory: ScreenMemory) {
	val palette = LocalPalette.current
	ReadingPage("licence", say("רישיונות וקוד המקור", "Licenses and source code"), memory) {
		Label(SourceOffer)
		Label(SourceOfferEnglish, direction = TextDirection.Ltr)
		Label(
			say(
				"הרישיון: האפליקציה כולה מופצת לפי GNU GPL גרסה 3, כי רכיב אחד בה, media3-ffmpeg-decoder, ניתן רק לפי הגרסה הזאת. " +
					"הקוד של jellyfin-androidtv, מאת תורמי פרויקט Jellyfin, פורסם לפי גרסה 2. שני הנוסחים המלאים נמצאים כאן למטה.",
				"License: the app as a whole is distributed under the GNU GPL version 3, because one part of it, media3-ffmpeg-decoder, " +
					"is available only under that version. The code of jellyfin-androidtv, by the contributors of the Jellyfin project, " +
					"was published under version 2. Both full texts are below.",
			),
		)
		Label(
			"Based on jellyfin-androidtv v0.20.3, Copyright (C) Jellyfin contributors, " +
				"https://github.com/jellyfin/jellyfin-androidtv , published under the GNU General Public License, version 2. " +
				"Changed for IDANFLIX since 24 December 2026.",
			color = palette.t2, direction = TextDirection.Ltr,
		)
		Label(licence, size = 26.sp, color = palette.t2, direction = TextDirection.Ltr)
	}
}

/** [request]: what came of asking to delete the viewing history; null while there is no such choice. [onTakeBack]: only for a grown person, about themselves. */
@Composable
fun PrivacyScreen(memory: ScreenMemory, request: HistoryRequest? = null, onTakeBack: (() -> Unit)? = null, onDelete: () -> Unit = {}) {
	val said = when (request) {
		HistoryRequest.NOTED -> say(
			"הבקשה למחוק את היסטוריית הצפייה שלך נרשמה.",
			"Your request to delete your viewing history was recorded.",
		)
		HistoryRequest.ASKED -> say(
			"הבקשה למחוק את היסטוריית הצפייה שלך בטיפול.",
			"Your request to delete your viewing history is being handled.",
		)
		HistoryRequest.REFUSED -> say(
			"הבקשה למחוק את היסטוריית הצפייה לא אושרה. אפשר לפנות למנהל השירות, או לבקש שוב.",
			"Your request to delete your viewing history wasn't approved. You can contact the service or ask again.",
		)
		else -> null
	}
	val below: (@Composable () -> Unit)? = if (request == null && onTakeBack == null) null else {
		{
			Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
				said?.let { Label(it, color = LocalPalette.current.t2) }
				if (request == HistoryRequest.NONE || request == HistoryRequest.REFUSED) OptionRow(
					say("למחוק את היסטוריית הצפייה שלי", "Delete my viewing history"), onDelete, Modifier.width(760.dp),
					memory = memory, key = "privacy/delete",
				)
				onTakeBack?.let {
					OptionRow(
						say("לבטל את ההסכמה שלי", "Take back my consent"), it, Modifier.width(760.dp),
						memory = memory, key = "privacy/back",
					)
				}
			}
		}
	}
	ReadingPage("privacy", say("פרטיות ב-IDANFLIX", "Privacy in IDANFLIX"), memory, below) { Label(Privacy) }
}

/** The safe answer comes first. */
@Composable
fun BoxScope.DeleteHistoryQuestion(memory: ScreenMemory, onDelete: () -> Unit, onClose: () -> Unit) = ChoiceDialog(
	say("למחוק את היסטוריית הצפייה?", "Delete your viewing history?"),
	listOf(say("להשאיר הכול", "Keep everything") to onClose, say("לבקש מחיקה", "Ask to delete") to onDelete),
	memory, onClose,
	text = say(
		"הבקשה תעבור לטיפול של מנהל השירות, וייתכן שיפנו אליך לפני המחיקה. אחרי המחיקה יתאפסו מה שצפית בו, \"להמשיך לצפות\" וההמלצות שלך. אי אפשר לשחזר. " +
			"מה שתצפו בו אחרי ששלחתם את הבקשה נשאר, גם בכותרים שכבר ראיתם לפני כן.",
		"The service will handle the request, and may contact you before deleting. Deleting resets what you've watched, \"Continue watching\" and your " +
			"recommendations. It can't be undone. What you watch after sending the request stays, including titles you had already watched before.",
	),
)

/** The safe answer comes first. */
@Composable
fun BoxScope.TakeBackQuestion(memory: ScreenMemory, onTakeBack: () -> Unit, onClose: () -> Unit) = ChoiceDialog(
	say("לבטל את ההסכמה?", "Take back your consent?"),
	listOf(say("להשאיר", "Keep it") to onClose, say("לבטל את ההסכמה", "Take it back") to onTakeBack),
	memory, onClose,
	text = say(
		"הפרופיל ייסגר, ויהיה אפשר לצפות בו שוב רק אחרי אישור חדש. מה שכבר נשמר לא נמחק. כדי למחוק אותו, מבקשים למחוק את היסטוריית הצפייה.",
		"The profile will close, and you can watch in it again only after agreeing again. What was already kept isn't deleted. " +
			"To delete it, ask to delete your viewing history.",
	),
)

private const val SCROLL_STEP = 400
