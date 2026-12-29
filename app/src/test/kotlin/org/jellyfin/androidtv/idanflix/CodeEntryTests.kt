package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.androidtv.idanflix.data.CodeEntry
import org.jellyfin.androidtv.idanflix.data.CodeTask
import org.jellyfin.androidtv.idanflix.data.PinAnswer

class CodeEntryTests : FunSpec({
	val sent = mutableListOf<String>()
	var server: PinAnswer = PinAnswer.Right
	fun entry(task: CodeTask) = CodeEntry(
		task,
		check = { sent += "check $it"; if (it == "1111") PinAnswer.Right else PinAnswer.Wrong },
		save = { pin, old -> sent += "save $pin $old"; server },
		remove = { sent += "remove $it"; server },
	)
	beforeTest {
		sent.clear()
		server = PinAnswer.Right
	}

	test("a new code is typed twice before it is sent") {
		val code = entry(CodeTask.SET)
		code.type("123") shouldBe null
		code.typed shouldBe "123"
		code.type("1234") shouldBe null
		code.typed shouldBe ""
		code.type("1235") shouldBe null
		code.message shouldBe "לא אותו קוד. בוחרים שוב"
		sent shouldBe emptyList()

		code.type("1234")
		code.type("1234") shouldBe "הקוד נשמר"
		sent shouldBe listOf("save 1234 null")
	}

	test("changing asks for the old code first and sends both") {
		val code = entry(CodeTask.CHANGE)
		code.type("9999") shouldBe null
		code.message shouldBe "הקוד לא נכון. נסו שוב"
		code.title shouldBe "הקוד הנוכחי"
		code.type("1111")
		code.type("2222")
		code.type("2222") shouldBe "הקוד נשמר"
		sent shouldBe listOf("check 9999", "check 1111", "save 2222 1111")
	}

	test("removing sends the old code once, and says when the server cannot") {
		server = PinAnswer.Unreachable
		val code = entry(CodeTask.REMOVE)
		code.type("1111") shouldBe null
		code.message shouldBe "אי אפשר להסיר את הקוד כרגע"
		server = PinAnswer.Right
		code.type("1111") shouldBe "הקוד הוסר"
		sent shouldBe listOf("remove 1111", "remove 1111")
	}
})
