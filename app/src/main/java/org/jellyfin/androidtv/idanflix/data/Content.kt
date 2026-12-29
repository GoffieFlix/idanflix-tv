package org.jellyfin.androidtv.idanflix.data

import java.net.URLEncoder
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.playStateApi
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.UpdateUserItemDataDto
import org.jellyfin.sdk.model.serializer.toUUID
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.io.File
import java.util.UUID

/** Where the screen's content came from: our service, its last kept answer, or plain Jellyfin. */
enum class Source { SERVICE, KEPT, JELLYFIN }

class Loaded(val home: Home, val source: Source)

/** The home with "my list" as it is now. */
fun Home.withList(favourites: List<Card>? = null): Home {
	val list = rows.firstOrNull { it.id == "list" }
	val items = (favourites ?: rows.filter { it.id == "list" }.flatMap { it.items }).distinctBy { it.id }
	val rest = rows.filterNot { it.id == "list" }
	if (items.isEmpty()) return if (list == null) this else copy(rows = rest)
	val at = if (list == null) listPlace() else rows.indexOf(list)
	return copy(rows = rest.toMutableList().apply {
		add(at.coerceAtMost(size), (list ?: Row("list", say("הרשימה שלי", "My list"))).copy(items = items))
	})
}

/** My list follows the two rows about what to watch next. */
fun Home.listPlace() = rows.indexOfLast { it.id == Content.CONTINUE || it.id == "upcoming" } + 1

/** What a card menu says as done already. */
class Look(
	val watched: Boolean? = null,
	val liked: Boolean? = null,
	/** Jellyfin keeps a place in it; a card does not always say so. */
	val place: Boolean = false,
	val saved: Boolean? = null,
)

/** Ids as Jellyfin and our service write them: 32 hex digits, no dashes. */
fun UUID.compact() = toString().replace("-", "")

/**
 * Everything the screens show. Our service first; when it is off or unreachable, its kept answer with Jellyfin's own
 * continue row, else a home made from Jellyfin alone (spec 3). Actions go the same way.
 */
