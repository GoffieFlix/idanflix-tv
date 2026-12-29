package org.jellyfin.androidtv.idanflix.app

import org.jellyfin.androidtv.idanflix.ui.Act
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import android.view.ViewGroup
import android.view.LayoutInflater
import android.os.Bundle
import org.jellyfin.sdk.model.api.PersonKind
import org.jellyfin.androidtv.idanflix.data.Actor
import org.jellyfin.androidtv.idanflix.data.ahead
import org.jellyfin.androidtv.idanflix.data.expected
import org.jellyfin.androidtv.idanflix.data.standing
import org.jellyfin.androidtv.idanflix.ui.RECAP_WRONG
import org.jellyfin.androidtv.idanflix.data.wrongRecap
import org.jellyfin.androidtv.idanflix.data.SeasonRecap
import org.jellyfin.androidtv.idanflix.data.Reports
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import org.jellyfin.androidtv.idanflix.data.HebrewState
import org.jellyfin.androidtv.idanflix.data.Translating
import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.androidtv.auth.repository.AuthenticationRepository
import org.jellyfin.androidtv.auth.model.AuthenticatedState
import org.jellyfin.androidtv.auth.model.AutomaticAuthenticateMethod
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.HebrewSubtitles
import org.jellyfin.androidtv.idanflix.data.SharedCard
import org.jellyfin.androidtv.idanflix.data.Words
import org.jellyfin.androidtv.idanflix.data.compact
import org.jellyfin.androidtv.idanflix.ui.ChoiceDialog
import org.jellyfin.androidtv.idanflix.ui.Episode
import org.jellyfin.androidtv.idanflix.ui.Season
import org.jellyfin.androidtv.idanflix.ui.TitleActions
import org.jellyfin.androidtv.idanflix.ui.TitlePage
import org.jellyfin.androidtv.idanflix.ui.TitleScreen
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.util.sdk.TrailerUtils
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.koin.android.ext.android.inject
import java.util.UUID
import org.jellyfin.androidtv.idanflix.data.say

private const val TICKS_PER_MINUTE = 600_000_000L
private const val HEBREW_AGAIN_MILLIS = 60_000L
private const val STATE_WAIT_MILLIS = 1_000L
private const val CAST = 15

/** The band of the title and its buttons. */
private const val HEADER = 1

/** "Together or only me?" for a series this person started in a shared profile. */
private class Ask(val series: String, val name: String, val card: SharedCard, val play: () -> Unit)

/** The page of a film or a series. An episode's id opens its series. */
class TitlePageFragment : IdanPage() {
	private val authentication: AuthenticationRepository by inject()
	private val hebrewStates: Translating by inject()

	private var page by mutableStateOf<TitlePage?>(null)
	private var ask by mutableStateOf<Ask?>(null)
	private var recaps by mutableStateOf(emptyList<SeasonRecap>())
	private var episodes = emptyList<BaseItemDto>()
	private var ahead = emptyList<BaseItemDto>()
	private var comingSeason: Int? = null
	private var item: BaseItemDto? = null
	private var hebrew: HebrewState? = null

	private var choosing by mutableStateOf(false)

	override fun forget() {
		super.forget()
		choosing = false
		page = null
		ask = null
		recaps = emptyList()
		episodes = emptyList()
		ahead = emptyList()
		hebrew = null
	}

