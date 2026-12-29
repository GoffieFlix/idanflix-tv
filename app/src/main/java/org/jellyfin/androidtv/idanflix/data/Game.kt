package org.jellyfin.androidtv.idanflix.data

import kotlinx.serialization.Serializable
import kotlin.random.Random

/** The titles of the rounds (GET /game/movies or series). */
@Serializable
data class GameTitles(
	val items: List<Card> = emptyList(),
	/** How many titles fit, also when too few for a round. */
	val fit: Int? = null,
)

/** What the screen of the game shows now. */
sealed interface GameStep {
	/** [last]: the round between the favourites. */
	data class Pick(val player: Int, val round: Int, val rounds: Int, val pair: List<Card>, val last: Boolean) : GameStep
	data class Pass(val from: Int, val to: Int) : GameStep

	/** [card] is null only with [How.NONE]. */
	data class End(val card: Card?, val near: List<Card>, val how: How) : GameStep

	/** Everyone picked it; only some did; the app drew it; nothing was picked. */
	enum class How { ALL, SOME, DRAWN, NONE }
}

private const val ROUNDS = 5
private const val NEAR = 2

/**
 * Spec 4.12: the remote goes round, everyone gets the same pairs, and nobody's choice is shown before the end.
 * [choose] takes 0 or 1 of the pair, or null for neither.
 */
class Game(private val players: Int, items: List<Card>, private val draw: (Int) -> Int = Random::nextInt) {
	private val pairs = items.distinctBy { it.id }.chunked(2).filter { it.size == 2 }.take(ROUNDS)
	private val picked = List(players) { mutableListOf<Card>() }
	private var last: List<Card>? = null
	private val votes = mutableListOf<Card?>()

	private var player = 0
	private var round = 0

	var step: GameStep = turn()
		private set

	fun ready() {
		if (step is GameStep.Pass) step = turn()
	}

	fun choose(index: Int?) {
		val pick = step as? GameStep.Pick ?: return
		val card = index?.let(pick.pair::getOrNull)
		if (last != null) votes += card
		else {
			card?.let { picked[player] += it }
			if (++round < pairs.size) {
				step = turn()
				return
			}
		}
		round = 0
		step = if (++player < players) GameStep.Pass(player - 1, player) else if (last != null) decide() else count()
	}

	private fun turn(): GameStep.Pick {
		val final = last
		return GameStep.Pick(player, round, if (final != null) 1 else pairs.size, final ?: pairs[round], final != null)
	}

	/** Titles by how many picked them, the earlier round first. */
	private fun tally(): List<Pair<Card, Int>> = pairs.flatten()
		.map { card -> card to picked.count { card in it } }
		.filter { it.second > 0 }
		.sortedByDescending { it.second }

	private fun count(): GameStep {
		val all = tally()
		all.firstOrNull { it.second == players }?.let { return end(it.first, GameStep.How.ALL) }
		// with more than two players: what several picked goes before what one picked first
		val several = all.filter { it.second > 1 }.map { it.first }
		val favourites = (several + picked.mapNotNull { it.firstOrNull() }).distinct().take(2)
		return when (favourites.size) {
			0 -> GameStep.End(null, emptyList(), GameStep.How.NONE)
			1 -> end(favourites[0], GameStep.How.SOME)
			else -> {
				last = favourites
				player = 0
				GameStep.Pass(players - 1, 0)
			}
		}
	}

	private fun decide(): GameStep {
		val (first, second) = last!!
		val a = votes.count { it == first }
		val b = votes.count { it == second }
		return when {
			a == b -> last!![draw(2)].let { end(it, GameStep.How.DRAWN, other = if (it == first) second else first) }
			else -> {
				val won = if (a > b) first else second
				end(won, if (maxOf(a, b) == players) GameStep.How.ALL else GameStep.How.SOME, if (a > b) second else first)
			}
		}
	}

	private fun end(card: Card, how: GameStep.How, other: Card? = null) = GameStep.End(
		card, (listOfNotNull(other) + tally().map { it.first }).distinct().filter { it != card }.take(NEAR), how,
	)
}
