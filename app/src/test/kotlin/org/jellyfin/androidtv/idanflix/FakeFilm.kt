package org.jellyfin.androidtv.idanflix

import org.jellyfin.androidtv.idanflix.player.Choice
import org.jellyfin.androidtv.idanflix.player.Film
import org.jellyfin.androidtv.idanflix.player.Look
import org.jellyfin.androidtv.idanflix.player.Subtitles

class FakeFilm : Film {
	override var position = 600_000L
	override var duration = 3_600_000L
	override var playing = true
	override var onClock = true
	private var loading = false
	override val going get() = playing || loading

	/** It wants to run and has nothing to show yet: a slow line, or right after a jump. */
	fun load() {
		playing = false
		loading = true
	}
	override var subtitles = Subtitles.TEXT
	override var shift = 0L
	val done = mutableListOf<String>()

	override fun pause() {
		loading = false
		playing = false
		done += "pause"
	}

	override fun resume() {
		loading = false
		playing = true
		done += "resume"
	}

	override fun seek(to: Long) {
		position = to
		done += "seek $to"
	}

	override fun reloadSubtitles() {
		done += "reload"
	}

	override fun savedShift(millis: Long) {
		done += "saved $millis"
	}

	override fun look(look: Look, save: Boolean) {
		done += "look ${look.size} ${look.height}" + if (save) " saved" else ""
	}

	override var look = Look()
	var subtitleList = listOf(Choice("1", "עברית", chosen = true), Choice("2", "אנגלית"), Choice("-1", "בלי כתוביות"))
	override fun subtitleChoices() = subtitleList
	override fun audioChoices() = listOf(Choice("3", "אנגלית", "5.1", chosen = true))
	override fun qualityChoices() = listOf(Choice("100", "האיכות המלאה", "1080p", chosen = true), Choice("4", "בינונית", "720p"))
	private var speed = "1.0"
	/** Sound that is passed on as it is. */
	var oneSpeed = false
	private var picture = "FIT"
	override fun speedChoices() = listOf("1.0" to "רגילה", "1.25" to "1.25").map { Choice(it.first, it.second, chosen = it.first == speed) }
	override fun pictureChoices() = listOf("FIT" to "כל התמונה", "STRETCH" to "למתוח").map { Choice(it.first, it.second, chosen = it.first == picture) }
	override fun choose(kind: Film.Kind, id: String) {
		if (kind == Film.Kind.SPEED && !oneSpeed) speed = id
		if (kind == Film.Kind.PICTURE) picture = id
		done += "${kind.name.lowercase()} $id"
	}

	override fun stats() = listOf(
		"אופן ניגון" to "Direct Play", "קצב ממוצע" to "9.6 Mbps", "וידאו" to "HEVC 1080p 23.976", "HDR" to "HDR10",
		"קול" to "EAC3 5.1, 640 kbps", "נטען מראש" to "42 s", "פריימים שנפלו" to "0", "מהירות מהשרת" to "87.0 Mbps",
		"כתוביות" to "SUBRIP, -0.5 s",
	)

	override fun report(reason: String?, subtitle: Boolean, at: Long) {
		done += "report ${reason ?: "general"} ${if (subtitle) "subtitles" else "film"} $at"
	}

	override fun playOther(next: Boolean) {
		done += if (next) "next" else "previous"
	}

	override fun autoOff() {
		done += "autoOff"
	}
}
