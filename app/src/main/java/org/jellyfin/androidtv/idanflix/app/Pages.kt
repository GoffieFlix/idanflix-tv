package org.jellyfin.androidtv.idanflix.app

import android.animation.Animator
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import coil3.ImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.transformations
import org.jellyfin.androidtv.idanflix.ui.Veil
import java.util.UUID
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Greyed
import org.jellyfin.androidtv.idanflix.data.Household
import org.jellyfin.androidtv.idanflix.data.Previous
import org.jellyfin.androidtv.idanflix.data.Profile
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.idanflix.data.Reports
import org.jellyfin.androidtv.idanflix.data.Extras
import org.jellyfin.androidtv.idanflix.data.SeasonRecap
import org.jellyfin.androidtv.idanflix.data.SeasonRecaps
import org.jellyfin.androidtv.idanflix.data.SeriesTracks
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.data.TitleParts
import org.jellyfin.androidtv.idanflix.data.Titles
import org.jellyfin.androidtv.idanflix.data.Translating
import org.jellyfin.androidtv.idanflix.data.Words
import org.jellyfin.androidtv.idanflix.data.compact
import org.jellyfin.androidtv.idanflix.data.endOf
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.idanflix.data.startsSeason
import org.jellyfin.androidtv.idanflix.data.weeksAway
import org.jellyfin.androidtv.idanflix.ui.Act
import org.jellyfin.androidtv.idanflix.ui.AwayDialog
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.CardMenuState
import org.jellyfin.androidtv.idanflix.ui.ChoiceDialog
import org.jellyfin.androidtv.idanflix.ui.Chrome
import org.jellyfin.androidtv.idanflix.ui.EnglishOrWait
import org.jellyfin.androidtv.idanflix.ui.LocalMovingPage
import org.jellyfin.androidtv.idanflix.ui.LocalPageBar
import org.jellyfin.androidtv.idanflix.ui.LocalPageOwner
import org.jellyfin.androidtv.idanflix.ui.LocalRest
import org.jellyfin.androidtv.idanflix.ui.LocalUserBounds
import org.jellyfin.androidtv.idanflix.ui.ProfileEntry
import org.jellyfin.androidtv.idanflix.ui.RecapScreen
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.jellyfin.androidtv.idanflix.ui.Tab
import org.jellyfin.androidtv.idanflix.ui.WhereDialog
import org.jellyfin.androidtv.idanflix.ui.entersWhereItWas
import org.jellyfin.androidtv.ui.navigation.Destination
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.startup.StartupActivity
import org.jellyfin.androidtv.util.PlaybackHelper
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.koin.android.ext.android.inject

private const val HEBREW_WAIT_MILLIS = 2_500L
// the two questions before a series share the time of one
private const val RECAP_WAIT_MILLIS = 1_500L
private const val TOO_SOON_MILLIS = 700L

/** The tab the focus rests on while its page opens; the page itself takes it. */
private var reached: Tab? = null

/** Asks StartupActivity to move to this profile (PIN included) and come back to a fresh home. */
const val EXTRA_SWITCH_TO = "IdanflixSwitchTo"

/** With it: "who is watching" opens with the choices of this profile (the pencil beside a name). */
const val EXTRA_EDIT = "IdanflixEdit"

/**
 * One of our screens inside the upstream MainActivity. The fragment instance outlives its view, so the focus and
 * the loaded content are still there on the way back.
 */
abstract class IdanPage : Fragment() {
	private var nameBounds: Rect? = null
	internal var motion: PageMotion? = null
	internal val movement get() = memory.movement
	internal val pageTab get() = ownTab
	internal val inEnglish get() = comfort.english
	internal val barOwner get() = this
	internal val lessMotion get() = comfort.lessMotion

	/** What this person sees behind the page, also before the page is there. */
	internal fun groundWanted() = data.comfort()
	internal val sharesBar get() = profileOrigin(this) == null && this !is SettingsPageFragment &&
		this !is TitlePageFragment && this !is FinishedPage && this !is GamePage

	/** A completed read waits while its page, or the contents below a bar, move. */
	protected suspend fun afterMovement() {
		currentCoroutineContext().ensureActive()
		memory.movement.await()
		currentCoroutineContext().ensureActive()
	}

	/** While one page goes and the other comes no page may have the focus, and a key would reach nobody. */
	internal fun beforeKey() {
		view?.let { if (!it.hasFocus()) it.requestFocus() }
		memory.arrived()
	}

