package org.jellyfin.androidtv.idanflix

import android.content.SharedPreferences
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.idanflix.data.CrashGuard
import org.jellyfin.androidtv.idanflix.data.Reports
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import org.jellyfin.androidtv.idanflix.data.clockBehind
import org.jellyfin.androidtv.idanflix.data.describe
import org.jellyfin.androidtv.idanflix.data.wordless
import java.io.File
import java.io.IOException
import java.security.cert.CertificateNotYetValidException
import javax.net.ssl.SSLHandshakeException

private fun store(kept: MutableMap<String, Any?>): SharedPreferences {
	val editor = mockk<SharedPreferences.Editor>(relaxed = true)
	every { editor.putInt(any(), any()) } answers { kept[firstArg()] = secondArg<Int>(); editor }
	every { editor.putString(any(), any()) } answers { kept[firstArg()] = secondArg<String?>(); editor }
	every { editor.remove(any()) } answers { kept.remove(firstArg<String>()); editor }
	return mockk {
		every { edit() } returns editor
		every { getInt(any(), any()) } answers { kept[firstArg()] as Int? ?: secondArg() }
		every { getString(any(), any()) } answers { kept[firstArg()] as String? }
	}
}

class SafetyTests : FunSpec({
	test("a crash is told by its kinds and places, never by its words") {
		val told = describe(IllegalStateException("token abc of dana", NullPointerException("secret")))
		told shouldContain "IllegalStateException"
		told shouldContain "NullPointerException"
		told shouldContain "SafetyTests"
		told shouldNotContain "dana"
		told shouldNotContain "secret"
		told shouldNotContain "\n"
		(told.length <= 200) shouldBe true
	}

	test("a crash report keeps the kinds and places of an error and none of its words") {
		val trace = """java.lang.IllegalStateException: token abc of dana at home.example.org:8096
			|dana.example.org: more words
			|	at org.jellyfin.androidtv.Foo${'$'}bar${'$'}1.invoke(Foo.kt:12)
			|	Suppressed: java.io.IOException: secret
			|		at a.B.<init>(B.java:3)
			|Caused by: java.net.ConnectException: secret
			|	... 7 more""".trimMargin()
		wordless(trace) shouldBe """java.lang.IllegalStateException
			|	at org.jellyfin.androidtv.Foo${'$'}bar${'$'}1.invoke(Foo.kt:12)
			|	Suppressed: java.io.IOException
			|		at a.B.<init>(B.java:3)
			|Caused by: java.net.ConnectException
			|	... 7 more""".trimMargin()
	}

	test("one crash, or being closed by the TV many times, leads to no safe home") {
		val kept = mutableMapOf<String, Any?>()
		var now = 0L
		fun start() = CrashGuard(store(kept), 1) { now }
		repeat(5) { start().safe shouldBe false }
		start().crashed(IllegalStateException())
		start().safe shouldBe false
		start().survived()
		start().crashed(IllegalStateException())
		start().safe shouldBe false
		start().crashed(IllegalStateException())
		start().safe shouldBe true
		// asked for, and one more crash leads back
		start().tryUsual()
		start().safe shouldBe false
		// long after the start it is no crash at start
		val late = start()
		now = 61_000
		late.crashed(IllegalStateException())
		start().safe shouldBe false
	}

	test("a certificate from the future means the TV's clock is behind") {
		val error = SSLHandshakeException("chain").apply { initCause(CertificateNotYetValidException()) }
		clockBehind(error) shouldBe true
		clockBehind(IOException("timeout")) shouldBe false
	}

	test("a TV says which box and version it is, with the last crash") {
		val server = FakeService()
		server.answer = 200 to """{"ok":true}"""
		val reports = Reports(ServiceClient { server.address }, File.createTempFile("reports", ".json"), { "t" })
		reports.tv("t", "device-1", "Box\nX", "0.4.0", "boom") shouldBe true
		server.asked.single() shouldContain """POST /idanflix/api/app/tv {"device":"device-1","model":"Box X","version":"0.4.0","error":"boom"}"""
		server.answer = 404 to "{}"
		reports.tv("t", "device-1", "Box", "0.4.0", null) shouldBe false
		server.stop()
	}
})