	override suspend fun load() {
		val asked = arguments?.getString("ItemId")?.toUUIDOrNull() ?: return
		// which episodes are grey while the extra library is off; a service that hangs holds nothing up
		val greyed = viewLifecycleOwner.lifecycleScope.async { if (page == null) withTimeoutOrNull(STATE_WAIT_MILLIS) { greyed().await() } else soon(STATE_WAIT_MILLIS) { data.availability() } }
		val parts = if (page == null) aheadOf(asked.compact()).await() else readTitle(asked.compact())
		afterMovement()
		val title = parts?.item
		if (title == null) {
			if (page != null && data.gone(asked.compact())) {
				context?.let { Toast.makeText(it, say("לא זמין יותר", "No longer available"), Toast.LENGTH_LONG).show() }
				navigation.reset(Destinations.home, true)
				return
			}
			if (page == null) {
				// on the way out: this page's own message would leave with it
				val sorry = say("לא הצלחנו לפתוח את הדף. נסו שוב בעוד רגע", "We couldn't open the page. Try again in a moment")
				context?.let { Toast.makeText(it, sorry, Toast.LENGTH_LONG).show() }
				// opened from the TV's own home screen there is nothing to go back to
				if (!navigation.goBack()) navigation.reset(Destinations.home, true)
			}
			return
		}
		item = title
		greyed.await()
		val episodes = parts.episodes
		val next = parts.next
		this.episodes = episodes
		comingSeason = next?.parentIndexNumber
		val token = data.userId?.let(household::token)
		if (token != null) viewLifecycleOwner.lifecycleScope.launch {
			val found = seasonRecaps.of(token, title.id.compact())
			afterMovement()
			recaps = found
		}
		// the page does not wait for a service that hangs: what it says comes in when it comes
		val question = token?.takeIf { parts.hebrew == null }
			?.let { viewLifecycleOwner.lifecycleScope.async { hebrewStates.state(it, title.id.compact(), data.words()) } }
		parts.hebrew?.let { hebrew = it }
		if (title.type == BaseItemKind.SERIES) viewLifecycleOwner.lifecycleScope.launch {
			val found = ahead(data.notHere(title.id), episodes)
			afterMovement()
			if (item !== title || found.map { it.id } == ahead.map { it.id }) return@launch
			ahead = found
			page = build(title, episodes, next, page?.similar, hebrew)
		}
		page = build(title, episodes, next, page?.similar, hebrew)
		val similar = data.similar(title.id.compact()) ?: page?.similar
		afterMovement()
		page = build(title, episodes, next, similar, hebrew)
		// not said this time (null): nothing is known now, so nothing is shown
		var state = parts.hebrew ?: question?.await()
		afterMovement()
		hebrew = state
		page = build(title, episodes, next, similar, state)
		// spec 4.4b: when the Hebrew arrives, an open page says so within a minute
		// ponytail: a question a minute while the page is open; a push from the server if that ever weighs
		while (token != null && (state?.translating == true || state?.episodes?.containsValue("translating") == true)) {
			delay(HEBREW_AGAIN_MILLIS)
			state = hebrewStates.state(token, title.id.compact(), data.words()) ?: state
			afterMovement()
			hebrew = state
			page = build(title, episodes, next, similar, state)
		}
	}

