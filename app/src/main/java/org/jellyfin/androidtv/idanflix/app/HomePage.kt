package org.jellyfin.androidtv.idanflix.app

import org.jellyfin.androidtv.idanflix.data.Browse
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import org.jellyfin.androidtv.idanflix.ui.UpdateDialog
import org.jellyfin.androidtv.idanflix.data.updateAsk
import org.jellyfin.androidtv.idanflix.data.UpdateAsk
import android.net.Uri
import android.content.Intent
import android.content.ActivityNotFoundException
import org.jellyfin.androidtv.idanflix.ui.MessageScreen
import androidx.compose.runtime.remember
import androidx.activity.compose.BackHandler
import android.os.Build
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.idanflix.data.Source
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.CardMenu
import org.jellyfin.androidtv.idanflix.ui.FirstStartScreen
import org.jellyfin.androidtv.idanflix.ui.SafeHomeScreen
import org.jellyfin.androidtv.idanflix.ui.TasteScreen
import org.jellyfin.androidtv.idanflix.data.Card
import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import coil3.request.ImageRequest
import coil3.request.transformations
import org.jellyfin.androidtv.idanflix.ui.Veil
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.idanflix.data.Home
import org.jellyfin.androidtv.idanflix.data.withList
import org.jellyfin.androidtv.idanflix.data.listPlace
import org.jellyfin.androidtv.idanflix.ui.DownScreen
import org.jellyfin.androidtv.idanflix.ui.HomeScreen
import org.jellyfin.androidtv.idanflix.ui.Tab
import org.koin.android.ext.android.inject
import java.util.UUID
import org.jellyfin.androidtv.idanflix.data.say

fun Context.noInternet(): Boolean = getSystemService(ConnectivityManager::class.java)?.activeNetwork == null

private const val TASTE_WAIT_MILLIS = 1_500L
private const val PICTURE_WAIT_MILLIS = 3_000L
private const val HERO_WIDTH = 1920
private const val SETTLE_MILLIS = 1_500L
private const val POSTERS_AHEAD = 8
private val SAVED_AGAIN = listOf(1_000L, 2_000L, 4_000L, 8_000L)

/** Just after ServiceClient asks again. */
private const val AGAIN_MILLIS = 31_000L

// resting on the tab makes a new home every time: what is said once is remembered beside it
private var updateSaid = false

class HomePage : IdanPage() {
	override val ownTab = Tab.HOME
	private var home by mutableStateOf<Home?>(null)
	private var library by mutableStateOf<List<Card>?>(null)
	private var deferList by mutableStateOf(false)
	private var listing: Job? = null

	/** [home] is an answer of now, not only the one that was kept. */
	private var fresh by mutableStateOf(false)
	private var down by mutableStateOf(false)
	private var favorites by mutableStateOf(emptySet<String>())
	private val api: ApiClient by inject()
	private var welcome by mutableStateOf(false)

	/** Read on this TV: not shown again even when the server did not hear it. */
	private var read by mutableStateOf(emptySet<Int>())
	private var safeCards by mutableStateOf<List<Card>?>(null)
	private var wrongClock by mutableStateOf(false)
	private var tvTold = false
	private var preparing: Job? = null

	/** A new version is out; said once while the app is open, and at every home once it cannot wait. Never over a film. */
	private var update by mutableStateOf(UpdateAsk.NO)

	private fun askUpdate(newest: Int?) {
		if (newest == null || newest <= BuildConfig.VERSION_CODE) return
		val now = System.currentTimeMillis()
		val ask = updateAsk(newest, BuildConfig.VERSION_CODE, profiles.heardOf(newest, now), profiles.updateLater, now)
		if (ask == UpdateAsk.MAY_WAIT && updateSaid) return
		updateSaid = true
		update = ask
		if (update != UpdateAsk.NO) memory.focus("dialog/0")
	}

	private fun getUpdate() {
		update = UpdateAsk.NO
		memory.focus(null)
		try {
			startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${BuildConfig.APPLICATION_ID}")))
		} catch (_: ActivityNotFoundException) {
			window.message = say("אין כאן Google Play. בקשו ממנהל השירות את העדכון", "There's no Google Play here. Ask whoever runs the service for the update")
		}
	}

	/** A new person's first question (mockup 50). */
	private var taste by mutableStateOf<List<Card>?>(null)
	private var picked by mutableStateOf(emptySet<String>())

