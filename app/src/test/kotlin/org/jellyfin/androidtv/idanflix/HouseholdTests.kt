package org.jellyfin.androidtv.idanflix

import android.content.Context
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.androidtv.auth.model.AuthenticationStoreServer
import org.jellyfin.androidtv.auth.model.AuthenticationStoreUser
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.idanflix.data.AskAgain
import org.jellyfin.androidtv.idanflix.data.Household
import org.jellyfin.androidtv.idanflix.data.Me
import org.jellyfin.androidtv.idanflix.data.MePart
import org.jellyfin.androidtv.idanflix.data.Profiles
import org.jellyfin.androidtv.idanflix.data.ServiceClient
import java.io.File
import java.util.UUID

class HouseholdTests : FunSpec({
	val service = FakeService()
	afterSpec { service.stop() }
	val (one, two, guest, child, card) = List(5) { UUID.randomUUID() }
	val known = mutableMapOf<UUID, Me?>()
	val server = UUID.randomUUID()
	val household = Household(
		mockk<Context> { every { filesDir } returns File("build/none") },
		mockk(), mockk(),
		mockk<AuthenticationStore> {
			every { getServers() } returns mapOf(server to AuthenticationStoreServer("s", service.address))
			every { getServer(server) } returns AuthenticationStoreServer("s", service.address)
			every { getUsers(server) } returns listOf(one, two, guest, child, card).associateWith { AuthenticationStoreUser("n", accessToken = "t") }
			every { getUser(server, any()) } returns AuthenticationStoreUser("n", accessToken = "t")
		},
		mockk<Profiles> {
			every { me(any()) } answers { known[firstArg()] }
			every { putMe(any(), any()) } answers { known[firstArg()] = secondArg() }
		},
		ServiceClient { service.address },
	)
	beforeTest {
		known.clear()
		known[one] = Me(memberId = 1)
		known[two] = Me(memberId = 2)
		known[guest] = Me(memberId = 9)
		known[child] = Me(memberId = 3, child = true)
		known[card] = Me(shared = true, memberId = null, members = listOf(MePart(1), MePart(2), MePart(3)))
	}

	test("a shared profile acts in the name of its grown members only, never of another adult on this TV") {
		household.whose(card).map { it.id }.toSet() shouldBe setOf(one, two)
		known[one] = Me(memberId = 7)
		known[two] = Me(memberId = 8)
		household.whose(card) shouldBe emptyList()
	}

	test("a member this TV knows too little about is read again") {
		known[two] = Me()
		service.answer = 200 to """{"member_id":2}"""
		household.whose(card).map { it.id }.toSet() shouldBe setOf(one, two)
		known[two] = null
		service.answer = 404 to ""
		household.whose(card).map { it.id } shouldBe listOf(one)
	}

	test("somebody without a picture gets one by chance that nobody else has; a chosen one stays") {
		service.answer = 200 to """{"member_id":1}"""
		service.answers["/pictures"] = 200 to """{"animals":["fox.jpg","owl.jpg"],"little":["bear.jpg"]}"""
		fun sent() = service.asked.filter { it.startsWith("PUT") }
		service.asked.clear()
		known[two] = Me(picture = "animals/owl.jpg")
		known[guest] = Me(picture = "little/bear.jpg")
		household.defaultPicture(one)
		sent().single() shouldBe """PUT /idanflix/api/app/me/picture {"picture":"animals/fox.jpg"}"""

		service.asked.clear()
		household.defaultPicture(two)
		household.defaultPicture(card)
		sent() shouldBe emptyList()
		// the row for small children is not offered
		household.pictures(one)!!.keys shouldBe setOf("animals")

		// a server without pictures
		service.asked.clear()
		service.answers["/pictures"] = 200 to "{}"
		household.defaultPicture(one)
		sent() shouldBe emptyList()
		service.answers.clear()
	}

	test("a shared profile shows its members until it has a picture of its own") {
		val faces = File("build/none/idanflix/faces").apply { mkdirs() }
		val files = listOf("animals_fox.jpg", "animals_owl.jpg", "space_rocket.jpg").map { File(faces, it).apply { writeText("x") } }
		known[card] = Me(shared = true, members = listOf(MePart(1, picture = "animals/fox.jpg"), MePart(2, picture = "animals/owl.jpg")))
		fun shown() = household.list().first { it.id == card }.pictures.map { File(it!!).name }
		shown() shouldBe listOf("animals_fox.jpg", "animals_owl.jpg")
		known[card] = known[card]!!.copy(picture = "space/rocket.jpg")
		shown() shouldBe listOf("space_rocket.jpg")
		files.forEach { it.delete() }
	}

	test("a picture the service is too busy for is asked for again, a missing one is not") {
		val client = OkHttpClient.Builder().addInterceptor(AskAgain(pause = 20)).build()
		fun code() = client.newCall(Request.Builder().url(service.address + "picture").build()).execute().use { it.code }
		service.asked.clear()
		service.answers["/picture"] = 429 to ""
		val later = Thread { Thread.sleep(50); service.answers["/picture"] = 200 to "x" }.apply { start() }
		code() shouldBe 200
		later.join()
		service.answers["/picture"] = 429 to ""
		service.asked.clear()
		code() shouldBe 429
		service.asked.size shouldBe 7
		service.answers["/picture"] = 404 to ""
		service.asked.clear()
		code() shouldBe 404
		service.asked.size shouldBe 1
		service.answers.clear()
	}
})