	internal fun restoreFocus() {
		(memory.wanted ?: memory.focused)?.let(memory::take)
	}
	protected val data: Content by inject()
	protected val household: Household by inject()
	protected val profiles: Profiles by inject()
	protected val navigation: NavigationRepository by inject()
	private val playback: PlaybackHelper by inject()
	protected val service: ServiceClient by inject()

	protected var memory = ScreenMemory()
	private var left: String? = null

	/** Left for another tab; nothing else happened here. */
	private var passed = false
	private var backFromTab = false
	private var closedForPage = false

	/** Opened by the focus, not by a press: it may move on at once. */
	protected var byFocus = false

	/** The tab whose page this is. */
	protected open val ownTab: Tab? = null
	protected var window = CardMenuState()

	/** Re-read after a change of user or of settings. */
	protected var comfort by mutableStateOf(Comfort())

	private var owner: UUID? = null
	private var loading: Job? = null
	private var greyed: Job? = null

	private val translating: Translating by inject()
	protected val images: ImageLoader by inject()
	protected val extras: Extras by inject()
	protected val reports: Reports by inject()

	/** A title waiting for its Hebrew, asked about before it plays. */
	private class English(val id: String, val name: String, val play: () -> Unit, val from: String?)

	private var english by mutableStateOf<English?>(null)
	private var asking: Job? = null

	/** A title on the extra library while it is off (mockup 56). */
	private class Gone(val name: String, val from: String?)

	private var gone by mutableStateOf<Gone?>(null)
	private var reported by mutableStateOf(false)
	private var checking: Job? = null

	/** "Where were we" (mockup 73), over the series one comes back to. */
	private class Recap(
		val text: String, val lines: List<String>, val next: String, val end: String, val backdrop: String?,
		val previous: Previous, val name: String, val play: () -> Unit, val from: String?,
	)

	private var recap by mutableStateOf<Recap?>(null)
	private var sent by mutableStateOf<String?>(null)
	private var recalling: Job? = null

	/** "To remember before we begin?" (mockup 66), and the recap while it plays (mockup 67). */
	private class Before(val recap: SeasonRecap, val play: () -> Unit, val from: String?) {
		private val shown = SystemClock.uptimeMillis()

		/** A second press on Play, just as the question came up, must not start telling how the season ended. */
		val tooSoon get() = SystemClock.uptimeMillis() - shown < TOO_SOON_MILLIS
	}
	private class Showing(val recap: SeasonRecap, val token: String, val then: () -> Unit, val from: String?)

	protected val seasonRecaps: SeasonRecaps by inject()
	private val users: UserRepository by inject()
	private var before by mutableStateOf<Before?>(null)
	private var showing by mutableStateOf<Showing?>(null)
	private var seasonCheck: Job? = null

	/** For "the recap does not fit": the one just watched. */
	protected var recapWatched: Long? = null
		private set

	/** The service was just waited for in vain: the next question before Play gets less. */
	private var waited = false

	/** "Whose is it?": a shared profile does in one person's name what belongs to a person. */
	private var whose by mutableStateOf<Whose?>(null)

