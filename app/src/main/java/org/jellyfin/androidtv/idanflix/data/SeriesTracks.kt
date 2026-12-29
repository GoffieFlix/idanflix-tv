package org.jellyfin.androidtv.idanflix.data

import android.os.SystemClock
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.displayPreferencesApi
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import timber.log.Timber

/** What a track is, without its number: that is another one in every episode. */
@Serializable
data class Track(val language: String?, val kind: Kind, val deaf: Boolean, val title: String?) {
	enum class Kind { FULL, SIGNS, COMMENTARY }

	companion object {
		private val SIGNS = Regex("signs|songs|forced", RegexOption.IGNORE_CASE)
		private val WHOLE = Regex("full|dialog", RegexOption.IGNORE_CASE)
		private val COMMENTARY = Regex("commentary", RegexOption.IGNORE_CASE)

		private fun language(code: String?) = code?.let {
			runCatching { Locale.forLanguageTag(it).isO3Language }.getOrNull()?.ifEmpty { null } ?: it.lowercase(Locale.ROOT)
		}

		// ponytail: files that do not mark such a track only say it in its name
		private fun kind(stream: MediaStream): Kind {
			val title = stream.title.orEmpty()
			return when {
				COMMENTARY.containsMatchIn(title) -> Kind.COMMENTARY
				stream.type != MediaStreamType.SUBTITLE -> Kind.FULL
				stream.isForced || SIGNS.containsMatchIn(title) && !WHOLE.containsMatchIn(title) -> Kind.SIGNS
				else -> Kind.FULL
			}
		}

		fun of(stream: MediaStream) = Track(language(stream.language), kind(stream), stream.isHearingImpaired, stream.title)

		/**
		 * The track of this episode that is [wanted], or the closest whole one in its language: never signs in place of the
		 * words. Among equals, the one already [asked] for.
		 */
		fun find(streams: List<MediaStream>, type: MediaStreamType, wanted: Track, asked: Int? = null): Int? {
			val same = streams.filter { it.type == type && language(it.language) == wanted.language }
			return same.filter { kind(it) == wanted.kind }.ifEmpty { same.filter { kind(it) == Kind.FULL } }
				.maxWithOrNull(compareBy<MediaStream>({ it.title == wanted.title }, { it.isHearingImpaired == wanted.deaf }, { it.index == asked }))
				?.index
		}
	}
}

/** One person's choice for a whole series. Null: nothing was chosen. */
@Serializable
data class SeriesChoice(
	val subtitle: Track? = null,
	/** "No subtitles" is a choice too. */
	val off: Boolean = false,
	val audio: Track? = null,
	/** Our server knows it. */
	val sent: Boolean = false,
)

/**
 * The subtitles and sound chosen in one episode stay for the whole series. Kept in Jellyfin's display
 * preferences, so every TV of this person has them, with a copy here that the player reads at once. Main thread.
 */
object SeriesTracks : KoinComponent {
	private const val ID = "idanflix-series-tracks"
	private const val CLIENT = "idanflix"
	private const val KEY = "series/"
	private const val AGAIN_MILLIS = 60_000L
	const val OFF = -1

	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
	private val one = Mutex()
	private var read: Pair<UUID, Long>? = null

	private val user get() = get<SessionRepository>().currentSession.value?.userId

	private fun choice(series: UUID?): SeriesChoice? = series?.let { get<Profiles>().tracks(user)[it.toString()] }

	/** The subtitles this episode starts with, [OFF], or null when the series says nothing it can follow. */
	@JvmStatic
	fun subtitle(series: UUID?, source: MediaSourceInfo?, asked: Int?): Int? {
		val choice = choice(series) ?: return null
		if (choice.off) return OFF
		return choice.subtitle?.let { Track.find(source?.mediaStreams.orEmpty(), MediaStreamType.SUBTITLE, it, asked) }
	}

	@JvmStatic
	fun audio(series: UUID?, source: MediaSourceInfo?): Int? =
		choice(series)?.audio?.let { Track.find(source?.mediaStreams.orEmpty(), MediaStreamType.AUDIO, it) }

	/** Subtitles were chosen for this series, also when this episode does not have them. */
	@JvmStatic
	fun chosen(series: UUID?): Boolean = choice(series).let { it != null && (it.off || it.subtitle != null) }

	/** Chosen, and not Hebrew: a missing Hebrew is no news to this person. */
	fun withoutHebrew(series: UUID?): Boolean = chosen(series) && !HebrewSubtitles.isHebrew(choice(series)?.subtitle?.language)

	/** Null: no subtitles. */
	fun keepSubtitle(series: UUID?, stream: MediaStream?) =
		keep(series) { it.copy(subtitle = stream?.let(Track::of), off = stream == null, sent = false) }

	fun keepAudio(series: UUID?, stream: MediaStream?) =
		stream?.let { chosen -> keep(series) { it.copy(audio = Track.of(chosen), sent = false) } }

	private fun keep(series: UUID?, change: (SeriesChoice) -> SeriesChoice) {
		val user = user ?: return
		val key = series?.toString() ?: return
		val profiles = get<Profiles>()
		val all = profiles.tracks(user)
		profiles.putTracks(user, all + (key to change(all[key] ?: SeriesChoice())))
		scope.launch { runCatching { sync(user) }.onFailure { Timber.w(it, "The choice waits on this TV") } }
	}

	/** What was chosen on another TV, and what could not be sent from this one. */
	fun refresh() {
		scope.launch {
			runCatching {
				val user = user ?: return@launch
				val now = SystemClock.elapsedRealtime()
				if (read?.let { (whose, at) -> whose == user && now - at < AGAIN_MILLIS } == true) return@launch
				read = user to now
				sync(user)
			}.onFailure { Timber.w(it, "No choices from the server") }
		}
	}

	private suspend fun sync(user: UUID) = one.withLock {
		val api = get<ApiClient>().displayPreferencesApi
		val profiles = get<Profiles>()
		val there = withContext(Dispatchers.IO) { api.getDisplayPreferences(displayPreferencesId = ID, userId = user, client = CLIENT).content }
		val news = profiles.tracks(user).filterValues { !it.sent }.mapValues { it.value.copy(sent = true) }
		if (news.isNotEmpty()) {
			val all = there.customPrefs + news.entries.associate { (key, choice) ->
				KEY + key to ServiceJson.encodeToString(SeriesChoice.serializer(), choice)
			}
			withContext(Dispatchers.IO) {
				api.updateDisplayPreferences(displayPreferencesId = ID, userId = user, client = CLIENT, data = there.copy(customPrefs = all))
			}
		}
		val known = there.customPrefs.filterKeys { it.startsWith(KEY) }.mapNotNull { (key, text) ->
			text?.let { runCatching { ServiceJson.decodeFromString(SeriesChoice.serializer(), it) }.getOrNull() }
				?.let { key.removePrefix(KEY) to it.copy(sent = true) }
		}.toMap()
		// chosen while this was on its way: it goes with the next one
		val later = profiles.tracks(user).filter { (key, choice) -> !choice.sent && choice.copy(sent = true) != news[key] }
		profiles.putTracks(user, known + news + later)
	}
}
