package org.jellyfin.androidtv.idanflix.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.util.withJson
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.idanflix.data.CodeEntry
import org.jellyfin.androidtv.idanflix.data.CodeTask
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.CardMenu
import org.jellyfin.androidtv.idanflix.ui.CodeQuestion
import org.jellyfin.androidtv.idanflix.ui.PinScreen
import org.jellyfin.androidtv.idanflix.ui.AboutScreen
import org.jellyfin.androidtv.idanflix.ui.AccessibilityScreen
import org.jellyfin.androidtv.idanflix.ui.LicencesScreen
import org.jellyfin.androidtv.idanflix.ui.Picture
import org.jellyfin.androidtv.idanflix.ui.PictureScreen
import org.jellyfin.androidtv.idanflix.ui.PictureTheme
import org.jellyfin.androidtv.idanflix.ui.PrivacyScreen
import org.jellyfin.androidtv.idanflix.ui.TakeBackQuestion
import org.jellyfin.androidtv.idanflix.data.Consent
import org.jellyfin.androidtv.idanflix.ui.DeleteHistoryQuestion
import org.jellyfin.androidtv.idanflix.data.HistoryRequest
import org.jellyfin.androidtv.idanflix.data.ViewingHistory
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.idanflix.ui.SettingsActions
import org.jellyfin.androidtv.idanflix.ui.SettingsScreen
import org.jellyfin.androidtv.idanflix.ui.SettingsValues
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.AudioBehavior
import org.jellyfin.androidtv.preference.constant.NextUpBehavior
import org.jellyfin.androidtv.preference.constant.StillWatchingBehavior
import org.jellyfin.androidtv.ui.playback.VideoQueueManager
import org.jellyfin.androidtv.ui.navigation.Destination
import org.jellyfin.androidtv.ui.navigation.fragmentDestination
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentAction
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentRepository
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.koin.android.ext.android.inject

enum class SettingsStep { MAIN, ACCESSIBILITY, ABOUT, LICENCES, PRIVACY, PICTURE, CODE }

private const val ARG_STEP = "step"
private val SUBTITLE_SIZES = listOf(24f, 32f, 40f)

fun settingsDestination(step: SettingsStep = SettingsStep.MAIN): Destination.Fragment =
	fragmentDestination<SettingsPageFragment> { putString(ARG_STEP, step.name) }

/** Settings, accessibility, about and the profile picture. The playback choices are upstream's own preferences. */
class SettingsPageFragment : IdanPage() {
	private val preferences: UserPreferences by inject()
	private val segments: MediaSegmentRepository by inject()
	private val sessions: SessionRepository by inject()
	private val queue: VideoQueueManager by inject()

	private val first by lazy { SettingsStep.valueOf(arguments?.getString(ARG_STEP) ?: SettingsStep.MAIN.name) }
	private var step by mutableStateOf<SettingsStep?>(null)
	private var values by mutableStateOf(SettingsValues())
	private var themes by mutableStateOf<List<PictureTheme>?>(null)

	/** Whether this person has a code; null while unknown, or when there is no line for it. */
	private var hasCode by mutableStateOf<Boolean?>(null)
	private var codeEntry by mutableStateOf<CodeEntry?>(null)
	private var codeQuestion by mutableStateOf(false)

	private val history: ViewingHistory by inject()
	private val consent: Consent by inject()

	/** Deleting the viewing history; null when it is not offered. */
	private var historyRequest by mutableStateOf<HistoryRequest?>(null)
	private var historyQuestion by mutableStateOf(false)
	private var takeBackQuestion by mutableStateOf(false)

	private fun read() = SettingsValues(
		autoNext = preferences[UserPreferences.nextUpBehavior] != NextUpBehavior.DISABLED,
		skipIntro = skips(MediaSegmentType.INTRO),
		stillWatching = preferences[UserPreferences.stillWatchingBehavior].enabled,
		subtitleSize = SUBTITLE_SIZES.indexOfFirst { it >= preferences[UserPreferences.subtitlesTextSize] }.coerceAtLeast(0),
		comfort = data.comfort(),
		clearSpeech = preferences[UserPreferences.audioNightMode],
		skipRecap = skips(MediaSegmentType.RECAP),
		skipCredits = skips(MediaSegmentType.OUTRO),
		stereo = preferences[UserPreferences.audioBehaviour] == AudioBehavior.DOWNMIX_TO_STEREO,
	)

	private fun skips(type: MediaSegmentType) = segments.getDefaultSegmentTypeAction(type) == MediaSegmentAction.SKIP

	private fun skip(type: MediaSegmentType, itself: Boolean) = segments.setDefaultSegmentTypeAction(
		type, if (itself) MediaSegmentAction.SKIP else MediaSegmentAction.ASK_TO_SKIP,
	)