	private fun build(
		title: BaseItemDto,
		episodes: List<BaseItemDto>,
		next: BaseItemDto?,
		similar: org.jellyfin.androidtv.idanflix.data.Row?,
		state: HebrewState?,
	): TitlePage {
		val series = title.type == BaseItemKind.SERIES
		// specials go last
		val held = episodes.groupBy { it.parentIndexNumber ?: 0 }
		val coming = if (series) ahead.groupBy { it.parentIndexNumber ?: 0 } else emptyMap()
		val seasons = (held.keys + coming.keys)
			.sortedBy { if (it == 0) Int.MAX_VALUE else it }
			.map { number ->
				Season(
					if (number == 0) say("ספיישלים", "Specials") else say("עונה $number", "Season $number"),
					held[number].orEmpty().map { episode(it, state?.episodes?.get(it.id.compact()) == "translating") },
					number,
					coming[number].orEmpty().map { notYet(it, title) },
				)
			}
		val minutes = (title.runTimeTicks ?: 0) / TICKS_PER_MINUTE
		val hebrew = title.mediaStreams.orEmpty()
			.any { it.type == MediaStreamType.SUBTITLE && HebrewSubtitles.isHebrew(it.language) }
		val started = (if (series) next?.userData?.playbackPositionTicks else title.userData?.playbackPositionTicks) ?: 0
		val watchedSome = episodes.any { it.userData?.played == true }
		val words = state?.title
		return TitlePage(
			card = data.card(title).let { card -> words?.name?.ifBlank { null }?.let { card.copy(name = it) } ?: card },
			facts = listOfNotNull(
				title.productionYear?.toString(),
				if (series) seasonsWord(held.size) else Words.duration(minutes).ifEmpty { null },
				(words?.genres?.ifEmpty { null } ?: title.genres)?.firstOrNull(),
				if (state?.translating == true) say("כתוביות באנגלית", "English subtitles")
				else say("כתוביות בעברית", "Hebrew subtitles").takeIf { hebrew },
				say("מדובב לעברית", "Dubbed in Hebrew").takeIf { state?.dubbed == true },
			).joinToString(" · "),
			translating = state?.translating == true,
			airs = state?.airs?.here,
			standing = standing(title, episodes, ahead, state?.airs),
			overview = words?.overview?.ifBlank { null } ?: title.overview.orEmpty(),
			playLabel = when {
				series && next != null -> (if (started > 0 || watchedSome) say("להמשיך, ", "Continue, ") else say("להתחיל, ", "Start, ")) +
					Words.episode(next.parentIndexNumber, next.indexNumber)
				started > 0 -> say("להמשיך", "Continue")
				else -> say("נגן", "Play")
			},
			seasons = seasons,
			similar = similar,
			started = started > 0 || watchedSome,
			cast = title.people.orEmpty().filter { it.type == PersonKind.ACTOR }
				.distinctBy { it.id }.take(CAST).map {
					Actor(it.id.compact(), it.name.orEmpty(), it.role.orEmpty(), data.image(it.id.compact(), "Primary", it.primaryImageTag, 240))
				},
			versions = if (series) emptyList()
			else title.mediaSources.orEmpty().map { it.name.orEmpty().ifEmpty { say("גרסה", "Version") } },
			liked = title.userData?.likes,
			inList = title.userData?.isFavorite == true,
			shared = data.userId?.let(profiles::me)?.shared == true,
			hasTrailer = context?.let { TrailerUtils.getExternalTrailerIntent(it, title) } != null,
		)
	}

	private fun seasonsWord(count: Int) = when (count) {
		0 -> null
		1 -> say("עונה אחת", "1 season")
		2 -> say("2 עונות", "2 seasons")
		else -> say("$count עונות", "$count seasons")
	}

	/** An episode that did not air yet: its number and its day, nothing to play. */
	private fun notYet(episode: BaseItemDto, series: BaseItemDto) = Episode(
		Card(
			id = episode.id.compact(), type = "episode",
			name = say("פרק ${episode.indexNumber}", "Episode ${episode.indexNumber}"),
			label = episode.premiereDate?.toLocalDate()?.let { expected(it) },
			seriesId = episode.seriesId?.compact(),
		),
		picture = data.image(episode.id.compact(), "Primary", episode.imageTags?.get(ImageType.PRIMARY), 640)
			?: data.backdrop(data.card(series)),
	)

	private fun episode(episode: BaseItemDto, translating: Boolean): Episode {
		val position = episode.userData?.playbackPositionTicks ?: 0
		val runtime = episode.runTimeTicks ?: 0
		val played = episode.userData?.played == true
		val gone = episode.id.compact() in data.off
		return Episode(
			Card(
				id = episode.id.compact(),
				type = "episode",
				name = say("פרק ${episode.indexNumber ?: ""}", "Episode ${episode.indexNumber ?: ""}").trim(),
				unavailable = gone,
				line = when {
					gone -> say("לא זמין כרגע", "Not available right now")
					position > 0 && runtime > position -> Words.timeLeft((runtime - position) / TICKS_PER_MINUTE)
					played -> say("נצפה", "Watched")
					runtime > 0 -> (runtime / TICKS_PER_MINUTE).let { say("$it דקות", if (it == 1L) "1 minute" else "$it minutes") }
					else -> null
				},
				seriesId = episode.seriesId?.compact(),
				label = say("בתרגום", "Translating").takeIf { translating },
				progress = when {
					position > 0 && runtime > position -> position.toFloat() / runtime
					played -> 1f
					else -> null
				},
			),
			picture = data.image(episode.id.compact(), "Primary", episode.imageTags?.get(ImageType.PRIMARY), 640),
		)
	}