	private class Whose(val people: List<Profile>, val act: (UUID) -> Unit, val from: String?)

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) = content {
		Frame(comfort, token = { data.userId?.let(household::token) }, clear = motion != null) {
			CompositionLocalProvider(
				LocalRest provides ::rest,
				LocalPageBar provides motion?.bar?.takeIf { sharesBar },
				LocalPageOwner provides barOwner,
				LocalMovingPage provides memory.movement.busy,
				LocalUserBounds provides { nameBounds = it },
			) {
				Box(Modifier.fillMaxSize().entersWhereItWas { memory }.drawWithContent {
					drawContent()
					motion?.drawn(this@IdanPage)
				}) {
					Screen()
					Questions()
				}
			}
		}
	}.also {
		val own = ownTab?.let { "tab/${it.name}" }
		when {
			// it opened because the focus rests on its tab, and there it stays
			own != null && reached == ownTab -> {
				memory.focus(own)
				byFocus = true
			}
			// back from the page of another tab: on that tab it would open again at once
			backFromTab || (left?.startsWith("tab/") == true && left != own) -> memory.begin()
			else -> left?.let(memory::focus)
		}
		reached = null
		left = null
	}

	override fun onCreateAnimator(transit: Int, enter: Boolean, nextAnim: Int): Animator? =
		motion?.animator(this, enter) ?: super.onCreateAnimator(transit, enter, nextAnim)

	// a countdown must not start a film after the person has left the app
	override fun onStop() {
		motion?.stopped(this)
		leaving()
		super.onStop()
	}

	/** Hide keeps the live view for its exit animator; reads and playback still stop when the page leaves. */
	internal fun leaving() {
		if (closedForPage) return
		closedForPage = true
		memory.movement.finish()
		if (!passed) Seen.changed()
		backFromTab = passed
		passed = false
		asking?.cancel()
		checking?.cancel()
		recalling?.cancel()
		seasonCheck?.cancel()
		// a recap stops for good: nothing starts after Home
		showing?.let {
			showing = null
			memory.focus(it.from)
		}
		// it reads again on the way back; until then nothing is asked in the background
		loading?.cancel()
		greyed?.cancel()
		english?.let {
			english = null
			memory.focus(it.from)
		}
		Curtain.pageClosed()
		// while the page closes, and again when it comes back, Android marks its first item: the name button
		left = memory.focused
	}

	protected fun askWhose(act: (UUID) -> Unit) {
		val user = data.userId ?: return
		viewLifecycleOwner.lifecycleScope.launch {
			val people = household.whose(user)
			if (people.isEmpty()) window.message = say(
				"אחד מכם צריך להיות מחובר בטלוויזיה הזאת", "One of you needs to be signed in on this TV",
			)
			else whose = Whose(people, act, memory.focused)
		}
	}

	/** The answer, or null after a moment: the call goes on, the person does not wait for a service that hangs. */
	protected suspend fun <T> soon(wait: Long = HEBREW_WAIT_MILLIS, call: suspend () -> T): T? {
		// not a child of the one who waits, or its end would wait for the call too
		val answer = viewLifecycleOwner.lifecycleScope.async { call() }
		return withTimeoutOrNull(wait) { answer.await() }
	}

	/** [play] runs at once, unless this title's Hebrew is still being made: then the person chooses first. */
	protected fun withHebrew(id: String, name: String, play: () -> Unit) {
		val token = data.userId?.let(household::token) ?: return play()
		// a second press while the question is on its way would start the film twice
		if (asking?.isActive == true) return
		val wait = if (waited) HEBREW_WAIT_MILLIS - RECAP_WAIT_MILLIS else HEBREW_WAIT_MILLIS
		waited = false
		asking = viewLifecycleOwner.lifecycleScope.launch {
			val state = soon(wait) { translating.state(token, id) }
			if (state?.ask != true) play() else english = English(state.play ?: id, name, play, memory.focused)
		}
	}

	private fun tell(id: String, user: UUID?) {
		val token = user?.let(household::token) ?: return
		viewLifecycleOwner.lifecycleScope.launch {
			val reply = translating.tell(token, id)
			if (reply.whose) askWhose { tell(id, it) } else window.message = reply.said
		}
	}

	/**
	 * Spec 4.13: after weeks away from [series], what happened comes first. [play] goes on as asked; with nothing
	 * to say, or a service that does not answer in a moment, it runs at once. [coming]: the episode it will start.
	 */
	protected fun withRecap(series: String?, name: String, coming: suspend () -> BaseItemDto? = { null }, play: () -> Unit) {
		val token = data.userId?.let(household::token)
		if (series == null || token == null) return play()
		if (recalling?.isActive == true) return
		recalling = viewLifecycleOwner.lifecycleScope.launch {
			val before = SystemClock.elapsedRealtime()
			val where = soon(RECAP_WAIT_MILLIS) { extras.where(token, series) }
			waited = where == null && SystemClock.elapsedRealtime() - before >= RECAP_WAIT_MILLIS
			val previous = where?.previous ?: return@launch play()
			// the numbers of the episodes and the picture are Jellyfin's
			val asked = async { soon(RECAP_WAIT_MILLIS) { data.item(previous.id) } }
			val next = soon(RECAP_WAIT_MILLIS, coming)
			val last = asked.await()
			val number = last?.indexNumber
			val upTo = number?.let {
				val episode = Words.episode(last?.parentIndexNumber, it)
				say(", עד סוף $episode", ", up to the end of $episode")
			}.orEmpty()
			val weeks = weeksAway(last?.userData?.lastPlayedDate)?.let { say(" עברו $it שבועות.", " It's been $it weeks.") }.orEmpty()
			sent = null
			recap = Recap(
				text = "$name$upTo.$weeks",
				lines = where.lines,
				next = next?.indexNumber?.let { say("להמשיך לפרק $it", "Continue to episode $it") }
					?: say("להמשיך לפרק הבא", "Continue to the next episode"),
				end = number?.let { say("לראות את הסוף של פרק $it", "Watch the end of episode $it") }
					?: say("לראות את הסוף של הפרק הקודם", "Watch the end of the previous episode"),
				backdrop = last?.let { data.backdrop(data.card(it), 1920) },
				previous = previous, name = name, play = play, from = memory.focused,
			)
		}
	}

	/** Spec 4.4c: before the first episode of a new season, once, its recap is offered. */
	protected fun beforeSeason(episode: BaseItemDto?, play: () -> Unit) {
		val token = data.userId?.let(household::token)
		val series = episode?.seriesId
		val starts = startsSeason(
			episode?.parentIndexNumber, episode?.indexNumber, episode?.userData?.playbackPositionTicks, episode?.userData?.played,
		)
		if (token == null || series == null || !starts) return play()
		if (seasonCheck?.isActive == true) return
		seasonCheck = viewLifecycleOwner.lifecycleScope.launch {
			val recaps = soon(RECAP_WAIT_MILLIS) { seasonRecaps.of(token, series.compact()) }.orEmpty()
			val found = recaps.firstOrNull { it.season == episode.parentIndexNumber && it.ask }
			if (found == null) return@launch play()
			before = Before(found, play, memory.focused)
			viewLifecycleOwner.lifecycleScope.launch { seasonRecaps.asked(token, found.id) }
		}
	}

	/** The recap, and then [then]. */
	protected fun showRecap(recap: SeasonRecap, then: () -> Unit) {
		val token = data.userId?.let(household::token) ?: return
		recapWatched = recap.id
		showing = Showing(recap, token, then, memory.focused)
		viewLifecycleOwner.lifecycleScope.launch { seasonRecaps.asked(token, recap.id) }
	}

	@Composable
	private fun BoxScope.RecapQuestions() {
		before?.let { question ->
			val close = {
				before = null
				memory.focus(question.from)
			}
			// a second press while the window closes does nothing
			val choose = { act: () -> Unit ->
				if (before === question && !question.tooSoon) {
					close()
					act()
				}
			}
			ChoiceDialog(
				say("להיזכר לפני שמתחילים?", "Catch up before you start?"),
				listOf(
					say("לצפות בתקציר", "Watch the recap") to { choose { showRecap(question.recap, question.play) } },
					say("ישר לפרק 1", "Straight to episode 1") to { choose(question.play) },
				),
				memory, close,
				text = say(
					"יש ${question.recap.label.he}. הוא מספר מה קרה עד הסוף.",
					"There's a video: ${question.recap.label.en}. It tells what happened, right to the end.",
				),
				details = listOf(
					say(
						"${Words.duration(question.recap.minutes.toLong())}, ואז פרק 1 מתחיל",
						"${Words.duration(question.recap.minutes.toLong())}, then episode 1 starts",
					),
					null,
				),
			)
		}
		showing?.let { shown ->
			val leave = {
				showing = null
				memory.focus(shown.from)
			}
			val on = {
				if (showing === shown) {
					leave()
					shown.then()
				}
			}
			BackHandler(onBack = leave)
			val skip = if (shown.recap.season == 0) say("לדלג לסרט", "Skip to the movie") else say("לדלג לפרק 1", "Skip to episode 1")
			RecapScreen(say(shown.recap.label.he, shown.recap.label.en), skip, memory, on) {
				val english = users.currentUser.collectAsState().value?.configuration?.subtitleLanguagePreference?.startsWith("en") == true
				seasonRecaps.video(shown.recap.id)?.let { video ->
					RecapVideo(
						video, seasonRecaps.subtitles(shown.recap.id, english), if (english) "en" else "he", shown.token, on,
					)
				}
			}
		}
	}

	/** True when [id] cannot play now, after saying so. Asked again: an old grey mark must not hold Play. */
	protected suspend fun away(id: String, name: String): Boolean {
		val now = soon(AWAY_WAIT_MILLIS) { data.availability() } ?: return false
		if (now.available || id !in now.unavailable) return false
		reported = false
		gone = Gone(name, memory.focused)
		viewLifecycleOwner.lifecycleScope.launch { reported = data.tried(id) }
		return true
	}

	/** [then] runs unless [id] cannot play now. One press, one action. */
	private fun unlessAway(id: String, name: String, then: () -> Unit) {
		if (checking?.isActive == true) return
		checking = viewLifecycleOwner.lifecycleScope.launch { if (!away(id, name)) then() }
	}

	private fun tellWhenBack(user: UUID?) {
		val token = user?.let(household::token) ?: return
		viewLifecycleOwner.lifecycleScope.launch {
			val reply = extras.tellMe(token)
			when {
				reply.whose -> askWhose(::tellWhenBack)
				reply.done -> window.notice = reply.said
				else -> window.message = reply.said
			}
		}
	}

	@Composable
	private fun BoxScope.Questions() {
		recap?.let { shown ->
			val close = {
				recap = null
				memory.focus(shown.from)
			}
			// a second press while the window closes does nothing
			val choose = { act: () -> Unit ->
				if (recap === shown) {
					close()
					act()
				}
			}
			WhereDialog(
				shown.text, shown.lines, shown.next, shown.end, shown.backdrop, sent, memory,
				onDismiss = close,
				onNext = { choose(shown.play) },
				onEnd = {
					choose {
						context?.let {
							playItem(it, shown.previous.id.toUUIDOrNull(), endOf(shown.previous.seconds), shown.name)
						}
					}
				},
				onWrong = {
					if (sent == null) {
						sent = say("שולחים", "Sending")
						viewLifecycleOwner.lifecycleScope.launch {
							sent = reports.report(data.userId, shown.previous.id, "summary_wrong")
						}
					}
				},
			)
		}
		RecapQuestions()
		gone?.let { title ->
			val close = {
				gone = null
				memory.focus(title.from)
			}
			AwayDialog(title.name, reported, memory, close) {
				close()
				tellWhenBack(data.userId)
			}
		}
		english?.let { asked ->
			val close = {
				english = null
				memory.focus(asked.from)
			}
			EnglishOrWait(
				asked.name, memory,
				onEnglish = english@{
					// OK in the moment the countdown ends would start the film twice
					if (english !== asked) return@english
					close()
					val token = data.userId?.let(household::token)
					viewLifecycleOwner.lifecycleScope.launch {
						// kept before the film starts, so it is not asked again
						token?.let { soon { translating.english(it, asked.id) } }
						asked.play()
					}
				},
				onTell = {
					close()
					tell(asked.id, data.userId)
				},
				onClose = close,
			)
		}
		whose?.let { question ->
			val close = {
				whose = null
				memory.focus(question.from)
			}
			ChoiceDialog(
				say("בשם מי?", "In whose name?"),
				question.people.map { person ->
					person.name to {
						close()
						question.act(person.id)
					}
				},
				memory, close,
			)
		}
	}

	@Composable
	protected abstract fun BoxScope.Screen()

	/** Another person is here now: forget what the last one saw. */
	protected open fun forget() {
		memory = ScreenMemory()
		window = CardMenuState()
		english = null
		whose = null
		gone = null
		recap = null
		seasonCheck?.cancel()
		before = null
		showing = null
		recapWatched = null
	}

	protected open suspend fun load() = Unit

	override fun onResume() {
		super.onResume()
		if (motion?.owns(this) == false) return
		closedForPage = false
		val user = data.userId
		if (user != owner) {
			// a new page has nobody else's things, and its first focus must stay
			if (owner != null) forget()
			owner = user
		}
		comfort = data.comfort()
		motion?.ground(comfort)
		SeriesTracks.refresh()
		readAgain()
		watchGreyed()
		data.takeFailed()?.let { film ->
			viewLifecycleOwner.lifecycleScope.launch {
				if (!away(film.id, film.name)) {
					window.message = say(
						"לא הצלחנו לטעון את ${film.name}. המקום שלך נשמר. נסו שוב בעוד כמה דקות",
						"We couldn't load ${film.name}. Your place is saved. Try again in a few minutes",
					)
				}
			}
		}
	}

	/** Spec 5.6: when the extra library is back its titles light up on the open page, without leaving it. */
	private fun watchGreyed() {
		greyed?.cancel()
		greyed = viewLifecycleOwner.lifecycleScope.launch {
			while (true) {
				delay(GREY_AGAIN_MILLIS)
				val before = data.off
				if (before.isEmpty()) continue
				data.availability()
				if (data.off != before) reload()
			}
		}
	}

	/** After a change: no page may stand on what it showed before. */
	protected fun reload() {
		Seen.changed()
		Titles.clear()
		readAgain()
	}

	protected fun readAgain() {
		loading?.cancel()
		loading = viewLifecycleOwner.lifecycleScope.launch(start = CoroutineStart.UNDISPATCHED) { load() }
	}

	protected fun chrome(): Chrome {
		val current = data.userId
		val entries = household.list()
		val me = current?.let(profiles::me)
		return Chrome(
			name = entries.firstOrNull { it.id == current }?.name.orEmpty(),
			profiles = entries.map { ProfileEntry(it.id.toString(), it.name, it.pictures, it.id == current, it.shared) },
			onTab = ::press,
			onReach = {
				// Only the page that still takes keys may open another tab.
				if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && motion?.owns(this) != false) {
					reached = it
					open(it)
				}
			},
			onSwitch = { switchTo(it) },
			onEverybody = { switchTo("") },
			onEdit = { switchTo("", edit = it) },
			onSettings = {
				fromName(settingsDestination(SettingsStep.MAIN))
			},
			onAbout = { fromName(settingsDestination(SettingsStep.ABOUT)) },
		)
	}

	private fun fromName(destination: Destination.Fragment) {
		(nameBounds ?: motion?.bar?.user)?.let {
			destination.arguments.putFloatArray(PROFILE_ORIGIN, floatArrayOf(it.left, it.top, it.right, it.bottom))
		}
		memory.focus("user")
		navigation.navigate(destination)
	}

	protected fun switchTo(profile: String, edit: String? = null) {
		val context = requireContext()
		startActivity(Intent(context, StartupActivity::class.java).putExtra(EXTRA_SWITCH_TO, profile).putExtra(EXTRA_EDIT, edit))
	}

	private fun press(tab: Tab) {
		if (tab != ownTab) return open(tab)
		// its page is on screen already: into it, with fresh content
		memory.focus(null)
		reload()
	}

	private fun open(tab: Tab) {
		val destination = when (tab) {
			Tab.HOME -> {
				passed = true
				return navigation.reset(Destinations.home, true)
			}
			Tab.MOVIES -> browseDestination(series = false)
			Tab.SERIES -> browseDestination(series = true)
			Tab.SEARCH -> Destinations.search()
		}
		passed = true
		// a tab replaces a tab, so Back from any tab goes home
		navigation.navigate(destination, replace = this is BrowsePage || this is SearchPage)
	}

	protected fun cardActions(
		start: (Card) -> Unit = { card -> viewLifecycleOwner.lifecycleScope.launch { play(card) } },
		open: (Card) -> Unit = ::openTitle,
	) = CardActions(
		play = start,
		open = open,
		look = data::look,
		watched = { card, on -> card.id?.let { data.watched(it, on) } == true },
		like = { card, likes -> card.titleId?.let { data.like(it, likes) } == true },
		report = { card, reason -> card.id?.let { reports.report(data.userId, it, reason) } ?: Reports.FAILED },
		hide = data::hide,
		changed = ::reload,
		members = data.members().mapNotNull { person -> person.id?.let { it to person.name } },
		notSeen = { card, member -> card.id?.let { data.notSeen(it, member) } == true },
		list = { card, on -> card.titleId?.let { data.favorite(it, on) } == true },
	)

	protected fun openTitle(card: Card) {
		val page = card.titleId?.toUUIDOrNull() ?: return
		val from = window.bounds.take()
		val show = {
			// asked for now, built when the picture covers the screen
			aheadOf(page.compact())
			raise(Act.GROW, card, from) { navigation.navigate(Destinations.itemDetails(page)) }
		}
		if (card.unavailable) unlessAway(card.id ?: page.compact(), card.name, show) else show()
	}

	private fun raise(act: Act, card: Card, from: Rect? = null, whenGrown: (() -> Unit)? = null) {
		val user = data.userId
		activity?.let { Curtain.raise(it, Curtain.Scene(act, card, from, data.comfort()) { user?.let(household::token) }, whenGrown) }
	}

	/** The focus stays on a card for a moment: what its page needs is asked for now. */
	private fun rest(card: Card) {
		val id = card.titleId ?: return
		if (card.unavailable || !isResumed) return
		aheadOf(id)
		val token = data.userId?.let(household::token)
		fetch(data.backdrop(card, BACKDROP_WIDTH), token)
		// and as the page itself shows it
		fetch(data.backdrop(card, BACKDROP_WIDTH), token, veiled = true)
	}

	/** A picture that will be wanted soon. Our service's own ones need the person's key. */
	protected fun fetch(url: String?, token: String?, veiled: Boolean = false) {
		val context = context ?: return
		val own = service.own(url) == url
		if (url == null || own && token == null) return
		images.enqueue(ImageRequest.Builder(context).data(url).apply {
			if (veiled) transformations(Veil(comfort.english))
			if (own && token != null) httpHeaders(NetworkHeaders.Builder().set("Authorization", ServiceClient.authorization(token)).build())
		}.build())
	}

	protected fun aheadOf(id: String) = Titles.want("${data.userId}/${data.words()}/$id") { readTitle(id) }.also { greyed() }

	protected fun greyed() = Greyed.want("${data.userId}") { data.availability() }

	/** What a title page is made of, everything at once that can be. An episode's id gives its series. */
	protected suspend fun readTitle(id: String): TitleParts? = coroutineScope {
		val asked = data.item(id) ?: return@coroutineScope null
		val title = asked.seriesId?.let { data.item(it.compact()) ?: return@coroutineScope null } ?: asked
		val token = data.userId?.let(household::token)
		val hebrew = async { token?.let { Titles.within(STATE_WAIT_MILLIS) { translating.state(it, title.id.compact(), data.words()) } } }
		val episodes = if (title.type == BaseItemKind.SERIES) data.episodes(title.id) else emptyList()
		val next = if (title.type == BaseItemKind.SERIES) data.upNext(title.id, episodes) else null
		TitleParts(title, episodes, next, hebrew.await())
	}

	/** The title whose picture stays until its film is there. */
	protected var pictured: Card? = null

	/** The player is upstream's, unchanged. A series starts at the episode in progress or next. */
	protected suspend fun play(card: Card) {
		val context = context ?: return
		val id = card.id ?: return
		pictured = card
		if (card.unavailable && away(id, card.name)) return
		// said as it will be played, also when the service counts otherwise
		val coming = suspend { if (card.isSeries) id.toUUIDOrNull()?.let { data.upNext(it) } else data.item(id) }
		withRecap(card.seriesId ?: id.takeIf { card.isSeries }, card.name, coming) {
			withHebrew(id, card.name) {
				viewLifecycleOwner.lifecycleScope.launch {
					if (card.isSeries) {
						val next = id.toUUIDOrNull()?.let { data.upNext(it) }
						beforeSeason(next) { playItem(context, next?.id, name = card.name) }
					} else {
						val found = data.item(card.source ?: id)
						val start = { playItem(context, found?.id, card.start, card.name) }
						if (card.start == null) beforeSeason(found, start) else start()
					}
				}
			}
		}
	}

	/** [id] is null when the server could not be asked: then a message, never a crash. */
	protected fun playItem(context: Context, id: UUID?, position: Long? = null, name: String = "", version: String? = null) {
		val film = id?.compact()
		val start = { startPlayer(context, id, position, version) }
		if (film != null && film in data.off) unlessAway(film, name, start)
		else start()
	}

	private fun startPlayer(context: Context, id: UUID?, position: Long?, version: String?) {
		when {
			// the person left while the server was asked: no film starts behind their back
			!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || motion?.owns(this) == false -> Unit
			id == null -> window.message = say("לא הצלחנו להתחיל. נסו שוב בעוד רגע", "We couldn't start it. Try again in a moment")
			else -> {
				Titles.clear()
				pictured?.let { raise(Act.HOLD, it) }
				when {
					version != null -> playback.playVersion(id, version, context)
					position != null -> playback.retrieveAndPlay(listOf(id), false, position, 0, context)
					else -> playback.retrieveAndPlay(id, false, context)
				}
			}
		}
	}

	protected suspend fun pause() = delay(RETRY_MILLIS)

	private companion object {
		const val RETRY_MILLIS = 20_000L
		const val GREY_AGAIN_MILLIS = 60_000L
		const val AWAY_WAIT_MILLIS = 1_000L
		const val STATE_WAIT_MILLIS = 1_000L
		const val BACKDROP_WIDTH = 1920
	}
}