	private fun write(next: SettingsValues) {
		val now = values
		if (next.autoNext != now.autoNext) {
			preferences[UserPreferences.nextUpBehavior] = if (next.autoNext) NextUpBehavior.EXTENDED else NextUpBehavior.DISABLED
		}
		if (next.skipIntro != now.skipIntro) skip(MediaSegmentType.INTRO, next.skipIntro)
		if (next.skipRecap != now.skipRecap) skip(MediaSegmentType.RECAP, next.skipRecap)
		if (next.skipCredits != now.skipCredits) skip(MediaSegmentType.OUTRO, next.skipCredits)
		if (next.stereo != now.stereo) preferences[UserPreferences.audioBehaviour] =
			if (next.stereo) AudioBehavior.DOWNMIX_TO_STEREO else AudioBehavior.DIRECT_STREAM
		if (next.stillWatching != now.stillWatching) preferences[UserPreferences.stillWatchingBehavior] =
			if (next.stillWatching) StillWatchingBehavior.DEFAULT else StillWatchingBehavior.DISABLED
		if (next.subtitleSize != now.subtitleSize) {
			preferences[UserPreferences.subtitlesTextSize] = SUBTITLE_SIZES[next.subtitleSize]
		}
		if (next.clearSpeech != now.clearSpeech) preferences[UserPreferences.audioNightMode] = next.clearSpeech
		// what was picked inside the last film would win over the new choice
		if (next.comfort.subtitles != now.comfort.subtitles) queue.setLastPlayedSubtitleLanguageIsoCode(null)
		if (next.comfort != now.comfort) {
			profiles.putComfort(data.userId, next.comfort)
			comfort = next.comfort
			motion?.ground(comfort)
		}
		values = next
	}

	override fun forget() {
		super.forget()
		step = null
		themes = null
		hasCode = null
		codeEntry = null
		codeQuestion = false
		historyRequest = null
		historyQuestion = false
	}

	override suspend fun load() {
		values = read()
		if (step == null) step = first
		if (step == SettingsStep.PICTURE) loadPictures()
		if (step == SettingsStep.PRIVACY) loadHistory()
		// only what the server says now: with our service off there is no line at all
		if (step == SettingsStep.MAIN) {
			val pin = data.userId?.let { household.refresh(it) }?.takeIf { !it.shared }?.pin
			afterMovement()
			hasCode = pin
		}
	}

	private suspend fun loadHistory() {
		val user = data.userId ?: return
		// a person's own only: not one several people share
		val own = household.refresh(user)?.shared == false
		val request = if (own) household.token(user)?.let { history.request(it) } else null
		// another person may have come while the server answered
		if (data.userId == user) historyRequest = request
	}

	private fun deleteHistory() {
		historyQuestion = false
		memory.focus("privacy")
		val user = data.userId ?: return
		viewLifecycleOwner.lifecycleScope.launch {
			val done = household.token(user)?.let { history.ask(it) }
			if (data.userId != user) return@launch
			if (done != null) historyRequest = done
			window.message = when (done) {
				null -> say("לא הצלחנו. נסו שוב מאוחר יותר", "That didn't work. Try again later")
				HistoryRequest.NOTED -> say("הבקשה נרשמה", "Your request was recorded")
				else -> say("הבקשה בטיפול", "Your request is being handled")
			}
		}
	}

	private fun startCode(task: CodeTask) {
		val user = data.userId ?: return
		codeQuestion = false
		codeEntry = CodeEntry(
			task,
			check = { household.checkPin(user, it) },
			save = { pin, old -> household.setPin(user, pin, old) },
			remove = { household.removePin(user, it) },
		)
		memory.focus("pin/1")
		step = SettingsStep.CODE
	}

	private fun typeCode(entry: CodeEntry, value: String) {
		viewLifecycleOwner.lifecycleScope.launch {
			val done = entry.type(value) ?: return@launch
			val user = data.userId ?: return@launch
			hasCode = profiles.me(user)?.pin
			// left with Back before the answer: only the news, no move
			if (codeEntry === entry) go(SettingsStep.MAIN, "set/code")
			window.message = done
			// a shared card opens with its members' codes
			household.list().filter { it.shared }.forEach { household.refresh(it.id) }
		}
	}

	private suspend fun loadPictures() {
		val found = data.userId?.let { household.pictures(it) }
		if (found.isNullOrEmpty()) {
			window.message = say("אי אפשר לבחור תמונה כרגע", "You can't choose a picture right now")
			go(SettingsStep.MAIN, "set/picture")
			return
		}
		themes = found.map { (theme, list) -> PictureTheme(theme, list.map { (id, url) -> Picture(id, url) }) }
	}

	private fun go(to: SettingsStep, focus: String? = null) {
		step = to
		// what was typed does not stay in memory
		codeEntry = null
		if (focus != null) {
			memory.focus(focus)
		}
	}

