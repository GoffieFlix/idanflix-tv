package org.jellyfin.androidtv.idanflix.app

import org.jellyfin.androidtv.idanflix.ui.SortBy
import org.jellyfin.androidtv.BuildConfig
import androidx.activity.result.contract.ActivityResultContracts
import android.speech.RecognizerIntent
import android.content.Intent
import android.content.ActivityNotFoundException
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Leaving
import org.jellyfin.androidtv.idanflix.data.Language
import org.jellyfin.androidtv.idanflix.data.Genre
import org.jellyfin.androidtv.idanflix.data.LeavingList
import org.jellyfin.androidtv.idanflix.data.Reply
import org.jellyfin.androidtv.idanflix.ui.CardMenuState
import org.jellyfin.androidtv.idanflix.ui.ChoiceDialog
import org.jellyfin.androidtv.idanflix.ui.KEPT_ROW
import org.jellyfin.androidtv.idanflix.ui.LEAVING_ROW
import java.util.UUID
import android.os.Bundle
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.idanflix.data.Browse
import org.jellyfin.androidtv.idanflix.data.SearchResult
import org.jellyfin.androidtv.idanflix.data.Row
import org.jellyfin.androidtv.idanflix.ui.BrowseScreen
import org.jellyfin.androidtv.idanflix.ui.Keyboard
import org.jellyfin.androidtv.idanflix.ui.SearchScreen
import org.jellyfin.androidtv.idanflix.ui.Section
import org.jellyfin.androidtv.idanflix.ui.Tab
import org.jellyfin.androidtv.ui.navigation.Destination
import org.jellyfin.androidtv.ui.navigation.fragmentDestination
import org.koin.android.ext.android.inject
import org.jellyfin.androidtv.idanflix.data.say

private const val ARG_SERIES = "series"

internal fun browseKey(user: UUID?, series: Boolean, words: String) = "browse/$user/$series/$words"

fun browseDestination(series: Boolean): Destination.Fragment = fragmentDestination<BrowsePage> {
	putBoolean(ARG_SERIES, series)
}

/** Films or series. */
class BrowsePage : IdanPage() {
	private val series get() = arguments?.getBoolean(ARG_SERIES) == true
	override val ownTab get() = if (series) Tab.SERIES else Tab.MOVIES

	private fun genreKey(id: String) = "genre/${data.userId}/$series/$id/${data.words()}"

	private var browse by mutableStateOf<Browse?>(null)
	private var section by mutableStateOf(Section.ALL)
	private var genre by mutableStateOf<String?>(null)
	private var genreRows by mutableStateOf<List<Row>?>(null)
	private var choosing: Job? = null
	private var genreVersion = 0
	private var sort by mutableStateOf(SortBy.NAME)
	private var watched by mutableStateOf<Set<String>?>(null)
	private val keeping: Leaving by inject()
	private var leaving by mutableStateOf<LeavingList?>(null)

	/** What was pressed is on its way: a second press adds nothing. */
	private var acting: Job? = null

	/** A card with the question "still want to see it?". */
	private var question by mutableStateOf<Card?>(null)

	override fun forget() {
		super.forget()
		browse = null
		section = Section.ALL
		genre = null
		genreRows = null
		choosing?.cancel()
		sort = SortBy.NAME
		watched = null
		leaving = null
		question = null
	}

	override suspend fun load() {
		val key = browseKey(data.userId, series, data.words())
		if (browse == null) Seen.fresh<Browse>(key)?.let {
			browse = it
			leaving = Seen.last("leaving/$key")
			return
		}
		var whole: Browse? = null
		coroutineScope {
			// the library does not wait for it, and one missed answer does not take the part away
			launch { data.leaving()?.of(series)?.let { afterMovement(); leaving = it; Seen.put("leaving/$key", it) } }
			// what this person saw here last shows at once, the fresh answer replaces it
			if (browse == null) browse = Seen.last(key)
			val found = data.browse(series)
			afterMovement()
			whole = found
			browse = found ?: browse ?: Browse()
			genre?.let { chosen ->
				val version = genreVersion
				val rows = data.genre(series, chosen).orEmpty()
				afterMovement()
				if (genreVersion == version && genre == chosen && section == Section.GENRES) genreRows = rows
			}
			if (watched != null) data.watchedIds(series)?.let { afterMovement(); watched = it }
		}
		// only when the leaving part has come too, or it would be missing the next time
		whole?.let { Seen.put(key, it) }
	}

