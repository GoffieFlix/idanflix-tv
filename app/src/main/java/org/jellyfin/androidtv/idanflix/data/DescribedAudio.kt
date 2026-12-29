package org.jellyfin.androidtv.idanflix.data

import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

/** Spec 15.3: a film's audio description is chosen by itself for a person who switched it on. Used by the player. */
object DescribedAudio : KoinComponent {
	// ponytail: files only say it in the track's name
	private val NAMES = Regex("(?i:audio[ -]?descri|descriptive)|\\bAD\\b|תיאור קולי") // hebrew

	fun track(streams: List<MediaStream>): Int? = streams.firstOrNull { stream ->
		stream.type == MediaStreamType.AUDIO && listOfNotNull(stream.title, stream.displayTitle).any(NAMES::containsMatchIn)
	}?.index

	@JvmStatic
	fun choose(source: MediaSourceInfo): Int? {
		val user = get<SessionRepository>().currentSession.value?.userId
		return if (get<Profiles>().comfort(user).audioDescription) track(source.mediaStreams.orEmpty()) else null
	}
}