	/** Asks first when the spec says so, then plays. */
	private fun start(play: () -> Unit) {
		val title = item ?: return
		if (title.type != BaseItemKind.SERIES) return play()
		viewLifecycleOwner.lifecycleScope.launch {
			// only a shared profile that is signed in on this TV can be offered
			val card = soon { data.together(title.id.compact()) }.orEmpty()
				.firstOrNull { c -> c.userId.toUUIDOrNull()?.let(household::token) != null }
			if (card == null) play() else ask = Ask(title.id.compact(), title.name.orEmpty(), card, play)
		}
	}

	private fun together(question: Ask) {
		val user: UUID = question.card.userId.toUUIDOrNull() ?: return
		val context = requireContext()
		viewLifecycleOwner.lifecycleScope.launch {
			// a profile with a code opens only through "who is watching"
			if (household.list().any { it.id == user && it.hasPin }) return@launch switchTo(user.toString())
			val server = household.server()
			val member = server?.let(household::members)?.firstOrNull { it.id == user }
			if (server == null || member == null) return@launch playItem(context, null)
			var entered = false
			authentication.authenticate(server, AutomaticAuthenticateMethod(member)).collect { entered = it is AuthenticatedState }
			when {
				entered -> item?.let { shown ->
					withHebrew(shown.id.compact(), shown.name.orEmpty()) {
						viewLifecycleOwner.lifecycleScope.launch {
							val next = data.upNext(shown.id)
							beforeSeason(next) { playItem(context, next?.id) }
						}
					}
				}
				// the move stopped half way and nobody is signed in: choose again
				data.userId == null -> switchTo("")
				else -> playItem(context, null)
			}
		}
	}

	private fun playTitle() {
		start {
			val title = item ?: return@start
			val series = title.type == BaseItemKind.SERIES
			withRecap(title.id.compact().takeIf { series }, title.name.orEmpty(), { data.upNext(title.id) }) {
				withHebrew(title.id.compact(), title.name.orEmpty()) {
					viewLifecycleOwner.lifecycleScope.launch {
						val found = if (series) data.upNext(title.id) else data.item(title.id.compact())
						beforeSeason(found) { playItem(requireContext(), found?.id, name = title.name.orEmpty()) }
					}
				}
			}
		}
	}

	private fun playEpisode(card: Card) = start {
		val id = card.id ?: return@start
		val name = item?.name.orEmpty()
		val episode = episodes.firstOrNull { it.id.compact() == id }
		withHebrew(id, name) {
			// card.start is 0 for "from the start", which asks nothing first; else empty and the kept place counts
			val play = { playItem(requireContext(), id.toUUIDOrNull(), card.start, name) }
			if (card.start == null) beforeSeason(episode, play) else play()
		}
	}

	/** A season's recap leads to its first episode, a sequel's to the film. */
	private fun watchRecap(recap: SeasonRecap) {
		if (recap.season == 0) return showRecap(recap) { playTitle() }
		val first = episodes.firstOrNull { it.parentIndexNumber == recap.season && it.indexNumber == 1 }
		showRecap(recap) { playItem(requireContext(), first?.id, name = item?.name.orEmpty()) }
	}

	private suspend fun report(reason: String): String {
		val id = item?.id?.compact() ?: return Reports.FAILED
		if (reason != RECAP_WRONG) return reports.report(data.userId, id, reason)
		val token = data.userId?.let(household::token)
		val wrong = wrongRecap(recaps, recapWatched, comingSeason)
		if (token == null || wrong == null || !seasonRecaps.wrong(token, wrong)) return Reports.FAILED
		recaps = recaps.filterNot { it.id == wrong }
		return say("תודה, התקציר הוסר", "Thanks, the recap was removed")
	}

