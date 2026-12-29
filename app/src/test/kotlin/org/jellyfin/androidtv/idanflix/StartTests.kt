package org.jellyfin.androidtv.idanflix

import android.app.Application
import android.os.Looper
import android.view.KeyEvent
import io.mockk.verify
import androidx.compose.runtime.State
import androidx.fragment.app.FragmentActivity
import coil3.ImageLoader
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.jellyfin.androidtv.auth.model.ServerAdditionState
import org.jellyfin.androidtv.auth.model.UnableToConnectState
import org.jellyfin.androidtv.idanflix.data.PhoneDoor
import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import org.jellyfin.androidtv.auth.model.PrivateUser
import org.jellyfin.androidtv.auth.model.Server
import org.jellyfin.androidtv.auth.repository.AuthenticationRepository
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.repository.Session
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.di.defaultDeviceInfo
import org.jellyfin.androidtv.idanflix.app.EXTRA_EDIT
import org.jellyfin.androidtv.idanflix.app.EXTRA_SWITCH_TO
import org.jellyfin.androidtv.idanflix.app.StartFragment
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Consent
import org.jellyfin.androidtv.idanflix.data.Content
import org.jellyfin.androidtv.idanflix.data.Household
import org.jellyfin.androidtv.idanflix.data.Me
import org.jellyfin.androidtv.idanflix.data.PinAnswer
import org.jellyfin.androidtv.idanflix.data.Profile
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.ui.ScreenMemory
import org.jellyfin.sdk.Jellyfin
import org.jellyfin.sdk.model.DeviceInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.UUID

