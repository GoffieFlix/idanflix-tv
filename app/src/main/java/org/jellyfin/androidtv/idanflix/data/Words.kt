package org.jellyfin.androidtv.idanflix.data

/** Phrases that depend on numbers or names, in the language of the app (spec 15.4: whole phrases, not joined pieces). */
object Words {
	fun timeLeft(minutes: Long): String =
		if (minutes <= 1) say("נשארה דקה", "1 minute left") else say("נשארו $minutes דקות", "$minutes minutes left")

	fun episode(season: Int?, number: Int?): String = listOfNotNull(
		season?.let { say("עונה $it", "Season $it") },
		number?.let { say("פרק $it", "Episode $it") },
	).joinToString(", ")

	fun duration(minutes: Long): String {
		if (minutes <= 0) return ""
		val hours = minutes / 60
		val rest = minutes % 60
		val h = when (hours) {
			0L -> null
			1L -> say("שעה", "1 hour")
			2L -> say("שעתיים", "2 hours")
			else -> say("$hours שעות", "$hours hours")
		}
		val m = when (rest) {
			0L -> null
			1L -> say("דקה", "1 minute")
			else -> say("$rest דקות", "$rest minutes")
		}
		return when {
			h == null -> m!!
			m == null -> h
			rest == 1L -> say("$h ודקה", "$h $m")
			else -> say("$h ו-$m", "$h $m")
		}
	}

	private val TAGS = Regex("""\s*</?(?:br|p|i|b)\s*/?>\s*""", RegexOption.IGNORE_CASE)

	/** "לנועה", "ל-Noa". */
	fun to(name: String): String = say(if (isHebrew(name.take(1))) "ל$name" else "ל-$name", "to $name")

	/** A line with Hebrew in it is a Hebrew line, also when it starts with "OK" or with an English name. */
	fun isHebrew(text: String): Boolean = text.any { it in '\u05D0'..'\u05EA' }

	/** On an English screen a Hebrew name inside an English sentence does not turn the sentence around; a Hebrew summary is Hebrew. */
	fun isHebrewLine(text: String): Boolean =
		if (Language.english) text.count { it in '\u05D0'..'\u05EA' } > text.count { it in 'a'..'z' || it in 'A'..'Z' } else isHebrew(text)

	/** Some summaries come with the tags of a web page in them. */
	fun plain(text: String): String = if ('<' in text) TAGS.replace(text, " ").trim() else text

	/** "איתן ונועה", "איתן, נועה ודנה". Also the name a shared account is made with, so in one language. */
	fun together(names: List<String>): String = when (names.size) {
		0 -> ""
		1 -> names[0]
		else -> names.dropLast(1).joinToString(", ") + " ו" + names.last() // hebrew
	}

	/**
	 * A shared profile as it is shown: "איתן & נועה". The account keeps the "ו", since Jellyfin takes no "&" in a name.
	 * A name somebody chose stays as it is: only one made of the [people] on this TV is changed.
	 */
	fun shared(name: String, people: List<String>): String {
		val parts = name.split(", ", " ו") // hebrew
		return if (parts.size > 1 && parts.all { it in people }) parts.joinToString(" & ") else name
	}
}