	override fun forget() {
		super.forget()
		home = null
		listing?.cancel()
		listing = null
		library = null
		deferList = false
		fresh = false
		down = false
		favorites = emptySet()
		taste = null
		picked = emptySet()
		safeCards = null
		welcome = false
		read = emptySet()
		tvTold = false
	}

	/** Once per person, and never holding the home up for long. */
	private suspend fun offerTaste(user: UUID) {
		if (profiles.tasted(user) || profiles.me(user)?.shared == true) return
		val found = soon(TASTE_WAIT_MILLIS) { data.tasteOffer() } ?: return
		afterMovement()
		if (found.isEmpty()) profiles.putTasted(user) else taste = found
	}

	private fun closeTaste(like: Set<String>) {
		val user = data.userId ?: return
		profiles.putTasted(user)
		taste = null
		memory.focus(null)
		viewLifecycleOwner.lifecycleScope.launch {
			like.forEach { data.like(it, true) }
			if (like.isNotEmpty()) reload()
		}
	}

	/** Spec 14, row 5: the server knows which box runs which version, and why it last crashed. */
	private suspend fun tellAboutTv(user: UUID) {
		if (tvTold) return
		val token = household.token(user) ?: return
		val device = api.deviceInfo.id
		tvTold = reports.tv(token, device, Build.MODEL, BuildConfig.VERSION_NAME, Safety.guard?.lastError)
		if (tvTold) Safety.guard?.reported()
	}

	private fun usualHome() {
		Safety.guard?.tryUsual()
		safeCards = null
		memory.focus(null)
		reload()
	}

	override suspend fun load() {
		if (Safety.safe) {
			// nothing of our service's home here: it may be what crashed
			val started = data.started().orEmpty()
			afterMovement()
			safeCards = started
			data.userId?.let { tellAboutTv(it) }
			return
		}
		readList()
		welcome = !profiles.welcomed
		data.userId?.let { viewLifecycleOwner.lifecycleScope.launch { offerTaste(it) } }
		val key = "home/${data.userId}/${data.words()}"
		if (home == null) Seen.fresh<Pair<Home, Set<String>>>(key)?.let { (last, listed) ->
			home = last
			favorites = listed
			fresh = true
			// the rest was done with the answer that is shown again
			askUpdate(last.appVersion)
			prepare()
			data.availability()
			return
		}
		// the kept answer shows at once, the fresh one replaces it
		if (home == null) {
			Seen.last<Pair<Home, Set<String>>>(key)?.let { (last, listed) -> home = last; favorites = listed }
			if (home == null) home = data.keptHome()
		}
		var ours = false
		while (true) {
			val loaded = data.home()
			afterMovement()
			if (loaded != null) {
				ours = loaded.source == Source.SERVICE
				home = loaded.home
				fresh = true
				if (loaded.source == Source.SERVICE) askUpdate(loaded.home.appVersion)
				if (loaded.source == Source.SERVICE) viewLifecycleOwner.lifecycleScope.launch { data.sendStopped() }
				down = false
				window.hidden = emptySet()
				loaded.home.hero?.id?.let { id ->
					if (data.item(id)?.userData?.isFavorite == true) favorites = favorites + id
				}
				// a message was read before the focus could move on
				if (ours) Seen.put(key, loaded.home.copy(messages = emptyList()) to favorites)
				break
			}
			if (home != null) {
				fresh = true
				break
			}
			wrongClock = service.checkClock()
			down = true
			pause()
		}
		prepare()
		// which titles cannot play while the extra library is off
		data.availability()
		data.userId?.let { if (household.refresh(it) != null) household.defaultPicture(it) }
		reports.sendWaiting()
		data.userId?.let { tellAboutTv(it) }
		// our service was slow or away: its home comes by itself, not only after leaving the page
		while (!ours && !service.off) {
			delay(AGAIN_MILLIS)
			data.home()?.takeIf { it.source == Source.SERVICE }?.let {
				afterMovement()
				home = it.home
				ours = true
			}
		}
	}

	/** Keep the focused row still; a new row above it waits for the next visit. */
	private fun listArrived(items: List<Card>) {
		if (items.isEmpty() || deferList) return
		val home = home ?: return
		if (library?.isNotEmpty() ?: home.rows.any { it.id == "list" && it.items.isNotEmpty() }) return
		val from = window.menu?.from ?: memory.focused
		val focused = home.rows.indexOfFirst { from?.startsWith("${it.id}/") == true }
		if (focused >= home.listPlace()) deferList = true
	}

