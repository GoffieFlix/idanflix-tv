package org.jellyfin.androidtv.idanflix.app

import android.content.ActivityNotFoundException
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Game
import org.jellyfin.androidtv.idanflix.data.GameStep
import org.jellyfin.androidtv.idanflix.data.say
import org.jellyfin.androidtv.idanflix.ui.CardActions
import org.jellyfin.androidtv.idanflix.ui.CardMenu
import org.jellyfin.androidtv.idanflix.ui.GameChooser
import org.jellyfin.androidtv.idanflix.ui.GamePass
import org.jellyfin.androidtv.idanflix.ui.GameResult
import org.jellyfin.androidtv.idanflix.ui.GameTurn
import org.jellyfin.androidtv.ui.navigation.Destination
import org.jellyfin.androidtv.ui.navigation.fragmentDestination
import org.jellyfin.androidtv.util.sdk.TrailerUtils

private const val PLAYERS = 4
private const val DOUBLE_PRESS_MILLIS = 500L

fun gameDestination(): Destination.Fragment = fragmentDestination<GamePage>()

/** "What shall we watch together" (spec 4.12). The choices live only here, on the TV. */
class GamePage : IdanPage() {
	private class Player(val name: String, val pictures: List<String?>)

	private var game: Game? = null
	internal var step by mutableStateOf<GameStep?>(null)
		private set

	/** When the screen changed: the second press of a fast double must not answer for the next screen, or player. */
	private var changedAt = 0L
	private var problem by mutableStateOf<String?>(null)
	private var players = emptyList<Player>()
	private var offered = emptyList<String>()
	private var asked: Pair<Boolean, Int?>? = null
	private var starting: Job? = null

	override fun forget() {
		super.forget()
		leave()
		problem = null
		offered = emptyList()
	}

	override suspend fun load() {
		// the players of a game that runs stay as they were when it began
		if (game == null) findPlayers()
	}

	private suspend fun findPlayers() {
		val user = data.userId ?: return
		// a card kept from an older server has no names in it
		val me = profiles.me(user)?.takeIf { me -> me.members.all { it.name.isNotEmpty() } } ?: household.refresh(user)
			?: profiles.me(user)
		val here = household.list().filter { !it.shared }.associateBy { profiles.me(it.id)?.memberId }
		players = me?.members.orEmpty().take(PLAYERS).mapIndexed { i, member ->
			val known = member.id?.let(here::get)
			Player(known?.name ?: member.name.ifEmpty { say("שחקן ${i + 1}", "Player ${i + 1}") }, known?.pictures.orEmpty())
		}.takeIf { it.size >= 2 }
			?: listOf(Player(say("שחקן 1", "Player 1"), emptyList()), Player(say("שחקן 2", "Player 2"), emptyList()))
	}

	private fun start(series: Boolean, minutes: Int?) {
		val token = data.userId?.let(household::token) ?: return
		if (starting?.isActive == true || tooSoon()) return
		if (asked != series to minutes) offered = emptyList()
		asked = series to minutes
		starting = viewLifecycleOwner.lifecycleScope.launch {
			game = null
			step = null
			problem = say("מחפשים", "Searching")
			if (players.isEmpty()) findPlayers()
			var found = extras.game(token, series, minutes, offered)
			// every title was offered once: they may come again
			if (found != null && found.items.size < 2 && offered.isNotEmpty()) {
				offered = emptyList()
				found = extras.game(token, series, minutes, offered)
			}
			when {
				found == null -> problem = say("אי אפשר לשחק כרגע. נסו שוב מאוחר יותר", "Can't play right now. Try again later")
				found.items.size < 2 -> problem = tooFew(found.fit == 1, series, minutes != null)
				else -> {
					problem = null
					offered = offered + found.items.mapNotNull { it.id }
					game = Game(players.size, found.items)
					show()
				}
			}
		}
	}

	private fun tooFew(one: Boolean, series: Boolean, limited: Boolean): String {
		val found = if (one) say("מצאנו רק כותר אחד שלא ראיתם", "We found only one title you haven't seen")
		else say("לא מצאנו מספיק כותרים שלא ראיתם", "We didn't find enough titles you haven't seen")
		return found + when {
			limited -> say(" לזמן הזה. נסו זמן אחר", " for this length. Try another length")
			series -> say(". נסו סרט", ". Try a movie")
			else -> say(". נסו סדרה", ". Try a series")
		}
	}

	private fun show() {
		step = game?.step
		changedAt = SystemClock.uptimeMillis()
	}

	private fun tooSoon() = SystemClock.uptimeMillis() - changedAt < DOUBLE_PRESS_MILLIS

	/** Back to the first question. A game still on its way does not come. */
	private fun leave() {
		starting?.cancel()
		game = null
		step = null
		problem = null
	}

	private fun pick(index: Int?) {
		if (tooSoon()) return
		game?.choose(index)
		show()
	}

	private fun trailer(card: Card) {
		val id = card.id ?: return
		viewLifecycleOwner.lifecycleScope.launch {
			val intent = data.item(id)?.let { TrailerUtils.getExternalTrailerIntent(requireContext(), it) }
			try {
				if (intent != null) startActivity(intent) else window.message = say("אין קדימון לזה", "There's no trailer for this one")
			} catch (_: ActivityNotFoundException) {
				window.message = say("אין בטלוויזיה אפליקציה שמנגנת את הקדימון", "No app on this TV can play the trailer")
			}
		}
	}

	@Composable
	override fun BoxScope.Screen() {
		val now = step
		if (now != null) BackHandler { leave() }
		val name = { i: Int -> players.getOrNull(i)?.name.orEmpty() }
		when (now) {
			null -> GameChooser(problem, memory, ::start)
			is GameStep.Pick -> GameTurn(name(now.player), now, memory, ::pick, ::trailer)
			is GameStep.Pass -> GamePass(name(now.to), name(now.from), players.getOrNull(now.to)?.pictures.orEmpty(), memory) {
				if (!tooSoon()) {
					game?.ready()
					show()
				}
			}
			is GameStep.End -> GameResult(
				now, players.size, memory,
				onPlay = { if (!tooSoon()) viewLifecycleOwner.lifecycleScope.launch { play(it) } },
				onAgain = { asked?.let { (series, minutes) -> start(series, minutes) } },
				onOpen = ::openTitle,
			)
		}
		// its messages; there are no cards with menus here
		CardMenu(window, memory, CardActions())
	}
}
