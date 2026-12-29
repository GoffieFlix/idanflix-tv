package org.jellyfin.androidtv.idanflix.app

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.auth.model.AuthenticateMethod
import org.jellyfin.androidtv.auth.model.AuthenticatedState
import org.jellyfin.androidtv.auth.model.AutomaticAuthenticateMethod
import org.jellyfin.androidtv.auth.model.ConnectedState
import org.jellyfin.androidtv.auth.model.ConnectingState
import org.jellyfin.androidtv.auth.model.CredentialAuthenticateMethod
import org.jellyfin.androidtv.auth.model.LoginState
import org.jellyfin.androidtv.auth.model.PrivateUser
import org.jellyfin.androidtv.auth.model.QuickConnectAuthenticateMethod
import org.jellyfin.androidtv.auth.model.Server
import org.jellyfin.androidtv.auth.model.UnableToConnectState
import org.jellyfin.androidtv.auth.repository.AuthenticationRepository
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.di.defaultDeviceInfo
import org.jellyfin.androidtv.idanflix.data.Gate
import org.jellyfin.androidtv.idanflix.data.Consent
import org.jellyfin.androidtv.idanflix.data.Household
import org.jellyfin.androidtv.idanflix.data.PhoneDoor
import org.jellyfin.androidtv.idanflix.data.PinAnswer
import org.jellyfin.androidtv.idanflix.data.Profile
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.idanflix.ui.BackTo
import org.jellyfin.androidtv.idanflix.ui.ChoiceDialog
import org.jellyfin.androidtv.idanflix.ui.ConsentScreen
import org.jellyfin.androidtv.idanflix.ui.PrivacyScreen
import org.jellyfin.androidtv.idanflix.ui.DownScreen
import org.jellyfin.androidtv.idanflix.ui.Field
import org.jellyfin.androidtv.idanflix.ui.Note
import org.jellyfin.androidtv.idanflix.ui.FormScreen
import org.jellyfin.androidtv.idanflix.ui.PIN_LENGTH
import org.jellyfin.androidtv.idanflix.ui.Picture
import org.jellyfin.androidtv.idanflix.ui.PairScreen
import org.jellyfin.androidtv.idanflix.ui.PictureScreen
import org.jellyfin.androidtv.idanflix.ui.PictureTheme
import org.jellyfin.androidtv.idanflix.ui.PinScreen
import org.jellyfin.androidtv.idanflix.ui.ProfileEntry
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.jellyfin.androidtv.idanflix.ui.SignInScreen
import org.jellyfin.androidtv.idanflix.ui.TogetherScreen
import org.jellyfin.androidtv.idanflix.ui.WaitScreen
import org.jellyfin.androidtv.idanflix.ui.WhoScreen
import org.jellyfin.androidtv.ui.startup.StartupActivity
import org.jellyfin.androidtv.util.sdk.forUser
import org.jellyfin.sdk.Jellyfin
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.quickConnectApi
import org.jellyfin.sdk.api.client.extensions.systemApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.model.DeviceInfo
import org.koin.android.ext.android.inject
import timber.log.Timber
import java.util.UUID

private sealed interface Step {
	/** [working]: something is on its way; else the words are all there is. */
	data class Wait(val text: String = "", val working: Boolean = true) : Step
	/** The address is pasted on a phone. */
	data object Pair : Step
	data object Address : Step
	data object SignIn : Step
	data object Password : Step
	data object Who : Step
	data class Menu(val profile: String) : Step
	data object Add : Step
	data object Together : Step
	data class Pin(val user: UUID, val name: String, val then: () -> Unit) : Step
	data class ChoosePicture(val user: UUID, val name: String, val then: () -> Unit) : Step
	data class Rename(val card: UUID) : Step
	/** [person] has not agreed yet, and [opens] waits for it. */
	data class Agree(val person: UUID, val name: String, val opens: UUID) : Step
	data class Statement(val back: Agree) : Step
	data object Down : Step
}

/** The server no longer knows this sign-in. Unlike a timeout, a broken answer, or a 403: that is a limit on the person. */
internal fun ApiClientException.takenBack() = this is InvalidStatusException && status == 401

private const val CODE_SECONDS = 300
private const val POLL_SECONDS = 3
private const val MISSED_POLLS = 3
private const val RETRY_MILLIS = 20_000L
private const val SLOW_MILLIS = 5_000L