	/** The picture this page grew out of; on the way back it returns into its card. */
	private var grown: Curtain.Scene? = null
	internal val shrinksBack get() = grown?.let { it.from != null && memory.band <= HEADER && !it.comfort.lessMotion } == true

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) = super.onCreateView(inflater, container, savedInstanceState).also {
		if (grown == null) grown = Curtain.scene?.takeIf { scene -> scene.act == Act.GROW }
	}

	override fun onStop() {
		val scene = grown
		val activity = activity
		if (scene != null && activity != null && (Curtain.scene == null || Curtain.scene === scene)) {
			// back, with the picture still on the screen: not from under a list that was scrolled, nor out of the app
			if (isRemoving && shrinksBack)
				Curtain.raise(activity, Curtain.Scene(Act.SHRINK, scene.card, scene.from, scene.comfort, scene.token))
			else Curtain.leave(scene)
		}
		super.onStop()
	}

	@Composable
	override fun BoxScope.Screen() {
		val drawn = page != null
		LaunchedEffect(drawn) {
			if (!drawn) return@LaunchedEffect
			pictured = page?.card
			// drawn once, so there is something under the picture when it goes
			withFrameNanos { }
			withFrameNanos { }
			grown?.let(Curtain::leave)
		}
		val chrome = chrome()
		TitleScreen(
			page, chrome, memory, window,
			TitleActions(
				play = ::playTitle,
				playEpisode = ::playEpisode,
				notYet = { window.message = say("הפרק עוד לא כאן", "This episode isn't here yet") },
				trailer = {
					val intent = item?.let { TrailerUtils.getExternalTrailerIntent(requireContext(), it) }
					try {
						if (intent != null) startActivity(intent)
					} catch (_: ActivityNotFoundException) {
						window.message = say("אין בטלוויזיה אפליקציה שמנגנת את הקדימון", "This TV has no app that plays trailers")
					}
				},
				list = { on -> change { data.favorite(it, on) } },
				like = { likes -> change { data.like(it, likes) } },
				report = ::report,
				recap = ::watchRecap,
				actor = { navigation.navigate(personDestination(it)) },
				versions = {
					choosing = true
					memory.focus("dialog/0")
				},
			),
			cardActions(start = { card ->
				if (episodes.any { it.id.compact() == card.id }) playEpisode(card)
				else viewLifecycleOwner.lifecycleScope.launch { play(card) }
			}),
			recaps,
		)
		val name = item?.name.orEmpty()
		if (choosing) {
			val close = {
				choosing = false
				memory.focus("title/version")
			}
			ChoiceDialog(
				say("איזו גרסה?", "Which version?"),
				item?.mediaSources.orEmpty().map { source ->
					source.name.orEmpty().ifEmpty { say("גרסה", "Version") } to {
						close()
						withHebrew(source.id.orEmpty(), name) { playItem(requireContext(), item?.id, name = name, version = source.id) }
					}
				},
				memory, close, text = name,
			)
		}
		ask?.let { question ->
			val close = {
				ask = null
				memory.focus("title/play")
			}
			ChoiceDialog(
				say("התחלתם את ${question.name} ביחד", "You started ${question.name} together"),
				listOf(
					say("ביחד, בפרופיל ${question.card.name}", "Together, as ${question.card.name}") to {
						close()
						together(question)
					},
					say("רק אני", "Just me") to {
						close()
						viewLifecycleOwner.lifecycleScope.launch { data.onlyMe(question.series) }
						question.play()
					},
				),
				memory, close,
				text = say(
					"איך לצפות עכשיו? נשאל רק פעם אחת על הסדרה הזאת.",
					"How do you want to watch now? We only ask once for this series.",
				),
				details = listOf(null, say("המקום שלכם ביחד יישמר", "Your place together is kept")),
			)
		}
	}

	private fun change(action: suspend (String) -> Boolean) {
		val id = item?.id?.compact() ?: return
		viewLifecycleOwner.lifecycleScope.launch {
			if (action(id)) reload() else window.message = say("לא הצלחנו. נסו שוב מאוחר יותר", "That didn't work. Try again later")
		}
	}
}