/** Who gets in, and what is asked first. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "iw-rIL-w960dp-h540dp-land-xhdpi")
class StartTests {
	private val father = Profile(UUID.randomUUID(), "אבא", shared = false, hasPin = true, pictures = emptyList())
	private val mother = Profile(UUID.randomUUID(), "אמא", shared = false, hasPin = false, pictures = emptyList())
	private val guest = Profile(UUID.randomUUID(), "יואב", shared = false, hasPin = false, pictures = emptyList())
	private val family = listOf(father, mother, guest)
	private val server = mockk<Server>(relaxed = true)
	private val household = mockk<Household>(relaxed = true)
	private val fragment = StartFragment()
	/** Set: no server is known yet. */
	private var address: String? = null
	private var typed: String? = null
	/** What the search for a server answers, and the addresses it was asked for. */
	private var found: Flow<ServerAdditionState> = flow { awaitCancellation() }
	private val tried = mutableListOf<String>()
	private var off = false
	/** Who has not agreed to the privacy statement. */
	private var asked: Profile? = null
	private val consent = mockk<Consent>(relaxed = true) { coEvery { missing(any()) } answers { asked } }
	private val profiles = mockk<Profiles>(relaxed = true)
	private val sessions = mockk<SessionRepository>(relaxed = true)
	private val controller by lazy { Robolectric.buildActivity(FragmentActivity::class.java).setup() }

	private fun user(of: Profile) = mockk<PrivateUser>(relaxed = true) {
		every { id } returns of.id
		every { name } returns of.name
	}

	private fun open(current: Profile, on: List<Profile> = family) {
		every { household.list() } returns on
		every { household.members(any()) } returns on.map(::user)
		coEvery { household.server() } returns server.takeIf { address == null }
		coEvery { household.refresh(any()) } returns Me()
		startKoin {
			modules(module {
				single { household }
				single { consent }
				single { mockk<Jellyfin>(relaxed = true) }
				single(defaultDeviceInfo) { DeviceInfo("1", "tv") }
				single { mockk<ServerRepository>(relaxed = true) { every { addServer(any()) } answers { tried += firstArg<String>(); found } } }
				single {
					sessions.apply {
						every { currentSession } returns MutableStateFlow(Session(current.id, UUID.randomUUID(), "t"))
					}
				}
				single { mockk<AuthenticationRepository>(relaxed = true) }
				single { mockk<UserRepository>(relaxed = true) }
				single {
					profiles.apply {
						every { comfort(any<UUID>()) } returns Comfort()
						every { me(any()) } returns Me(picture = "x/y.jpg")
						every { serverAddress } returns address.orEmpty()
						every { typedAddress } returns typed
						every { lastUsed } returns System.currentTimeMillis()
						every { lastViewer } returns current.id.toString()
					}
				}
				single { mockk<ServiceClient>(relaxed = true) { every { off } returns this@StartTests.off } }
				single { mockk<ImageLoader>(relaxed = true) }
				single { mockk<Content>(relaxed = true) }
			})
		}
		controller.get().supportFragmentManager.beginTransaction().add(android.R.id.content, fragment).commitNow()
		idle()
	}

	/** As in ScreenBase: Compose's last frame has to happen, or the next test gets none and no key arrives. */
	@After
	fun close() {
		controller.get().setContentView(android.view.View(controller.get()))
		idle()
		controller.pause().stop().destroy()
		idle()
		stopKoin()
	}

	private fun idle() = repeat(10) {
		Thread.sleep(5)
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
	}

	private fun field(name: String) = StartFragment::class.java.getDeclaredField(name).apply { isAccessible = true }.get(fragment)
	private val step get() = (field("step\$delegate") as State<*>).value.toString()

	private fun call(name: String, value: Any) {
		StartFragment::class.java.declaredMethods.single { it.name == name && it.parameterCount == 1 }
			.apply { isAccessible = true }.invoke(fragment, value)
		idle()
	}

	@Test
	fun `a code is asked for where there is one, and nowhere else`() {
		open(guest)
		step shouldStartWith "Wait"
		call("choose", user(mother))
		step shouldStartWith "Wait"
		call("choose", user(father))
		step shouldStartWith "Pin(user=${father.id}"
	}

	@Test
	fun `a profile that the server marks as a child's is never opened`() {
		asked = guest
		open(guest)
		every { profiles.me(guest.id) } returns Me(child = true)
		call("choose", user(guest))
		assertEquals("Who", step)
		verify { sessions.destroyCurrentSession() }
		verify(exactly = 0) { profiles.lastViewer = any() }
	}

	@Test
	fun `a shared profile needs the codes of its people`() {
		open(guest)
		@Suppress("UNCHECKED_CAST")
		(field("chosen\$delegate") as androidx.compose.runtime.MutableState<Set<String>>).value =
			setOf(father.id.toString(), mother.id.toString())
		call("create", "ההורים")
		step shouldStartWith "Pin(user=${father.id}"
		coEvery { household.checkPin(father.id, "1234") } returns PinAnswer.Right
		StartFragment::class.java.declaredMethods.single { it.name == "typed" }.apply { isAccessible = true }
			.invoke(fragment, (field("step\$delegate") as State<*>).value, "1234")
		idle()
		assertEquals("Together", step)
	}

	@Test
	fun `a test build shows the address it was built with, ready to approve`() {
		address = "https://tv.example.org"
		open(guest)
		// a phone first; the remote for whoever prefers it, and Back to the phone
		if (step == "Pair") {
			assertEquals("pair/type", (field("memory") as ScreenMemory).focused)
			press(KeyEvent.KEYCODE_DPAD_CENTER)
			assertEquals("Address", step)
			press(KeyEvent.KEYCODE_BACK)
			assertEquals("Pair", step)
			press(KeyEvent.KEYCODE_DPAD_CENTER)
		}
		assertEquals("Address", step)
		assertEquals("https://tv.example.org", (field("name\$delegate") as State<*>).value)
		assertEquals("form/submit", (field("memory") as ScreenMemory).focused)
	}

	@Test
	fun `nobody is let in before they agreed, and only the button agrees`() {
		asked = father
		open(father, listOf(father))
		step shouldStartWith "Agree(person=${father.id}"
		verify(exactly = 0) { profiles.lastViewer = any() }
		val memory = field("memory") as ScreenMemory
		assertEquals("consent/box", memory.focused)
		// the full statement and back
		memory.focus("consent/statement")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		step shouldStartWith "Statement"
		press(KeyEvent.KEYCODE_BACK)
		step shouldStartWith "Agree"
		// not marked: the button does nothing
		memory.focus("consent/agree")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		step shouldStartWith "Agree"
		verify(exactly = 0) { consent.give(any()) }
		// Back lets nobody in
		press(KeyEvent.KEYCODE_BACK)
		assertEquals("Who", step)
		verify { sessions.destroyCurrentSession() }
		verify(exactly = 0) { consent.give(any()) }
		verify(exactly = 0) { profiles.lastViewer = any() }
	}

	@Test
	fun `marked and agreed goes in, and the next person starts with an empty box`() {
		asked = father
		open(father, listOf(father))
		every { consent.give(father.id) } answers { asked = mother }
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		verify { consent.give(father.id) }
		step shouldStartWith "Agree(person=${mother.id}"
		assertEquals(false, (field("agreed\$delegate") as State<*>).value)
		every { consent.give(mother.id) } answers { asked = null }
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		verify { profiles.lastViewer = father.id.toString() }
	}

	private fun press(key: Int) {
		val screen = controller.get().window.decorView
		screen.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
		idle()
		screen.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
		idle()
	}

	@Test
	fun `the pencil in the name menu opens the choices of that profile`() {
		controller.get().intent.putExtra(EXTRA_SWITCH_TO, "").putExtra(EXTRA_EDIT, mother.id.toString())
		open(mother)
		assertEquals("Menu(profile=${mother.id})", step)
		press(KeyEvent.KEYCODE_BACK)
		idle()
		assertEquals("Who", step)
		assertEquals("who/${mother.id}", (field("memory") as ScreenMemory).focused)
		// everybody here gets a picture, not only the one who came in
		for (one in listOf(mother, guest)) coVerify { household.defaultPicture(one.id) }
	}

	@Test
	fun `with our service off nothing that needs it is offered beside the cards`() {
		off = true
		controller.get().intent.putExtra(EXTRA_SWITCH_TO, "")
		open(mother)
		val memory = field("memory") as ScreenMemory
		memory.focus("who/${guest.id}")
		idle()
		press(KeyEvent.KEYCODE_MENU)
		step shouldStartWith "Menu"
		// its first and only line signs out
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		verify { household.signOut(guest.id) }

		memory.focus("who/add")
		idle()
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals("SignIn", step)
	}

	@Test
	fun `an address pasted on a phone reaches the TV, and a wrong one asks again on both`() {
		mockkObject(PhoneDoor)
		try {
			lateinit var door: PhoneDoor
			every { PhoneDoor.open(any<Context>(), any(), any()) } answers {
				PhoneDoor.open("127.0.0.1", secondArg<CoroutineScope>(), thirdArg())!!.also { door = it }
			}
			address = ""
			typed = "https://wrong.example.org"
			found = flowOf(UnableToConnectState(emptyMap()))
			every { profiles.serverAddress = any() } answers { address = firstArg() }
			open(guest)
			assertEquals("Pair", step)

			fun paste(text: String) = (URL(door.url).openConnection() as HttpURLConnection).run {
				instanceFollowRedirects = false
				doOutput = true
				outputStream.use { it.write("address=$text".toByteArray()) }
				assertEquals(303, responseCode)
				idle()
			}
			paste("wrong.example.org")
			assertEquals(listOf("wrong.example.org"), tried)
			assertEquals("Pair", step)
			(field("message\$delegate") as State<*>).value.toString() shouldContain "לא מצאנו"
			assertEquals("", address)
			URL("${door.url}/next").readText() shouldContain "לא מצאנו"

			found = flow { awaitCancellation() }
			paste("tv.example.org")
			assertEquals(listOf("wrong.example.org", "tv.example.org"), tried)
			step shouldStartWith "Wait"
			// a second phone does not move a TV that is on its way
			paste("other.example.org")
			assertEquals(2, tried.size)
		} finally {
			unmockkObject(PhoneDoor)
		}
	}

	/** A server that does not answer: Jellyfin's search for it takes half a minute. */
	@Test
	fun `a first connection that takes long says what to check, and goes on`() {
		address = "https://tv.example.org"
		typed = address
		open(guest)
		step shouldStartWith "Wait"
		step shouldNotContain "אינטרנט"
		shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6))
		step shouldStartWith "Wait"
		step shouldContain "אינטרנט"
	}
}
