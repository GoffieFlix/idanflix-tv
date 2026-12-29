package org.jellyfin.androidtv.idanflix.data

import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.SubtitlePlaybackMode
import org.jellyfin.sdk.model.api.UserConfiguration

/** Which subtitles a film starts with. Used by the player, which is upstream's. */
object HebrewSubtitles {
	private fun best(streams: List<MediaStream>, byServer: Int?) =
		streams.firstOrNull { it.index == byServer } ?: streams.firstOrNull { it.isTextSubtitleStream } ?: streams.firstOrNull()

	fun isHebrew(language: String?) = language?.lowercase() in setOf("heb", "he")

	/**
	 * The server's choice when this person made one there. Else Hebrew, unless the film speaks it: a new account on the
	 * server has no language, and would get English or nothing. A film still waiting for its Hebrew starts in English.
	 * [wanted] is the person's choice in our settings (Comfort.subtitles); other than Hebrew it comes before all that.
	 */
	@JvmStatic
	@JvmOverloads
	fun choose(source: MediaSourceInfo, user: UserConfiguration?, wanted: Int = Comfort.SUBTITLES_HEBREW): Int? {
		val byServer = source.defaultSubtitleStreamIndex
		if (wanted == Comfort.SUBTITLES_NONE) return null
		if (wanted == Comfort.SUBTITLES_ENGLISH) best(english(source), byServer)?.let { return it.index }
		if (user?.subtitleMode == SubtitlePlaybackMode.NONE || !user?.subtitleLanguagePreference.isNullOrBlank()) return byServer
		val streams = source.mediaStreams.orEmpty()
		val spoken = streams.filter { it.type == MediaStreamType.AUDIO }
			.let { audio -> audio.firstOrNull { it.index == source.defaultAudioStreamIndex } ?: audio.firstOrNull() }
		if (isHebrew(spoken?.language)) return byServer
		val hebrew = streams.filter { it.type == MediaStreamType.SUBTITLE && isHebrew(it.language) && !it.isForced }
		return (best(hebrew, byServer) ?: best(english(source), byServer))?.index ?: byServer
	}

	private fun english(source: MediaSourceInfo) = source.mediaStreams.orEmpty().filter {
		it.type == MediaStreamType.SUBTITLE && it.language?.lowercase() in setOf("eng", "en") && !it.isForced
	}
}
