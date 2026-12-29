package org.jellyfin.androidtv.idanflix

import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import org.jellyfin.androidtv.idanflix.data.PhoneDoor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.net.URLEncoder

/** The page the TV shows to a phone, asked over a real connection. */
class PhoneDoorTests {
	private val job = Job()
	private val came = mutableListOf<String>()
	private val door = PhoneDoor.open("127.0.0.1", CoroutineScope(job)) { came += it }!!

	@After
	fun close() {
		door.close()
		job.cancel()
	}

	private class Answer(val status: Int, val body: String, val to: String?)

	private fun ask(url: String, address: String? = null): Answer = (URL(url).openConnection() as HttpURLConnection).run {
		instanceFollowRedirects = false
		readTimeout = 5000
		if (address != null) {
			doOutput = true
			outputStream.use { it.write("address=${URLEncoder.encode(address, "UTF-8")}".toByteArray()) }
		}
		val status = responseCode
		Answer(status, (if (status < 400) inputStream else errorStream)?.reader()?.readText().orEmpty(), getHeaderField("Location"))
	}

	@Test
	fun `the address goes to the TV, and the phone goes on to sign in`() {
		ask(door.url).body shouldContain "name=address"
		assertEquals(303, ask(door.url, " https://tv.example.org ").status)
		assertEquals(listOf("https://tv.example.org"), came)
		ask("${door.url}/next").body shouldContain "refresh"
		door.next = "https://tv.example.org/web/#/quickconnect?code=471906"
		assertEquals(door.next, ask("${door.url}/next").to)
	}

	@Test
	fun `a wrong address is said on the phone, and it can be pasted again`() {
		ask(door.url, "https://wrong.example.org")
		door.refuse("not <there>")
		val again = ask("${door.url}/next").body
		again shouldContain "not &lt;there&gt;"
		again shouldContain "name=address"
		ask(door.url, "https://tv.example.org")
		ask("${door.url}/next").body shouldNotContain "there"
		assertEquals(2, came.size)
		// not an address at all: the TV hears nothing
		ask(door.url, "שלום")
		ask("${door.url}/next").body shouldContain "role=alert"
		assertEquals(2, came.size)
	}

	@Test
	fun `whoever did not scan the code gets nothing`() {
		val root = door.url.substringBeforeLast('/')
		for (path in listOf("/", "/abc", "/abc/next")) assertEquals(404, ask(root + path).status)
		assertEquals(404, ask("$root/abc", "https://evil.example.org").status)
		assertEquals(emptyList<String>(), came)
	}

	@Test
	fun `a phone that sends nonsense or goes away does not close the page`() {
		val port = URL(door.url).port
		Socket("127.0.0.1", port).close()
		Socket("127.0.0.1", port).use { it.getOutputStream().write("x".repeat(9000).toByteArray()) }
		assertEquals(200, ask(door.url).status)
		door.close()
		assertThrows(java.io.IOException::class.java) { ask(door.url) }
	}

	@Test
	fun `the address is found in whatever was pasted`() {
		fun found(text: String) = PhoneDoor.address("address=" + URLEncoder.encode(text, "UTF-8"))
		assertEquals("tv.example.org", found("tv.example.org"))
		assertEquals("https://tv.example.org:8443", found("הכתובת: https://tv.example.org:8443/web/ להתראות"))
		assertEquals("http://10.0.0.5:8096", found("http://10.0.0.5:8096"))
		assertEquals("tv.example.org", found("הכתובת היא tv.example.org."))
		assertEquals(null, found("hello"))
		assertEquals(null, PhoneDoor.address("address=%zz"))
		assertEquals(null, PhoneDoor.address("other=tv.example.org"))
	}
}