	@Composable
	override fun BoxScope.Screen() {
		BrowseScreen(
			series, browse, section, genre, genreRows, chrome(), memory, window, cardActions(),
			onSection = {
				if (it != Section.GENRES) { genreVersion++; choosing?.cancel() }
				section = it
				// never an empty screen: a genre by chance, until the person chooses
				if (it == Section.GENRES && genreRows == null) {
					(browse?.genres?.firstOrNull { it.id == genre } ?: browse?.genres?.randomOrNull())?.let(::choose)
				}
			},
			onGenre = ::choose,
			leaving = leaving,
			sort = sort,
			onSort = { sort = it },
			watched = watched,
			onUnwatched = {
				if (watched != null) watched = null
				else viewLifecycleOwner.lifecycleScope.launch {
					watched = data.watchedIds(series)
					if (watched == null) window.message = say(
						"אי אפשר כרגע. נסו שוב מאוחר יותר", "Can't do that right now. Try again later",
					)
				}
			},
			onLeaving = ::press,
		)
		question?.let { card ->
			val close = {
				question = null
				memory.focus("$KEPT_ROW/${card.id}")
			}
			ChoiceDialog(
				card.name,
				listOf(
					say("כן, להשאיר", "Yes, keep it") to { close(); answer(card, true) },
					say("לא צריך", "No need") to { close(); answer(card, false) },
				),
				memory, close, text = card.question,
			)
		}
	}

	private fun choose(chosen: Genre) {
		genreVersion++
		choosing?.cancel()
		genre = chosen.id
		val fresh = Seen.fresh<List<Row>>(genreKey(chosen.id))
		genreRows = fresh ?: Seen.last(genreKey(chosen.id))
		if (fresh != null) return
		choosing = viewLifecycleOwner.lifecycleScope.launch(start = CoroutineStart.UNDISPATCHED) {
			val rows = data.genre(series, chosen.id).orEmpty()
			if (rows.isNotEmpty()) Seen.put(genreKey(chosen.id), rows)
			afterMovement()
			// a slow answer of a genre that was left does not replace the one on screen
			if (genre == chosen.id && section == Section.GENRES) genreRows = rows
		}
	}

	private fun press(card: Card, row: String) {
		when {
			row == KEPT_ROW && card.question != null -> question = card
			row == LEAVING_ROW && leaving?.canKeep == true && !card.ownerDecides -> keep(card)
			else -> openTitle(card)
		}
	}

	/** Does [action] as [user]; a shared profile is asked in whose name and the action runs again. */
	private fun inName(user: UUID?, action: suspend (token: String) -> Reply, again: (UUID) -> Unit, done: (Reply) -> Unit) {
		val token = user?.let(household::token) ?: return
		if (acting?.isActive == true) return
		acting = viewLifecycleOwner.lifecycleScope.launch {
			val reply = action(token)
			if (!reply.whose) return@launch done(reply)
			askWhose(again)
		}
	}

	private fun keep(card: Card, user: UUID? = data.userId) {
		val id = card.id ?: return
		inName(user, { keeping.keep(it, id) }, { keep(card, it) }) { reply ->
			if (!reply.done) {
				window.message = reply.said
				return@inName
			}
			window.undo = CardMenuState.Undo(reply.said) {
				val token = user?.let(household::token) ?: return@Undo
				val back = keeping.undo(token, id)
				if (!back.done) window.message = back.said
			}
			// it moves to "kept" at once
			reload()
		}
	}

	private fun answer(card: Card, yes: Boolean, user: UUID? = data.userId) {
		val id = card.id ?: return
		inName(user, { keeping.answer(it, id, yes) }, { answer(card, yes, it) }) { reply ->
			window.message = reply.said
			reload()
		}
	}
}

class SearchPage : IdanPage() {
	override val ownTab = Tab.SEARCH

	private val voice = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
		val said = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
		if (!said.isNullOrBlank()) {
			query = said
			run(said, 0)
		}
	}

	private fun speak() {
		val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
			.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
			.putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (Language.english) "en-US" else "he-IL")
		try {
			voice.launch(intent)
		} catch (_: ActivityNotFoundException) {
			window.message = say("אין בטלוויזיה הזאת הכתבה קולית", "This TV has no voice typing")
		}
	}

	private var query by mutableStateOf<String?>(null)
	private var results by mutableStateOf<SearchResult?>(null)
	/** Null until one is chosen: then the app's language decides. */
	private var keyboard by mutableStateOf<Keyboard?>(null)
	private var search: Job? = null

	override fun forget() {
		super.forget()
		query = null
		results = null
		keyboard = null
		// answers for the last person
		search?.cancel()
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		query = arguments?.getString(org.jellyfin.androidtv.ui.search.SearchFragment.EXTRA_QUERY)
	}

	override suspend fun load() {
		query?.let { run(it, 0) }
	}

	private fun run(text: String, wait: Long) {
		search?.cancel()
		if (text.trim().length < 2) {
			results = null
			return
		}
		search = viewLifecycleOwner.lifecycleScope.launch {
			// one search for a word, not one for each letter
			delay(wait)
			val found = data.search(text.trim()) ?: SearchResult()
			afterMovement()
			results = found
		}
	}

	@Composable
	override fun BoxScope.Screen() {
		val keys = keyboard ?: if (Language.english) Keyboard.ENGLISH else Keyboard.HEBREW
		SearchScreen(
			query.orEmpty(), results?.library, keys, chrome(), memory, window, cardActions(),
			onQuery = {
				query = it
				results = null
				run(it, TYPING_MILLIS)
			},
			onKeyboard = { keyboard = it },
			onSpeak = ::speak.takeIf { BuildConfig.IDANFLIX_VOICE },
		)
	}

	private companion object {
		const val TYPING_MILLIS = 400L
	}
}
