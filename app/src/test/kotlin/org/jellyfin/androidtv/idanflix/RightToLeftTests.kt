package org.jellyfin.androidtv.idanflix

import android.app.Application
import android.text.BidiFormatter
import android.text.SpannableString
import android.text.Spanned
import android.text.TextDirectionHeuristics
import android.text.style.StyleSpan
import org.jellyfin.androidtv.idanflix.player.rightToLeft
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.Bidi
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RightToLeftTests {
	/** As it is seen on screen, left to right, after Media3 marked it in a Hebrew app. */
	private fun seen(line: CharSequence): String {
		val text = BidiFormatter.getInstance(Locale.forLanguageTag("he")).unicodeWrap(line.toString(), TextDirectionHeuristics.LTR)
		val bidi = Bidi(text, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
		val order = Array<Any>(text.length) { it }
		Bidi.reorderVisually(ByteArray(text.length) { bidi.getLevelAt(it).toByte() }, 0, order, 0, text.length)
		return order.map { text[it as Int] }.filter { Character.getType(it).toByte() != Character.FORMAT }.joinToString("")
	}

	@Test
	fun `a full stop stands at the left end of a Hebrew line`() {
		assertEquals("the fault itself: without our mark it is on the right", '.', seen("כשיעלה השחר.").last())
		for (mark in ".!?,-") assertEquals("$mark", mark, seen(rightToLeft("כשיעלה השחר$mark")).first())
		assertEquals("a line that starts with English is still Hebrew", '.', seen(rightToLeft("NASA שלחה אותם.")).first())
	}

	@Test
	fun `every line by itself, and English stays as it was`() {
		assertEquals("\u202Bאחת,\u202C\nTwo.\n\u202Bשלוש!\u202C", rightToLeft("אחת,\nTwo.\nשלוש!").toString())
		assertEquals("\u202Bאחת\u202C\r\n\u202Bשתיים\u202C", rightToLeft("אחת\r\nשתיים").toString())
		assertEquals("\n\u202Bאחת\u202C\n", rightToLeft("\nאחת\n").toString())
		val english = "Two."
		assertEquals(true, rightToLeft(english) === english)
		assertEquals("", rightToLeft("").toString())
	}

	/** WWII Bomb Hunters on the TCL, 26.12: ".\u200Fהמוות אורב מתחת לאדמה". */
	@Test
	fun `a stop that the file keeps at the beginning goes to the end`() {
		for (line in listOf(".\u200Fהמוות אורב", ".המוות אורב", ". המוות אורב")) {
			assertEquals(line, "\u202Bהמוות אורב.\u202C", rightToLeft(line).toString())
		}
		assertEquals("\u202Bמה?!\u202C\n\u202Bכן.\u202C", rightToLeft("?!מה\n.כן").toString())
		// a line that goes on, a talk of two, a number and a line that has its stop stay as they are
		for (line in listOf("...ואז הלכנו", "- שלום", ".5 אחוז", ".כבר יש.")) {
			assertEquals("\u202B$line\u202C", rightToLeft(line).toString())
		}
	}

	@Test
	fun `italics stay on their words`() {
		val line = SpannableString("זה חשוב מאוד.").apply { setSpan(StyleSpan(2), 3, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
		val turned = rightToLeft(line) as Spanned
		val span = turned.getSpans(0, turned.length, StyleSpan::class.java).single()
		assertEquals("חשוב", turned.substring(turned.getSpanStart(span), turned.getSpanEnd(span)))
	}
}
