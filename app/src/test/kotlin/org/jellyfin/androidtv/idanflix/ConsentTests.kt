package org.jellyfin.androidtv.idanflix

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.robolectric.RuntimeEnvironment
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.jellyfin.androidtv.idanflix.data.Comfort
import org.jellyfin.androidtv.idanflix.data.Consent
import org.jellyfin.androidtv.idanflix.data.Household
import org.jellyfin.androidtv.idanflix.data.Profile
import org.jellyfin.androidtv.idanflix.ui.ConsentScreen
import org.jellyfin.androidtv.idanflix.ui.PrivacyScreen
import org.jellyfin.androidtv.idanflix.ui.TakeBackQuestion
import org.jellyfin.sdk.model.DeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

/** Nobody's viewing is collected before they agreed themselves (legal review, 28.12). */
class ConsentTests : ScreenBase("2026-12-28 — consent") {
	private val one = Profile(UUID.randomUUID(), "איתן", shared = false, hasPin = false, pictures = emptyList())
	private val two = Profile(UUID.randomUUID(), "נועה", shared = false, hasPin = false, pictures = emptyList())
	private val both = Profile(UUID.randomUUID(), "איתן & נועה", shared = true, hasPin = false, pictures = emptyList())
	private val household = mockk<Household>(relaxed = true) {
		every { list() } returns listOf(one, two, both)
		// the server cannot be asked: what is known here decides
		every { token(any()) } returns null
		coEvery { whose(both.id) } returns listOf(one, two)
	}
	private fun consent() = Consent(RuntimeEnvironment.getApplication(), household, mockk(relaxed = true), DeviceInfo("1", "tv"))
	private fun missing(of: Profile) = runBlocking { consent().missing(of.id) }

	@Test
	fun `one person's yes is not another's, and a shared profile needs each`() {
		assertEquals(one, missing(one))
		consent().give(one.id)
		// kept over a restart of the app
		assertNull(missing(one))
		assertEquals(two, missing(two))
		assertEquals(two, missing(both))
		consent().give(two.id)
		assertNull(missing(both))
	}

	@Test
	fun `a shared profile with nobody of it signed in here is asked for itself`() {
		coEvery { household.whose(both.id) } returns emptyList()
		assertEquals(both, missing(both))
		consent().give(both.id)
		assertNull(missing(both))
	}

	@Test
	fun `taken back asks again`() {
		consent().give(one.id)
		consent().takeBack(one.id)
		assertEquals(one, missing(one))
		consent().give(one.id)
		assertNull(missing(one))
	}

	private var checked by mutableStateOf(false)
	private val did = mutableListOf<String>()

	private fun screen(comfort: Comfort = Comfort()) {
		memory.focus("consent/box")
		show(comfort) {
			ConsentScreen("איתן", checked, memory, { checked = !checked }, { did += "agree" }, { did += "later" }, { did += "statement" })
		}
	}

	@Test
	fun `the button agrees only after the box is marked`() {
		screen()
		save("01-empty")
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		assertEquals("consent/agree", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(emptyList<String>(), did)
		press(KeyEvent.KEYCODE_DPAD_UP)
		assertEquals("consent/box", memory.focused)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(true, checked)
		assertEquals(emptyList<String>(), did)
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		save("02-marked")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("agree"), did)
	}

	@Test
	fun `every button is reached with the arrows`() {
		screen()
		press(KeyEvent.KEYCODE_DPAD_DOWN)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		press(KeyEvent.KEYCODE_DPAD_LEFT)
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("later", "statement"), did)
	}

	@Test
	fun `large letters, and English`() {
		screen(comfort = Comfort(textScale = 1.3f))
		save("03-large")
		screen(comfort = Comfort(english = true))
		save("04-english")
	}

	@Test
	fun `taking it back is under the statement, and asks first`() {
		memory.focus("privacy/back")
		show { PrivacyScreen(memory, null, { did += "ask" }) }
		save("05-statement")
		memory.focus("dialog/0")
		show { TakeBackQuestion(memory, { did += "back" }, { did += "keep" }) }
		save("06-take-back")
		press(KeyEvent.KEYCODE_DPAD_CENTER)
		assertEquals(listOf("keep"), did)
	}
}