	/** Our own licence, then everything that comes with the app and its licences, as the build listed them. */
	private val licence by lazy {
		val context = requireContext()
		val libs = Libs.Builder().withJson(context, R.raw.aboutlibraries).build()
		buildString {
			appendLine(context.assets.open("licenses/GPL-2.0.txt").use { it.readBytes().decodeToString() })
			appendLine("Fonts, under the SIL Open Font License 1.1 (https://openfontlicense.org):")
			appendLine("Assistant, Copyright 2020 The Assistant Project Authors, Copyright 2010 The Source Sans Pro Authors")
			appendLine("Frank Ruhl Libre, Copyright 2015 The Frank Ruhl Libre Project Authors")
			appendLine()
			appendLine(context.assets.open("licenses/pictures.txt").use { it.readBytes().decodeToString() })
			appendLine("Libraries:")
			libs.libraries.sortedBy { it.name.lowercase() }.forEach { library ->
				appendLine("${library.name} ${library.artifactVersion.orEmpty()}: ${library.licenses.joinToString { it.name }}")
			}
			libs.licenses.forEach {
				appendLine()
				appendLine(it.name)
				appendLine(it.licenseContent ?: it.url.orEmpty())
			}
		}
	}

	@Composable
	override fun BoxScope.Screen() {
		val actions = SettingsActions(
			change = ::write,
			accessibility = { go(SettingsStep.ACCESSIBILITY) },
			picture = {
				go(SettingsStep.PICTURE)
				viewLifecycleOwner.lifecycleScope.launch { loadPictures() }
			},
			signOut = {
				data.userId?.let(household::signOut)
				sessions.destroyCurrentSession()
				switchTo("")
			},
			licences = { go(SettingsStep.LICENCES) },
			privacy = {
				go(SettingsStep.PRIVACY)
				viewLifecycleOwner.lifecycleScope.launch { loadHistory() }
			},
			code = {
				if (hasCode == true) {
					memory.focus("dialog/0")
					codeQuestion = true
				} else startCode(CodeTask.SET)
			},
		)
		val current = step ?: return
		// Back inside the pages goes one page up; from the page that was asked for it leaves
		val up = when {
			current == SettingsStep.LICENCES -> SettingsStep.ABOUT to "about/licences"
			current == SettingsStep.PRIVACY -> SettingsStep.ABOUT to "about/privacy"
			current == first -> null
			current == SettingsStep.ACCESSIBILITY -> SettingsStep.MAIN to "set/access"
			current == SettingsStep.PICTURE -> SettingsStep.MAIN to "set/picture"
			current == SettingsStep.CODE -> SettingsStep.MAIN to "set/code"
			else -> null
		}
		BackHandler(enabled = up != null) { up?.let { go(it.first, it.second) } }
		when (current) {
			SettingsStep.MAIN -> {
				SettingsScreen(values, chrome(), memory, actions, hasCode, service = !service.off)
				if (codeQuestion) CodeQuestion(
					memory,
					onTask = ::startCode,
					onClose = {
						codeQuestion = false
						memory.focus("set/code")
					},
				)
				// what was done, or why not, is said at the bottom
				CardMenu(window, memory, CardActions())
			}

			SettingsStep.CODE -> codeEntry?.let { entry ->
				PinScreen(entry.title, entry.typed, entry.message, memory, hint = say("4 ספרות", "4 digits")) { typeCode(entry, it) }
			}
			SettingsStep.ACCESSIBILITY -> AccessibilityScreen(values, chrome(), memory, actions)
			SettingsStep.ABOUT -> AboutScreen(BuildConfig.VERSION_NAME, chrome(), memory, actions)
			SettingsStep.LICENCES -> LicencesScreen(licence, memory)
			SettingsStep.PRIVACY -> {
				val me = household.list().firstOrNull { it.id == data.userId }
				// the people of a shared profile answer elsewhere, each for themselves
				val takeBack = if (me == null || me.shared) null else ({
					memory.focus("dialog/0")
					takeBackQuestion = true
				})
				PrivacyScreen(memory, historyRequest, takeBack) {
					memory.focus("dialog/0")
					historyQuestion = true
				}
				if (takeBackQuestion) TakeBackQuestion(
					memory,
					onTakeBack = {
						data.userId?.let(consent::takeBack)
						sessions.destroyCurrentSession()
						switchTo("")
					},
				) {
					takeBackQuestion = false
					memory.focus("privacy/back")
				}
				if (historyQuestion) DeleteHistoryQuestion(memory, ::deleteHistory) {
					historyQuestion = false
					memory.focus("privacy/delete")
				}
				CardMenu(window, memory, CardActions())
			}
			SettingsStep.PICTURE -> PictureScreen(chrome().name, themes, memory) { picture ->
				viewLifecycleOwner.lifecycleScope.launch {
					val user = data.userId ?: return@launch
					if (!household.choosePicture(user, picture.id)) window.message = say(
						"לא הצלחנו. נסו שוב מאוחר יותר", "That didn't work. Try again later",
					)
					go(SettingsStep.MAIN, "set/picture")
				}
			}
		}
	}
}