/** Everything before the home page: the server, signing in by code, "who is watching", the code, the picture. */
class StartFragment : Fragment() {
	private val jellyfin: Jellyfin by inject()
	private val device: DeviceInfo by inject(defaultDeviceInfo)
	private val servers: ServerRepository by inject()
	private val sessions: SessionRepository by inject()
	private val authentication: AuthenticationRepository by inject()
	private val users: UserRepository by inject()
	private val household: Household by inject()
	private val profiles: Profiles by inject()
	private val consent: Consent by inject()
	private val service: ServiceClient by inject()
	private var wrongClock by mutableStateOf(false)

	private val memory = ScreenMemory()
	private var step by mutableStateOf<Step>(Step.Wait())
	private var message by mutableStateOf<String?>(null)
	private var code by mutableStateOf<String?>(null)
	private var codeOff by mutableStateOf(false)
	private var minutes by mutableStateOf(5)
	private var typed by mutableStateOf("")
	private var name by mutableStateOf("")
	private var password by mutableStateOf("")
	private var chosen by mutableStateOf(emptySet<String>())
	private var busy by mutableStateOf(false)
	private var agreed by mutableStateOf(false)
	private var themes by mutableStateOf<List<PictureTheme>?>(null)
	private var job: Job? = null
	private var server: Server? = null

	/** The TV's own page for a phone, from the question for an address until somebody is signed in. */
	private var door: PhoneDoor? = null
	private var fromPhone = false

