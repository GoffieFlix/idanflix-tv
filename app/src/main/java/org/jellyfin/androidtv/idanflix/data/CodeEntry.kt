package org.jellyfin.androidtv.idanflix.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

private const val DIGITS = 4

enum class CodeTask { SET, CHANGE, REMOVE }

/** Choosing, changing or removing a person's own code (spec T18): which question is on the screen and what it does. */
class CodeEntry(
	private val task: CodeTask,
	private val check: suspend (String) -> PinAnswer,
	private val save: suspend (pin: String, old: String?) -> PinAnswer,
	private val remove: suspend (old: String) -> PinAnswer,
) {
	private enum class Ask { OLD, NEW, AGAIN }

	private val begin = if (task == CodeTask.SET) Ask.NEW else Ask.OLD
	private var ask by mutableStateOf(begin)
	var typed by mutableStateOf("")
		private set
	var message by mutableStateOf<String?>(null)
		private set
	private var busy = false
	private var old: String? = null
	private var first = ""

	val title: String
		get() = when (ask) {
			Ask.OLD -> say("הקוד הנוכחי", "Current PIN")
			Ask.NEW -> say("בוחרים קוד חדש", "Choose a new PIN")
			Ask.AGAIN -> say("שוב את אותו קוד", "Enter the same PIN again")
		}

	/** Takes what is typed so far. Returns what was done when there is nothing more to ask, else null. */
	suspend fun type(value: String): String? {
		if (busy) return null
		typed = value
		message = null
		if (value.length < DIGITS) return null
		busy = true
		return try {
			full(value)
		} finally {
			typed = ""
			busy = false
		}
	}

	private suspend fun full(value: String): String? {
		when (ask) {
			Ask.OLD -> if (task == CodeTask.REMOVE) {
				val answer = remove(value)
				if (answer == PinAnswer.Right) return say("הקוד הוסר", "PIN removed")
				message = said(answer, say("אי אפשר להסיר את הקוד כרגע", "Can't remove the PIN right now"))
			} else {
				val answer = check(value)
				if (answer == PinAnswer.Right) {
					old = value
					ask = Ask.NEW
				} else message = said(answer, say("אי אפשר לבדוק את הקוד כרגע", "Can't check the PIN right now"))
			}

			Ask.NEW -> {
				first = value
				ask = Ask.AGAIN
			}

			Ask.AGAIN -> if (value != first) {
				ask = Ask.NEW
				message = say("לא אותו קוד. בוחרים שוב", "The PINs don't match. Choose again")
			} else {
				val answer = save(value, old)
				if (answer == PinAnswer.Right) return say("הקוד נשמר", "PIN saved")
				ask = begin
				message = said(answer, say("אי אפשר לשמור את הקוד כרגע", "Can't save the PIN right now"))
			}
		}
		return null
	}

	private fun said(answer: PinAnswer, unreachable: String) = when (answer) {
		PinAnswer.Wrong -> say("הקוד לא נכון. נסו שוב", "Wrong PIN. Try again")
		PinAnswer.Wait -> say("יותר מדי ניסיונות. נסו בעוד כמה דקות", "Too many attempts. Try again in a few minutes")
		else -> unreachable
	}
}
