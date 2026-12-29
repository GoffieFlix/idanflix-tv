package org.jellyfin.androidtv.idanflix.player

import androidx.activity.compose.LocalActivity
import org.jellyfin.androidtv.idanflix.app.Curtain
import org.jellyfin.androidtv.idanflix.ui.Act
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.idanflix.app.Frame
import org.jellyfin.androidtv.idanflix.app.Opening
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.SeriesTracks
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.HebrewSubtitles
import org.jellyfin.androidtv.idanflix.data.Language
import org.jellyfin.androidtv.idanflix.data.Words
import org.jellyfin.androidtv.idanflix.data.compact
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.idanflix.ui.ActionButton
import org.jellyfin.androidtv.idanflix.ui.Art
import org.jellyfin.androidtv.idanflix.ui.Glyphs
import org.jellyfin.androidtv.idanflix.ui.Label
import org.jellyfin.androidtv.idanflix.ui.LocalPalette
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.VideoQueueManager
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.NextUpBehavior
import androidx.compose.ui.platform.LocalView
import org.jellyfin.sdk.model.UUID
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaStreamType
import org.koin.compose.koinInject

private const val COUNTDOWN = 12

/** Why the person should decide, instead of a countdown (spec 5 and 13); null when there is nothing to say. */
fun beforeNext(before: BaseItemDto?, next: BaseItemDto, off: Set<String> = emptySet(), english: Boolean = false): String? {
	if (next.id.compact() in off) return say("הפרק הבא לא זמין כרגע", "The next episode isn't available right now")
	val streams = next.mediaSources?.firstOrNull()?.mediaStreams ?: next.mediaStreams.orEmpty()
	val hebrew = streams.any {
		(it.type == MediaStreamType.SUBTITLE || it.type == MediaStreamType.AUDIO) && HebrewSubtitles.isHebrew(it.language)
	}
	if (streams.isNotEmpty() && !hebrew && !english) return say(
		"לפרק הזה אין עדיין כתוביות בעברית", "This episode doesn't have Hebrew subtitles yet",
	)
	val last = before?.indexNumber
	val number = next.indexNumber
	if (last != null && number != null && before.parentIndexNumber == next.parentIndexNumber) {
		val after = (before.indexNumberEnd ?: last) + 1
		if (number > after) return say("פרק $after חסר, הבא הוא פרק $number", "Episode $after is missing, next is episode $number")
	}
	return null
}

/** Mockup 11, after an episode: in place of upstream's next-up page. */
@Composable
fun NextEpisode(id: UUID) {
	val navigation = koinInject<NavigationRepository>()
	val data = koinInject<Content>()
	val queue = koinInject<VideoQueueManager>()
	val preferences = koinInject<UserPreferences>()
	val users = koinInject<UserRepository>()
	val memory = remember { ScreenMemory() }
	val view = LocalView.current
	val activity = LocalActivity.current
	var item by remember { mutableStateOf<BaseItemDto?>(null) }
	LaunchedEffect(id) {
		item = data.item(id.compact())
		if (item == null) navigation.goBack()
	}
	Frame(remember { data.comfort() }, token = { null }) {
		val next = item ?: return@Frame
		val before = remember(next) {
			queue.getCurrentVideoQueue().getOrNull(queue.getCurrentMediaPosition() - 1)
		}
		NextCard(
			// a film in two parts has no numbers
			line = Words.episode(next.parentIndexNumber, next.indexNumber).ifEmpty { next.name.orEmpty() },
			picture = data.backdrop(data.card(next), 1920),
			note = remember(next, Language.english) {
				// a person who reads English, or wants no subtitles, is not stopped because the Hebrew is missing
				val language = users.currentUser.value?.configuration?.subtitleLanguagePreference
				beforeNext(before, next, data.off,
					language?.startsWith("en") == true || data.comfort().subtitles != Comfort.SUBTITLES_HEBREW ||
						SeriesTracks.withoutHebrew(next.seriesId))
			},
			byItself = remember { preferences[UserPreferences.nextUpBehavior] != NextUpBehavior.DISABLED },
			covered = { Opening.playing || !view.hasWindowFocus() },
			memory = memory,
			start = {
				activity?.let { Curtain.raise(it, Curtain.Scene(Act.HOLD, data.card(next), null, data.comfort()) { null }) }
				navigation.navigate(Destinations.videoPlayer(0), true)
			},
			later = { navigation.goBack() },
		)
	}
}

@Composable
fun BoxScope.NextCard(
	line: String,
	picture: String?,
	note: String?,
	memory: ScreenMemory,
	start: () -> Unit,
	later: () -> Unit,
	/** Off in the settings: the card stays, without a countdown. */
	byItself: Boolean = true,
	/** Nothing starts under something else: the opening, the dark screen of auto-off, a parent's message. */
	covered: () -> Boolean = { false },
) {
	val palette = LocalPalette.current
	var left by remember { mutableIntStateOf(COUNTDOWN) }
	var gone by remember { mutableStateOf(false) }
	// one start, whether the count or a fast double press got there first
	val go = {
		if (!gone) {
			gone = true
			start()
		}
	}
	val owner = LocalLifecycleOwner.current
	LaunchedEffect(note) {
		memory.focus("next/start")
		if (note != null || !byItself) return@LaunchedEffect
		// nothing starts after Home: the count stands while the app is away
		owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
			while (left > 0) {
				delay(1_000)
				if (covered()) continue
				left--
				if (left == 0) go()
			}
		}
	}
	Art(picture, Modifier.matchParentSize())
	Box(Modifier.matchParentSize().background(Color(0x59101113)))
	// Alignment.BottomEnd is the bottom left
	Column(
		Modifier.align(Alignment.BottomEnd).padding(end = 96.dp, bottom = 80.dp).width(760.dp)
			.clip(RoundedCornerShape(18.dp)).background(Color(0xFF17191C)).padding(28.dp),
	) {
		Art(picture, Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(12.dp)))
		Label(
			note ?: when {
				!byItself -> say("הפרק הבא", "Next episode")
				left == 1 -> say("הפרק הבא מתחיל בעוד שנייה", "Next episode starts in 1 second")
				else -> say("הפרק הבא מתחיל בעוד $left שניות", "Next episode starts in $left seconds")
			},
			Modifier.padding(top = 24.dp), size = 28.sp, color = palette.t2,
		)
		Label(line, Modifier.padding(top = 4.dp, bottom = 24.dp), size = 48.sp, serif = true, lines = 1)
		Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
			ActionButton(
				say("להתחיל עכשיו", "Start now"), go, glyph = Glyphs.PLAY, filledGlyph = true, memory = memory, key = "next/start",
			)
			ActionButton(say("לא עכשיו", "Not now"), later, memory = memory, key = "next/later")
		}
	}
}