	/** The person whose token reads the pictures on the current step. */
	private var viewer: UUID? = null

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) = content {
		Frame(profiles.comfort(viewer?.toString() ?: profiles.lastViewer), token = { viewer?.let(household::token) }) { Screen() }
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		begin()
	}

	override fun onDestroyView() {
		door?.close()
		door = null
		super.onDestroyView()
	}

	/** One piece of work at a time: a new one stops the last (the code that was being polled, the retry timer). */
	private fun work(block: suspend () -> Unit) {
		job?.cancel()
		job = viewLifecycleOwner.lifecycleScope.launch { block() }
	}

	private fun show(next: Step) {
		job?.cancel()
		message = null
		busy = false
		step = next
	}

	private fun begin() = work {
		step = Step.Wait()
		val found = household.server()
		if (found == null) {
			val address = profiles.serverAddress
			when {
				// a test build shows the address it was built with, to approve or change
				BuildConfig.DEBUG && profiles.typedAddress == null -> askAddress()
				address.isNotBlank() -> connect(address)
				else -> askAddress()
			}
			return@work
		}
		server = found
		val members = household.members(found)
		val intent = requireActivity().intent
		val asked = intent.getStringExtra(EXTRA_SWITCH_TO)
		intent.removeExtra(EXTRA_SWITCH_TO)

		if (members.isEmpty()) return@work signIn()
		val current = sessions.currentSession.value?.userId
		val edit = intent.getStringExtra(EXTRA_EDIT)
		intent.removeExtra(EXTRA_EDIT)
		if (members.any { it.id.toString() == edit }) {
			who()
			return@work menu(edit.orEmpty())
		}
		val target = members.firstOrNull { it.id.toString() == asked }
		if (target != null) return@work choose(target)

		val last = members.firstOrNull { it.id == current } ?: members.maxBy { it.lastUsed }
		val ask = Gate.askAtStart(
			household.list(), last.id, profiles.lastUsed, System.currentTimeMillis(), profiles.lastViewer,
		)
		if (asked != null || ask) who() else enter(last)
	}

	/** Raised when a card has something new to show. */
	private var cards by mutableIntStateOf(0)

	private fun who() {
		viewer = sessions.currentSession.value?.userId ?: household.list().firstOrNull()?.id
		show(Step.Who)
		// what the cards offer depends on our service being there; and nobody stays without a picture until they come in
		viewLifecycleOwner.lifecycleScope.launch {
			viewer?.let { household.refresh(it) }
			// people first: a shared card shows theirs
			for (profile in household.list()) {
				if (household.refresh(profile.id) != null) household.defaultPicture(profile.id)
				cards++
			}
		}
	}

	/** What can be done with one profile: its picture, a shared one's name, signing out. */
	private fun menu(profile: String) {
		memory.focus("dialog/0")
		step = Step.Menu(profile)
	}

	/** The server's address, pasted on a phone; without a home network, or if somebody prefers, typed on the TV. */
	private fun askAddress() {
		if (door == null) door = PhoneDoor.open(requireContext(), viewLifecycleOwner.lifecycleScope) { address ->
			viewLifecycleOwner.lifecycleScope.launch {
				// only while the TV asks: a second phone does not move a TV that is already signing in
				if (step != Step.Pair && step != Step.Address) return@launch
				fromPhone = true
				profiles.serverAddress = address
				work { connect(address) }
			}
		}
		if (door == null) typeAddress() else {
			memory.focus("pair/type")
			show(Step.Pair)
		}
	}

	private fun typeAddress() {
		fromPhone = false
		name = profiles.serverAddress.ifBlank { household.address.orEmpty() }
		profiles.serverAddress = ""
		memory.focus(if (name.isBlank()) "form/address" else "form/submit")
		show(Step.Address)
		if (name.isBlank()) message = say("הכתובת נמצאת בהזמנה שקיבלתם", "The address is in the invitation you got")
	}

	private suspend fun connect(address: String) = coroutineScope {
		step = Step.Wait(say("מתחברים", "Connecting"))
		// a server that does not answer takes Jellyfin half a minute; a slow one may still come, so the search goes on
		val slow = launch {
			delay(SLOW_MILLIS)
			step = Step.Wait(
				say(
					"עדיין מתחברים. כדאי לבדוק שהטלוויזיה מחוברת לאינטרנט",
					"Still connecting. Check that the TV is connected to the internet",
				),
			)
		}
		servers.addServer(address).collect { state ->
			if (state !is ConnectingState) slow.cancel()
			when (state) {
				is ConnectedState -> {
					server = servers.getServer(state.id)
					if (server == null) down() else signInIfNobody()
				}

				is UnableToConnectState -> if (profiles.typedAddress == null) down() else {
					// a typing mistake must not come back at every start
					val fault = say("לא מצאנו שם את IDANFLIX. בדקו את הכתובת", "IDANFLIX wasn't found there. Check the address")
					if (fromPhone) askAddress() else typeAddress()
					profiles.serverAddress = ""
					door?.refuse(fault)
					message = fault
				}
				else -> Unit
			}
		}
	}

	private fun signInIfNobody() {
		if (server?.let { household.members(it) }.isNullOrEmpty()) signIn() else who()
	}

	/** Spec 35: a plain sentence, and another try every 20 seconds without anybody pressing. */
	private fun down() {
		show(Step.Down)
		work {
			wrongClock = service.checkClock()
			delay(RETRY_MILLIS)
			begin()
		}
	}

	private fun choose(member: PrivateUser) = work {
		step = Step.Wait()
		// a code may have been set since this card was last read; with our service off the kept answer stays
		household.refresh(member.id)
		if (household.list().any { it.id == member.id && it.hasPin }) pin(member.id, member.name) { work { enter(member) } }
		else enter(member)
	}

	private fun pin(user: UUID, name: String, then: () -> Unit) {
		typed = ""
		viewer = user
		memory.focus("pin/1")
		show(Step.Pin(user, name, then))
	}

	private fun typed(step: Step.Pin, value: String) {
		if (busy) return
		typed = value
		message = null
		if (value.length < PIN_LENGTH) return
		busy = true
		work {
			val answer = household.checkPin(step.user, value)
			busy = false
			typed = ""
			when (answer) {
				PinAnswer.Right -> step.then()
				PinAnswer.Wrong -> message = say("הקוד לא נכון. נסו שוב", "Wrong PIN. Try again")
				PinAnswer.Wait -> message = say("יותר מדי ניסיונות. נסו בעוד כמה דקות", "Too many attempts. Try again in a few minutes")
				PinAnswer.Unreachable -> message = say("אי אפשר לבדוק את הקוד כרגע", "Can't check the PIN right now")
			}
		}
	}

	private suspend fun enter(member: PrivateUser) {
		val found = server ?: return down()
		step = Step.Wait()
		// already the session: switching to it again would be refused
		if (sessions.currentSession.value?.userId == member.id && users.currentUser.value != null) return done(member.id)
		// asked first: signing in to a server that is away takes three timeouts
		if (!reachable(found)) return down()
		// a sign-in that stopped half way is still the session, and moving to it again would be refused
		if (sessions.currentSession.value?.userId == member.id) sessions.destroyCurrentSession()
		if (authenticate(found, AutomaticAuthenticateMethod(member))) return done(member.id)
		// only the server's own "no" ends a sign-in; a slow or broken answer is tried again
		if (refused(found, member)) {
			household.signOut(member.id)
			signIn()
			message = say("צריך להתחבר שוב", "You need to sign in again")
		} else down()
	}

	private suspend fun refused(server: Server, member: PrivateUser): Boolean = withContext(Dispatchers.IO) {
		try {
			jellyfin.createApi(server.address, accessToken = member.accessToken, deviceInfo = device.forUser(member.id))
				.userApi.getCurrentUser()
			false
		} catch (error: ApiClientException) {
			error.takenBack()
		}
	}

	private suspend fun authenticate(server: Server, method: AuthenticateMethod): Boolean {
		var last: LoginState? = null
		authentication.authenticate(server, method).collect { last = it }
		return last == AuthenticatedState
	}

	private suspend fun reachable(server: Server): Boolean = withContext(Dispatchers.IO) {
		try {
			jellyfin.createApi(server.address).systemApi.getPublicSystemInfo()
			true
		} catch (error: ApiClientException) {
			Timber.i(error, "Server not reachable")
			false
		}
	}

	private suspend fun done(user: UUID) {
		door?.close()
		door = null
		// the home page reads it again; waiting here at every start would only delay the TV
		if (profiles.me(user) == null) household.refresh(user)
		viewer = user
		// a child's profile has limits that this version does not keep
		if (profiles.me(user)?.child == true) {
			notNow()
			message = say("אין פרופילי ילדים בגרסה הזאת", "Kids' profiles aren't available in this version")
			return
		}
		// nothing is watched, and so nothing is collected, before the person agreed
		consent.missing(user)?.let { return askConsent(it, user) }
		profiles.lastViewer = user.toString()
		finish()
	}

	private fun askConsent(person: Profile, opens: UUID) {
		agreed = false
		memory.focus("consent/box")
		show(Step.Agree(person.id, person.name, opens))
	}

	/** Not now: nobody is let in, and the next opening asks again. */
	private fun notNow() {
		sessions.destroyCurrentSession()
		who()
	}

	private fun finish() {
		profiles.lastUsed = System.currentTimeMillis()
		step = Step.Wait()
		(activity as? StartupActivity)?.idanflixContinue()
	}

	private suspend fun loadThemes(user: UUID): Boolean {
		themes = null
		memory.focus(null)
		val found = household.pictures(user)?.map { (theme, list) ->
			PictureTheme(theme, list.map { (id, url) -> Picture(id, url) })
		}
		themes = found
		return !found.isNullOrEmpty()
	}

	// -- signing in

	private fun signIn() {
		val found = server ?: return
		code = null
		codeOff = false
		show(Step.SignIn)
		work { poll(found) }
	}

	/** The server's page that approves a code; the code comes with it, and nobody types it. */
	private fun signInPage(server: Server?, code: String?) =
		"${server?.address?.trimEnd('/')}/web/#/quickconnect" + code?.let { "?code=$it" }.orEmpty()

	/** A code on screen until somebody approves it from the phone; a new one every five minutes. */
	private suspend fun poll(server: Server) {
		while (true) {
			try {
				val api = jellyfin.createApi(server.address, deviceInfo = device.forUser(UUID.randomUUID()))
				val request = withContext(Dispatchers.IO) { api.quickConnectApi.initiateQuickConnect().content }
				code = request.code
				door?.next = signInPage(server, request.code)
				codeOff = false
				var missed = 0
				for (second in 0 until CODE_SECONDS step POLL_SECONDS) {
					minutes = (CODE_SECONDS - second + 59) / 60
					delay(POLL_SECONDS * 1000L)
					val approved = try {
						withContext(Dispatchers.IO) {
							api.quickConnectApi.getQuickConnectState(request.secret).content.authenticated
						}.also { missed = 0 }
					} catch (error: ApiClientException) {
						// one lost question must not change the code somebody is typing on the phone
						if (++missed > MISSED_POLLS) throw error
						false
					}
					if (approved) return complete(server, QuickConnectAuthenticateMethod(request.secret))
				}
			} catch (error: ApiClientException) {
				Timber.w(error, "Quick Connect failed")
				code = null
				if (!reachable(server)) return down()
				codeOff = true
				delay(RETRY_MILLIS)
			}
		}
	}

	private suspend fun complete(server: Server, method: AuthenticateMethod) {
		step = Step.Wait(say("מתחברים", "Signing in"))
		sessions.destroyCurrentSession()
		val signedIn = authenticate(server, method)
		val user = sessions.currentSession.value?.userId
		if (signedIn && user != null) done(user)
		else {
			signIn()
			message = say("לא הצלחנו להתחבר. נסו שוב", "Couldn't sign in. Try again")
		}
	}

	private fun passwordSignIn() {
		val found = server ?: return
		if (name.isBlank() || busy) return
		busy = true
		work {
			sessions.destroyCurrentSession()
			val signedIn = authenticate(found, CredentialAuthenticateMethod(name.trim(), password))
			password = ""
			val user = sessions.currentSession.value?.userId
			when {
				signedIn && user != null -> done(user)
				reachable(found) -> message = say("השם או הסיסמה לא נכונים", "Wrong name or password")
				else -> message =
					say("השרת לא עונה כרגע. נסו שוב בעוד רגע", "The server isn't responding right now. Try again in a moment")
			}
			busy = false
		}
	}

	// -- shared profile

	private fun create(title: String) {
		val members = chosen.mapNotNull { id -> runCatching { UUID.fromString(id) }.getOrNull() }
		if (busy || members.size < 2) return
		busy = true
		work {
			members.forEach { household.refresh(it) }
			codes(household.list().filter { it.id in members && it.hasPin }) { make(title, members) }
		}
	}

	/** Everybody with a code agrees to a shared profile with it. */
	private fun codes(left: List<Profile>, then: () -> Unit) {
		val next = left.firstOrNull() ?: return then()
		pin(next.id, next.name) { codes(left.drop(1), then) }
	}

	private fun make(title: String, members: List<UUID>) {
		val found = server ?: return
		show(Step.Together)
		busy = true
		work {
			try {
				val api = jellyfin.createApi(found.address, deviceInfo = device.forUser(UUID.randomUUID()))
				val request = withContext(Dispatchers.IO) { api.quickConnectApi.initiateQuickConnect().content }
				val problem = household.share(title, members, request.code)
				busy = false
				if (problem == null) complete(found, QuickConnectAuthenticateMethod(request.secret))
				else message = problem
			} catch (error: ApiClientException) {
				Timber.w(error, "Quick Connect failed")
				busy = false
				message = say("אי אפשר ליצור פרופיל משותף כרגע. פנו למנהל", "Can't create a shared profile right now. Contact the admin")
			}
		}
	}

	// -- screens

	private fun entries(list: List<Profile>) = list.map {
		ProfileEntry(it.id.toString(), it.name, it.pictures, it.id == sessions.currentSession.value?.userId, it.shared)
	}

	private fun member(id: String): PrivateUser? =
		server?.let { household.members(it) }?.firstOrNull { it.id.toString() == id }

	/** Back from a step: to "who is watching" when somebody is signed in, else out of the app. */
	private fun back(): (() -> Unit)? =
		if (server?.let { household.members(it) }.isNullOrEmpty()) null else ({ who() })

	@Composable
	private fun BoxScope.Screen() {
		val opening = Opening.playing
		LaunchedEffect(opening, step) { if (opening && step !is Step.Wait) Opening.loaded() }
		when (val now = step) {
			is Step.Wait -> WaitScreen(now.text, now.working)
			Step.Pair -> PairScreen(door?.url.orEmpty(), message, memory, ::typeAddress)

			Step.Address -> {
				BackTo(if (door == null) null else ::askAddress)
				val submit = {
					if (name.isNotBlank()) {
						profiles.serverAddress = name
						work { connect(profiles.serverAddress) }
					}
				}
				FormScreen(say("כתובת השרת", "Server address"), message, say("להתחבר", "Connect"), memory, onSubmit = submit) {
					Field(
						say("למשל tv.example.org", "For example tv.example.org"),
						name, memory, "form/address", { name = it }, KeyboardType.Uri, submit,
					)
				}
			}

			Step.SignIn -> {
				BackTo(back())
				SignInScreen(code, minutes, signInPage(server, code), memory, codeOff) {
					name = ""
					password = ""
					memory.focus("form/name")
					show(Step.Password)
				}
				message?.let { Note(it) }
			}

			Step.Password -> {
				BackTo { signIn() }
				val button = if (busy) say("מתחברים", "Signing in") else say("להתחבר", "Sign in")
				FormScreen(say("שם וסיסמה", "Name and password"), message, button, memory, onSubmit = ::passwordSignIn) {
					Field(say("שם", "Name"), name, memory, "form/name", { name = it })
					Field(
						say("סיסמה", "Password"),
						password, memory, "form/password", { password = it }, KeyboardType.Password, ::passwordSignIn,
					)
				}
			}

			Step.Who, Step.Add, is Step.Menu -> Who(now)
			Step.Together -> {
				BackTo { who() }
				val people = entries(household.list().filterNot { it.shared })
				TogetherScreen(
					people, chosen, busy, message, memory,
					onToggle = { chosen = if (it in chosen) chosen - it else chosen + it },
					onCreate = ::create,
				)
			}

			is Step.Pin -> {
				BackTo { who() }
				PinScreen(
					now.name, typed, message, memory,
					hint = say("הקוד שלכם", "Your PIN"),
				) { typed(now, it) }
			}

			is Step.Rename -> {
				BackTo { who() }
				val submit = {
					if (!busy && name.isNotBlank()) {
						busy = true
						work {
							try {
								message = household.rename(now.card, name)
								if (message == null) who()
							} finally {
								busy = false
							}
						}
					}
				}
				val button = if (busy) say("שומרים", "Saving") else say("לשמור", "Save")
				FormScreen(say("שם לפרופיל המשותף", "Name for the shared profile"), message, button, memory, onSubmit = submit) {
					Field(say("שם", "Name"), name, memory, "form/name", { name = it.take(40) }, onDone = submit)
				}
			}

			is Step.ChoosePicture -> {
				BackTo(now.then)
				PictureScreen(now.name, themes, memory) { picture ->
					work {
						household.choosePicture(now.user, picture.id)
						now.then()
					}
				}
			}

			is Step.Agree -> {
				BackTo { notNow() }
				ConsentScreen(
					now.name, agreed, memory,
					onCheck = { agreed = !agreed },
					onAgree = {
						consent.give(now.person)
						work { done(now.opens) }
					},
					onLater = ::notNow,
					onStatement = { step = Step.Statement(now) },
				)
			}

			is Step.Statement -> {
				BackTo {
					memory.focus("consent/statement")
					step = now.back
				}
				PrivacyScreen(memory)
			}

			Step.Down -> DownScreen(
				requireContext().noInternet(), memory,
				onAddress = if (BuildConfig.DEBUG || BuildConfig.IDANFLIX_SERVER.isBlank()) ::askAddress else null,
				wrongClock = wrongClock,
			) { begin() }
		}
	}

	@Composable
	private fun BoxScope.Who(now: Step) {
		val list = remember(now, cards) { household.list() }
		WhoScreen(
			entries(list), memory,
			onPick = { id -> member(id)?.let(::choose) },
			onAdd = {
				// only our service can make a shared profile
				if (service.off) signIn()
				else {
					memory.focus("dialog/0")
					step = Step.Add
				}
			},
			onEdit = ::menu,
		)
		val close = { key: String ->
			memory.focus(key)
			step = Step.Who
		}
		when (now) {
			Step.Add -> ChoiceDialog(
				say("הוספה", "Add"),
				listOf(
					say("אדם", "A person") to { signIn() },
					say("פרופיל משותף", "Shared profile") to {
						if (list.count { !it.shared } < 2) {
							message =
								say("צריך קודם שני אנשים שמחוברים בטלוויזיה הזאת", "First, two people need to be signed in on this TV")
							close("who/add")
						} else {
							chosen = emptySet()
							memory.focus(null)
							show(Step.Together)
						}
					},
				),
				memory, { close("who/add") },
			)

			is Step.Menu -> {
				val profile = list.firstOrNull { it.id.toString() == now.profile }
				if (profile != null) {
					// somebody's card with a code is theirs: ask for it first
					val guarded = { then: () -> Unit ->
						if (profile.hasPin) pin(profile.id, profile.name, then) else then()
					}
					ChoiceDialog(
						profile.name,
						listOfNotNull(
							if (service.off) null else say("לבחור תמונה", "Choose a picture") to {
								guarded {
									viewer = profile.id
									show(Step.Wait())
									work {
										if (loadThemes(profile.id)) step = Step.ChoosePicture(profile.id, profile.name) { who() }
										else {
											who()
											message = say("אי אפשר לבחור תמונה כרגע", "You can't choose a picture right now")
										}
									}
								}
							},
							if (service.off || !profile.shared) null else say("לשנות את השם", "Change the name") to {
								guarded {
									name = profile.name
									memory.focus("form/name")
									show(Step.Rename(profile.id))
								}
							},
							say("להתנתק מהטלוויזיה הזאת", "Sign out of this TV") to {
								guarded {
									household.signOut(profile.id)
									if (sessions.currentSession.value?.userId == profile.id) sessions.destroyCurrentSession()
									if (server?.let { household.members(it) }.isNullOrEmpty()) signIn() else who()
								}
							},
						),
						memory, { close("who/${now.profile}") },
					)
				}
			}

			else -> message?.let { Note(it) }
		}
	}
}