	override fun onResume() {
		deferList = false
		super.onResume()
	}

	/** It runs beside home; a failed read leaves the previous answer alone. */
	private fun readList() {
		listing?.cancel()
		val user = data.userId ?: return
		listing = viewLifecycleOwner.lifecycleScope.launch {
			val found = data.favourites() ?: return@launch
			afterMovement()
			if (data.userId != user) return@launch
			listArrived(found)
			library = found
		}
	}

	override fun onStop() {
		listing?.cancel()
		super.onStop()
	}

	/** The other tabs, once, while the person looks at this one: then they open full. One at a time, after the opening. */
	private fun prepare() {
		if (preparing?.isActive == true) return
		preparing = viewLifecycleOwner.lifecycleScope.launch {
			snapshotFlow { Opening.playing }.first { !it }
			delay(SETTLE_MILLIS)
			activity?.let(Curtain::prepare)
			val user = data.userId
			val words = data.words()
			for (series in listOf(false, true)) {
				val key = browseKey(user, series, words)
				if (Seen.last<Browse>(key) == null) data.browse(series)?.let { Seen.put(key, it) }
			}
		}
	}

	@Composable
	override fun BoxScope.Screen() {
		val opening = Opening.playing
		LaunchedEffect(opening, fresh, down, safeCards) {
			if (!opening || !(fresh || down || safeCards != null)) return@LaunchedEffect
			// its picture too, or it would pop in just after the video
			home?.hero?.let { data.backdrop(it, HERO_WIDTH) }?.let { url ->
				soon(PICTURE_WAIT_MILLIS) { images.execute(ImageRequest.Builder(requireContext()).data(url).transformations(Veil(comfort.english)).build()) }
			}
			Opening.loaded()
		}
		if (down) {
			DownScreen(requireContext().noInternet(), memory, wrongClock = wrongClock) { reload() }
			return
		}
		if (Safety.safe) {
			SafeHomeScreen(
				safeCards, memory,
				onPlay = { card -> viewLifecycleOwner.lifecycleScope.launch { play(card) } },
				onSearch = { navigation.navigate(Destinations.search()) },
				onUsual = ::usualHome,
			)
			CardMenu(window, memory, CardActions())
			return
		}
		if (welcome) {
			FirstStartScreen(memory, together = !service.off) {
				profiles.welcomed = true
				welcome = false
				memory.focus(null)
			}
			return
		}
		taste?.let { offered ->
			TasteScreen(
				offered, picked, memory,
				onPick = { picked = if (it in picked) picked - it else picked + it },
				onDone = { closeTaste(picked) },
				onSkip = { closeTaste(emptySet()) },
			)
			return
		}
		val shared = data.userId?.let(profiles::me)?.shared == true
		val shown = remember(home, library, deferList) { if (deferList) home else home?.withList(library) }
		HomeScreen(
			shown, chrome(), memory, window, cardActions(),
			onGame = { navigation.navigate(gameDestination()) }.takeIf { shared && !service.off && data.on("game") },
			heroInList = home?.hero?.id in favorites,
			onList = { card ->
				val id = card.id ?: return@HomeScreen
				val on = id !in favorites
				viewLifecycleOwner.lifecycleScope.launch {
					if (data.favorite(id, on)) {
						favorites = if (on) favorites + id else favorites - id
						Seen.changed()
						readList()
					} else window.message = say("לא הצלחנו. נסו שוב מאוחר יותר", "That didn't work. Try again later")
				}
			},
		)
		if (update != UpdateAsk.NO) {
			UpdateDialog(update == UpdateAsk.MAY_WAIT, memory, onUpdate = ::getUpdate) {
				profiles.updateLater = System.currentTimeMillis()
				update = UpdateAsk.NO
				memory.focus(null)
			}
			return
		}
		home?.messages?.firstOrNull { it.id !in read }?.let { note ->
			val from = remember(note.id) { memory.focused.takeUnless { memory.inWindow } }
			val seen = {
				read = read + note.id
				memory.focus(from)
				viewLifecycleOwner.lifecycleScope.launch { data.saw(note.id) }
				Unit
			}
			BackHandler(onBack = seen)
			MessageScreen(say("הודעה ממנהל השירות", "A message from the service"), note.text, memory, seen)
		}
	}
}
