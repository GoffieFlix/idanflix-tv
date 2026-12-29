package org.jellyfin.androidtv.idanflix.data

import android.content.Context
import androidx.core.content.edit
import org.jellyfin.androidtv.BuildConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.time.LocalDateTime
import java.util.UUID

/** How one person wants the app to look and behave (spec 15.3). Kept on this TV. */
data class Comfort(
	val textScale: Float = 1f,
	val highContrast: Boolean = false,
	val lessMotion: Boolean = false,
	val longLongPress: Boolean = false,
	/** The whole app in English, left to right. */
	val english: Boolean = false,
	val englishNames: Boolean = true,
	/** Summaries, genres and the other details of a title. */
	val englishAbout: Boolean = english,
	val messagesStay: Boolean = false,
	val audioDescription: Boolean = false,
	/** The opening video: one of the [OPENING_SOUND], [OPENING_SILENT], [OPENING_OFF]. */
	val opening: Int = OPENING_SOUND,
	/** The numbers of the stream are on from the start of every film. */
	val stats: Boolean = false,
	/** What a film starts with: one of [SUBTITLES_HEBREW], [SUBTITLES_ENGLISH], [SUBTITLES_NONE]. */
	val subtitles: Int = SUBTITLES_HEBREW,
	/** What lies behind the pages: its place in the app's list. */
	val wallpaper: Int = WALLPAPER_MARBLE,
) {
	/** Another language for the app starts again from its own defaults: names in English, the rest as the app. */
	fun inEnglish(on: Boolean) = copy(english = on, englishNames = true, englishAbout = on)

	companion object {
		const val SUBTITLES_HEBREW = 0
		const val SUBTITLES_ENGLISH = 1
		const val SUBTITLES_NONE = 2
		const val OPENING_SOUND = 0
		const val OPENING_SILENT = 1
		const val OPENING_OFF = 2
		const val WALLPAPER_MARBLE = 3
	}
}

private const val STOPPED_MOST = 200

/**
 * A film or series taken out of "continue watching" on this TV: [item] was its card, last played at [seen].
 * Playing it again, here or anywhere, brings it back.
 */
@Serializable
data class Stopped(val title: String, val item: String, val seen: String? = null) {
	fun holds(card: String, played: LocalDateTime?): Boolean = when {
		played == null -> card == item
		seen == null -> false
		else -> !played.isAfter(LocalDateTime.parse(seen))
	}
}

/** What this TV remembers about its profiles, besides Jellyfin's own sign-ins. */
class Profiles(context: Context) {
	private val store = context.getSharedPreferences("idanflix", Context.MODE_PRIVATE)

	var lastUsed: Long
		get() = store.getLong("last_used", 0)
		set(value) = store.edit { putLong("last_used", value) }

	/** The person last let in: the start of the app uses their choices, before anyone is chosen. */
	var lastViewer: String?
		get() = store.getString("last_viewer", null)
		set(value) = store.edit { putString("last_viewer", value) }

	/** Typed once on this TV: the app comes without an address (legal review, 28.12). A test build may carry one. */
	var serverAddress: String
		get() = typedAddress ?: BuildConfig.IDANFLIX_SERVER
		set(value) = store.edit { putString("server", value.trim()) }

	val typedAddress: String?
		get() = store.getString("server", null)?.ifBlank { null }

	/** The first-start screen was seen on this TV. */
	var welcomed: Boolean
		get() = store.getBoolean("welcomed", false)
		set(value) = store.edit { putBoolean("welcomed", value) }

	/** When this TV first heard of version [code]. */
	fun heardOf(code: Int, now: Long): Long = store.getLong("update_$code", 0).takeIf { it in 1..now }
		?: now.also { store.edit { putLong("update_$code", it) } }

	/** When the update was last put off. */
	var updateLater: Long?
		get() = store.getLong("update_later", 0).takeIf { it > 0 }
		set(value) = store.edit { putLong("update_later", value ?: 0) }

	fun tasted(user: UUID) = store.getBoolean("tasted_$user", false)
	fun putTasted(user: UUID) = store.edit { putBoolean("tasted_$user", true) }

	fun me(user: UUID): Me? = store.getString("me_$user", null)?.let {
		runCatching { ServiceJson.decodeFromString(Me.serializer(), it) }.getOrNull()
	}

	fun putMe(user: UUID, me: Me) = store.edit { putString("me_$user", ServiceJson.encodeToString(Me.serializer(), me)) }

	/** What was taken out of "continue watching" while our service could not be told. */
	fun stopped(user: UUID?): List<Stopped> = store.getString("stopped_$user", null)?.let {
		runCatching { ServiceJson.decodeFromString(ListSerializer(Stopped.serializer()), it) }.getOrNull()
	}.orEmpty()

	fun putStopped(user: UUID?, list: List<Stopped>) = store.edit {
		putString("stopped_$user", ServiceJson.encodeToString(ListSerializer(Stopped.serializer()), list.takeLast(STOPPED_MOST)))
	}

	/** The subtitles and sound a person chose, by series. */
	fun tracks(user: UUID?): Map<String, SeriesChoice> = store.getString("tracks_$user", null)?.let {
		runCatching { ServiceJson.decodeFromString(MapSerializer(String.serializer(), SeriesChoice.serializer()), it) }.getOrNull()
	}.orEmpty()

	fun putTracks(user: UUID?, all: Map<String, SeriesChoice>) = store.edit {
		putString("tracks_$user", ServiceJson.encodeToString(MapSerializer(String.serializer(), SeriesChoice.serializer()), all))
	}

	fun comfort(user: UUID?) = comfort(user?.toString())

	fun comfort(user: String?) = Comfort(
		textScale = store.getFloat("text_$user", 1f),
		highContrast = store.getBoolean("contrast_$user", false),
		lessMotion = store.getBoolean("motion_$user", false),
		longLongPress = store.getBoolean("press_$user", false),
		english = store.getBoolean("app_en_$user", false),
		// a new key: the old one was written with every other choice, so it does not say that somebody chose Hebrew names
		englishNames = store.getBoolean("names_english_$user", true),
		englishAbout = store.getBoolean("about_en_$user", store.getBoolean("app_en_$user", false)),
		messagesStay = store.getBoolean("stay_$user", false),
		audioDescription = store.getBoolean("described_$user", false),
		opening = store.getInt("opening_$user", Comfort.OPENING_SOUND),
		stats = store.getBoolean("stats_$user", false),
		subtitles = store.getInt("subtitles_$user", Comfort.SUBTITLES_HEBREW),
		wallpaper = store.getInt("wallpaper_$user", Comfort.WALLPAPER_MARBLE),
	)

	fun putComfort(user: UUID?, comfort: Comfort) = store.edit {
		putFloat("text_$user", comfort.textScale)
		putBoolean("contrast_$user", comfort.highContrast)
		putBoolean("motion_$user", comfort.lessMotion)
		putBoolean("press_$user", comfort.longLongPress)
		putBoolean("app_en_$user", comfort.english)
		putBoolean("names_english_$user", comfort.englishNames)
		putBoolean("about_en_$user", comfort.englishAbout)
		putBoolean("stay_$user", comfort.messagesStay)
		putBoolean("described_$user", comfort.audioDescription)
		putInt("opening_$user", comfort.opening)
		putBoolean("stats_$user", comfort.stats)
		putInt("subtitles_$user", comfort.subtitles)
		putInt("wallpaper_$user", comfort.wallpaper)
	}

	fun forget(user: UUID) = store.edit { remove("me_$user") }
}