@Suppress("TooManyFunctions")
class Content(
	context: Context,
	private val api: ApiClient,
	private val sessions: SessionRepository,
	private val authentication: AuthenticationStore,
	private val service: ServiceClient,
	private val profiles: Profiles,
) {
	private val kept = File(context.filesDir, "idanflix")

	val userId: UUID? get() = sessions.currentSession.value?.userId
	private val token: String? get() = sessions.currentSession.value?.accessToken
	private val server: String?
		get() = sessions.currentSession.value?.let { authentication.getServer(it.serverId)?.address }?.trimEnd('/')

	fun comfort() = profiles.comfort(userId)

	/** What our service should answer in: its own words, the names, and the summaries and details. */
	fun words(): String = comfort().run { "lang=${code(english)}&names=${code(englishNames)}&about=${code(englishAbout)}" }

	private fun code(english: Boolean) = if (english) "en" else "he"

	// -- pictures: the app asks Jellyfin itself, with the tags from the card

	// a title that is not here has its pictures on our service
	fun poster(card: Card, width: Int = 342): String? = service.own(card.poster)
		?: image(card.titleId, "Primary", card.image.primary, width) ?: backdrop(card, width)

	fun backdrop(card: Card, width: Int = 640): String? =
		service.own(card.backdrop) ?: image(card.titleId, "Backdrop/0", card.image.backdrop, width)

	fun image(item: String?, type: String, tag: String?, width: Int): String? {
		val base = server ?: return null
		if (item == null || tag == null) return null
		return "$base/Items/$item/Images/$type?tag=$tag&maxWidth=$width&quality=90"
	}

	// -- home

	/** One for each choice of language: a kept page never comes up in the language of before. */
	private fun keptFile(name: String) = File(kept, "$name-$userId-${comfort().run { code(english) + code(englishNames) + code(englishAbout) }}.json")

	private fun keep(name: String, text: String) = runCatching {
		kept.mkdirs()
		keptFile(name).writeText(text)
	}.onFailure { Timber.w("Answer not kept: %s", it.javaClass.simpleName) }

	private fun <T> read(name: String, type: DeserializationStrategy<T>): T? =
		keptFile(name).takeIf { it.isFile }?.let { file ->
			// a file that cannot be read is no kept answer, never a crash
			runCatching { file.readText() }.getOrNull()?.let { service.decode(it, type) }
		}

	/** The last answer, for a screen that appears at once. */
	fun keptHome(): Home? = read("home", Home.serializer())?.drawable()?.withoutStopped()
		// an old answer does not know which of the owner's words are over
		?.copy(banners = emptyList(), messages = emptyList())

	/** "ראיתי" on a message of the owner. */
	suspend fun saw(note: Int): Boolean = send("POST", "/seen/$note") == true

	/** The last known word of the owner, also while the service is away. */
	private var switches: Map<String, Boolean> = emptyMap()

	fun on(feature: String) = switchedOn(switches, feature)

	suspend fun home(): Loaded? = withContext(Dispatchers.IO) { readHome() }

	private suspend fun readHome(): Loaded? {
		val token = token ?: return null
		val answer = service.call("GET", "/home?${words()}&tv=${URLEncoder.encode(api.deviceInfo.id, "UTF-8")}", token)
		if (answer?.ok == true) {
			val home = service.decode(answer.text, Home.serializer())?.drawable()
			if (home != null && home.rows.isNotEmpty()) {
				keep("home", answer.text)
				switches = home.switches
				return Loaded(home.withoutStopped(), Source.SERVICE)
			}
		}
		val old = keptHome()
		val plain = jellyfinHome()
		switches = old?.switches.orEmpty()
		if (old == null) return plain?.let { Loaded(it, Source.JELLYFIN) }
		// kept layout, today's places: Jellyfin's own continue and next-episode lists
		val fresh = plain?.rows?.firstOrNull { it.id == CONTINUE }
		val rows = if (plain == null) old.rows
		else listOfNotNull(fresh) + old.rows.filterNot { it.id == CONTINUE }
		return Loaded(old.copy(rows = rows), Source.KEPT)
	}

	/** The safe home's one row: what was started, straight from Jellyfin. */
	suspend fun started(): List<Card>? = jellyfin {
		api.itemsApi.getResumeItems(limit = ROW, includeItemTypes = VIDEOS).content.items.map { card(it) }
	}

	suspend fun favourites(): List<Card>? {
		return jellyfin {
			api.itemsApi.getItems(
				recursive = true, collapseBoxSetItems = false,
				filters = listOf(ItemFilter.IS_FAVORITE),
				includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
				limit = ROW,
			).content.items.map { card(it) }
		}
	}

	private suspend fun <T> jellyfin(block: suspend () -> T): T? = withContext(Dispatchers.IO) {
		try {
			block()
		} catch (error: ApiClientException) {
			Timber.w(error, "Jellyfin request failed")
			null
		}
	}

	private suspend fun jellyfinHome(): Home? = coroutineScope {
		// HomePage reads favourites beside this home too, so they cannot hold it up.
		val resume = async { jellyfin { api.itemsApi.getResumeItems(limit = ROW, includeItemTypes = VIDEOS).content.items } }
		val next = async { jellyfin { api.tvShowsApi.getNextUp(limit = ROW).content.items } }
		val films = async { jellyfin { newest(BaseItemKind.MOVIE) } }
		val series = async { jellyfin { newest(BaseItemKind.SERIES) } }
		val newFilms = films.await() ?: return@coroutineScope null
		val newSeries = series.await().orEmpty()
		val started = resume.await().orEmpty()
		val startedSeries = started.mapNotNull { it.seriesId }.toSet()
		val stopped = profiles.stopped(userId).associateBy { it.title }
		fun follows(item: BaseItemDto) = stopped[(item.seriesId ?: item.id).compact()]
			?.holds(item.id.compact(), item.userData?.lastPlayedDate) != true
		val continuing = started.filter(::follows).map { card(it) } +
			next.await().orEmpty().filter { it.seriesId !in startedSeries && follows(it) }.map { card(it, next = true) }
		val rows = listOf(
			Row(CONTINUE, say("להמשיך לצפות", "Continue watching"), "wide", continuing),
			Row("films", say("סרטים חדשים", "New movies"), "poster", newFilms.map { card(it) }),
			Row("series", say("סדרות חדשות", "New series"), "poster", newSeries.map { card(it) }),
		).filter { it.items.isNotEmpty() }
		val hero = (newFilms + newSeries).firstOrNull { !it.backdropImageTags.isNullOrEmpty() }
		Home(hero = hero?.let { card(it, overview = true) }, rows = rows)
	}

	/** Spec 15.5: titles to start a new person with. Empty when they watched or liked something; null when not known. */
	suspend fun tasteOffer(): List<Card>? = jellyfin {
		val titles = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES)
		suspend fun any(filter: ItemFilter) = api.itemsApi.getItems(
			recursive = true, collapseBoxSetItems = false, filters = listOf(filter), includeItemTypes = titles + BaseItemKind.EPISODE, limit = 1,
		).content.items.isNotEmpty()
		if (any(ItemFilter.IS_PLAYED) || any(ItemFilter.LIKES) || any(ItemFilter.IS_RESUMABLE)) emptyList()
		else api.itemsApi.getItems(
			recursive = true, collapseBoxSetItems = false,
			includeItemTypes = titles,
			sortBy = listOf(ItemSortBy.COMMUNITY_RATING),
			sortOrder = listOf(SortOrder.DESCENDING),
			limit = TASTES,
		).content.items.map { card(it) }
	}

	// collapseBoxSetItems everywhere: without it Jellyfin gives a collection in place of the films in it
	private suspend fun newest(kind: BaseItemKind): List<BaseItemDto> = api.itemsApi.getItems(
		recursive = true, collapseBoxSetItems = false,
		includeItemTypes = listOf(kind),
		sortBy = listOf(ItemSortBy.DATE_CREATED),
		sortOrder = listOf(SortOrder.DESCENDING),
		fields = setOf(ItemFields.OVERVIEW, ItemFields.GENRES),
		limit = ROW,
	).content.items

	fun card(item: BaseItemDto, next: Boolean = false, overview: Boolean = false): Card {
		val episode = item.type == BaseItemKind.EPISODE
		val position = item.userData?.playbackPositionTicks ?: 0
		val runtime = item.runTimeTicks ?: 0
		val left = if (position > 0 && runtime > position) Words.timeLeft((runtime - position) / TICKS_PER_MINUTE) else null
		val line = listOfNotNull(
			say("הפרק הבא", "Next episode").takeIf { next },
			Words.episode(item.parentIndexNumber, item.indexNumber).takeIf { episode && it.isNotEmpty() },
			left,
		).joinToString(" · ")
		return Card(
			id = item.id.compact(),
			type = item.type.serialName.lowercase(),
			name = (if (episode) item.seriesName else item.name).orEmpty(),
			year = item.productionYear,
			image = Art(
				primary = if (episode) item.seriesPrimaryImageTag else item.imageTags?.get(ImageType.PRIMARY),
				backdrop = if (episode) item.parentBackdropImageTags?.firstOrNull() else item.backdropImageTags?.firstOrNull(),
			),
			seriesId = item.seriesId?.compact(),
			line = line.ifEmpty { null },
			next = next,
			progress = if (position > 0 && runtime > position) position.toFloat() / runtime else null,
			overview = item.overview.takeIf { overview },
			genres = if (overview) item.genres.orEmpty().take(2) else emptyList(),
		)
	}

	// -- browse, genres, search, similar

	/** Off the main thread: the whole library is one answer. */
	suspend fun browse(series: Boolean): Browse? = withContext(Dispatchers.IO) { readBrowse(series) }

	private suspend fun readBrowse(series: Boolean): Browse? {
		val kind = if (series) "series" else "movies"
		val token = token ?: return null
		val answer = service.call("GET", "/browse/$kind?${words()}", token)
		if (answer?.ok == true) service.decode(answer.text, Browse.serializer())?.let {
			keep(kind, answer.text)
			return it
		}
		read(kind, Browse.serializer())?.let { return it }
		return jellyfin {
			val type = if (series) BaseItemKind.SERIES else BaseItemKind.MOVIE
			val all = api.itemsApi.getItems(
				recursive = true, collapseBoxSetItems = false,
				includeItemTypes = listOf(type),
				sortBy = listOf(ItemSortBy.SORT_NAME),
				enableUserData = false,
				enableTotalRecordCount = false,
				imageTypeLimit = 1,
				enableImageTypes = listOf(ImageType.PRIMARY, ImageType.BACKDROP),
			).content.items.map { card(it) }
			val newest = newest(type).map { card(it) }
			Browse(rows = listOf(Row("new", say("חדש", "New"), items = newest)).filter { it.items.isNotEmpty() }, all = all)
		}
	}

	/** What this person finished; null: it cannot be asked now. */
	suspend fun watchedIds(series: Boolean): Set<String>? = jellyfin {
		api.itemsApi.getItems(
			recursive = true, collapseBoxSetItems = false,
			includeItemTypes = listOf(if (series) BaseItemKind.SERIES else BaseItemKind.MOVIE),
			filters = listOf(ItemFilter.IS_PLAYED),
			enableTotalRecordCount = false, enableImages = false,
		).content.items.map { it.id.compact() }.toSet()
	}

	/** Films and series with this person in them, newest first. */
	suspend fun titlesWith(person: String): List<Card>? {
		val id = person.toUUIDOrNull() ?: return null
		return jellyfin {
			api.itemsApi.getItems(
				recursive = true, collapseBoxSetItems = false, personIds = listOf(id),
				includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
				sortBy = listOf(ItemSortBy.PREMIERE_DATE), sortOrder = listOf(SortOrder.DESCENDING),
			).content.items.map { card(it) }
		}
	}

	suspend fun genre(series: Boolean, genre: String): List<Row>? {
		val token = token ?: return null
		val kind = if (series) "series" else "movies"
		return service.get("/browse/$kind/genre/$genre?${words()}", token, GenreRows.serializer())?.rows
	}

	suspend fun search(query: String): SearchResult? {
		val token = token ?: return null
		val encoded = java.net.URLEncoder.encode(query, "UTF-8")
		service.get("/search?q=$encoded&${words()}", token, SearchResult.serializer())?.let { return it }
		return jellyfin {
			api.itemsApi.getItems(
				searchTerm = query,
				recursive = true, collapseBoxSetItems = false,
				includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
				limit = SEARCH,
			).content.items.map { card(it) }
		}?.let { SearchResult(it) }
	}

	suspend fun similar(item: String): Row? {
		val token = token ?: return null
		val answer = service.call("GET", "/like-this/$item?${words()}", token)
		if (answer?.ok == true) service.decode(answer.text, LikeThis.serializer())?.let { return it.row?.copy(id = "like") }
		val id = item.toUUIDOrNull() ?: return null
		val found = jellyfin { api.libraryApi.getSimilarItems(itemId = id, limit = 12).content.items }.orEmpty()
		return Row("like", say(
			"אם אהבת את זה, אולי יעניין אותך", "If you liked this, you might like these",
		), items = found.map { card(it) }).takeIf { found.size >= 3 }
	}

	/** Spec 5.6: what could not play when last asked. Empty while the extra library is on. */
	var off: Set<String> = emptySet()
		private set

	private var failed: Failed? = null

	fun gaveUp(film: Failed?) {
		failed = film
	}

	fun takeFailed(): Failed? = failed.also { failed = null }

	suspend fun availability(): Availability? {
		val token = token ?: return null
		return service.get("/availability", token, Availability.serializer())
			?.also { off = if (it.available) emptySet() else it.unavailable.toSet() }
	}

	/** Somebody pressed a title that cannot play: the server makes one report of the outage. */
	suspend fun tried(id: String): Boolean = token?.let { service.call("POST", "/tried/$id", it)?.ok } == true

	/** What is leaving soon; null when our service cannot say. */
	suspend fun leaving(): LeavingList? = token?.let { service.get("/leaving?${words()}", it, LeavingList.serializer()) }

	// -- title page

	suspend fun item(id: String): BaseItemDto? =
		id.toUUIDOrNull()?.let { jellyfin { api.userLibraryApi.getItem(it).content } }

	/** The server itself says that the title is not there any more; silence is not that. */
	suspend fun gone(id: String): Boolean = withContext(Dispatchers.IO) {
		try {
			id.toUUIDOrNull()?.let { api.userLibraryApi.getItem(it) }
			false
		} catch (error: InvalidStatusException) {
			error.status == 404
		} catch (_: ApiClientException) {
			false
		}
	}

	suspend fun episodes(series: UUID): List<BaseItemDto> = jellyfin {
		api.tvShowsApi.getEpisodes(
			seriesId = series,
			isMissing = false,
			fields = setOf(ItemFields.OVERVIEW),
		).content.items
	}.orEmpty()

	/** What Jellyfin knows of a series and the library does not hold: missing episodes and those that did not air yet. */
	suspend fun notHere(series: UUID): List<BaseItemDto> = jellyfin {
		api.tvShowsApi.getEpisodes(seriesId = series, isMissing = true).content.items
	}.orEmpty()

	/** The episode with the ones before and after it, in order; null: not read. */
	suspend fun beside(series: UUID, episode: UUID): List<BaseItemDto>? = jellyfin {
		api.tvShowsApi.getEpisodes(seriesId = series, adjacentTo = episode, isMissing = false).content.items
	}

	/** What Play starts for a series: the episode in progress or next, else the first one. */
	suspend fun upNext(series: UUID, known: List<BaseItemDto>? = null): BaseItemDto? {
		val all = known ?: episodes(series)
		return inProgress(all) ?: jellyfin {
			api.tvShowsApi.getNextUp(seriesId = series, enableResumable = true, limit = 1).content.items.firstOrNull()
		} ?: all.firstOrNull { (it.parentIndexNumber ?: 0) > 0 } ?: all.firstOrNull()
	}

	// -- actions; true when it was done

	private fun body(name: String, value: JsonPrimitive) = buildJsonObject { put(name, value) }.toString()

	private suspend fun send(method: String, path: String, json: String? = null): Boolean? {
		val token = token ?: return false
		return service.call(method, path, token, json)?.ok
	}

	/** true אהבתי, false לא בשבילי, null takes it back. */
	suspend fun like(item: String, likes: Boolean?): Boolean {
		if (send("PUT", "/like/$item", body("likes", JsonPrimitive(likes))) == true) return true
		val id = item.toUUIDOrNull() ?: return false
		return jellyfin {
			if (likes == null) api.userLibraryApi.deleteUserItemRating(itemId = id)
			else api.userLibraryApi.updateUserItemRating(itemId = id, likes = likes)
		} != null
	}

	/** Whether [card] was watched, and what this person said about its title; null while unknown. */
	suspend fun look(card: Card): Look {
		val item = card.id?.let { item(it) }
		val title = if (card.titleId == card.id) item else card.titleId?.let { item(it) }
		return Look(item?.userData?.played, title?.userData?.likes, (item?.userData?.playbackPositionTicks ?: 0) > 0, title?.userData?.isFavorite)
	}

	/** Where a film was before it was marked as watched, which forgets the place: the undo puts it back. */
	private val places = HashMap<String, Long>()

	suspend fun watched(item: String, on: Boolean): Boolean {
		if (on) item(item)?.userData?.playbackPositionTicks?.takeIf { it > 0 }?.let { places[item] = it }
		if (!mark(item, on)) return false
		val place = (if (on) null else places.remove(item)) ?: return true
		return jellyfin {
			api.itemsApi.updateItemUserData(itemId = item.toUUID(), data = UpdateUserItemDataDto(playbackPositionTicks = place))
		} != null
	}

	/** Who shares this profile; empty for one person's own. */
	fun members(): List<MePart> = userId?.let(profiles::me)?.takeIf { it.shared }?.members.orEmpty().filter { it.id != null }

	/** "I did not see this": takes back what the shared profile marked for one of its people. */
	suspend fun notSeen(item: String, member: Int): Boolean = send("POST", "/unwatched/$item", body("member", JsonPrimitive(member))) == true

	private suspend fun mark(item: String, on: Boolean): Boolean {
		if (send("PUT", "/watched/$item", body("watched", JsonPrimitive(on))) == true) return true
		val id = item.toUUIDOrNull() ?: return false
		return jellyfin {
			if (on) api.playStateApi.markPlayedItem(itemId = id) else api.playStateApi.markUnplayedItem(itemId = id)
		} != null
	}

	suspend fun favorite(item: String, on: Boolean): Boolean {
		val id = item.toUUIDOrNull() ?: return false
		return jellyfin {
			if (on) api.userLibraryApi.markFavoriteItem(itemId = id) else api.userLibraryApi.unmarkFavoriteItem(itemId = id)
		} != null
	}

	/**
	 * Stop following a series, or take a film out of "continue watching"; [on] false takes it back. What to tell, or
	 * null when it failed. Jellyfin has no such thing (only forgetting the place, or the watched marks), so without our
	 * service this TV remembers it, and tells the service when it is there.
	 */
	suspend fun hide(card: Card, on: Boolean): String? {
		val title = card.titleId ?: return null
		val stopped = profiles.stopped(userId)
		if (!on && stopped.any { it.title == title }) {
			profiles.putStopped(userId, stopped.filterNot { it.title == title })
			return BACK
		}
		if (send(if (on) "POST" else "DELETE", "/hide/$title") == true) return if (on) HIDDEN else BACK
		if (!on) return null
		val item = card.id?.let { item(it) } ?: return null
		profiles.putStopped(
			userId,
			stopped.filterNot { it.title == title } + Stopped(title, item.id.compact(), item.userData?.lastPlayedDate?.toString()),
		)
		return say("$HIDDEN בטלוויזיה הזאת. המקום שלך נשמר", "$HIDDEN on this TV. Your place is saved")
	}

	/** Our service's rows do not know yet what was only kept here, and the row of picks is named here, after nobody. */
	private fun Home.withoutStopped(): Home {
		val gone = profiles.stopped(userId).map { it.title }.toSet()
		return copy(rows = rows.map { row ->
			when (row.id) {
				CONTINUE -> row.copy(items = row.items.filterNot { it.titleId in gone })
				"picks" -> row.copy(title = say("המומלצים שלנו", "Our picks"))
				else -> row
			}
		}.filter { it.items.isNotEmpty() })
	}

	/** The service is there: it hears what was taken out without it, unless that was watched again since. */
	suspend fun sendStopped() {
		for (one in profiles.stopped(userId)) {
			val item = item(one.item) ?: continue
			if (one.holds(one.item, item.userData?.lastPlayedDate) && send("POST", "/hide/${one.title}") != true) continue
			profiles.putStopped(userId, profiles.stopped(userId).filterNot { it == one })
		}
	}

	/** The shared profiles this series was started in and not finished (spec 4.1, "together or only me"). */
	suspend fun together(series: String): List<SharedCard> =
		token?.let { service.get("/together/$series", it, Together.serializer())?.cards }.orEmpty()

	suspend fun onlyMe(series: String) {
		send("POST", "/together/$series/alone")
	}

	companion object {
		const val CONTINUE = "continue"
		private val HIDDEN get() = say("הוסר מ\"להמשיך לצפות\"", "Removed from Continue watching")
		private val BACK get() = say("חזר ל\"להמשיך לצפות\"", "Back in Continue watching")
		private const val ROW = 20
		private const val SEARCH = 40
		private const val TASTES = 6
		private const val TICKS_PER_MINUTE = 600_000_000L
		private val VIDEOS = listOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE)
	}
}

/**
 * The episode that was stopped in the middle, when it is the last one this person touched. Jellyfin's own "next up"
 * looks only at finished episodes: with none it offers the first episode of the series.
 */
fun inProgress(episodes: List<BaseItemDto>): BaseItemDto? = episodes
	.filter { it.userData?.lastPlayedDate != null }
	.maxByOrNull { it.userData?.lastPlayedDate!! }
	?.takeIf { (it.userData?.playbackPositionTicks ?: 0) > 0 }
